package io.github.magisk317.mipush.main.viewmodel

import io.github.magisk317.mipush.manager.application.ManagerApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApplicationInfoStatePolicyTest {
    @Test
    fun `valid Xiaomi package exposes all controls while unblocked`() {
        val info = app(
            packageName = "com.xiaomi.smarthome",
            islandEnabled = true,
        )

        val controls = ApplicationInfoStatePolicy.controls(info)

        assertTrue(controls.recentActivityEnabled)
        assertTrue(controls.islandEnabled)
        assertTrue(controls.clickFallbackEnabled)
        assertTrue(controls.suppressWhenDisabled)
    }

    @Test
    fun `blocked app disables every notification control`() {
        val info = app(
            blocked = true,
            islandEnabled = true,
        )

        val controls = ApplicationInfoStatePolicy.controls(info)

        assertFalse(controls.recentActivityEnabled)
        assertFalse(controls.islandEnabled)
        assertFalse(controls.clickFallbackEnabled)
        assertFalse(controls.suppressWhenDisabled)
        assertNull(ApplicationInfoStatePolicy.withIslandEnabled(info, enabled = true))
        assertNull(ApplicationInfoStatePolicy.withClickFallbackEnabled(info, enabled = true))
        assertNull(ApplicationInfoStatePolicy.withSuppressWhenDisabled(info, enabled = true))
    }

    @Test
    fun `blocking suspends controls and unblocking preserves notification preferences`() {
        val enabled = app(
            islandEnabled = true,
            clickFallbackEnabled = true,
            suppressWhenDisabled = true,
        ).copy(countLimitExempt = true)

        val blocked = ApplicationInfoStatePolicy.withBlocked(enabled, blocked = true)
        val unblocked = ApplicationInfoStatePolicy.withBlocked(blocked, blocked = false)

        assertTrue(blocked.blocked)
        assertTrue(blocked.islandEnabled)
        assertTrue(blocked.clickFallbackEnabled)
        assertTrue(blocked.suppressWhenDisabled)
        assertTrue(blocked.countLimitExempt)
        assertFalse(ApplicationInfoStatePolicy.controls(blocked).islandEnabled)
        assertEquals(enabled, unblocked)
    }

    @Test
    fun `click fallback toggle follows the block gate`() {
        val info = app(clickFallbackEnabled = true)

        assertNull(ApplicationInfoStatePolicy.withClickFallbackEnabled(app(blocked = true), enabled = true))

        val disabled = ApplicationInfoStatePolicy.withClickFallbackEnabled(info, enabled = false)
        requireNotNull(disabled)
        assertFalse(disabled.clickFallbackEnabled)

        val enabled = ApplicationInfoStatePolicy.withClickFallbackEnabled(disabled, enabled = true)
        requireNotNull(enabled)
        assertTrue(enabled.clickFallbackEnabled)
    }

    @Test
    fun `suppress when disabled toggle follows the block gate`() {
        val info = app(suppressWhenDisabled = true)

        assertNull(ApplicationInfoStatePolicy.withSuppressWhenDisabled(app(blocked = true), enabled = true))

        val disabled = ApplicationInfoStatePolicy.withSuppressWhenDisabled(info, enabled = false)
        requireNotNull(disabled)
        assertFalse(disabled.suppressWhenDisabled)

        val enabled = ApplicationInfoStatePolicy.withSuppressWhenDisabled(disabled, enabled = true)
        requireNotNull(enabled)
        assertTrue(enabled.suppressWhenDisabled)
    }

    @Test
    fun `unregister marks unregistered and links the block`() {
        val info = app(islandEnabled = true, clickFallbackEnabled = true)

        val result = ApplicationInfoStatePolicy.withUnregistered(info)

        assertEquals(ManagerApplication.RegisteredType.UNREGISTERED, result.registeredType)
        assertTrue(result.blocked)
        assertTrue(result.islandEnabled)
        assertTrue(result.clickFallbackEnabled)
        assertFalse(result.suppressWhenDisabled)
    }

    private fun app(
        packageName: String = "com.example.app",
        blocked: Boolean = false,
        islandEnabled: Boolean = false,
        clickFallbackEnabled: Boolean = false,
        suppressWhenDisabled: Boolean = false,
    ) = ManagerApplication(
        packageName = packageName,
        blocked = blocked,
        islandEnabled = islandEnabled,
        clickFallbackEnabled = clickFallbackEnabled,
        suppressWhenDisabled = suppressWhenDisabled,
    )
}
