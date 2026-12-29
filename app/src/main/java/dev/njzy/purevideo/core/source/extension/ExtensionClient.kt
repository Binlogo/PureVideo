package dev.njzy.purevideo.core.source.extension

import android.content.ContentProviderClient
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.*

internal class ExtensionClient(val root: String) {
    val authority = root.substringAfter(':').substringBefore(':') + ".media"
    private val endpoint by lazy { Uri.parse("content://$authority") }
    private companion object { val startup = Any() }

    // PICO OS can refuse a background provider cold start. Only foreground requests
    // may open the extension's no-display entry. Never replay a dispatched operation.

    fun connect(foreground: Boolean = true): ContentProviderClient {
        val descriptor = ExtensionRegistry.require(root)
        val context = ExtensionRegistry.context
        fun acquire() = context.contentResolver.acquireUnstableContentProviderClient(endpoint)
        acquire()?.let { return it }
        if (foreground) synchronized(startup) {
            acquire()?.let { return it }
            val intent = Intent(SOURCE_ACTION).setPackage(descriptor.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            context.startActivity(intent)
            repeat(20) {
                Thread.sleep(100)
                acquire()?.let { return it }
            }
        }
        throw Failure("无法启动扩展，请检查安装版本和系统权限")
    }

    fun call(method: String, scope: String = "", args: Bundle.() -> Unit = {}): Bundle {
        val extras = Bundle().apply {
            putString("scope", scope)
            args()
        }
        val response = try {
            connect(foreground = method != "report" && method != "cancel").use {
                it.call(method, null, extras)
            }
        } catch (e: Failure) {
            throw e
        } catch (_: SecurityException) {
            throw Failure("扩展不支持此版本的 PureVideo，请检查安装来源")
        } catch (_: Exception) {
            null
        } ?: throw Failure("无法连接扩展，请稍后重试")
        response.getString("error")?.let { throw Failure(it) }
        return response
    }

    suspend fun authorize(showCode: (String, String) -> Unit): SourceInstance = withContext(Dispatchers.IO) {
        val descriptor = ExtensionRegistry.require(root)
        fun source(scope: String) = SourceInstance(Kind.EXTENSION, descriptor.name, root = root,
            accountScope = scope, extensionFeatures = descriptor.features)
        if (descriptor.activationUrl.isEmpty()) return@withContext source("public")
        var lastCode = ""
        try {
            while (isActive) {
                val response = call("login")
                val scope = response.getString("scope").orEmpty()
                if (scope.isNotBlank()) {
                    if (!accountId.matches(scope)) throw Failure("扩展返回的账号无效")
                    return@withContext source(scope)
                }
                val code = response.getString("code").orEmpty()
                if (code.length in 1..64 && code.isNotBlank() && lastCode != code) {
                    lastCode = code
                    withContext(Dispatchers.Main) { showCode(code, descriptor.activationUrl) }
                }
                delay(1000)
            }
            throw CancellationException()
        } catch (e: CancellationException) {
            runCatching { call("cancel") }
            throw e
        }
    }
}
