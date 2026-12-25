package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.JarvisViewModel
import com.example.ui.screens.Shell
import com.example.ui.theme.JarvisTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w360dp-h740dp")
class VoiceUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun voiceFirstAndSectionsReachable() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        val vm=JarvisViewModel(app)
        ui.setContent { JarvisTheme(darkTheme=true,iron=true) { Shell(vm){} } }
        ui.onNodeWithText("Gemini Live 1").assertIsDisplayed()
        ui.onNodeWithText("Duplex 1").assertIsDisplayed()
        ui.onNodeWithContentDescription("شروع مکالمه").assertHasClickAction()
        ui.onNodeWithText("پیامک").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("تحلیل و دریافت تمام پیامک‌ها").assertExists()
        ui.onNodeWithText("تماس").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("انتخاب پوشه").assertExists()
        ui.onNodeWithText("تنظیمات").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("آیرون‌من").assertExists()
    }
}
