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
    @Test fun dateAndTopicRecallWorksLocallyWithoutOnlineToggle() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        val phone="09120000001"
        val names=mapOf(phone to "سارا")
        val yesterday=startDay(-1)+3600000L
        val today=startDay()+3600000L
        app.index.append(listOf(
            Row(11,phone,"قرار فردا ساعت پنج تایید کردم",yesterday,true),
            Row(12,phone,"کد تایید ۱۲۳۴",yesterday,false),
            Row(13,phone,"امروز دربارهٔ بلیط قطار حرف زدیم",today,false)
        ),names)
        app.index.analyze(names)
        Imports.prefs(app).edit().putBoolean("ready",true).commit()
        app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",false).commit()
        fun ask(q:String):String=runBlocking {
            val result=app.converse(q) as AiResult.Success
            assertEquals("LOCAL",result.provider)
            result.text
        }
        val past=ask("دیروز مکالمه من و سارا درمورد چی بود؟")
        assertTrue(past.contains("قرار فردا ساعت پنج تایید کردم"))
        assertFalse(past.contains("کد تایید ۱۲۳۴"))
        val now=ask("امروز پیام از سارا چی بود؟")
        assertTrue(now.contains("بلیط قطار"))
        runCatching { Imports.start(app) }
        assertTrue(app.getSharedPreferences("voice",0).getBoolean("searchSms",false))
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        assertTrue(ask("دیروز مکالمه من و سارا درمورد چی بود؟").contains("مجوز"))
    }
    @Test fun crossConversationNumberSearchWorksLocally() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS)
        val now=System.currentTimeMillis()
        val names=mapOf("09120000002" to "ایوب","09120000001" to "سارا")
        app.index.append(listOf(
            Row(21,"09120000002","شماره علی رو برات فرستادم 09125556677",now-60000,false),
            Row(22,"09120000001","قرار فردا",now-30000,true)
        ),names)
        app.index.analyze(names)
        Imports.prefs(app).edit().putBoolean("ready",true).commit()
        app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",false).commit()
        val direct=runBlocking { app.recall("برو تو چت ایوب، شماره علی رو که برام فرستاد پیدا کن") }
        assertNotNull("recall returned null",direct)
        val result=runBlocking { app.converse("برو تو چت ایوب، شماره علی رو که برام فرستاد پیدا کن") }
        assertTrue("got: $result",result is AiResult.Success)
        val success=result as AiResult.Success
        assertEquals("LOCAL",success.provider)
        assertTrue(success.text,success.text.contains("09125556677"))
    }
}
