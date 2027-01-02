package com.kingzcheung.xime

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/** 仅 debug 构建的手动真机滑动删除测试宿主，运行在独立进程。 */
class DeleteSlideHostActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        val initialText = intent.getStringExtra(EXTRA_TEXT) ?: DEFAULT_TEXT
        val padding = (24 * resources.displayMetrics.density).toInt()
        val editor = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_NONE
            setText(initialText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(padding, padding, padding, padding)
        }
        setContentView(editor)
        editor.requestFocus()
        editor.setSelection(initialText.length)
        editor.post {
            getSystemService(InputMethodManager::class.java)
                .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    companion object {
        const val EXTRA_TEXT = "text"
        const val DEFAULT_TEXT = "我带热茶，再带一台相机 hello 😀"
    }
}
