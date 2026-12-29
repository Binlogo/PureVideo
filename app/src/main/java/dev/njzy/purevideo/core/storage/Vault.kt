package dev.njzy.purevideo.core.storage

import android.content.Context
import android.security.keystore.*
import com.google.gson.Gson
import dev.njzy.purevideo.core.model.*
import java.security.KeyStore
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

internal fun youtubeGuestKeysToRemove(
    id: String,
    source: SourceInstance?,
    last: String?,
    history: () -> List<History>?,
): Set<String> {
    if (source?.kind != Kind.YOUTUBE || id.isBlank() || source.id != id ||
        source.accountScope != "guest" || source.secret != ""
    ) return emptySet()

    val rows = history() ?: return emptySet()
    val removals = mutableSetOf("server.$id", "history.$id")
    if (last == id) removals.add("last")
    for (row in rows) {
        // A history row is not authority to delete an arbitrary preference.
        val expected = historyKey(id, source.accountScope, row.id, row.version, row.title)
        if (row.key != expected) return emptySet()
        removals.add(expected)
    }
    return removals
}

class Vault(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("library", 0)
    private val gson = Gson()
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(id: String): SecretKey {
        val alias = "pure.$id"
        return keys.getKey(alias, null) as? SecretKey
            ?: KeyGenerator.getInstance("AES", "AndroidKeyStore")
                .apply {
                    init(
                        KeyGenParameterSpec.Builder(
                                alias,
                                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                            )
                            .setBlockModes("GCM")
                            .setEncryptionPaddings("NoPadding")
                            .build()
                    )
                }
                .generateKey()
    }

    fun save(s: SourceInstance) {
        if (s.kind == Kind.LINK) return
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(s.id))
        val data = c.iv + c.doFinal(gson.toJson(s).toByteArray())
        prefs.edit().putString("server." + s.id, Base64.getEncoder().encodeToString(data)).apply()
    }

    private fun embyViewsPrefKey(sourceId: String) = "emby_views_pref:$sourceId"

    fun remove(id: String) {
        prefs.edit().remove("server." + id).remove("history." + id).remove(embyViewsPrefKey(id)).apply()
        keys.deleteEntry("pure.$id")
    }

    private fun <T> decode(id: String, data: String, type: Class<T>): T? =
        runCatching {
            val bytes = Base64.getDecoder().decode(data)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            val existingKey = keys.getKey("pure.$id", null) as? SecretKey ?: return null
            c.init(Cipher.DECRYPT_MODE, existingKey, GCMParameterSpec(128, bytes, 0, 12))
            gson.fromJson(String(c.doFinal(bytes, 12, bytes.size - 12)), type)
        }.getOrNull()

    fun sources(): List<SourceInstance> {
        val snapshot = prefs.all
        return snapshot.keys.filter { it.startsWith("server.") }.mapNotNull { k ->
            val id = k.removePrefix("server.")
            val data = snapshot[k] as? String ?: return@mapNotNull null
            val source = decode(id, data, SourceInstance::class.java) ?: return@mapNotNull null
            val removals = runCatching {
                youtubeGuestKeysToRemove(id, source, snapshot["last"] as? String) {
                    val raw = snapshot["history.$id"]
                    when (raw) {
                        null -> emptyList()
                        is String -> decode(id, raw, Array<History>::class.java)?.toList()
                        else -> null
                    }
                }
            }.getOrNull()
            if (removals.isNullOrEmpty()) return@mapNotNull source

            val editor = prefs.edit()
            removals.forEach { editor.remove(it) }
            // Keep the decryption key until the guest records are gone from disk.
            if (editor.commit()) runCatching { keys.deleteEntry("pure.$id") }
            null
        }
    }

    fun hasSource(id: String) = prefs.contains("server.$id")

    fun get(k: String) = prefs.getString(k, "").orEmpty()

    fun set(k: String, v: String) = prefs.edit().putString(k, v).apply()

    fun readEmbyLibraryDisplayPref(sourceId: String): EmbyLibraryDisplayPref {
        if (sourceId.isBlank()) return EmbyLibraryDisplayPref()
        return parseEmbyLibraryDisplayPref(get(embyViewsPrefKey(sourceId)))
    }

    fun writeEmbyLibraryDisplayPref(sourceId: String, pref: EmbyLibraryDisplayPref) {
        if (sourceId.isBlank()) return
        val encoded = encodeEmbyLibraryDisplayPref(pref)
        if (encoded.isEmpty()) {
            prefs.edit().remove(embyViewsPrefKey(sourceId)).apply()
        } else {
            set(embyViewsPrefKey(sourceId), encoded)
        }
    }

    fun isOnboardingDismissed(): Boolean = get("onboarding.dismissed") == "1"

    fun setOnboardingDismissed(dismissed: Boolean) {
        set("onboarding.dismissed", if (dismissed) "1" else "0")
    }

    fun portalLastFocusId(): String = get("onboarding.last_focus_id")

    fun setPortalLastFocusId(id: String) {
        if (id.isNotBlank()) set("onboarding.last_focus_id", id)
    }

    fun readGlobalCinemaPrefs(): GlobalCinemaPrefs? {
        val raw = get("global.cinema.prefs")
        if (raw.isBlank()) return null
        val sanitized = parseGlobalCinemaPrefsJson(raw, gson) ?: return null
        val cleanJson = gson.toJson(sanitized)
        // Strip legacy Tier 1 keys (colorMap/autoCrop/mvcAutoCrop/stereoDisparity/etc.) on first read
        if (cleanJson != raw) {
            set("global.cinema.prefs", cleanJson)
        }
        return sanitized
    }

    fun writeGlobalCinemaPrefs(g: GlobalCinemaPrefs) {
        set("global.cinema.prefs", gson.toJson(sanitizeGlobalCinemaPrefs(g)))
    }

    fun read(t: PlaybackTarget): Prefs {
        val isBili = t.source.kind == Kind.BILI
        val isMvc3d = t.title?.stereo == true
        val detected =
            detectStereoOnOpen(
                isMvc3d = isMvc3d,
                name = t.item.name,
                url = t.url,
                tags = t.item.tags,
            )
        // Tier 2: load strictly per-video pos/audio/text; ignore any legacy Tier 1/Tier 3 fields in t.key JSON
        val savedVideo =
            temporary[t.key]
                ?: get(t.key).takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching { gson.fromJson(raw, PersistedVideoPrefs::class.java) }.getOrNull()
                }
        val global = readGlobalCinemaPrefs()
        return resolveOpenedVideoPrefs(
            savedVideo = savedVideo,
            global = global,
            isBili = isBili,
            defaultPos = t.item.progress,
            detectedStereo = detected,
        )
    }

    private val temporary = mutableMapOf<String, PersistedVideoPrefs>()

    fun history(s: SourceInstance): List<History> {
        val data = get("history." + s.id)
        if (data.isBlank()) return emptyList()
        return decode(s.id, data, Array<History>::class.java)?.toList().orEmpty()
    }

    fun write(t: PlaybackTarget, p: Prefs, parent: String) {
        // Tier 2: persist strictly per-video pos, audio, and text (zero Tier 1 session overrides on disk)
        val persisted = extractPersistedVideoPrefs(sanitizePrefsForPersistence(p))
        val s = t.source
        if (s.kind == Kind.LINK) {
            temporary[t.key] = persisted
            return
        }
        set(t.key, gson.toJson(persisted))
        if (s.kind == Kind.YOUTUBE) return
        val e = t.item
        if (s.kind == Kind.DAV && ("?" in e.id || "?" in parent)) return
        val row =
            History(e.id, e.version, e.aid, e.name, parent, t.key, p.pos, t.title?.id.orEmpty())
        val rows = (listOf(row) + history(s)).distinctBy { it.key }.take(60)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(s.id))
        set(
            "history." + s.id,
            Base64.getEncoder().encodeToString(c.iv + c.doFinal(gson.toJson(rows).toByteArray())),
        )
    }
}
