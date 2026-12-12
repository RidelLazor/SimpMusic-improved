package com.maxrave.simpmusic.expect

import com.maxrave.logger.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

private const val TAG = "ApplyPoleUpdate"

actual suspend fun applyPoleUpdate(downloadUrl: String, version: String): Boolean = withContext(Dispatchers.IO) {
    val os = System.getProperty("os.name", "").lowercase()
    if (!os.contains("windows")) return@withContext false
    runCatching {
        val installDir = detectInstallDir() ?: return@withContext false
        val temp = Files.createTempDirectory("polemusic-update").toFile()
        val zip = File(temp, "PoleMusic-Windows-x64.zip")
        downloadTo(downloadUrl, zip)
        val extractDir = File(temp, "extract")
        extractDir.mkdirs()
        unzip(zip, extractDir)
        val payload = extractDir.listFiles()?.singleOrNull()?.takeIf { it.isDirectory } ?: extractDir
        // basic sanity check
        if (!File(payload, "runtime").exists() || !File(payload, "lib").exists()) {
            Logger.e(TAG, "Update package missing runtime/lib")
            return@withContext false
        }
        val script = File(temp, "apply-update.cmd")
        val target = installDir.absolutePath
        val source = payload.absolutePath
        val exe = File(installDir, "PoleMusic.exe").absolutePath
        script.writeText(
            "@echo off\r\n" +
            "setlocal\r\n" +
            "set \"SRC=$source\"\r\n" +
            "set \"DST=$target\"\r\n" +
            "for /l %%i in (1,1,40) do (\r\n" +
            "  robocopy \"%SRC%\" \"%DST%\" /E /R:1 /W:1 /NFL /NDL /NJH /NJS /NP >nul\r\n" +
            "  if not errorlevel 8 goto launched\r\n" +
            "  timeout /t 1 /nobreak >nul\r\n" +
            ")\r\n" +
            ":launched\r\n" +
            "start \"\" \"$exe\"\r\n" +
            "exit /b 0\r\n"
        )
        ProcessBuilder("cmd.exe", "/c", script.absolutePath)
            .inheritIO()
            .start()
        // give the script a moment to start, then exit app so files can be replaced
        Thread.sleep(800)
        kotlin.system.exitProcess(0)
        true
    }.getOrElse {
        Logger.e(TAG, "In-place update failed: ${it.message}")
        false
    }
}

private fun detectInstallDir(): File? {
    val home = System.getProperty("user.home") ?: return null
    val localAppData = System.getenv("LOCALAPPDATA") ?: File(home, "AppData/Local").absolutePath
    val default = File(localAppData, "PoleMusic")
    if (File(default, "lib").exists() || File(default, "runtime").exists()) return default
    // fallback: current working dir / jar location
    val cwd = File(System.getProperty("user.dir", ".")).absoluteFile
    if (File(cwd, "lib").exists() && File(cwd, "runtime").exists()) return cwd
    return null
}

private fun downloadTo(url: String, dest: File) {
    URI(url).toURL().openStream().use { input ->
        Files.copy(input, dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun unzip(zip: File, destDir: File) {
    ZipFile(zip).use { zf ->
        val entries = zf.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            val out = File(destDir, entry.name)
            val canonDest = destDir.canonicalPath + File.separator
            val canonOut = out.canonicalPath
            if (!canonOut.startsWith(canonDest)) throw SecurityException("Bad zip entry")
            if (entry.isDirectory) {
                out.mkdirs()
            } else {
                out.parentFile?.mkdirs()
                zf.getInputStream(entry).use { input ->
                    Files.copy(input, out.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
