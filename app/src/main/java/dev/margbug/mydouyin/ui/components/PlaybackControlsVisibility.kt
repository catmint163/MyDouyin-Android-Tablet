package dev.margbug.mydouyin.ui.components

import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

internal val LocalAutoHidePlaybackControls = compositionLocalOf { true }
internal val LocalFeedPlaybackControls =
    compositionLocalOf<((PlaybackControlsVisibility, Boolean) -> Unit)?> { null }

@Stable
internal class PlaybackControlsVisibility {
    var autoHide by mutableStateOf(true)
    var headerSearchFocused by mutableStateOf(false)
    var tabletNavigationExpanded by mutableStateOf(false)
    var visible by mutableStateOf(true)
        private set
    var activity by mutableIntStateOf(0)
        private set

    fun reveal() {
        visible = true
        activity++
    }

    fun hide() {
        visible = false
    }
}

@Composable
internal fun rememberPlaybackControls(
    key: Any?,
    keepVisible: Boolean = false
): PlaybackControlsVisibility {
    val controls = remember(key) { PlaybackControlsVisibility() }
    PlaybackControlsTimeout(controls, keepVisible)
    return controls
}

@Composable
internal fun PlaybackControlsTimeout(controls: PlaybackControlsVisibility, keepVisible: Boolean = false) {
    val autoHide = LocalAutoHidePlaybackControls.current
    val held = keepVisible || controls.headerSearchFocused || controls.tabletNavigationExpanded
    SideEffect { controls.autoHide = autoHide }
    LaunchedEffect(controls, controls.activity, held, autoHide) {
        if (!autoHide || held) {
            if (!controls.visible) controls.reveal()
        } else if (controls.visible) {
            delay(3_000)
            controls.hide()
        }
    }
}

@Composable
internal fun RegisterFeedPlaybackControls(controls: PlaybackControlsVisibility, active: Boolean) {
    val report = LocalFeedPlaybackControls.current
    DisposableEffect(report, controls, active) {
        if (active) report?.invoke(controls, true)
        onDispose { if (active) report?.invoke(controls, false) }
    }
}

internal suspend fun PointerInputScope.detectPlaybackTaps(
    controls: PlaybackControlsVisibility,
    onTogglePlayback: () -> Unit,
    onPress: suspend PressGestureScope.(Offset) -> Unit = {},
    onLongPress: ((Offset) -> Unit)? = null
) = detectTapGestures(
    onPress = onPress,
    onLongPress = onLongPress,
    onTap = {
        controls.reveal()
        if (!controls.autoHide) onTogglePlayback()
    },
    onDoubleTap = if (controls.autoHide) {
        { controls.reveal(); onTogglePlayback() }
    } else null
)

internal fun Modifier.observePlaybackControls(controls: PlaybackControlsVisibility): Modifier =
    pointerInput(controls) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val mouseMoved = (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) &&
                    event.changes.any { it.type == PointerType.Mouse }
                val touchInteracting = controls.visible && event.changes.any { it.pressed }
                if (mouseMoved || touchInteracting) controls.reveal()
            }
        }
    }
