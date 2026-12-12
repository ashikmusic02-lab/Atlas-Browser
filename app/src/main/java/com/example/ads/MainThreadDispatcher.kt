package com.example.ads

import android.os.Looper

/**
 * Executes [action] inline when already on the Android main thread; otherwise dispatches it
 * onto the main thread via [dispatchToMain] (Dispatchers.Main.immediate).
 */
internal class MainThreadDispatcher(
    private val isMainThread: () -> Boolean = {
        Looper.myLooper() == Looper.getMainLooper()
    },
    private val dispatchToMain: (() -> Unit) -> Unit
) {
    fun runOrPost(action: () -> Unit) {
        if (isMainThread()) {
            action()
        } else {
            dispatchToMain(action)
        }
    }

    fun isOnMainThread(): Boolean = isMainThread()
}
