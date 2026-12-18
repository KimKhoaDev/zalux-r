package io.zalux.android.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Kyant0-style damped spring drag physics driving liquid glass pill translation and velocity squish.
 */
class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedFloatingPointRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.3f, 200f, 0.001f)
    private val scaleYAnimationSpec = spring(0.3f, 200f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, visibilityThreshold * 10f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val progress: Float
        get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    var isRunning: Boolean by mutableFloatStateOf(0f).let { state ->
        object {
            operator fun getValue(thisRef: Any?, property: Any?) = state.floatValue > 0.5f
            operator fun setValue(thisRef: Any?, property: Any?, v: Boolean) {
                state.floatValue = if (v) 1f else 0f
            }
        }
    }

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrameCleanly()
            if (abs(value - targetValue) < visibilityThreshold * 2f) {
                launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
                launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
            }
            launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
        }
    }

    private suspend fun awaitFrameCleanly() {
        velocityTracker.resetTracking()
    }

    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        velocityTracker.addPosition(
            System.currentTimeMillis(),
            Offset(targetValue, 0f),
        )
        val velocity = velocityTracker.calculateVelocity().x.coerceIn(-4000f, 4000f)
        animationScope.launch {
            mutatorMutex.mutate {
                launch { valueAnimation.snapTo(targetValue) }
                launch { velocityAnimation.snapTo(velocity) }
                val stretch = (abs(velocity) / 4000f).coerceIn(0f, 0.22f)
                launch { scaleXAnimation.snapTo(pressedScale + stretch) }
                launch { scaleYAnimation.snapTo(pressedScale - stretch * 0.55f) }
            }
        }
    }

    fun animateToValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        isRunning = true
        animationScope.launch {
            mutatorMutex.mutate {
                launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
                launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
            }
            pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec)
            isRunning = false
        }
    }
}
