package io.github.magisk317.mipush.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FocusSemanticCoreTest {
    @Test fun `configured focus is authoritative`() {
        val plan = FocusSemanticCore.plan(
            configuredFocusParam = "{\"param_v2\":{\"progressBar\":{\"progress\":42},\"ticker\":\"下载中 42%\"}}",
            generatedFocusParam = null,
            generatedFocusCandidate = false,
            capabilities = FocusSemanticCore.Capabilities(true, true),
        )
        assertTrue(plan.attachFocusPayload)
        assertEquals("focus_payload_extras", plan.reason)
        assertEquals(42, plan.semantic?.progressPercent)
    }
    @Test fun `explicit focus payload is forwarded independent of MIUI`() {
        val plan = FocusSemanticCore.plan(
            configuredFocusParam = null,
            generatedFocusParam = "{\"progressBar\":{\"progress\":75},\"ticker\":\"下载中\"}",
            generatedFocusCandidate = true,
            capabilities = FocusSemanticCore.Capabilities(false, true),
        )
        assertTrue(plan.attachFocusPayload)
        assertEquals("focus_payload_extras", plan.reason)
        assertEquals(FocusSemanticCore.Style.PROGRESS, plan.semantic?.style)
    }
}
