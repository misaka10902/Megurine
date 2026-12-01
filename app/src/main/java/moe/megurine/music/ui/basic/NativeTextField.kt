package moe.megurine.music.ui.basic
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Stable
class NativeTextFieldHandle {
    internal var editText: EditText? = null
    fun requestFocus() { editText?.requestFocus() }
    fun clearFocus() { editText?.clearFocus() }

    fun requestFocusAndShowIme() {
        val view = editText ?: return
        view.requestFocus()
        // 光标直接落到文末，弹输入法的同时就处在可输入状态。
        val end = view.text?.length ?: 0
        if (view.selectionStart != end || view.selectionEnd != end) runCatching { view.setSelection(end) }
        view.post {
            val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(view, 0)
        }
    }

    fun hideIme() {
        val view = editText ?: return
        view.clearFocus()
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}

@Composable
fun rememberNativeTextFieldHandle(): NativeTextFieldHandle = remember { NativeTextFieldHandle() }

/**
 * 弹窗一出现就让里面的输入框进入输入状态：拿焦点 + 弹输入法，二者同时发生。
 *
 * 弹窗刚显示时窗口还没稳定，第一次 showSoftInput 常常被系统吞掉，所以这里在几百毫秒内
 * 重复尝试，直到输入框真正拿到焦点并且有窗口焦点（输入法已经挂上）为止。
 */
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
            val field = handle.editText ?: return@LaunchedEffect
            if (attempt >= 3 && field.isFocused && field.hasWindowFocus()) return@LaunchedEffect
        }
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
) {
    val currentOnDone by rememberUpdatedState(onDone)
    val textColor = textStyle.color.takeIf { it != Color.Unspecified }
        ?: MiuixTheme.colorScheme.onSurface
    val hintColor = MiuixTheme.colorScheme.onSurfaceVariantActions
    val themeColor = MiuixTheme.colorScheme.primary

    val textWatcher = remember(onValueChange) {
        object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                s?.toString()?.let { onValueChange(it) }
            }
        }
    }

    AndroidView(
        factory = { context ->
            EditText(context).apply {
                handle?.editText = this
                setText(value)
                this.hint = hint
                this.isSingleLine = singleLine
                this.maxLines = maxLines
                setTextColor(textColor.toArgb())
                setHintTextColor(hintColor.toArgb())

                inputType = if (password) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT
                }

                textSize = textStyle.fontSize.value

                val weight = textStyle.fontWeight?.weight ?: FontWeight.Medium.weight
                typeface = Typeface.create(Typeface.SANS_SERIF, weight, false)

                gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START

                textAlignment = when (textAlign) {
                    TextAlign.Center -> EditText.TEXT_ALIGNMENT_CENTER
                    TextAlign.End, TextAlign.Right -> EditText.TEXT_ALIGNMENT_VIEW_END
                    else -> EditText.TEXT_ALIGNMENT_VIEW_START
                }

                if (maxLength < Int.MAX_VALUE) {
                    filters = arrayOf(InputFilter.LengthFilter(maxLength))
                }

                imeOptions = EditorInfo.IME_ACTION_DONE

                background = null
                setPadding(0, 0, 0, 0)

                textCursorDrawable?.setTint(themeColor.toArgb())

                highlightColor = themeColor.copy(alpha = 0.2f).toArgb()

                textSelectHandle?.setTint(themeColor.toArgb())
                textSelectHandleLeft?.setTint(themeColor.toArgb())
                textSelectHandleRight?.setTint(themeColor.toArgb())

                addTextChangedListener(textWatcher)

                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        currentOnDone?.invoke()
                        currentOnDone != null
                    } else {
                        false
                    }
                }

                if (autoFocus) post { requestFocus() }
            }
        },
        update = { editText ->
            if (editText.text.toString() != value) {
                editText.removeTextChangedListener(textWatcher)
                editText.setText(value)
                editText.setSelection(editText.text.length)
                editText.addTextChangedListener(textWatcher)
            }
            editText.isEnabled = enabled

            editText.highlightColor = themeColor.copy(alpha = 0.2f).toArgb()

            if (autoFocus && !editText.isFocused) editText.requestFocus()
        },
        modifier = modifier
    )
}
