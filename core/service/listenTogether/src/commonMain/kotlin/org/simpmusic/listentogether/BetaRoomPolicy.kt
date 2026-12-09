package org.simpmusic.listentogether

/** Minimum negotiated features for the requested public-beta room semantics. */
internal object BetaRoomPolicy {
    val required = setOf("pole_shared_control_v1", "origin_tag", "pole_wait_for_all_v3", "pole_chat_v1")
    fun supports(features: Collection<String>): Boolean = features.containsAll(required)
    fun accepts(features: Collection<String>, sharedControl: Boolean, waitForAll: Boolean): Boolean =
        supports(features) && sharedControl && waitForAll
}
