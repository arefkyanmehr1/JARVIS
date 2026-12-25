package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.archive.*
import com.example.reminder.*
import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ReminderTest {
    @Test fun persianTimeAndYearWindow() {
        val expected=Calendar.getInstance().apply { timeInMillis=startDay(1);set(Calendar.HOUR_OF_DAY,17) }
        assertEquals(expected.timeInMillis,parseReminder("فردا ساعت ۵ عصر به علی زنگ بزن",startDay()))
        expected.add(Calendar.MINUTE,30)
        assertEquals(expected.timeInMillis,parseReminder("فردا ساعت پنج و نیم عصر",startDay()))
        assertNull(parseReminder("ساعت ۲۸:۷۳",startDay()))
        val window=yearWindow()
        assertTrue(window.second<startDay() && window.second>window.first)
        assertTrue((window.second-window.first)/3600000 in 167L..169L)
    }
    @Test fun scheduleRestoreAndCancel() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        Reminders.add(app,startDay(2),"تست",false)
        val r=Reminders.list(app).single()
        Reminders.restore(app)
        Reminders.fire(app,r.id)
        assertFalse(Reminders.list(app).single().fired)
        Reminders.delete(app,r.id)
        assertTrue(Reminders.list(app).isEmpty())
    }
}
