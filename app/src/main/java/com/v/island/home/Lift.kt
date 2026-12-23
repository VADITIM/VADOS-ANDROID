package com.v.island.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/* A widget's own views took the press before a Main-pass long press could see it, so no widget could ever be lifted; the hold is read on the Initial pass, ahead of whatever is inside, and once it lifts every later event is eaten so the inside gets a cancel. */
fun Modifier.liftable(key: Any, onLift: (Offset) -> Unit, onMove: (Offset) -> Unit, onDrop: () -> Unit): Modifier = composed {
    val lift = rememberUpdatedState(onLift)
    val move = rememberUpdatedState(onMove)
    val drop = rememberUpdatedState(onDrop)
    pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            /* A second finger belongs to the app already held, and resting on another tile it lifted that one as well; its press comes consumed. */
            if (down.isConsumed) return@awaitEachGesture
            var position = down.position
            val isHeld = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed) break
                    position = change.position
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                false
            } ?: true
            if (!isHeld) return@awaitEachGesture
            lift.value(position)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.positionChangeIgnoreConsumed()
                    event.changes.forEach { it.consume() }
                    if (!change.pressed) break
                    if (delta != Offset.Zero) move.value(delta)
                }
            } finally {
                drop.value()
            }
        }
    }
}

fun Modifier.secondFinger(state: HomeState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        val origins = HashMap<PointerId, Offset>()
        val turned = HashSet<PointerId>()
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { change ->
                if (change.changedToDownIgnoreConsumed() && state.drag != null) origins[change.id] = change.position
                val origin = origins[change.id] ?: return@forEach
                change.consume()
                val travel = change.position - origin
                if (change.id !in turned && abs(travel.x) > PAGE_SWIPE.toPx() && abs(travel.x) > abs(travel.y)) {
                    turned += change.id
                    state.turnPage(if (travel.x < 0f) 1 else -1)
                }
                if (change.pressed) return@forEach
                if (change.id !in turned && travel.getDistance() < viewConfiguration.touchSlop * 2f) state.gatherAt(origin)
                origins -= change.id
                turned -= change.id
            }
        }
    }
}

private val PAGE_SWIPE = 40.dp
