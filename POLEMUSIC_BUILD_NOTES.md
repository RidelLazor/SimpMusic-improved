# PoleMusic compatible preview builds

These sources correspond to the Android arm64 debug APK and Windows x64 portable preview built for the compatible Listen Together server. The default server is a temporary Cloudflare tunnel and may stop working or change; users can select a custom server in settings. Server features are negotiated: the current server has neither PoleMusic room chat nor strict wait-for-all synchronized loading, so rooms use the compatible legacy behavior. Strict v3 code is experimental and has not been validated on devices.

Android is a debug-signed arm64-v8a split, not a production-signed release. Existing installations signed with a different key cannot be updated in place. Desktop is an unsigned, unshrunk portable package, not an installer. Its Skiko runtime JAR was copied and stripped only of native binaries for non-Windows-x64 architectures; the upstream JAR in the build cache was not modified. The packaged Eclipse Temurin JRE and libmpv are third-party binaries; see their included notices and the upstream build configuration.

The app and bundled core are based on SimpMusic and retain their respective GPL-3.0 licenses (`LICENSE`, `core/LICENSE`). Device playback, audio synchronization, logins, and Windows execution still require real-device testing.

Build environment: JDK 21 and Android SDK; the project uses its Gradle wrapper. The preview was built with `:androidApp:assembleDebug` and unshrunk JVM jars, with the generated Conveyor classpath. `tools/polemusic-package-windows-preview.py` is the packaging script, with build-host-specific paths that may need adjustment. The Linux build host cannot run the Windows package.

The GitHub preview tag keeps the existing repository workflow file unchanged; the separately attached source archive includes the exact workflow file from the build source tree. The workflow difference does not change the application code in these builds.
