package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val TV_LONG_PRESS_MILLIS = 500L

/**
 * Обрабатывает OK на пульте: короткое нажатие вызывает [onClick], удержание дольше
 * [longPressMillis] — [onLongClick].
 *
 * Клавиши перехватываются целиком: иначе `clickable` карточки срабатывает на отпускание
 * клавиши уже после того, как меню открылось, и меню тут же закрывается.
 */
@Composable
internal fun Modifier.tvLongPressClickable(
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit,
    longPressMillis: Long = TV_LONG_PRESS_MILLIS,
): Modifier {
    if (onLongClick == null) return this
    val scope = rememberCoroutineScope()
    val longClickHandler = onLongClick
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressFired by remember { mutableStateOf(false) }
    return this
        .semantics {
            onLongClick(null) {
                longClickHandler()
                true
            }
        }
        .onPreviewKeyEvent { event ->
            if (!event.key.isTvActivationKey()) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        longPressFired = false
                        longPressJob?.cancel()
                        longPressJob = scope.launch {
                            delay(longPressMillis)
                            longPressFired = true
                            longClickHandler()
                        }
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    longPressJob?.cancel()
                    longPressJob = null
                    if (!longPressFired) onClick()
                    longPressFired = false
                    true
                }
                else -> false
            }
        }
}
