package com.localvault.encryptedfiles.ui

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

fun TextFieldState.clearSecure() {
    edit { replace(0, length, "") }
}

/**
 * Forces incognito keyboard behavior (IME_FLAG_NO_PERSONALIZED_LEARNING) and disables
 * auto-correct / suggestions across all descendant Compose text fields so Gboard and
 * third-party IMEs do not learn passwords, filenames, or search queries.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun WithIncognitoKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val hardened = PlatformTextInputMethodRequest { outAttrs ->
                val ic = request.createInputConnection(outAttrs)
                outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                outAttrs.inputType = (outAttrs.inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT.inv()) or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                ic
            }
            nextHandler.startInputMethod(hardened)
        },
        content = content
    )
}
