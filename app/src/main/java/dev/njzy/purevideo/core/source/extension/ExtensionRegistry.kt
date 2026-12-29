package dev.njzy.purevideo.core.source.extension

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString

internal const val SOURCE_ACTION = "dev.njzy.purevideo.SOURCE"
internal val accountId = Regex("[a-f0-9]{64}")
internal val extensionRoot = Regex("""extension:([a-zA-Z][a-zA-Z0-9_.]+):([a-f0-9]{64})""")

internal data class ExtensionDescriptor(
    val packageName: String,
    val digest: String,
    val name: String,
    val features: Set<String>,
    val activationUrl: String = "",
    val accent: Long = 0xFF38BDF8,
    val symbol: String = "",
) {
    val root get() = "extension:$packageName:$digest"
    val portalId get() = "android:$packageName"
    val authority get() = "$packageName.media"
}

internal object ExtensionRegistry {
    lateinit var context: Context
        private set

    fun initialize(app: Context) {
        context = app.applicationContext
    }

    private fun descriptor(info: ProviderInfo): ExtensionDescriptor? = runCatching {
        val pm = context.packageManager
        val meta = info.metaData ?: return null
        if (!info.exported || !info.enabled || info.authority != "${info.packageName}.media" ||
            meta.getInt("source.version") != 1) return null
        val signing = pm.getPackageInfo(info.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        val cert = signing?.apkContentsSigners?.singleOrNull() ?: return null
        val title = meta.getString("source.title")?.trim() ?: return null
        if (title.length !in 1..40 || title.any { it.isISOControl() || it in '\u202a'..'\u202e' }) return null
        val features = meta.getString("source.features").orEmpty().split(',').map { it.trim() }.toSet()
        val url = meta.getString("source.activation").orEmpty()
        if (url.isNotEmpty() && (url.length > 512 || !validHttps(url))) return null
        ExtensionDescriptor(info.packageName, cert.toByteArray().toByteString().sha256().hex(), title,
            features, url, meta.getInt("source.accent", 0xFF38BDF8.toInt()).toLong() and 0xFFFFFFL or 0xFF000000L,
            meta.getString("source.symbol").orEmpty().takeIf { it.length <= 1024 } ?: "")
    }.getOrNull()

    fun discover(): List<ExtensionDescriptor> =
        context.packageManager.queryIntentContentProviders(Intent(SOURCE_ACTION), PackageManager.GET_META_DATA)
            .mapNotNull { descriptor(it.providerInfo) }.distinctBy { it.packageName }.sortedBy { it.packageName }

    // Recheck ownership and the user-approved signing certificate on every connection.
    fun resolve(root: String): ExtensionDescriptor? {
        val pkg = extensionRoot.matchEntire(root)?.groupValues?.get(1) ?: return null
        val info = context.packageManager.resolveContentProvider("$pkg.media", PackageManager.GET_META_DATA) ?: return null
        return descriptor(info)?.takeIf { it.root == root }
    }

    fun require(root: String) = resolve(root) ?: throw Failure("请安装原签名的兼容扩展后重试")
}

// One scan at a time. Focus and package broadcasts can arrive while PackageManager is busy.
internal class ExtensionDiscovery(
    private val scan: () -> List<ExtensionDescriptor> = ExtensionRegistry::discover,
) {
    private val generation = MutableStateFlow(0L)

    fun refresh() = generation.update { it + 1 }

    suspend fun observe(publish: (List<ExtensionDescriptor>) -> Unit) {
        generation.collect { requested ->
            val found = withContext(Dispatchers.IO) {
                try {
                    scan()
                } catch (_: RuntimeException) {
                    null // Keep the last known list on transient PackageManager failures.
                }
            }
            if (found != null && generation.value == requested) publish(found)
        }
    }
}
