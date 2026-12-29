package dev.njzy.purevideo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import dev.njzy.purevideo.core.model.Kind
import dev.njzy.purevideo.core.source.Failure
import dev.njzy.purevideo.core.source.extension.ExtensionDescriptor
import dev.njzy.purevideo.core.source.extension.ExtensionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

internal fun extensionPortalItems(extensions: List<ExtensionDescriptor>) =
    extensions.map { descriptor ->
        val login = descriptor.activationUrl.isNotEmpty()
        SourcePortalItem(
            id = descriptor.portalId,
            symbol = descriptor.symbol,
            kind = Kind.EXTENSION,
            title = descriptor.name,
            subtitle = if (login) "视频扩展 · 设备码登录" else "视频扩展 · 无需登录",
            accentTint = descriptor.accent,
            ctaLabel = if (login) "登录 ${descriptor.name}" else "添加 ${descriptor.name}",
            isPlugin = true,
            action = PortalEntryAction.OPEN_SHEET,
            sheetName = "连接扩展",
            coverBadge = "VIDEO",
        )
    }

@Composable
internal fun ExtensionConnection(l: Library) {
    val descriptor = if (l.isPortalActive) {
        val id = l.portalItems.getOrNull(l.portalFocusedIndex)?.id
        l.extensions.firstOrNull { it.portalId == id }
    } else l.extensions.firstOrNull { it.root == l.s.root }
    if (descriptor == null) {
        PVText("请安装原签名的兼容扩展后重试", style = PicoTheme.typography.bodyMedium)
        return
    }
    key(descriptor.root) { ConnectExtension(l, descriptor) }
}

@Composable
private fun ConnectExtension(l: Library, descriptor: ExtensionDescriptor) {
    val connected = l.sources.firstOrNull { it.kind == Kind.EXTENSION && it.root == descriptor.root }
    var approved by remember { mutableStateOf(connected != null) }
    if (!approved) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PVText("仅连接来自可信发布者的扩展。扩展可接收浏览请求和播放信息。", style = PicoTheme.typography.bodyMediumMultiline)
            PVText(descriptor.packageName, style = PicoTheme.typography.bodyMedium)
            PVText("签名 SHA-256\n" + descriptor.digest.chunked(16).joinToString(" "), style = PicoTheme.typography.bodySmall, maxLines = 5)
            Pill("信任并连接 ${descriptor.name}", icons.PlayCircle, white = true) { approved = true }
        }
        return
    }
    val client = remember { ExtensionClient(descriptor.root) }
    var confirmed by remember(connected) { mutableStateOf(false) }
    if (connected != null && confirmed) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PVText(
                "已连接 ${descriptor.name}。如需断开连接，请在设置中移除此来源。",
                style = PicoTheme.typography.bodyMediumMultiline,
                color = PVColors.textSecondary,
                maxLines = 4,
            )
            Pill("打开 ${descriptor.name}", icons.PlayCircle, white = true) {
                l.choose(connected)
                l.exitAddSourcePortal()
            }
        }
        return
    }

    val view = androidx.compose.ui.platform.LocalView.current
    var code by remember { mutableStateOf("") }
    var verificationUrl by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }

    DisposableEffect(view) {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            ?: (view.context as? android.app.Activity)?.window
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && window.attributes.flags and secure == 0
        if (added) window?.addFlags(secure)
        onDispose { if (added) window?.clearFlags(secure) }
    }

    LaunchedEffect(attempt) {
        loading = true
        status = "正在申请设备码…"
        try {
            if (connected != null) {
                if (connected.accountScope == "public") {
                    confirmed = true
                    return@LaunchedEffect
                }
                status = "正在检查账号…"
                val current = withContext(Dispatchers.IO) { client.call("status").getString("scope") }
                if (current == connected.accountScope) {
                    confirmed = true
                    return@LaunchedEffect
                }
                if (!current.isNullOrBlank()) throw Failure("账号已更换，请移除旧来源后重新连接")
            }
            val source = client.authorize { value, url ->
                verificationUrl = url
                code = value
                status = "请在手机上输入设备码，核对应用和权限后确认。" +
                    if ("report" in descriptor.features) "播放进度将同步到 ${descriptor.name}。" else ""
            }
            l.add(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = (e as? Failure)?.label ?: "登录失败，请检查网络后重试"
        } finally {
            code = ""
            loading = false
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (code.isNotBlank()) {
            val qr = remember(verificationUrl) { loginQrImage(verificationUrl) }
            Image(qr, "打开 ${descriptor.name} 设备授权页", Modifier.size(192.dp).clip(RoundedCornerShape(16.dp)))
            PVText(verificationUrl.removePrefix("https://"), style = PicoTheme.typography.bodyMedium)
            PVText(code, style = PicoTheme.typography.bodyLarge.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold))
        }
        PVText(
            status,
            style = PicoTheme.typography.bodyMediumMultiline,
            color = PVColors.textSecondary,
            maxLines = 5,
        )
        if (!loading) {
            Pill("重新申请设备码", icons.QrCode, white = true) { attempt++ }
        }
    }
}
