package com.maxrave.simpmusic.google

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class GoogleDesktopCredentialsTest {
    private val id = "123456789-example.apps.googleusercontent.com"
    private fun withTemporaryJson(text: String, body: (String) -> Unit) {
        val file = Files.createTempFile("synthetic-google-config-", ".json")
        try { Files.writeString(file, text); body(file.toString()) } finally { Files.deleteIfExists(file) }
    }
    @Test fun missingConfigurationKeepsSecretlessFlowAvailable() {
        assertNull(GoogleDesktopCredentials.readConfigured(null, id))
        assertNull(GoogleDesktopCredentials.readConfigured("", id))
    }
    @Test fun onlyMatchingInstalledClientIsAccepted() {
        withTemporaryJson("""{"installed":{"client_id":"$id","client_secret":"synthetic-secret"}}""") {
            assertEquals("synthetic-secret", GoogleDesktopCredentials.readConfigured(it, id))
        }
        listOf(
            """{"web":{"client_id":"$id","client_secret":"synthetic-secret"}}""",
            """{"installed":{"client_id":"other","client_secret":"synthetic-secret"}}""",
            """{"installed":{"client_id":"$id","client_secret":"bad secret"}}""",
            "broken synthetic-secret",
            "x".repeat(32769),
        ).forEach { content -> withTemporaryJson(content) { path ->
            try { GoogleDesktopCredentials.readConfigured(path, id); fail("configuration should be rejected") }
            catch (e: GoogleDesktopConfigurationException) {
                assertFalse(e.toString().contains("synthetic-secret")); assertFalse(e.toString().contains(path))
            }
        } }
    }
}
