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
        assertFalse(app.getSharedPreferences("voice",0).getBoolean("searchSms",false))
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        assertTrue(ask("دیروز مکالمه من و سارا درمورد چی بود؟").contains("مجوز"))
    }
    @Test fun twoYearsAgoWithAliasAndNextPage() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        val phone="09126665555"
        val names=mapOf(phone to "شرکت")
        val t=dateRange("دو سال پیش")!!.first+60000
        app.index.append((1..80).map { Row(it.toLong(),phone,if(it==1)"سلام من سارا هستم" else "واریز مبلغ $it",t+it,false) },names)
        app.index.analyze(names)
        app.index.decide(app.index.suggestions().single(),true)
        Imports.prefs(app).edit().putBoolean("ready",true).commit()
        app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",false).commit()
        fun ask(q:String)=runBlocking { (app.converse(q) as AiResult.Success).text }
        val answer=ask("دو سال پیش سارا بهم چی گفته")
        assertTrue(answer,answer.contains("واریز مبلغ 80"))
        assertTrue(answer,answer.contains("مالی 79"))
        val next=ask("ادامه پیام‌ها")
        assertTrue(next,next.contains("واریز مبلغ 48"))
        assertFalse(next.contains("واریز مبلغ 80"))
        app.index.append(listOf(Row(81,"09121111112","متن خصوصی",t,false)),mapOf("09121111112" to "علی احمدی"))
        app.index.append(listOf(Row(82,"09121111113","خصوصی",t,false)),mapOf("09121111113" to "علی رضاییان"))
        assertTrue(ask("آخرین پیام علی چی بود").contains("چند مخاطب"))
    }
    @Test fun evidenceDateAndPaging() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        val db=Index(app,"new.db")
        try {
            val t=dateRange("۲۰ شهریور ۱۴۰۳")!!.first
            assertEquals(t,dateRange("۱۴۰۳/۰۶/۲۰")!!.first)
            assertEquals(startDay(-2),dateRange("سه روز پیش")!!.second)
            assertNotNull(dateRange("دو سال پیش"))
            val peer="09121111111"
            db.append((1..155).map {Row(it.toLong(),peer,if(it==1)"سلام من سارا هستم" else "خودرو",t+it,false)},emptyMap())
            db.analyze(emptyMap())
            val s=db.suggestions().single()
            assertNull(db.resolve("سارا چی گفت"))
            db.decide(s,true)
            assertEquals("سارا",db.resolve("سارا چی گفت"))
            val f=Filter(peer,"ماشین")
            assertEquals(154,db.timeline(f).sumOf {it.second})
            val page=db.readPage(f,0,64)
            assertTrue(page.more)
            assertEquals(91L,db.readPage(f,page.next,64).rows.first().id)
            db.append(listOf(Row(2,peer,"تعویض",t+2,false)),emptyMap(),true)
            assertEquals(153,db.timeline(f).sumOf {it.second})
            db.decide(s.copy(state=1),false)
            assertNull(db.resolve("سارا چی گفت"))
        } finally {db.close();app.deleteDatabase("new.db")}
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
