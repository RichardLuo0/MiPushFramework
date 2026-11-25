package io.github.magisk317.mipush.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FocusSemanticTranslatorTest {

    @Test
    fun `configured focus payload is forwarded on non MIUI`() {
        val plan = FocusSemanticTranslator.plan(
            configuredFocusParam = progressFocusParam,
            generatedFocusParam = null,
            generatedFocusCandidate = false,
            capabilities = nonMiui(),
        )

        assertTrue(plan.attachFocusPayload)
        assertFalse(plan.allowIslandProxy)
        assertFalse(plan.useNativeProgress)
        assertNull(plan.nativeDetection)
        assertEquals("focus_payload_extras", plan.reason)
        assertEquals(65, plan.semantic?.progressPercent)
    }

    @Test
    fun `configured non progress focus payload is forwarded on non MIUI`() {
        val plan = FocusSemanticTranslator.plan(
            configuredFocusParam = chatFocusParam,
            generatedFocusParam = null,
            generatedFocusCandidate = false,
            capabilities = nonMiui(),
        )

        assertTrue(plan.attachFocusPayload)
        assertFalse(plan.allowIslandProxy)
        assertFalse(plan.useNativeProgress)
        assertNull(plan.nativeDetection)
        assertEquals("focus_payload_extras", plan.reason)
    }

    @Test
    fun `no explicit focus payload does not synthesize focus from notification text`() {
        val plan = FocusSemanticTranslator.plan(
            configuredFocusParam = null,
            generatedFocusParam = null,
            generatedFocusCandidate = false,
            capabilities = nonMiui(),
        )

        assertFalse(plan.attachFocusPayload)
        assertFalse(plan.allowIslandProxy)
        assertFalse(plan.useNativeProgress)
        assertNull(plan.nativeDetection)
        assertNull(plan.semantic)
        assertEquals("standard_notification", plan.reason)
    }

    @Test
    fun `configured focus payload forwarding does not depend on local island generation option`() {
        val plan = FocusSemanticTranslator.plan(
            configuredFocusParam = progressFocusParam,
            generatedFocusParam = null,
            generatedFocusCandidate = false,
            capabilities = miui(),
        )

        assertTrue(plan.attachFocusPayload)
        assertFalse(plan.allowIslandProxy)
        assertFalse(plan.useNativeProgress)
        assertEquals(FocusSemanticTranslator.Source.CONFIGURED_FOCUS, plan.semantic?.source)
        assertEquals("focus_payload_extras", plan.reason)
    }

    private fun nonMiui() = FocusSemanticTranslator.Capabilities(
        supportsMiuiFocusExtras = false,
        supportsNativeLiveUpdates = true,
        supportsSemanticColors = true,
    )

    private fun miui() = FocusSemanticTranslator.Capabilities(
        supportsMiuiFocusExtras = true,
        supportsNativeLiveUpdates = true,
        supportsSemanticColors = true,
    )

    private val progressFocusParam = """
        {
          "param_v2": {
            "businessName": "mipush_framework_push",
            "iconTextInfo": {
              "title": "下载更新",
              "content": "下载中 65%"
            },
            "hintInfo": {
              "title": "下载中"
            },
            "progressBar": {
              "progress": 65
            }
          }
        }
    """.trimIndent()

    private val chatFocusParam = """
        {
          "param_v2": {
            "businessName": "mipush_framework_push",
            "chatInfo": {
              "title": "Alice",
              "content": "hello"
            }
          }
        }
    """.trimIndent()
}
