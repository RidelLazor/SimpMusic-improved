# PoleMusic

PoleMusic is an independent, community-maintained fork of [SimpMusic](https://github.com/maxrave-dev/SimpMusic), a multiplatform music client. This fork includes a new visual identity, search accessibility improvements, and richer synchronized-lyrics handling.

![PoleMusic logo](polemusic-logo.svg)

## Builds

GitHub Actions builds Android FOSS debug APKs (one per architecture) and unsigned desktop packages for Linux, Windows, and macOS (Apple Silicon and Intel). Download artifacts from [the latest successful workflow](https://github.com/RidelLazor/SimpMusic-improved/actions/workflows/build.yml). Most recent Android phones use **arm64-v8a**. Artifacts are development builds, not signed production releases.

Desktop archives contain a `.tar.xz` package; extract the GitHub artifact ZIP first. macOS packages are unsigned and may require an explicit security approval. Debug builds from different GitHub runners may have different signing keys and therefore cannot necessarily update one another without uninstalling; uninstalling can delete app data.

## Lyrics

PoleMusic supports overlapping timed lyrics and preserves word boundaries when BetterLyrics provides syllable-level timing. For legacy SimpMusic Lyrics copies, it checks BetterLyrics and repairs spacing only when the timed fragments match. If the reference is unavailable or does not match, the original lyrics are retained.

## Source and attribution

Based on SimpMusic by [maxrave-dev](https://github.com/maxrave-dev) and contributors, with the modified [core](https://github.com/maxrave-dev/core) sources included in `core/`. This is not an official SimpMusic release. SimpMusic Lyrics and other named third-party services remain independent of PoleMusic. The [upstream README](UPSTREAM_README.md) is retained for attribution and historical context; its download links and product claims refer to upstream, not this fork.

The project and included core retain their respective GPL-3.0 licenses: see [LICENSE](LICENSE) and [core/LICENSE](core/LICENSE).

### Guest-only mode

PoleMusic does not offer YouTube, Spotify, Discord, or Last.fm sign-in. Existing account credentials are retained in local storage but ignored; they are not erased or revoked. Device-to-device library sync is disabled; local libraries and backups remain available. YouTube comments are read-only. Upstream SimpMusic promotional prompts and update checks are disabled. SimpMusic Lyrics remains identified by its actual service name.

Spicy Lyrics is not yet included: its official API requires authorized credentials and attribution and caching protections.
