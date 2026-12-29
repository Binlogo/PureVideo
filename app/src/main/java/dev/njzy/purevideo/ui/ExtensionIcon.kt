package dev.njzy.purevideo.ui

import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

@Composable
internal fun Library.extensionIcon(root: String) =
    extensionSymbol(extensions.firstOrNull { it.root == root }?.symbol.orEmpty())

// Accept a small monochrome 24-unit path only. Never inflate another APK's views or XML.
@Composable
internal fun extensionSymbol(path: String): ImageVector = remember(path) {
    if (!path.startsWith("M") || !path.matches(Regex("[MLCZ0-9. ]{1,1024}"))) return@remember icons.PlayCircle
    runCatching {
        ImageVector.Builder("Source", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.White))
        }.build()
    }.getOrDefault(icons.PlayCircle)
}
