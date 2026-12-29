package dev.njzy.purevideo.ui

import androidx.compose.foundation.layout.*
import dev.njzy.purevideo.core.source.extension.firstPersonalFeed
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
    val filter = l.frame.filterId.ifBlank { l.s.firstPersonalFeed() }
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
            if (l.s.supports("history")) PersonalRailItem("历史记录", filter == "history", 48.dp, BiliSpatialIcons.History) {
                l.selectFilter("history")
            }
            if (l.s.supports("subscriptions")) PersonalRailItem("订阅", filter == "subscriptions" || filter == "channels", 48.dp, icons.Person) {
                l.selectFilter("subscriptions")
            }
            if (l.s.supports("watchLater")) PersonalRailItem("稍后再看", filter == "watchLater", 48.dp, BiliSpatialIcons.Clock) {
                l.selectFilter("watchLater")
            }
        }
    }
}
