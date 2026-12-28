package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.menuScrim
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.OptionSpacing

@Composable
internal fun SettingsPickerOverlay(
    title: String,
    tag: String,
    itemCount: Int,
    initialIndex: Int,
    onDismiss: () -> Unit,
    item: @Composable (Int, Modifier) -> Unit,
) {
    // Как меню карточки на главной, панель остаётся в полноэкранном окне Activity.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .menuScrim(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().pointerInput(onDismiss) {
                detectTapGestures { onDismiss() }
            },
        )
        val requesters = remember(itemCount) { List(itemCount) { FocusRequester() } }
        LaunchedEffect(initialIndex) { requestFocusWhenReady(requesters[initialIndex]) }
        TvDialogPanel(
            title = title,
            // Касания по заголовку и отступам не должны закрывать панель.
            modifier = Modifier.testTag(tag).pointerInput(Unit) {},
            width = 420.dp,
            padding = 16.dp,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(OptionSpacing),
            ) {
                requesters.forEachIndexed { index, requester ->
                    val modifier = Modifier.focusRequester(requester).focusProperties {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                        up = requesters.getOrNull(index - 1) ?: FocusRequester.Cancel
                        down = requesters.getOrNull(index + 1) ?: FocusRequester.Cancel
                    }
                    item(index, modifier)
                }
            }
        }
    }
}
