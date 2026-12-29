package dev.njzy.purevideo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.Section

@Composable
internal fun ExtensionDetailView(l: Library, hero: Entry, sections: List<Section>, winW: Dp) {
    val frame = l.frame
    LazyColumn(
        Modifier.fillMaxSize(),
        state = frame.scroll,
        contentPadding = PaddingValues(top = 20.dp, bottom = 46.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp)) {
                VideoDetailBackButton { l.back() }
            }
        }
        item(key = hero.id) { ExtensionVideoHeader(l, hero, winW) }
        itemsIndexed(sections) { index, section ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VideoDetailSectionHeader(section.name)
                LazyRow(
                    state = frame.horizontal.getOrPut(index) { LazyListState() },
                    contentPadding = PaddingValues(horizontal = 42.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(section.entries, key = { it.id }) { video ->
                        MediaCard(l, video, section, Modifier.width(276.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionVideoHeader(l: Library, hero: Entry, winW: Dp) {
    var truncated by remember(hero.note) { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }
    val play = { l.play(hero) }
    val cover: @Composable () -> Unit = {
        VideoDetailCover(hero, winW, onPlay = play) {
            // Some videos only have the smaller feed artwork. Never stretch a missing-image tile.
            val hd = rememberArt(l.s, hero.banner)
            if (hd != null && hd.width >= 480) {
                Image(hd, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Art(l.s, hero.art, Modifier.fillMaxSize(), wideCard = true)
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 42.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        VideoDetailTitle(hero.name)
        val narrow = winW < 640.dp
        if (narrow) Box(Modifier.align(Alignment.CenterHorizontally)) { cover() }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hero.authorName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (hero.authorAvatar.isNotBlank()) {
                            Art(l.s, hero.authorAvatar, Modifier.size(36.dp).clip(CircleShape))
                        }
                        PVText(
                            hero.authorName,
                            style = PicoTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                }
                val stats = hero.tags.joinToString("  ·  ").ifBlank { hero.subtitle }
                if (stats.isNotBlank() && stats != hero.authorName) {
                    PVText(
                        stats,
                        style = PicoTheme.typography.labelLarge.copy(fontSize = 13.5.sp, fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.76f),
                    )
                }
                if (hero.note.isNotBlank()) {
                    BasicText(
                        hero.note,
                        style = PicoTheme.typography.bodyMedium.copy(
                            color = Color.White.copy(alpha = 0.78f), fontSize = 13.5.sp, lineHeight = 20.5.sp,
                        ),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { truncated = it.hasVisualOverflow || it.isLineEllipsized(it.lineCount - 1) },
                    )
                }
            }
            if (!narrow) cover()
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val label = if (hero.progress > 0) "继续观看  ${clock(hero.progress)}" else "播放"
            Pill(label, icons.PlayArrow, white = true, go = play)
            if (hero.progress > 0) Pill("从头播放", icons.Refresh) { l.play(hero, 0L) }
            if (truncated) Pill("完整简介", icons.Info) { showDescription = true }
        }
    }
    if (showDescription) {
        ObsidianSheet("视频简介", onDismissRequest = { showDescription = false }, width = minOf(winW - 48.dp, 640.dp)) {
            PVText(
                hero.note,
                modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                style = PicoTheme.typography.bodyLargeMultiline,
                maxLines = Int.MAX_VALUE,
            )
        }
    }
}
