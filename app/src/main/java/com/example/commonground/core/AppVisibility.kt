package com.example.commonground.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app is on screen. The app has one activity, which reports its start and stop here.
 *
 * Read receipts, "online" status and the "don't notify for the chat that's open" rule all depend
 * on the user really looking at the app, not just on a screen being composed in the background.
 */
object AppVisibility {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    val isVisible: Boolean get() = _visible.value

    fun onStart() {
        _visible.value = true
    }

    fun onStop() {
        _visible.value = false
    }
}
