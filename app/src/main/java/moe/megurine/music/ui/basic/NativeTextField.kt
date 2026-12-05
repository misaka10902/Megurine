package moe.megurine.music.ui.basic

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Stable
class NativeTextFieldHandle {
    internal val focusRequester = FocusRequester()
    internal var keyboard: SoftwareKeyboardController? = null
    internal var focusManager: FocusManager? = null

    internal var wantsIme = false
    internal var focusedFlag by mutableStateOf(false)

    val isFocused: Boolean get() = focusedFlag

    fun requestFocus() {
        val _ = runCatching { focusRequester.requestFocus() }
    }

    fun clearFocus() {
        focusManager?.clearFocus()
    }

    fun requestFocusAndShowIme() {
        wantsIme = true
        requestFocus()
        keyboard?.show()
    }

    fun hideIme() {
        wantsIme = false
        keyboard?.hide()
        clearFocus()
    }
}

@Composable
fun rememberNativeTextFieldHandle(): NativeTextFieldHandle = remember { NativeTextFieldHandle() }

@Composable
fun AutoFocusImeEffect(
    handle: NativeTextFieldHandle,
    active: Boolean,
) {
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        repeat(10) { attempt ->
            handle.requestFocusAndShowIme()
            kotlinx.coroutines.delay(60)
            if (attempt >= 3 && handle.isFocused) return@LaunchedEffect
        }
    }
}

private val PasswordMask = object : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        if (length > 0) replace(0, length, "•".repeat(length))
    }
}

@Composable
fun NativeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    textStyle: TextStyle = TextStyle.Default,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Start,
    enabled: Boolean = true,
    autoFocus: Boolean = false,
    handle: NativeTextFieldHandle? = null,
    onDone: (() -> Unit)? = null,
    password: Boolean = false,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    bare: Boolean = false,
) {
    val scheme = MiuixTheme.colorScheme
    val doneState = rememberUpdatedState(onDone)
    val focusState = rememberUpdatedState(onFocusChanged)
    val valueState = rememberUpdatedState(value)
    val changeState = rememberUpdatedState(onValueChange)

    val textColor = textStyle.color.takeIf { it != Color.Unspecified } ?: scheme.onSurface
    val hintColor = scheme.onSurfaceVariantActions

    val state = rememberTextFieldState(initialText = value)

    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != valueState.value) changeState.value(text)
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    SideEffect {
        handle?.let {
            it.keyboard = keyboard
            it.focusManager = focusManager
        }
    }
    DisposableEffect(handle) {
        onDispose {
            handle?.let {
                it.keyboard = null
                it.focusManager = null
            }
        }
    }

    val ownRequester = remember { FocusRequester() }
    val requester = handle?.focusRequester ?: ownRequester

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            val _ = runCatching { requester.requestFocus() }
        }
    }

    val actionHandler = remember {
        object : KeyboardActionHandler {
            override fun onKeyboardAction(performDefaultAction: () -> Unit) {
                performDefaultAction()
                doneState.value?.invoke()
            }
        }
    }
    val inputTransformation = if (maxLength == Int.MAX_VALUE) {
        null
    } else {
        remember(maxLength) {

            object : InputTransformation {
                override fun TextFieldBuffer.transformInput() {
                    if (length > maxLength) revertAllChanges()
                }
            }
        }
    }

    TextField(
        state = state,
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged { focus ->
                handle?.focusedFlag = focus.isFocused

                if (focus.isFocused && handle?.wantsIme == true) keyboard?.show()
                focusState.value?.invoke(focus.isFocused)
            },
        insideMargin = if (bare) DpSize(0.dp, 0.dp) else DpSize(16.dp, 16.dp),
        colors = if (bare) {
            TextFieldDefaults.textFieldColors(
                backgroundColor = Color.Transparent,
                labelColor = hintColor,
                borderColor = Color.Transparent,
            )
        } else {
            TextFieldDefaults.textFieldColors(labelColor = hintColor)
        },
        cornerRadius = if (bare) 0.dp else 16.dp,
        label = hint,
        useLabelAsPlaceholder = true,
        enabled = enabled,
        inputTransformation = inputTransformation,
        textStyle = textStyle.copy(color = textColor, textAlign = textAlign),
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Done,
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
        ),
        onKeyboardAction = actionHandler,
        lineLimits = if (singleLine) {
            TextFieldLineLimits.SingleLine
        } else {
            TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines)
        },
        cursorBrush = SolidColor(scheme.primary),
        outputTransformation = if (password) PasswordMask else null,
    )
}

@Composable
fun DialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    handle: NativeTextFieldHandle? = null,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    password: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    NativeTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        hint = hint,
        textStyle = if (textStyle.color == Color.Unspecified) {
            textStyle.copy(color = MiuixTheme.colorScheme.onSurface)
        } else {
            textStyle
        },
        singleLine = singleLine,
        maxLines = maxLines,
        textAlign = TextAlign.Start,
        handle = handle,
        onDone = onDone,
        password = password,
    )
}
