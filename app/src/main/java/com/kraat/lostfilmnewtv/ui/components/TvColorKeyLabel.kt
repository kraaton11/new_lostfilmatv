package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun TvColorKeyLabel(
    label: String,
    key: RemoteColorKey,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val color = key.color
    Row(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .border(1.dp, if (selected) color else Color.Transparent, LostFilmShapes.Small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, LostFilmShapes.Pill))
        Text(
            text = if (selected) "$label ✓" else label,
            color = if (selected) TextPrimary else DetailsTextSecondary,
            style = LostFilmTypography.RemoteLabel,
            maxLines = 1,
        )
    }
}
