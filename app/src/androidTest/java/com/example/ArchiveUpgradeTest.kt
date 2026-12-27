package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.archive.Index
import com.example.archive.Row
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs in two processes with an actual APK update between them, on a fresh CI emulator. */
@RunWith(AndroidJUnit4::class)
class ArchiveUpgradeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    @Before fun fixtureOnly() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("archiveUpgradeFixture")=="yes")
    }

    @Test fun seedOldInstall() {
        val chat="09120001111"
        val labels=mapOf(chat to "Sara","09120002222" to "سارا کریمی")
        val now=System.currentTimeMillis()
        Index(context,"personal-sms.db").use { db ->
            check(db.count()==0L) { "Fixture requires an empty archive" }
            db.append(listOf(
                Row(1,chat,"هفته پیش قرار قبلی داشتیم",now-86_400_000,false),
                Row(2,chat,"ماشین فردا در تعمیرگاه آماده است",now-60_000,false),
                Row(3,chat,"با مکانیک هماهنگ می‌کنم",now,true),
                Row(4,"09120002222","مکالمه جدا درباره قطار",now+1000,false)
            ),labels)
            db.analyze(labels)
            db.relabelAll(mapOf("989120001111" to listOf("Sara")))
        }
        check(context.getSharedPreferences("sms-index",Context.MODE_PRIVATE).edit()
            .putBoolean("intro2",true).putBoolean("ready",true).commit())
        check(context.getSharedPreferences("voice",Context.MODE_PRIVATE).edit().putBoolean("searchSms",false).commit())
    }

    private fun find(description: String, condition: (AccessibilityNodeInfo)->Boolean): AccessibilityNodeInfo {
        val end=SystemClock.elapsedRealtime()+25_000
        while(SystemClock.elapsedRealtime()<end) {
            val root=instrumentation.uiAutomation.rootInActiveWindow
            val queue=java.util.ArrayDeque<AccessibilityNodeInfo>()
            if(root!=null) queue.add(root)
            while(queue.isNotEmpty()) {
                val node=queue.removeFirst()
                if(condition(node)) return node
                for(i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
            }
            SystemClock.sleep(120)
        }
        throw AssertionError("UI did not show $description")
    }

    private fun click(node: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo?=node
        while(target!=null) {
            if(target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            target=target.parent
        }
        fail("No clickable ancestor")
    }

    private fun send(message: String) {
        val input=find("chat input") { it.isEditable }
        assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,message)
        }))
        click(find("enabled Send button") { it.contentDescription=="ارسال" && it.isEnabled })
    }

    @Test fun readOldArchiveFromUpdatedChat() {
        assertEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.READ_SMS))
        assertTrue(context.getSharedPreferences("sms-index",0).getBoolean("ready",false))
        assertFalse(context.getSharedPreferences("voice",0).getBoolean("searchSms",true))
        val launch=context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        instrumentation.startActivitySync(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        click(find("conversation tab") { it.text?.toString()=="گفتگو" })
        send("آخرین مکالمه منو سارا درمورد چیه")
        find("two archived contacts") { it.text?.contains("2222")==true && it.text?.contains("1111")==true }
        send("sara")
        val answer=find("selected conversation") { it.text?.contains("ماشین فردا در تعمیرگاه آماده است")==true }.text.toString()
        assertTrue(answer.contains("مکانیک"))
        assertFalse(answer.contains("قرار قبلی"))
        assertFalse(answer.contains("قطار"))
    }
}
