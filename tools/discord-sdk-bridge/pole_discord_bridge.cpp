// Experimental bridge around the separately obtained Discord Social SDK.
// The SDK, including its headers and binaries, is not part of this source tree.
#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"
#include "pole_discord_bridge.h"
#include <memory>
#include <string>

struct BridgeState {
    std::shared_ptr<discordpp::Client> client;
    uint64_t applicationId;
    uint64_t generation = 0;
    PoleDiscordState state = POLE_DISCORD_IDLE;
    bool sharing = false;
    uint64_t presenceGeneration = 0;
    PoleDiscordPresenceState presence = POLE_PRESENCE_CLEARED;
    explicit BridgeState(uint64_t id) : applicationId(id) {}
};
struct PoleDiscord { std::shared_ptr<BridgeState> data; };

// Replacing the client on logout also discards its in-memory token. Ignore callbacks
// from old clients that arrive after a new client was installed.
static void resetClient(const std::shared_ptr<BridgeState>& s) {
    auto client = std::make_shared<discordpp::Client>();
    s->client = client;
    client->SetApplicationId(s->applicationId);
    std::weak_ptr<BridgeState> weak = s;
    std::weak_ptr<discordpp::Client> weakClient = client;
    client->SetStatusChangedCallback([weak, weakClient](discordpp::Client::Status status, discordpp::Client::Error, int32_t) {
        auto s = weak.lock();
        auto client = weakClient.lock();
        if (!s || !client || s->client != client ||
            (s->state != POLE_DISCORD_CONNECTING && s->state != POLE_DISCORD_READY)) return;
        if (status == discordpp::Client::Status::Ready) s->state = POLE_DISCORD_READY;
        else if (status == discordpp::Client::Status::Disconnected) s->state = POLE_DISCORD_ERROR;
        else s->state = POLE_DISCORD_CONNECTING;
    });
}
extern "C" PoleDiscord* pole_discord_create(uint64_t application_id) {
    if (!application_id) return nullptr;
    try {
        auto b = std::make_unique<PoleDiscord>();
        b->data = std::make_shared<BridgeState>(application_id);
        resetClient(b->data);
        return b.release();
    } catch (...) { return nullptr; }
}
extern "C" void pole_discord_poll(PoleDiscord* b) { if (b) discordpp::RunCallbacks(); }
extern "C" PoleDiscordState pole_discord_state(const PoleDiscord* b) {
    return b ? b->data->state : POLE_DISCORD_ERROR;
}
extern "C" PoleDiscordPresenceState pole_discord_presence_state(const PoleDiscord* b) {
    return b ? b->data->presence : POLE_PRESENCE_FAILED;
}
extern "C" int pole_discord_login(PoleDiscord* b) {
    if (!b || (b->data->state != POLE_DISCORD_IDLE && b->data->state != POLE_DISCORD_ERROR)) return 0;
    try {
        auto s = b->data;
        const auto generation = ++s->generation;
        auto verifier = s->client->CreateAuthorizationCodeVerifier();
        const auto verifierText = verifier.Verifier();
        discordpp::AuthorizationArgs args;
        args.SetClientId(s->applicationId);
        args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
        args.SetCodeChallenge(verifier.Challenge());
        s->state = POLE_DISCORD_AUTHORIZING;
        std::weak_ptr<BridgeState> weak = s;
        s->client->Authorize(std::move(args), [weak, generation, verifierText](discordpp::ClientResult result, std::string code, std::string redirect) {
            auto s = weak.lock();
            if (!s || s->generation != generation || s->state != POLE_DISCORD_AUTHORIZING) return;
            if (!result.Successful()) { s->state = POLE_DISCORD_ERROR; return; }
            s->client->GetToken(s->applicationId, code, verifierText, redirect,
                [weak, generation](discordpp::ClientResult result, std::string accessToken, std::string /* refreshToken */,
                                    discordpp::AuthorizationTokenType type, int32_t, std::string) {
                    auto s = weak.lock();
                    if (!s || s->generation != generation || s->state != POLE_DISCORD_AUTHORIZING) return;
                    if (!result.Successful()) { s->state = POLE_DISCORD_ERROR; return; }
                    s->state = POLE_DISCORD_CONNECTING;
                    s->client->UpdateToken(type, std::move(accessToken), [weak, generation](discordpp::ClientResult result) {
                        auto s = weak.lock();
                        if (!s || s->generation != generation || s->state != POLE_DISCORD_CONNECTING) return;
                        if (!result.Successful()) { s->state = POLE_DISCORD_ERROR; return; }
                        s->client->Connect();
                    });
                });
        });
        return 1;
    } catch (...) { b->data->state = POLE_DISCORD_ERROR; return 0; }
}
extern "C" void pole_discord_clear(PoleDiscord* b) {
    if (!b) return;
    ++b->data->presenceGeneration;
    b->data->presence = POLE_PRESENCE_CLEARED;
    b->data->client->ClearRichPresence();
}
extern "C" void pole_discord_set_sharing(PoleDiscord* b, int enabled) {
    if (!b) return;
    b->data->sharing = enabled != 0;
    if (!b->data->sharing) pole_discord_clear(b);
}
extern "C" int pole_discord_update(PoleDiscord* b, const char* title, const char* artist,
                                    uint64_t start, uint64_t end) {
    if (!b || !title || !*title || !artist || !b->data->sharing || b->data->state != POLE_DISCORD_READY) return 0;
    try {
        discordpp::Activity activity;
        activity.SetType(discordpp::ActivityTypes::Listening);
        activity.SetDetails(std::string(title));
        if (*artist) activity.SetState(std::string(artist));
        if (start && end > start) {
            discordpp::ActivityTimestamps timestamps;
            timestamps.SetStart(start); timestamps.SetEnd(end);
            activity.SetTimestamps(std::move(timestamps));
        }
        auto s = b->data;
        auto seq = ++s->presenceGeneration;
        s->presence = POLE_PRESENCE_PENDING;
        std::weak_ptr<BridgeState> weak = s;
        s->client->UpdateRichPresence(std::move(activity), [weak, seq](discordpp::ClientResult result) {
            auto s = weak.lock();
            if (!s || !s->sharing || s->presenceGeneration != seq) return;
            s->presence = result.Successful() ? POLE_PRESENCE_SENT : POLE_PRESENCE_FAILED;
        });
        return 1;
    } catch (...) { return 0; }
}
extern "C" void pole_discord_logout(PoleDiscord* b) {
    if (!b) return;
    auto s = b->data;
    ++s->generation;
    s->sharing = false;
    ++s->presenceGeneration;
    s->presence = POLE_PRESENCE_CLEARED;
    s->state = POLE_DISCORD_IDLE;
    s->client->ClearRichPresence();
    s->client->Disconnect();
    try { resetClient(s); } catch (...) { s->state = POLE_DISCORD_ERROR; }
}
extern "C" void pole_discord_destroy(PoleDiscord* b) {
    if (!b) return;
    auto s = b->data;
    ++s->generation;
    ++s->presenceGeneration;
    s->sharing = false;
    s->state = POLE_DISCORD_IDLE;
    s->client->ClearRichPresence();
    s->client->Disconnect();
    delete b;
}
