package dev.njzy.purevideo.core.source.youtube

import android.content.Context
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.oauth.Account
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

internal object SmartTubeAdapter {
    private const val PREFIX = "msc:"
    private lateinit var prefs: GlobalPreferences
    private val api by lazy { YouTubeServiceManager.instance() }
    private val auth get() = api.signInService
    private val Account.scopeKey get() = historyKey("youtube", id.toString(), email.orEmpty())

    fun isConnected(source: SourceInstance) =
        source.kind == Kind.YOUTUBE && source.accountScope.isNotBlank() && source.accountScope != "guest" &&
            source.secret.startsWith(PREFIX) && source.secret.removePrefix(PREFIX).isNotBlank()

    fun initialize(context: Context, account: SourceInstance?) {
        if (::prefs.isInitialized) return
        prefs = GlobalPreferences.instance(context)
        prefs.mediaServiceAccountData = account?.takeIf(::isConnected)?.secret?.removePrefix(PREFIX)
    }

    suspend fun authorize(showCode: (String, String) -> Unit) = withContext(Dispatchers.IO) {
        val codes = callbackFlow<String> {
            val login = auth.signInObserve().subscribe(
                { trySend(it) },
                { close(Failure("未能完成 YouTube 登录，请重试")) },
                { close() },
            )
            awaitClose { login.dispose() }
        }
        codes.collect { code -> withContext(Dispatchers.Main) { showCode(code, "https://yt.be/activate") } }
        val account = auth.selectedAccount
        val snapshot = prefs.mediaServiceAccountData
        if (!auth.isSigned || account == null || snapshot.isNullOrBlank()) throw Failure("未获得有效的 YouTube 授权")
        SourceInstance(Kind.YOUTUBE, "YouTube", secret = PREFIX + snapshot, accountScope = account.scopeKey)
    }

    // SmartTube restores its selected account asynchronously on cold start.
    private fun session(source: SourceInstance): ServiceManager {
        repeat(50) {
            if (auth.isSigned) {
                val account = auth.selectedAccount ?: throw Failure("请重新登录 YouTube")
                if (account.scopeKey != source.accountScope) {
                    throw Failure("请先登录此 YouTube 账号")
                }
                return api
            }
            Thread.sleep(100)
        }
        throw Failure("请重新登录 YouTube")
    }

    fun forget() {
        auth.accounts?.toList()?.forEach { auth.removeAccount(it) }
        prefs.mediaServiceAccountData = null
    }

    fun reportPosition(source: SourceInstance, videoId: String, positionMs: Long) {
        session(source).mediaItemService.updateHistoryPosition(videoId, positionMs / 1000f)
    }

    fun profile(source: SourceInstance): AccountProfileHeader? {
        val account = auth.selectedAccount?.takeIf { it.scopeKey == source.accountScope } ?: return null
        return AccountProfileHeader(
            isLoggedIn = true,
            name = account.name.orEmpty().takeUnless { '@' in it }.orEmpty(),
            avatar = youtubeAvatar(account.avatarImageUrl),
        )
    }

    fun feed(source: SourceInstance) = YouTubeFeed { session(source).contentService }

    fun detail(source: SourceInstance, entry: Entry): Page {
        val meta = session(source).mediaItemService.getMetadata(entry.id)
        if (meta == null || meta.videoId != entry.id) throw Failure("视频详情不可用")
        val hero = entry.copy(
            name = meta.title?.takeIf { it.isNotBlank() } ?: entry.name,
            banner = youtubeDetailCover(entry.id),
            note = meta.description.orEmpty().trim(),
            authorName = meta.author.orEmpty().ifBlank { entry.authorName },
            authorAvatar = youtubeAvatar(meta.authorImageUrl),
            duration = meta.durationMs.takeIf { it > 0 } ?: entry.duration,
            tags = listOfNotNull(meta.viewCount, meta.publishedDate).filter { it.isNotBlank() },
        )
        return Page(listOfNotNull(relatedSection(meta.suggestions, hero.id)), hero = hero)
    }

    fun play(source: SourceInstance, entry: Entry, queue: List<Entry>, maxHeight: Int): PlaybackTarget {
        val info = session(source).mediaItemService.getFormatInfo(entry.id) ?: throw Failure("未取得播放格式")
        if (!info.isAuth || info.isUnplayable || info.isLive) throw Failure("当前账号无法播放此视频")
        if (!info.containsSabrFormats()) throw Failure("此视频没有可用的 SABR 格式")
        val heights = youtubeVideoHeights(info.adaptiveFormats.orEmpty()
            .filter { it.mimeType?.contains("av01") == true }
            .map { it.height })
        return youtubeTarget(source, entry, queue, heights, maxHeight) { YouTubeMediaSource(info, it) }
    }
}
