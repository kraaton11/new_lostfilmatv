package com.kraat.lostfilmnewtv

import android.view.KeyEvent
import android.view.Window

internal fun Window.interceptKeyEvents(intercept: (KeyEvent) -> Boolean): () -> Unit {
    val original = callback
    val wrapper = object : Window.Callback by original {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean =
            intercept(event) || original.dispatchKeyEvent(event)
    }
    callback = wrapper
    return { if (callback === wrapper) callback = original }
}
