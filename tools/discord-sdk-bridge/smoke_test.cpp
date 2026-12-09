#include "pole_discord_bridge.h"
#include <cassert>
int main() {
    assert(!pole_discord_create(0));
    assert(pole_discord_state(nullptr) == POLE_DISCORD_ERROR);
    assert(!pole_discord_update(nullptr, "title", "artist", 1, 2));
    auto* p = pole_discord_create(1); // local construction only; no network or real application ID
    assert(p);
    assert(pole_discord_state(p) == POLE_DISCORD_IDLE);
    assert(pole_discord_presence_state(p) == POLE_PRESENCE_CLEARED);
    assert(!pole_discord_update(p, "title", "artist", 1, 2));
    pole_discord_set_sharing(p, 1);
    assert(!pole_discord_update(p, "title", "artist", 1, 2));
    pole_discord_set_sharing(p, 0);
    pole_discord_logout(p);
    assert(pole_discord_state(p) == POLE_DISCORD_IDLE);
    pole_discord_poll(p);
    pole_discord_destroy(p);
}
