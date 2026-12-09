package com.maxrave.data.repository

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.OPEN_READONLY
import android.webkit.CookieManager
import com.maxrave.domain.data.model.cookie.CookieItem
import com.maxrave.domain.data.model.cookie.isYouTubeCookieDomain
import com.maxrave.domain.data.model.cookie.isSafeCookieField
import com.maxrave.domain.data.model.cookie.webViewExpiryUnixSeconds
import java.io.File
import java.net.Authenticator
import java.net.PasswordAuthentication

actual fun setProxyAuthenticator(username: String, password: String) {
    Authenticator.setDefault(
        object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                if (requestorType == RequestorType.PROXY) {
                    return PasswordAuthentication(username, password.toCharArray())
                }
                return null
            }
        },
    )
}

actual fun clearProxyAuthenticator() {
    Authenticator.setDefault(null)
}

actual fun getCookies(url: String, packageName: String): CookieItem {
        return try {
            val projection =
                arrayOf(
                    CookieItem.HOST,
                    CookieItem.EXPIRY,
                    CookieItem.PATH,
                    CookieItem.NAME,
                    CookieItem.VALUE,
                    CookieItem.SECURE,
                    "is_httponly",
                )
            CookieManager.getInstance().flush()
            val cookieList = mutableListOf<CookieItem.Content>()
            val dbPath =
                File("/data/data/${packageName}/").walkTopDown().find { it.name == "Cookies" }
                    ?: throw Exception("Cookies File not found!")

            val db =
                SQLiteDatabase.openDatabase(
                    dbPath.absolutePath,
                    null,
                    OPEN_READONLY,
                )
            db
                .query(
                    "cookies",
                    projection,
                    "host_key = ? OR host_key = ? OR host_key LIKE ?",
                    arrayOf("youtube.com", ".youtube.com", "%.youtube.com"),
                    null,
                    null,
                    null,
                ).run {
                    while (moveToNext()) {
                        val expiry = getLong(getColumnIndexOrThrow(CookieItem.EXPIRY))
                        val name = getString(getColumnIndexOrThrow(CookieItem.NAME))
                        val value = getString(getColumnIndexOrThrow(CookieItem.VALUE))
                        val path = getString(getColumnIndexOrThrow(CookieItem.PATH))
                        val secure = getLong(getColumnIndexOrThrow(CookieItem.SECURE)) == 1L
                        val hostKey = getString(getColumnIndexOrThrow(CookieItem.HOST))

                        val httpOnly = getLong(getColumnIndexOrThrow("is_httponly")) == 1L
                        // Never export cookies for other websites, broaden host-only scope, or
                        // write arbitrary tabs/newlines into the Netscape format.
                        if (!isYouTubeCookieDomain(hostKey) || name.isBlank() ||
                            !path.startsWith("/") ||
                            listOf(hostKey, name, value, path).any { !isSafeCookieField(it) }) continue
                        cookieList.add(
                            CookieItem.Content(
                                domain = hostKey,
                                name = name,
                                value = value,
                                isSecure = secure,
                                expiresUtc = webViewExpiryUnixSeconds(expiry),
                                hostKey = hostKey,
                                path = path,
                                isHttpOnly = httpOnly,
                            ),
                        )
                    }
                    close()
                }
            db.close()
            CookieItem(url, cookieList)
        } catch (e: Exception) {
            e.printStackTrace()
            CookieItem(url, emptyList())
        }
}