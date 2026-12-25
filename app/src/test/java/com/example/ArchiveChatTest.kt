package com.example

import android.Manifest
import androidx.test.core.app.ApplicationProvider
import com.example.archive.*
import com.example.data.repository.AiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ArchiveChatTest {
    @Test fun chatReadsExistingArchiveWithoutApiAndRequeriesAfterGrant() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        val phone="09120000000"
        val names=mapOf(phone to "مامان")
        app.index.append(listOf(Row(1,phone,"ارسالی اول",1000,true),Row(2,phone,"پاسخ",2000,false)),names)
        app.index.analyze(names)
        Imports.prefs(app).edit().putBoolean("ready",true).commit()
        app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",false).commit()
        fun ask(q:String):String=runBlocking {
            val result=app.converse(q) as AiResult.Success
            assertEquals("LOCAL",result.provider)
            result.text
        }
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        assertTrue(ask("ببین آخرین پیامم به مادرم چی بوده؟").contains("مجوز"))
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        assertTrue(ask("الان دسترسی دادم").endsWith("ارسالی اول"))
        app.index.append(listOf(Row(3,phone,"ارسالی جدید",3000,true)),names)
        assertTrue(ask("الان چی؟").endsWith("ارسالی جدید"))
        assertTrue(ask("آخرین پیام از مامان").endsWith("پاسخ"))
        val exact="دسترسی داری با سوابق پیامک‌ها؟"
        runBlocking { app.chatRepository.insertJarvisMessage("به پیام‌هایت دسترسی ندارم.") }
        assertTrue(ask(exact).contains("3 پیامک"))
        assertTrue(ask("به پيام‌هام دسترسي داري؟").contains("خاموش"))
        app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",true).commit()
        assertTrue(ask(exact).contains("روشن"))
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        assertTrue(ask(exact).contains("مجوز"))
        assertFalse(archiveQuestion("اجازه دارم برم بیرون؟"))
    }
}
