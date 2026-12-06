package io.github.magisk317.mipush.notification

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Covers the dynamic-island "show original notification" suppression fix:
 *  - A1: original is only suppressed when the island proxy truly took over.
 *  - A2: replay receipt is posted whenever the original might be invisible.
 */
class NotificationControllerIslandProxyTest {

    // Scenario 1: showOriginal=false + island proxy did NOT take over -> original must be posted.
    @Test
    fun `showOriginal false without island proxy takeover keeps original notification`() {
        assertFalse(
            NotificationController.shouldSuppressOriginalByIslandProxy(
                showOriginalNotification = false,
                islandProxyTookOver = false,
            ),
        )
    }

    // Scenario 2: showOriginal=false + island proxy took over -> original suppressed.
    @Test
    fun `showOriginal false with island proxy takeover suppresses original notification`() {
        assertTrue(
            NotificationController.shouldSuppressOriginalByIslandProxy(
                showOriginalNotification = false,
                islandProxyTookOver = true,
            ),
        )
    }

    // Scenario 3: showOriginal=true -> original always kept, regardless of proxy.
    @Test
    fun `showOriginal true never suppresses original notification`() {
        assertFalse(
            NotificationController.shouldSuppressOriginalByIslandProxy(
                showOriginalNotification = true,
                islandProxyTookOver = false,
            ),
        )
        assertFalse(
            NotificationController.shouldSuppressOriginalByIslandProxy(
                showOriginalNotification = true,
                islandProxyTookOver = true,
            ),
        )
    }

    // Scenario 4a: no receipt when the original is posted; it is already the visible feedback.
    @Test
    fun `visible receipt skipped when original is posted`() {
        assertFalse(
            NotificationMockReplaySupport.shouldPostVisibleReceipt(
                isMockReplay = true,
                originalSuppressed = false,
            ),
        )
    }

    // Scenario 4b: receipt posted only when the original was actually suppressed.
    @Test
    fun `visible receipt posted when original suppressed`() {
        assertTrue(
            NotificationMockReplaySupport.shouldPostVisibleReceipt(
                isMockReplay = true,
                originalSuppressed = true,
            ),
        )
    }

    // Scenario 4c: non-replay never posts a receipt.
    @Test
    fun `non replay never posts visible receipt`() {
        assertFalse(
            NotificationMockReplaySupport.shouldPostVisibleReceipt(
                isMockReplay = false,
                originalSuppressed = true,
            ),
        )
    }

    // A2 wiring through the controller delegate.
    @Test
    fun `controller delegate mirrors receipt decision`() {
        assertTrue(
            NotificationController.shouldPostMockReplayVisibleReceipt(
                isMockReplay = true,
                originalSuppressed = true,
            ),
        )
        assertFalse(
            NotificationController.shouldPostMockReplayVisibleReceipt(
                isMockReplay = true,
                originalSuppressed = false,
            ),
        )
    }
}
