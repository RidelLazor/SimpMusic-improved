# PoleMusic Discord Rich Presence — setup pending

PoleMusic does not currently offer Discord sign-in or publish a Discord presence. A future opt-in
integration needs its own Discord Developer application: a public Application ID, Discord Social SDK
access and the correct SDK/redirect configuration for each supported platform. Never commit a client
secret, user access token, or refresh token to the app or public repository.

1. Create an application named PoleMusic at <https://discord.com/developers/applications>.
2. Enable the Discord Social SDK for that application using Discord's current setup guide:
   <https://docs.discord.com/developers/discord-social-sdk/getting-started/using-c++>.
3. Share only its public **Application ID** with the project maintainer. OAuth redirect URIs and
   public-client settings depend on the eventual integration; do not guess or register the old
   SimpMusic callback as PoleMusic's final configuration.

Discord also supports Rich Presence without a separate app login on desktop and on Android (Social
SDK 1.10+), provided Discord is installed and signed in. This is an alternative, not the login flow
requested by the user. See <https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence>.

A safe implementation should use Discord's supported SDK, make presence explicitly opt-in, explain
that track and artist are shared, clear presence when disabled/stopped, respect Discord's activity
privacy settings, and leave YouTube, Spotify and Last.fm sign-ins disabled. The older upstream
raw-token / gateway approach is not enabled in this guest build.
