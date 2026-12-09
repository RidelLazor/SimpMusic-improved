# Experimental Discord Social SDK bridge

**Prototype only — not connected to PoleMusic, not a usable release.** This isolated C++ bridge
exercises Discord's official Social SDK login (PKCE) and opt-in, connected Rich Presence. SDK files
and the application ID must be supplied separately. It does not use raw Discord user tokens or the
old upstream gateway implementation. Do not commit SDK downloads or temporary signed download URLs.

## Current behavior

* Uses the SDK default presence scopes, which Discord says also allow friends and account linking.
* The user must opt in before the bridge sends a song title and artist. Clear/logout clear activity;
  delayed callbacks from previous login/presence requests are ignored. The status reports when an
  SDK update request fails instead of claiming success when it was only submitted.
* Authentication is in memory only; every new run needs a new login, and refresh-token handling is
  not implemented. Local logout disconnects and replaces the SDK client. Closing the app does not
  revoke authorization in Discord. No tokens are logged.
* All API calls and `pole_discord_poll` must run on one consistent thread. The prototype Java/JNI
  wrapper serializes requests and polls on a dedicated thread; it has only been smoke-tested on Linux.
  Android's SDK Activity initialization and lifecycle, Kotlin integration, UI, playback lifecycle,
  rate limits and native packaging are **not implemented**. Android and macOS have not been built
  or tested.

## Build a local Linux smoke test

Obtain the official 1.11.24259 SDK after accepting Discord's terms. Set `SDK` to a private directory
containing `discordpp.h`, `cdiscord.h` and `libdiscord_partner_sdk.so` extracted from that SDK. Install
its documented runtime dependencies for the local system. From the repository root:

```sh
c++ -std=c++20 -O1 -Wall -Wextra -Werror -I"$SDK" \
  tools/discord-sdk-bridge/pole_discord_bridge.cpp tools/discord-sdk-bridge/smoke_test.cpp \
  -L"$SDK" -ldiscord_partner_sdk -Wl,-rpath,"$SDK" -pthread -o /tmp/pole-discord-smoke
/tmp/pole-discord-smoke
```

The smoke test constructs a client locally and checks off-by-default sharing and basic lifecycle. It
does not perform OAuth, publish activity, or validate Android/macOS packaging.

For the Java/JNI smoke test, additionally set `JAVA_HOME` to a JDK and run:

```sh
mkdir -p /tmp/pole-discord-classes
c++ -std=c++20 -O1 -Wall -Wextra -Werror -shared -fPIC -I"$SDK" \
  -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  tools/discord-sdk-bridge/pole_discord_bridge.cpp tools/discord-sdk-bridge/jni_bridge.cpp \
  -L"$SDK" -ldiscord_partner_sdk -Wl,-rpath,"$SDK" -pthread -o "$SDK/libpole_discord_bridge.so"
javac -encoding UTF-8 -d /tmp/pole-discord-classes \
  tools/discord-sdk-bridge/java/org/polemusic/discord/NativeBridge.java \
  tools/discord-sdk-bridge/java/BridgeSmoke.java
java -ea -Djava.library.path="$SDK" -cp /tmp/pole-discord-classes BridgeSmoke
```

The JNI boundary passes standard UTF-8 bytes rather than JNI modified UTF-8. The test checks local
construction, disabled sharing, clear, logout and closed-object behavior. It does not verify a
Discord connection or display of Unicode text on Discord.

## App-specific Discord portal setup for future testing

For this public-client PKCE approach, enable **Public Client** on the app's OAuth2 page. Add the
SDK's documented redirect URIs: `http://127.0.0.1/callback` for desktop and
`discord-APPLICATION_ID:/authorize/callback` for Android, replacing `APPLICATION_ID` with the
application's ID. The mobile app must later register the same Android scheme and initialize the SDK
activity. See Discord's [account linking guide](https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-with-discord)
and [mobile guide](https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-on-mobile).

## Distribution review needed

Discord's SDK terms restrict copying and redistribution, while this project is GPL licensed. Before
shipping or adding proprietary SDK artifacts to public CI/releases, obtain appropriate legal or
maintainer review of licensing and distribution compatibility. The code here is only a local prototype,
not evidence that a combined distribution is permitted. Discord's developer terms also address
application credentials in open-source projects; use an appropriate private build configuration and
review the current terms. No Discord application credentials are included here.

## Windows x64 prototype

`build-windows-test.ps1` is a private developer-build script for Visual Studio's x64 native tools and
a Windows JDK. Run it with `-SdkRoot` pointing at the extracted SDK's `discord_social_sdk` directory.
It compiles the DLL and locally exercises the C ABI. This script has not been run on Windows yet.
A cross-compiled x86-64 DLL and native smoke-test EXE were run under Wine on Linux; that test did not
perform authorization, publish presence, or verify the Windows app integration. The bridge has not
been bundled with, or wired into, the distributable PoleMusic desktop app.
