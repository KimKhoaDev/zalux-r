package io.zalux.android.ui.glass

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.CancellationException

internal suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(requireUnconsumed = false)
        var overSlop = Offset.Zero
        val drag = try {
            awaitTouchSlopOrCancellation(initialDown.id) { change, over ->
                change.consume()
                overSlop = over
            }
        } catch (_: CancellationException) {
            null
        }
        if (drag != null) {
            onDragStart(initialDown)
            onDrag(drag, overSlop)
            var lastChange = drag
            val completed = try {
                drag(drag.id) { change ->
                    lastChange = change
                    onDrag(change, change.positionChange())
                    change.consume()
                }
            } catch (_: CancellationException) {
                false
            }
            if (completed) {
                onDragEnd(lastChange)
            } else {
                onDragCancel()
            }
        }
    }
}
