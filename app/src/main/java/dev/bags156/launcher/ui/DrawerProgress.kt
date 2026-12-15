package dev.bags156.launcher.ui

import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How far open the app drawer is, from 0 to 1. Drags change it synchronously, event by event, so
 * fast swipes never lose movement; releases hand off to a spring that starts at the finger's speed.
 */
class DrawerProgress(private val scope: CoroutineScope) {
    var value by mutableFloatStateOf(0f)
        private set
    var target by mutableFloatStateOf(0f)
        private set
    private var job: Job? = null
    val isAnimating: Boolean get() = job?.isActive == true

    fun snap(to: Float) {
        job?.cancel()
        value = to.coerceIn(0f, 1f)
        target = value
    }

    fun dragBy(delta: Float) = snap(value + delta)

    fun animateTo(to: Float, velocity: Float = 0f, onEnd: (() -> Unit)? = null) {
        debugLog { "drawer animateTo $to from $value v=$velocity" }
        job?.cancel()
        target = to
        val start = value
        job = scope.launch {
            animate(start, to, velocity, Motion.spatial()) { v, _ -> value = v }
            onEnd?.invoke()
        }
    }
}
