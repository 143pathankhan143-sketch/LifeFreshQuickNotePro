package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.example.ui.screens.AIScreen
import com.example.ui.screens.settings.SettingsApiKeysScreen
import com.example.voice.android.VoiceConfirmBanner
import com.example.voice.android.VoiceMicButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Direct composition must fail closed, even outside the guarded MainScreen graph. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NonAiEntrypointsComposeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun directAiEntrypointsRenderNothingAndDoNotRequestAViewModel() {
        val rejectingOwner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore
                get() = error("AI view model was requested while disabled")
        }

        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides rejectingOwner) {
                Column {
                    Box(modifier = Modifier.size(1.dp).testTag("crm_sentinel"))
                    AIScreen()
                    VoiceMicButton(listening = false, sessionActive = false, onTap = {})
                    VoiceConfirmBanner(prompt = "synthetic voice prompt")
                    SettingsApiKeysScreen(onBack = {})
                }
            }
        }

        compose.onNodeWithTag("crm_sentinel").assertExists()
        compose.onNodeWithTag("ai_chat_screen").assertDoesNotExist()
        compose.onNodeWithTag("btn_fab_voice").assertDoesNotExist()
        compose.onNodeWithTag("voice_confirm_card").assertDoesNotExist()
        compose.onNodeWithTag("btn_api_keys_back").assertDoesNotExist()
    }
}
