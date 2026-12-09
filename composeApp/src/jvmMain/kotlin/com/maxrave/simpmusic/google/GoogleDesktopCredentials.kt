package com.maxrave.simpmusic.google

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Optional private-test configuration. Only the path in the current process environment is used;
 * the application never copies this file into a package, writes it, logs it, or uploads it.
 * Installed apps are public clients: possession of this value is not proof of app identity.
 */
internal object GoogleDesktopCredentials {
    private const val ENV_NAME = "POLEMUSIC_GOOGLE_DESKTOP_CREDENTIALS_FILE"
    private const val MAX_BYTES = 32_768

    fun readFromEnvironment(clientId: String): String? = readConfigured(System.getenv(ENV_NAME), clientId)

    internal fun readConfigured(path: String?, clientId: String): String? {
        if (path == null || path.isBlank()) return null
        try {
            val bytes = Files.newInputStream(Path.of(path)).use { it.readNBytes(MAX_BYTES + 1) }
            require(bytes.size <= MAX_BYTES)
            val json = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject
            // Reject a web-client file or a file for a different desktop project.
            val installed = json.getValue("installed").jsonObject
            require(installed.getValue("client_id").jsonPrimitive.content == clientId)
            val secret = installed.getValue("client_secret").jsonPrimitive.content
            require(secret.matches(Regex("[A-Za-z0-9._~-]{1,256}")))
            return secret
        } catch (_: Exception) {
            // Neither path, source JSON, provider secret nor original exception reaches UI/logs.
            throw GoogleDesktopConfigurationException()
        }
    }
}

internal class GoogleDesktopConfigurationException : Exception("Desktop Google configuration is invalid")
