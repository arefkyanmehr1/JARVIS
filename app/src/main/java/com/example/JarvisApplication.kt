package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActivityLogEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.RuleEntity
import com.example.data.repository.AiRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.LogRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.RuleRepository
import com.example.data.repository.SettingsRepository
import com.example.data.repository.SmsRepository
import com.example.service.JarvisProcessor
import com.example.service.NotificationHelper
import com.example.service.SmsSenderHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class JarvisApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val index by lazy { com.example.archive.Index(this) }
    val database by lazy { AppDatabase.getInstance(this) }
    val settingsRepository by lazy { SettingsRepository(database.appSettingDao()) }
    val logRepository by lazy { LogRepository(database.activityLogDao()) }
    val apiKeyDao by lazy { database.apiKeyDao() }
    val aiRepository by lazy { AiRepository(apiKeyDao, database.activityLogDao(), settingsRepository) }
    val ruleRepository by lazy { RuleRepository(database.ruleDao()) }
    val memoryRepository by lazy { MemoryRepository(database.memoryDao()) }
    val smsRepository by lazy { SmsRepository(database.smsDao()) }
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val smsSenderHelper by lazy { SmsSenderHelper(this) }
    val notificationHelper by lazy { NotificationHelper(this) }

    val jarvisProcessor by lazy {
        JarvisProcessor(
            context = this,
            smsRepo = smsRepository,
            aiRepo = aiRepository,
            ruleRepo = ruleRepository,
            memoryRepo = memoryRepository,
            logRepo = logRepository,
            settingsRepo = settingsRepository,
            smsSender = smsSenderHelper,
            notificationHelper = notificationHelper
        )
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // v3.1 migration: AI archive access was off by default, so the assistant never saw the SMS archive.
        getSharedPreferences("voice", 0).let { p ->
            if (!p.getBoolean("migratedArchiveAi31", false))
                p.edit().putBoolean("searchSms", true).putBoolean("migratedArchiveAi31", true).apply()
        }
    }

    companion object {
        lateinit var instance: JarvisApplication
            private set
    }
}
