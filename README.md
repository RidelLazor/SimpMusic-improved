# PoleMusic

PoleMusic is an independent, community-maintained fork of [SimpMusic](https://github.com/maxrave-dev/SimpMusic), a multiplatform music client. This fork includes a new visual identity, search accessibility improvements, and richer synchronized-lyrics handling.

![PoleMusic logo](polemusic-logo.svg)

## Builds

GitHub Actions builds Android FOSS debug APKs (one per architecture) and unsigned desktop packages for Linux, Windows, and macOS (Apple Silicon and Intel). Download artifacts from [the latest successful workflow](https://github.com/RidelLazor/SimpMusic-improved/actions/workflows/build.yml). Most recent Android phones use **arm64-v8a**. Artifacts are development builds, not signed production releases.

Desktop archives contain a `.tar.xz` package; extract the GitHub artifact ZIP first. macOS packages are unsigned and may require an explicit security approval. Debug builds from different GitHub runners may have different signing keys and therefore cannot necessarily update one another without uninstalling; uninstalling can delete app data.

### Desktop sign-in client secret

Desktop builds exchange the PoleMusic account authorization code with Google, which requires the
installed-app OAuth client secret at build time. Put `POLEMUSIC_GOOGLE_DESKTOP_SECRET=...` in
`local.properties` (ignored by Git) or export it before running Gradle. Without it the desktop build
still compiles and runs, but PoleMusic account sign-in cannot complete. Android uses only the public
web client ID and needs no secret.

## Lyrics

PoleMusic supports overlapping timed lyrics and preserves word boundaries when BetterLyrics provides syllable-level timing. For legacy SimpMusic Lyrics copies, it checks BetterLyrics and repairs spacing only when the timed fragments match. If the reference is unavailable or does not match, the original lyrics are retained.

## Source and attribution

Based on SimpMusic by [maxrave-dev](https://github.com/maxrave-dev) and contributors, with the modified [core](https://github.com/maxrave-dev/core) sources included in `core/`. This is not an official SimpMusic release. SimpMusic Lyrics and other named third-party services remain independent of PoleMusic. The [upstream README](UPSTREAM_README.md) is retained for attribution and historical context; its download links and product claims refer to upstream, not this fork.

The project and included core retain their respective GPL-3.0 licenses: see [LICENSE](LICENSE) and [core/LICENSE](core/LICENSE).

### Optional sign-in and guest mode

PoleMusic retains SimpMusic’s YouTube, Spotify, Discord and Last.fm sign-in flows where supported by the build and platform. Sign-in is optional and guest use remains available. Existing saved credentials may become active again after upgrading. Selecting Guest turns off the YouTube session; Spotify, Discord and Last.fm each have their own sign-out. Last.fm requires a configured full build, and Discord behavior depends on build and platform; these integrations require real-device verification. Device-to-device library sync remains disabled; local libraries and backups remain available. Upstream promotional prompts and update checks remain disabled. SimpMusic Lyrics remains identified by its actual service name.

Spicy Lyrics is not yet included: its official API requires authorized credentials and attribution and caching protections.
