package com.example.service

import android.content.Context
import com.example.archive.archiveLiveSms
import com.example.data.local.AppDatabase
import com.example.data.local.entity.SmsMessageEntity
import com.example.data.repository.AiRepository
import com.example.data.repository.AiResult
import com.example.data.repository.LogRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.RuleRepository
import com.example.data.repository.SettingsRepository
import com.example.data.repository.SmsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisProcessor(
    private val context: Context,
    private val smsRepo: SmsRepository,
    private val aiRepo: AiRepository,
    private val ruleRepo: RuleRepository,
    private val memoryRepo: MemoryRepository,
    private val logRepo: LogRepository,
    private val settingsRepo: SettingsRepository,
    private val smsSender: SmsSenderHelper,
    private val notificationHelper: NotificationHelper
) {

    private val incomingLock=kotlinx.coroutines.sync.Mutex()
    private val smsHistorySync = SmsHistorySync(context, smsRepo)

    companion object {
        private val _liveAnalysisState = MutableStateFlow(AiAnalysisState())
        val liveAnalysisState: StateFlow<AiAnalysisState> = _liveAnalysisState.asStateFlow()

        private class Pending {
            @Volatile var sendNow = false
            @Volatile var cancelled = false
        }
        private var visible: Pending? = null
        @Synchronized fun triggerSendImmediately() { visible?.sendNow = true }
        @Synchronized fun cancelScheduledReply() { visible?.cancelled = true }
        @Synchronized private fun publish(pending: Pending, state: AiAnalysisState) {
            visible = pending
            _liveAnalysisState.value = state
        }
        @Synchronized private fun clear(pending: Pending) {
            if (visible === pending) {
                visible = null
                _liveAnalysisState.value = AiAnalysisState()
            }
        }
    }

    suspend fun processIncomingSms(
        sender: String,
        messageBody: String,
        incomingSubId: Int = -1,
        incomingSlotIndex: Int = -1
    ) = withContext(Dispatchers.IO) {
        if (sender.isBlank() || messageBody.isBlank()) return@withContext

        // 0. SIM Filter Check: Check if user designated a specific SIM card
        val selectedSimId = settingsRepo.getSelectedSimId()
        if (selectedSimId >= 0) {
            // If incomingSubId is known and doesn't match selectedSimId, check if slotIndex matches
            val matchesSub = incomingSubId == selectedSimId
            val matchesSlot = incomingSlotIndex == selectedSimId
            if (incomingSubId != -1 && !matchesSub && !matchesSlot) {
                logRepo.log(
                    type = "SMS",
                    title = "پیام خط دیگر نادیده گرفته شد",
                    description = "پیام از $sender روی خط (Sub:$incomingSubId / سیم‌کارت ${incomingSlotIndex + 1}) دریافت شد اما تنظیم روی سیم‌کارت دیگر قرار دارد.",
                    status = "INFO",
                    relatedAddress = sender
                )
                return@withContext
            }
        }

        val hash = SmsRepository.computeMessageHash(sender, messageBody)

        val receivedAt=System.currentTimeMillis()
        val incomingId: Long
        incomingLock.lock()
        try {
        // 1. Duplicate Protection Check
        val dupMinutes = settingsRepo.getDuplicateProtectionMinutes()
        if (smsRepo.isDuplicate(hash, dupMinutes)) {
            logRepo.log(
                type = "SMS",
                title = "پیام تکراری نادیده گرفته شد",
                description = "پیام از $sender قبلاً در بازه $dupMinutes دقیقه گذشته پردازش شده بود.",
                status = "INFO",
                relatedAddress = sender
            )
            return@withContext
        }

        // 2. Record Incoming Message
        incomingId = smsRepo.insertMessage(
            SmsMessageEntity(
                address = sender,
                body = messageBody,
                timestamp = System.currentTimeMillis(),
                direction = "INCOMING",
                status = "RECEIVED",
                messageHash = hash
            )
        )

        } finally { incomingLock.unlock() }
        (context.applicationContext as? com.example.JarvisApplication)?.archiveLiveSms(sender, messageBody, receivedAt, false)
        logRepo.log(
            type = "SMS",
            title = "پیامک دریافت شد",
            description = "فرستنده: $sender | متن: $messageBody",
            status = "INFO",
            relatedAddress = sender
        )

        notificationHelper.showSmsReceivedNotification(sender, messageBody)

        // 3. Check Rule Engine
        val ruleResult = ruleRepo.evaluate(sender, messageBody)
        val matchedRuleName = ruleResult.matchedRule?.name

        when (ruleResult.action) {
            "IGNORE" -> {
                logRepo.log(
                    type = "RULE",
                    title = "قانون اجرا شد: نادیده گرفتن",
                    description = "پیام $sender مطابق قانون [$matchedRuleName] نادیده گرفته شد.",
                    status = "INFO",
                    relatedAddress = sender
                )
                return@withContext
            }
            "BLOCK" -> {
                logRepo.log(
                    type = "RULE",
                    title = "قانون اجرا شد: مسدودسازی",
                    description = "پردازش پیام $sender مطابق قانون [$matchedRuleName] مسدود شد.",
                    status = "WARNING",
                    relatedAddress = sender
                )
                return@withContext
            }
            "FIXED_REPLY" -> {
                if (!settingsRepo.isAutoReplyEnabledDirect()) return@withContext
                val fixedText = ruleResult.fixedReplyText?.takeIf { it.isNotBlank() } ?: return@withContext
                sendAndRecordReply(sender, fixedText, isAi = false, ruleName = matchedRuleName, targetSubId = selectedSimId)
                return@withContext
            }
        }

        // 4. Check Global Auto-Reply Switch (CRITICAL: Strictly respect toggle switch)
        val isAutoReplyOn = settingsRepo.isAutoReplyEnabledDirect()
        if (!isAutoReplyOn) {
            logRepo.log(
                type = "AI",
                title = "پاسخ خودکار غیرفعال است",
                description = "پیامک از $sender دریافت و ذخیره شد اما پاسخ خودکار توسط شما خاموش است.",
                status = "INFO",
                relatedAddress = sender
            )
            return@withContext
        }

        // 5. Rate Limiting Check
        val dailyLimit = settingsRepo.getDailyRateLimit()
        val todayReplies = smsRepo.countAiRepliesToday()
        if (todayReplies >= dailyLimit) {
            val limitMsg = "سقف مجاز پاسخ‌های خودکار روزانه ($dailyLimit عدد) تکمیل شده است."
            logRepo.log(
                type = "ERROR",
                title = "محدودیت تعداد پاسخ خودکار",
                description = limitMsg,
                status = "WARNING",
                relatedAddress = sender
            )
            notificationHelper.showErrorNotification("محدودیت پاسخ خودکار", limitMsg)
            return@withContext
        }

        // 6. Deep Conversation Context & Memory Integration
        // IMPORTANT: the SMS broadcast only contains the new message. If JARVIS was
        // off when older messages arrived, they are still present in Android's SMS
        // provider. Import that existing conversation before asking the AI to reply.
        val importedHistoryCount = smsHistorySync.syncConversation(sender)
        if (importedHistoryCount > 0) {
            logRepo.log(
                type = "SMS",
                title = "سوابق گفت‌وگو بازیابی شد",
                description = "$importedHistoryCount پیام قبلی از حافظه پیامک گوشی برای $sender وارد حافظه JARVIS شد.",
                status = "SUCCESS",
                relatedAddress = sender
            )
        }

        // Keep the full conversation locally, but send a bounded recent window to
        // the model so a very long SMS thread cannot overflow the AI context.
        val recentHistory = smsRepo.getRecentMessages(sender, limit = 24)
        // Order chronologically: oldest first, latest last
        // Exclude the very last incoming message if it's already in recentHistory to avoid duplicate prompt
        val historyPairs = recentHistory.reversed()
            .filterNot { it.id == incomingId || (it.body == messageBody && it.direction == "INCOMING") }
            .map { msg ->
                val role = if (msg.direction == "INCOMING") "user" else "model"
                Pair(role, msg.body)
            }

        val memoryContext = memoryRepo.getMemoryContextString(query = messageBody)
        val basePrompt = settingsRepo.getSystemPrompt()
        val customRulePrompt = ruleResult.customAiPrompt?.let { "\n[دستور سفارشی برای این مخاطب]: $it\n" } ?: ""
        val tone = settingsRepo.getAiTone()

        // Contact name resolution via ContactHelper
        val contactName = ContactHelper.getContactName(context, sender) ?: ""
        val displayName = if (contactName.isNotBlank()) "$contactName ($sender)" else sender

        // User Personalization: Name, Bio & Current Live Status
        val userName = settingsRepo.getUserName()
        val userBio = settingsRepo.getUserBio()
        val currentStatus = settingsRepo.getCurrentStatus()
        val statusTimestamp = settingsRepo.getStatusTimestamp()

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val recordedTimeStr = if (statusTimestamp > 0) timeFormat.format(Date(statusTimestamp)) else "نامشخص"
        val currentTimeStr = timeFormat.format(Date())
        val diffMinutes = if (statusTimestamp > 0) {
            ((System.currentTimeMillis() - statusTimestamp) / (60 * 1000)).coerceAtLeast(0)
        } else 0

        val delayMinutes = settingsRepo.getReplyDelayMinutes()
        val scheduledSendCal = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.MINUTE, delayMinutes)
        }
        val scheduledSendTimeStr = if (delayMinutes > 0) timeFormat.format(scheduledSendCal.time) else currentTimeStr

        val pending = Pending()
        fun updateLiveAnalysis(state: AiAnalysisState) = publish(pending, state)
        fun clearLiveAnalysis() = clear(pending)
        updateLiveAnalysis(
            AiAnalysisState(
                isAnalyzing = true,
                sender = sender,
                contactName = contactName,
                incomingMessage = messageBody,
                analysisStep = "گام ۱: خواندن سوابق پیام‌های اخیر و تحلیل زمینه گفتگو",
                historySummary = "در حال بازخوانی تاریخچه پیام‌ها، گویش، کلمات پرتکرار و لحن مخاطب...",
                personaInsight = "بررسی اطلاعات بیوگرافی و وضعیت زمانی «$userName»...",
                scheduledSendTimeStr = scheduledSendTimeStr,
                delayRemainingSeconds = delayMinutes * 60,
                timestamp = System.currentTimeMillis()
            )
        )

        val histPart = "تعداد پیام‌های زمینه: ${historyPairs.size}"
        val personaPart = "استفاده از ترجیحات ثبت‌شده"
        val decisionPart = "تولید پاسخ در یک درخواست"

        // Step 2: Update thinking with cognitive findings
        updateLiveAnalysis(
            AiAnalysisState(
                isAnalyzing = true,
                sender = sender,
                contactName = contactName,
                incomingMessage = messageBody,
                analysisStep = "گام ۲: تدوین متن پیامک نهایی بر اساس استدلال ادراکی",
                historySummary = histPart,
                personaInsight = personaPart,
                decisionReasoning = decisionPart,
                scheduledSendTimeStr = scheduledSendTimeStr,
                delayRemainingSeconds = delayMinutes * 60,
                timestamp = System.currentTimeMillis()
            )
        )

        // Stage 2: Compose natural human reply informed by cognitive analysis
        val fullSystemInstruction = buildString {
            appendLine(basePrompt)
            appendLine("نام صاحب گوشی: $userName، مخاطب: $displayName، لحن: $tone")
            appendLine("حداکثر ${settingsRepo.getMaxSmsLength()} نویسه. فقط متن قابل ارسال.")
            if (currentStatus.isNotBlank()) appendLine("وضعیت ثبت‌شده در $recordedTimeStr: $currentStatus")
            if (memoryContext.isNotBlank()) {
                append("\n\nاطلاعات و آموزش‌های ثبت شده قبلی:\n")
                append(memoryContext)
            }
            if (customRulePrompt.isNotBlank()) {
                append("\n").append(customRulePrompt)
            }
            if (historyPairs.isNotEmpty()) {
                append("\n\nسوابق پیام‌های اخیر این گفتگو ارسال شده‌اند؛ جریان مکالمه، موضوعات قبلی و پاسخ‌های قبلی را حفظ کن.")
            }
        }

        // 7. Request AI Response with full conversation context
        val aiResult = aiRepo.generateResponse(
            prompt = messageBody,
            conversationContext = historyPairs,
            customSystemInstruction = fullSystemInstruction
        )

        when (aiResult) {
            is AiResult.Success -> {
                val maxLen = settingsRepo.getMaxSmsLength()
                var replyText = aiResult.text.trim()
                // Strip common unwanted assistant disclaimers if generated
                replyText = replyText
                    .replace("من یک مدل زبان هستم", "")
                    .replace("به عنوان هوش مصنوعی", "")
                    .replace("من به عنوان دستیار", "")
                    .replace("من یک هوش مصنوعی هستم", "")
                    .trim()

                if (replyText.length > maxLen) {
                    replyText = replyText.take((maxLen - 1).coerceAtLeast(0)) + "…"
                }

                // 8. Human-like Delay Mechanism (Configurable custom minutes with live countdown)
                if (delayMinutes > 0) {
                    val totalDelaySeconds = delayMinutes * 60
                    logRepo.log(
                        type = "AI",
                        title = "تحلیل ادراکی کامل شد؛ صف زمان‌بندی ارسال",
                        description = "پاسخ آماده شد و طبق زمان‌بندی مقرر در ساعت $scheduledSendTimeStr ارسال خواهد شد: «$replyText»",
                        status = "INFO",
                        relatedAddress = sender
                    )

                    for (remainingSec in totalDelaySeconds downTo 1) {
                        if (pending.cancelled) {
                            logRepo.log("AI", "ارسال پیامک توسط کاربر لغو شد", "پاسخ آماده ارسال به $displayName لغو گردید.", "INFO", sender)
                            clearLiveAnalysis()
                            return@withContext
                        }
                        if (pending.sendNow) {
                            logRepo.log("AI", "دستور ارسال فوری پیامک صادر شد", "ارسال بدون معطلی به $displayName", "INFO", sender)
                            break
                        }

                        updateLiveAnalysis(
                            AiAnalysisState(
                                isAnalyzing = true,
                                sender = sender,
                                contactName = contactName,
                                incomingMessage = messageBody,
                                analysisStep = "گام ۳: تحلیل و تدوین کامل شد - آماده ارسال در موعد مقرر",
                                historySummary = histPart,
                                personaInsight = personaPart,
                                decisionReasoning = decisionPart,
                                scheduledSendTimeStr = scheduledSendTimeStr,
                                delayRemainingSeconds = remainingSec,
                                plannedReply = replyText,
                                isReadyToSend = true,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                        delay(1000L)
                    }
                }

                if (!settingsRepo.isAutoReplyEnabledDirect() || pending.cancelled ||
                    smsRepo.getRecentMessages(sender, limit = 1).firstOrNull()?.let {
                        it.id != incomingId && it.timestamp > receivedAt
                    } == true) {
                    clearLiveAnalysis()
                    return@withContext
                }
                // Send SMS to recipient
                sendAndRecordReply(
                    recipient = sender,
                    replyText = replyText,
                    isAi = true,
                    ruleName = matchedRuleName,
                    keyName = aiResult.keyName,
                    targetSubId = selectedSimId
                )

                // Clear live analysis state
                clearLiveAnalysis()
            }
            is AiResult.Error -> {
                clearLiveAnalysis()
                logRepo.log(
                    type = "ERROR",
                    title = "خطای هوش مصنوعی در پاسخ به $sender",
                    description = aiResult.message,
                    status = "FAILED",
                    relatedAddress = sender
                )
                notificationHelper.showErrorNotification("خطا در پاسخ هوشمند", aiResult.message)
            }
        }
    }

    private suspend fun sendAndRecordReply(
        recipient: String,
        replyText: String,
        isAi: Boolean,
        ruleName: String?,
        keyName: String? = null,
        targetSubId: Int? = null
    ) {
        val sendResult = smsSender.sendSms(recipient, replyText, targetSubId)
        val status = when (sendResult) {
            is SmsSendResult.Success -> "SENT"
            is SmsSendResult.Failure -> "FAILED"
        }

        val sentAt = System.currentTimeMillis()
        smsRepo.insertMessage(
            SmsMessageEntity(
                address = recipient,
                body = replyText,
                timestamp = sentAt,
                direction = "OUTGOING",
                isAiReply = isAi,
                status = status,
                ruleAppliedName = ruleName
            )
        )
        (context.applicationContext as? com.example.JarvisApplication)?.archiveLiveSms(recipient, replyText, sentAt, true)

        if (sendResult is SmsSendResult.Success) {
            val keyInfo = keyName?.let { " با کلید $it" } ?: ""
            logRepo.log(
                type = if (isAi) "AI" else "SMS",
                title = if (isAi) "پاسخ هوشمند ارسال شد" else "پیامک ارسال شد",
                description = "به $recipient: $replyText$keyInfo",
                status = "SUCCESS",
                relatedAddress = recipient
            )
            notificationHelper.showAiReplySentNotification(recipient, replyText)
        } else if (sendResult is SmsSendResult.Failure) {
            logRepo.log(
                type = "ERROR",
                title = "خطا در ارسال پیامک به $recipient",
                description = sendResult.reason,
                status = "FAILED",
                relatedAddress = recipient
            )
            notificationHelper.showErrorNotification("خطا در ارسال پیامک", sendResult.reason)
        }
    }
}
