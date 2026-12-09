package org.simpmusic.listentogether

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BetaRoomPolicyTest {
    @Test fun requiresEveryBetaCapability() {
        val all = setOf("pole_shared_control_v1", "origin_tag", "pole_wait_for_all_v3", "pole_chat_v1")
        assertTrue(BetaRoomPolicy.supports(all))
        assertTrue(BetaRoomPolicy.supports(all + "extra"))
        for (feature in all) assertFalse(BetaRoomPolicy.supports(all - feature), "Missing $feature must fail closed")
        assertFalse(BetaRoomPolicy.supports(emptySet()))
    }
    @Test fun roomMustActuallyConfirmBothModes() {
        val all = BetaRoomPolicy.required
        assertTrue(BetaRoomPolicy.accepts(all, sharedControl = true, waitForAll = true))
        assertFalse(BetaRoomPolicy.accepts(all, sharedControl = false, waitForAll = true))
        assertFalse(BetaRoomPolicy.accepts(all, sharedControl = true, waitForAll = false))
        assertFalse(BetaRoomPolicy.accepts(all - "pole_chat_v1", sharedControl = true, waitForAll = true))
    }

}
