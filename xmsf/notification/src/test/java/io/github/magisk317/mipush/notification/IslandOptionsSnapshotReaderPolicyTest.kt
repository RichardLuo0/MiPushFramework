package io.github.magisk317.mipush.notification

import io.github.magisk317.mipush.data.IslandSettingsSnapshot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IslandOptionsSnapshotReaderPolicyTest {
    @AfterEach
    fun clearSettingsCache() {
        IslandOptionsSnapshotReader.clearCachedSettings()
    }

    @Test
    fun `merge preserves global options and clamps timeout`() {
        val snapshot = IslandOptionsSnapshotReader.merge(
            settings = settings(timeoutSecs = 0),
            appEnabled = null,
        )

        assertEquals(1, snapshot.options.timeoutSecs)
    }

    @Test
    fun `per-app enable can only narrow the global setting`() {
        assertFalse(
            IslandOptionsSnapshotReader.merge(
                settings = settings(enabled = true),
                appEnabled = false,
            ).options.enabled,
        )
        assertFalse(
            IslandOptionsSnapshotReader.merge(
                settings = settings(enabled = false),
                appEnabled = true,
            ).options.enabled,
        )
    }

    @Test
    fun `focus snapshot follows the global authorization switch`() {
        val enabled = IslandOptionsSnapshotReader.merge(
            settings = settings(focusNotification = true),
            appEnabled = null,
            packageScoped = true,
        )
        val disabled = IslandOptionsSnapshotReader.merge(
            settings = settings(focusNotification = false),
            appEnabled = null,
            packageScoped = true,
        )

        assertTrue(enabled.options.focusNotification)
        assertFalse(disabled.options.focusNotification)
    }

    @Test
    fun `unscoped focus snapshot preserves the global authorization switch`() {
        val snapshot = IslandOptionsSnapshotReader.merge(
            settings = settings(focusNotification = true),
            appEnabled = null,
            packageScoped = false,
        )

        assertTrue(snapshot.options.focusNotification)
    }

    @Test
    fun `unavailable settings disable island proxy but preserve original notification`() {
        val snapshot = IslandOptionsSnapshotReader.unavailableSnapshot()

        assertFalse(snapshot.options.enabled)
        assertFalse(snapshot.options.showNotification)
        assertTrue(snapshot.options.showOriginalNotification)
        assertFalse(snapshot.options.focusNotification)
    }

    private fun settings(
        enabled: Boolean = true,
        timeoutSecs: Int = 5,
        focusNotification: Boolean = false,
        showOriginalNotification: Boolean = true,
    ) = IslandSettingsSnapshot(
        enabled = enabled,
        timeoutSecs = timeoutSecs,
        firstFloat = true,
        enableFloat = true,
        showNotification = true,
        showOriginalNotification = showOriginalNotification,
        focusNotification = focusNotification,
        colorStatusBarIcon = false,
        monochromeShadeIcon = false,
        thirdPartyIconPack = true,
        systemAppIconPack = true,
        dualAppEnabled = false,
    )

    @Test
    fun `island disabled forces showOriginalNotification true to avoid silent suppression`() {
        val snapshot = IslandOptionsSnapshotReader.merge(
            settings = settings(enabled = false, showOriginalNotification = false),
            appEnabled = null,
        )
        assertTrue(snapshot.options.showOriginalNotification) {
            "island disabled must treat showOriginalNotification as true so the original is preserved"
        }
    }

    @Test
    fun `island enabled preserves user showOriginalNotification preference`() {
        assertFalse(
            IslandOptionsSnapshotReader.merge(
                settings = settings(enabled = true, showOriginalNotification = false),
                appEnabled = null,
            ).options.showOriginalNotification,
        )
        assertTrue(
            IslandOptionsSnapshotReader.merge(
                settings = settings(enabled = true, showOriginalNotification = true),
                appEnabled = null,
            ).options.showOriginalNotification,
        )
    }
}
