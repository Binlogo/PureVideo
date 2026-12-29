package dev.njzy.purevideo.ui

import androidx.compose.foundation.layout.*
import dev.njzy.purevideo.core.source.extension.personalRail
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme

@Composable
internal fun ExtensionPersonalRail(l: Library, winH: Dp) {
    val profile = l.frame.page.profileHeader
    val items = l.s.personalRail()
    val filter = l.frame.filterId.ifBlank { items.firstOrNull()?.id.orEmpty() }
    val selected = if (filter == "channels") "subscriptions" else filter
    BrowseLeftRailAugment(196.dp, computeBrowseLeftRailHeightDp(winH.value).dp, 12.dp) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (profile != null && profile.avatar.isNotBlank()) {
                Art(l.s, profile.avatar, Modifier.size(42.dp).clip(CircleShape))
            } else {
                Glyph(l.extensionIcon(l.s.root), color = PVColors.textPrimary, size = 32.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PVText(
                    profile?.name?.takeIf { it.isNotBlank() } ?: l.s.name,
                    style = PicoTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = PVColors.textPrimary,
                    maxLines = 1,
                )
                if (!profile?.name.isNullOrBlank()) {
                    PVText(l.s.name, style = PicoTheme.typography.bodySmall, color = PVColors.textSecondary)
                }
            }
        }
        HairlineHorizontalDivider(Modifier.padding(horizontal = 4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (item in items) {
                val icon = when (item.id) {
                    "history" -> BiliSpatialIcons.History
                    "subscriptions" -> icons.Person
                    else -> BiliSpatialIcons.Clock
                }
                PersonalRailItem(item.name, selected == item.id, 48.dp, icon) { l.selectFilter(item.id) }
            }
        }
    }
}
