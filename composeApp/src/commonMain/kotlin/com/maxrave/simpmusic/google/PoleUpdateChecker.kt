package com.maxrave.simpmusic.google

import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.Platform
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class PoleUpdateInfo(
    val version: String,
    val title: String,
    val notes: String,
    val downloadUrl: String,
)

internal object PoleUpdateChecker {
    private const val LATEST_URL = "https://accounts.polemusic.cc.cd/api/latest"
    private const val BASE = "https://polemusic.cc.cd"

    suspend fun fetch(): PoleUpdateInfo? {
        val client = HttpClient {
            followRedirects = true
            expectSuccess = false
            install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 10_000; socketTimeoutMillis = 10_000 }
        }
        return try {
            val text = client.get(LATEST_URL).bodyAsText()
            val o = Json.parseToJsonElement(text).jsonObject
            val version = o["version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (version.isBlank()) return null
            val title = o["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "New update available" }
            val notes = o["notes"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "A newer PoleMusic build is available." }
            val path = when (getPlatform()) {
                Platform.Android -> o["android_arm64"]?.jsonPrimitive?.contentOrNull ?: "/downloads/PoleMusic-Android-arm64.apk"
                Platform.Desktop -> o["windows_installer"]?.jsonPrimitive?.contentOrNull
                    ?: o["windows_x64"]?.jsonPrimitive?.contentOrNull
                    ?: "/downloads/PoleMusic-Installer.exe"
                else -> o["windows_installer"]?.jsonPrimitive?.contentOrNull
                    ?: o["windows_x64"]?.jsonPrimitive?.contentOrNull
                    ?: "/downloads/PoleMusic-Installer.exe"
            }
            val downloadUrl = if (path.startsWith("http")) path else BASE + path
            PoleUpdateInfo(version, title, notes, downloadUrl)
        } catch (_: Exception) {
            null
        } finally {
            client.close()
        }
    }
}
