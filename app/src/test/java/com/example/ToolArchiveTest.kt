package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.archive.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
class ToolArchiveTest {
    @Test fun inferredIdentityAndTwoYearsAgoToolSearchWithoutConfirmation() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_SMS)
        app.index.clear()
        Imports.prefs(app).edit().clear().apply()
        val phone="09128887777"
        val names=mapOf(phone to "شرکت")
        val t=dateRange("دو سال پیش")!!.first+60000L
        app.index.append(listOf(
            Row(1,phone,"سلام من سارا هستم. این شماره جدیدم",t,false),
            Row(2,phone,"فردا ماشینو ببر پیش مکانیکی که گفتم",t+1000,false),
            Row(3,phone,"هزینه تعمیرش چقدر شد؟",t+2000,false)
        ),names)
        app.index.analyze(names)
        Imports.prefs(app).edit().putBoolean("ready",true).commit()

        val status=JSONObject(runBlocking { app.runArchiveTool("get_archive_status",JSONObject()) })
        assertEquals("ok",status.optString("status"))
        assertEquals(3,status.optInt("count"))

        val found=JSONObject(runBlocking { app.runArchiveTool("search_messages",JSONObject()
            .put("person","سارا").put("from","دو سال پیش").put("word","ماشین")) })
        println("TOOLRESULT=$found")
        assertEquals("found: $found", "ok",found.optString("status"))
        assertTrue(found.optString("identity_hint").contains("سارا"))
        assertEquals(1,found.optInt("shown"))
        val bodies=found.optJSONArray("messages")!!
        assertTrue(bodies.getJSONObject(0).optString("body").contains("ماشین"))
        assertTrue(bodies.getJSONObject(0).optString("time").matches(Regex("""\d{4}/\d{2}/\d{2} \d{2}:\d{2}""")))
    }

    @Test fun distinguishesUnknownPersonFromMissingPermission() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_SMS)
        app.index.clear()
        Imports.prefs(app).edit().clear().apply()
        val phone="09123334444"
        Imports.prefs(app).edit().putBoolean("ready",true).commit()
        app.index.append(listOf(Row(1,phone,"سلام",System.currentTimeMillis(),false)),mapOf(phone to "مامان"))
        app.index.analyze(mapOf(phone to "مامان"))
        val missing=JSONObject(runBlocking { app.runArchiveTool("search_messages",JSONObject().put("person","غریبه ناشناس")) })
        assertEquals("person_not_found",missing.optString("status"))

        shadowOf(app).denyPermissions(android.Manifest.permission.READ_SMS)
        val denied=JSONObject(runBlocking { app.runArchiveTool("search_messages",JSONObject().put("person","مامان")) })
        assertEquals("permission_denied",denied.optString("status"))
    }

    @Test fun identityHintsAndPersianYearWindow() {
        assertEquals("سارا",identityHints("سارا جان رسیدی خونه خبر بده",true).firstOrNull()?.first)
        assertEquals("سارا",identityHints("سلام من سارا هستم، شماره جدیدم",false).firstOrNull()?.first)
        val range=dateRange("دو سال پیش")!!
        val days=(range.second-range.first)/86400000L
        assertTrue("بازهٔ دو سال پیش باید نزدیک همان تاریخ باشد، نه کل سال: $days",days in 5..9)
    }
}
