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
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ContactConversationTest {
    private val app get() = ApplicationProvider.getApplicationContext<JarvisApplication>()
    private val question = "آخرین مکالمه منو سارا درمورد چیه"
    private val latin = "09120001111"
    private val second = "09120002222"
    private val third = "09120003333"

    private fun seed(names: Map<String, String>) {
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        val now = System.currentTimeMillis()
        val rows = listOf(
            Row(1, latin, "گفتگوی قدیمی درباره سفر", now - 12 * 3_600_000L, false),
            Row(2, latin, "ماشین را فردا به تعمیرگاه می‌برم", now - 60_000, false),
            Row(3, latin, "باشه فردا با مکانیک هماهنگ می‌کنم", now, true),
            Row(4, second, "متن خصوصی مخاطب دوم", now + 100, false),
            Row(5, third, "متن خصوصی مخاطب سوم", now + 200, false)
        )
        app.index.append(rows.filter { it.peer in names }, names)
        app.index.analyze(names)
        Imports.prefs(app).edit().putBoolean("ready", true).commit()
        app.getSharedPreferences("voice", 0).edit().putBoolean("searchSms", false).commit()
    }

    private fun ask(text: String): String = runBlocking {
        val result = app.converse(text)
        assertTrue("expected a local archive reply", result is AiResult.Success && result.provider == "LOCAL")
        (result as AiResult.Success).text
    }

    @Test fun archivedPhoneAndAddressBookDuplicateRepresentOneThread() {
        seed(mapOf(latin to "سارا"))
        app.index.relabelAll(mapOf("989120001111" to listOf("سارا"), "09120009999" to listOf("سارا")))
        app.index.writableDatabase.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf("989120001111","سارا"))
        val answer = ask(question)
        assertTrue(answer, answer.contains("تعمیرگاه"))
        assertFalse(answer.contains("گفتگوی قدیمی"))
    }

    @Test fun latinReplyCompletesTheOriginalConversationQuestion() {
        seed(mapOf(latin to "Sara", second to "سارا احمدی", third to "سارا کریمی"))
        val options = ask(question)
        assertTrue(options, options.contains("احمدی") && options.contains("کریمی") && options.contains("1111"))
        assertFalse(options.contains("متن خصوصی"))
        val answer = ask("sara")
        assertTrue(answer, answer.contains("تعمیرگاه"))
        assertTrue(answer, answer.contains("مکانیک"))
        assertFalse(answer.contains("گفتگوی قدیمی"))
        assertFalse(answer.contains("متن خصوصی"))
    }

    @Test fun persianSpellingFindsTheOnlyLatinThread() {
        seed(mapOf(latin to "Sara"))
        assertTrue(ask(question).contains("تعمیرگاه"))
    }

    @Test fun aSharedAliasRequiresSelectionAndRetainsHistoricalDates() {
        seed(mapOf(latin to "سارا", second to "سارا"))
        val old = dateRange("دو سال پیش")!!.first + 60_000
        app.index.append(listOf(Row(6, second, "آن روز کتاب را پس دادم", old, false)), emptyMap())
        assertTrue(ask("دو سال پیش سارا بهم چی گفته").contains("2222"))
        val answer = ask("۲۲۲۲")
        assertTrue(answer, answer.contains("کتاب"))
        assertFalse(answer.contains("متن خصوصی"))
        assertFalse(answer.contains("تعمیرگاه"))
    }
    @Test fun sameSpellingStaysAmbiguousUntilANumberIsSelected() {
        seed(mapOf(latin to "سارا احمدی", second to "سارا رضایی"))
        ask(question)
        val again = ask("sara")
        assertTrue(again,again.contains("1111") && again.contains("2222"))
        assertFalse(again.contains("متن خصوصی"))
        val chosen = ask("گزینه ۲")
        assertTrue(chosen,chosen.contains("تعمیرگاه"))
        assertFalse(chosen.contains("متن خصوصی"))
    }

    @Test fun permissionIsRecheckedBeforeUsingASelectedContact() {
        seed(mapOf(latin to "Sara", second to "سارا رضایی"))
        ask(question)
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        val reply = ask("sara")
        assertTrue(reply,reply.contains("مجوز"))
        assertFalse(reply.contains("تعمیرگاه"))
    }

    @Test fun colloquialPreviousMessageUsesTheSelectedThread() {
        seed(mapOf(latin to "Sara"))
        assertTrue(ask("آخرین پیام سارا چی بود؟").contains("مکانیک"))
        val earlier=ask("قبلیش چی بود؟")
        assertTrue(earlier,earlier.contains("تعمیرگاه"))
        assertFalse(earlier.contains("مکانیک"))
    }
}
