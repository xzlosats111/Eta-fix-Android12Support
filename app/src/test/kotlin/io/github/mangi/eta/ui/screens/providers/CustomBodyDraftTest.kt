package io.github.mangi.eta.ui.screens.providers

import io.github.mangi.eta.agent.model.provider.RequestBodyMerge
import io.github.mangi.eta.data.model.CustomBody
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomBodyDraftTest {
    @Test
    fun codecParsesTypedJsonValuesAndRoundTripsLosslessly() {
        val number = CustomBodyValueCodec.parse(" 32768 ") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.NUMBER, number.kind)
        assertEquals(JsonPrimitive(32768), number.element)
        assertFalse((number.element as JsonPrimitive).isString)
        assertEquals("32768", CustomBodyValueCodec.format(number.element))

        val bool = CustomBodyValueCodec.parse("true") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.BOOLEAN, bool.kind)
        assertEquals(JsonPrimitive(true), bool.element)
        assertEquals("true", CustomBodyValueCodec.format(bool.element))

        val nullVal = CustomBodyValueCodec.parse("null") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.NULL, nullVal.kind)
        assertEquals(JsonNull, nullVal.element)
        assertEquals("null", CustomBodyValueCodec.format(nullVal.element))

        val quotedNumber = CustomBodyValueCodec.parse("\"32768\"") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.STRING, quotedNumber.kind)
        assertTrue((quotedNumber.element as JsonPrimitive).isString)
        assertEquals("\"32768\"", CustomBodyValueCodec.format(quotedNumber.element))

        val plainString = CustomBodyValueCodec.parse("high") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.STRING, plainString.kind)
        assertEquals("high", CustomBodyValueCodec.format(plainString.element))

        val obj = CustomBodyValueCodec.parse("{\"max_output_tokens\":16384}") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.OBJECT, obj.kind)
        assertTrue(obj.element is JsonObject)
        assertEquals("{\"max_output_tokens\":16384}", CustomBodyValueCodec.format(obj.element))

        val arr = CustomBodyValueCodec.parse("[1,2,3]") as CustomBodyParseResult.Success
        assertEquals(CustomBodyValueKind.ARRAY, arr.kind)
        assertTrue(arr.element is JsonArray)
        assertEquals("[1,2,3]", CustomBodyValueCodec.format(arr.element))

        assertEquals(CustomBodyParseResult.Empty, CustomBodyValueCodec.parse("   "))
        assertEquals(CustomBodyParseResult.InvalidJson, CustomBodyValueCodec.parse("{bad}"))
        assertEquals(CustomBodyParseResult.InvalidJson, CustomBodyValueCodec.parse("[1, 2"))
        assertEquals(CustomBodyParseResult.InvalidJson, CustomBodyValueCodec.parse("\"unterminated"))
    }

    @Test
    fun modelDraftsPrefillProviderDefaultsAndPersistOnlyOverrides() {
        val providerDefaults = listOf(
            CustomBody("max_tokens", JsonPrimitive(32768)),
            CustomBody("temperature", JsonPrimitive(0.7)),
        )
        val initialModelOverrides = listOf(
            CustomBody("temperature", JsonPrimitive(0.3)),
            CustomBody("top_p", JsonPrimitive(0.9)),
        )

        val drafts = buildModelCustomBodyDrafts(providerDefaults, initialModelOverrides)
        assertEquals(3, drafts.size)
        assertEquals("max_tokens", drafts[0].effectiveKey)
        assertEquals("32768", drafts[0].rawValue)
        assertTrue(drafts[0].isInherited)
        assertEquals("temperature", drafts[1].effectiveKey)
        assertEquals("0.3", drafts[1].rawValue)
        assertTrue(drafts[1].isInherited)
        assertEquals("top_p", drafts[2].effectiveKey)
        assertEquals("0.9", drafts[2].rawValue)
        assertFalse(drafts[2].isInherited)

        val defaultsByKey = deduplicateCustomBodies(providerDefaults).associate { it.key to it.value }
        assertFalse(isInheritedCustomBodyOverridden(drafts[0], defaultsByKey))
        assertTrue(isInheritedCustomBodyOverridden(drafts[1], defaultsByKey))

        // Unchanged inherited key stays omitted so future provider updates keep propagating.
        val resolved = resolveModelCustomBodyOverrides(providerDefaults, drafts)
        assertEquals(initialModelOverrides, resolved)

        // Overriding max_tokens saves only the override; resetting drops it back to inheritance.
        val overriddenDrafts = drafts.map { row ->
            if (row.inheritedKey == "max_tokens") row.copy(rawValue = "65536") else row
        }
        val overriddenResolved = resolveModelCustomBodyOverrides(providerDefaults, overriddenDrafts)
        assertEquals(
            listOf(
                CustomBody("max_tokens", JsonPrimitive(65536)),
                CustomBody("temperature", JsonPrimitive(0.3)),
                CustomBody("top_p", JsonPrimitive(0.9)),
            ),
            overriddenResolved,
        )

        val merged = JSONObject().put("max_tokens", 4096)
        RequestBodyMerge.mergeCustomBody(merged, providerDefaults + overriddenResolved)
        assertEquals(65536, merged.getInt("max_tokens"))
        assertEquals(0.3, merged.getDouble("temperature"), 0.0001)
        assertEquals(0.9, merged.getDouble("top_p"), 0.0001)
    }

    @Test
    fun validationDetectsEmptyDuplicateAndMalformedEntries() {
        assertNull(
            validateCustomBodyDrafts(
                listOf(
                    CustomBodyDraft(key = " max_tokens ", rawValue = "32768"),
                    CustomBodyDraft(key = "output_config", rawValue = buildJsonObject { put("effort", "high") }.toString()),
                ),
            ),
        )
        assertEquals(
            CustomBodyValidationError.EmptyKey(1),
            validateCustomBodyDrafts(listOf(CustomBodyDraft(key = "   ", rawValue = "32768"))),
        )
        assertEquals(
            CustomBodyValidationError.DuplicateKey(2, "max_tokens"),
            validateCustomBodyDrafts(
                listOf(
                    CustomBodyDraft(key = "max_tokens", rawValue = "32768", inheritedKey = "max_tokens"),
                    CustomBodyDraft(key = " max_tokens ", rawValue = "65536"),
                ),
            ),
        )
        assertEquals(
            CustomBodyValidationError.EmptyValue(1, "max_tokens"),
            validateCustomBodyDrafts(listOf(CustomBodyDraft(key = "max_tokens", rawValue = " "))),
        )
        assertEquals(
            CustomBodyValidationError.InvalidJsonValue(1, "output_config"),
            validateCustomBodyDrafts(listOf(CustomBodyDraft(key = "output_config", rawValue = "{bad"))),
        )
    }
}
