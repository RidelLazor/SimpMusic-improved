/* Experimental SDK bridge. All calls, including polling and destruction, must run on one thread.
 * The caller must initialize Discord's Android activity before use on Android. Not app-integrated. */
#pragma once
#include <stdint.h>
#if defined(_WIN32) && defined(POLE_DISCORD_EXPORT)
#define POLE_DISCORD_API __declspec(dllexport)
#else
#define POLE_DISCORD_API
#endif
#ifdef __cplusplus
extern "C" {
#endif

typedef struct PoleDiscord PoleDiscord;
typedef enum PoleDiscordState {
    POLE_DISCORD_IDLE = 0,
    POLE_DISCORD_AUTHORIZING = 1,
    POLE_DISCORD_CONNECTING = 2,
    POLE_DISCORD_READY = 3,
    POLE_DISCORD_ERROR = 4
} PoleDiscordState;
typedef enum PoleDiscordPresenceState {
    POLE_PRESENCE_CLEARED = 0,
    POLE_PRESENCE_PENDING = 1,
    POLE_PRESENCE_SENT = 2,
    POLE_PRESENCE_FAILED = 3
} PoleDiscordPresenceState;
/* Application ID is supplied by the build environment, never committed to the public project. */
POLE_DISCORD_API PoleDiscord* pole_discord_create(uint64_t application_id);
POLE_DISCORD_API void pole_discord_poll(PoleDiscord* bridge);
POLE_DISCORD_API int pole_discord_login(PoleDiscord* bridge);
POLE_DISCORD_API PoleDiscordState pole_discord_state(const PoleDiscord* bridge);
POLE_DISCORD_API PoleDiscordPresenceState pole_discord_presence_state(const PoleDiscord* bridge);
/* Off by default. Calling with 0 clears any previously shared activity. */
POLE_DISCORD_API void pole_discord_set_sharing(PoleDiscord* bridge, int enabled);
/* Clear the current activity without changing the user's sharing preference. */
POLE_DISCORD_API void pole_discord_clear(PoleDiscord* bridge);
/* UTC epoch milliseconds. Nonzero return means submitted, not that Discord accepted it. */
POLE_DISCORD_API int pole_discord_update(PoleDiscord* bridge, const char* title, const char* artist,
                        uint64_t start_millis, uint64_t end_millis);
/* Locally clears presence, disconnects, and invalidates pending authorization callbacks.
 * Does not revoke Discord authorization; users can revoke it in Discord settings. */
POLE_DISCORD_API void pole_discord_logout(PoleDiscord* bridge);
POLE_DISCORD_API void pole_discord_destroy(PoleDiscord* bridge);
#ifdef __cplusplus
}
#endif
