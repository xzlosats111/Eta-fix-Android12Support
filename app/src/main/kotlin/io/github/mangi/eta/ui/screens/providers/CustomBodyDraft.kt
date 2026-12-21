package io.github.mangi.eta.ui.screens.providers

import io.github.mangi.eta.data.model.CustomBody
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

internal enum class CustomBodyValueKind {
    NUMBER,
    BOOLEAN,
    NULL,
    STRING,
    OBJECT,
    ARRAY,
}

internal sealed interface CustomBodyParseResult {
    data class Success(val element: JsonElement, val kind: CustomBodyValueKind) : CustomBodyParseResult
    data object Empty : CustomBodyParseResult
    data object InvalidJson : CustomBodyParseResult
}

internal sealed interface CustomBodyValidationError {
    val rowIndex: Int

    data class EmptyKey(override val rowIndex: Int) : CustomBodyValidationError
    data class DuplicateKey(override val rowIndex: Int, val key: String) : CustomBodyValidationError
    data class EmptyValue(override val rowIndex: Int, val key: String) : CustomBodyValidationError
    data class InvalidJsonValue(override val rowIndex: Int, val key: String) : CustomBodyValidationError
}

internal data class CustomBodyDraft(
    val id: String = UUID.randomUUID().toString(),
    val key: String = "",
    val rawValue: String = "",
    val inheritedKey: String? = null,
) {
    val isInherited: Boolean get() = inheritedKey != null
    val effectiveKey: String get() = inheritedKey ?: key.trim()
}

internal object CustomBodyValueCodec {
    private val strictJson = Json

    fun parse(raw: String): CustomBodyParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return CustomBodyParseResult.Empty
        if (trimmed.startsWith('{') || trimmed.startsWith('[') || trimmed.startsWith('"')) {
            val element = runCatching { strictJson.parseToJsonElement(trimmed) }.getOrNull()
                ?: return CustomBodyParseResult.InvalidJson
            return CustomBodyParseResult.Success(element, kindOf(element))
        }
        val literal = runCatching { strictJson.parseToJsonElement(trimmed) }.getOrNull()
        if (literal != null) {
            return CustomBodyParseResult.Success(literal, kindOf(literal))
        }
        return CustomBodyParseResult.Success(JsonPrimitive(trimmed), CustomBodyValueKind.STRING)
    }

    fun format(element: JsonElement): String = when (element) {
        is JsonNull -> "null"
        is JsonObject, is JsonArray -> element.toString()
        is JsonPrimitive -> when {
            !element.isString -> element.content
            needsQuotes(element.content) -> element.toString()
            else -> element.content
        }
    }

    fun kindOf(element: JsonElement): CustomBodyValueKind = when (element) {
        is JsonNull -> CustomBodyValueKind.NULL
        is JsonObject -> CustomBodyValueKind.OBJECT
        is JsonArray -> CustomBodyValueKind.ARRAY
        is JsonPrimitive -> when {
            element.isString -> CustomBodyValueKind.STRING
            element.booleanOrNull != null -> CustomBodyValueKind.BOOLEAN
            element.longOrNull != null || element.doubleOrNull != null -> CustomBodyValueKind.NUMBER
            else -> CustomBodyValueKind.STRING
        }
    }

    private fun needsQuotes(text: String): Boolean =
        text.isEmpty() ||
            text != text.trim() ||
            text.startsWith('{') ||
            text.startsWith('[') ||
            text.startsWith('"') ||
            runCatching { strictJson.parseToJsonElement(text) }.isSuccess
}

internal fun deduplicateCustomBodies(entries: List<CustomBody>): List<CustomBody> {
    val ordered = LinkedHashMap<String, JsonElement>()
    entries.forEach { entry ->
        val key = entry.key.trim()
        if (key.isNotEmpty()) ordered[key] = entry.value
    }
    return ordered.map { (key, value) -> CustomBody(key, value) }
}

internal fun buildModelCustomBodyDrafts(
    providerDefaults: List<CustomBody>,
    modelOverrides: List<CustomBody>,
): List<CustomBodyDraft> {
    val defaults = deduplicateCustomBodies(providerDefaults)
    val overrides = deduplicateCustomBodies(modelOverrides)
    val overridesByKey = overrides.associateBy { it.key }
    val defaultKeys = defaults.mapTo(mutableSetOf()) { it.key }
    val inheritedRows = defaults.map { entry ->
        val effectiveValue = overridesByKey[entry.key]?.value ?: entry.value
        CustomBodyDraft(
            id = "inherited:${entry.key}",
            key = entry.key,
            rawValue = CustomBodyValueCodec.format(effectiveValue),
            inheritedKey = entry.key,
        )
    }
    val modelOnlyRows = overrides
        .filterNot { it.key in defaultKeys }
        .map { entry ->
            CustomBodyDraft(
                key = entry.key,
                rawValue = CustomBodyValueCodec.format(entry.value),
                inheritedKey = null,
            )
        }
    return inheritedRows + modelOnlyRows
}

internal fun isInheritedCustomBodyOverridden(
    draft: CustomBodyDraft,
    providerDefaultsByKey: Map<String, JsonElement>,
): Boolean {
    val inheritedKey = draft.inheritedKey ?: return false
    val defaultValue = providerDefaultsByKey[inheritedKey] ?: return false
    return when (val parsed = CustomBodyValueCodec.parse(draft.rawValue)) {
        is CustomBodyParseResult.Success -> parsed.element != defaultValue
        CustomBodyParseResult.Empty, CustomBodyParseResult.InvalidJson -> true
    }
}

internal fun validateCustomBodyDrafts(drafts: List<CustomBodyDraft>): CustomBodyValidationError? {
    val seenKeys = mutableSetOf<String>()
    drafts.forEachIndexed { index, draft ->
        val rowNumber = index + 1
        val key = draft.effectiveKey
        if (key.isEmpty()) return CustomBodyValidationError.EmptyKey(rowNumber)
        if (!seenKeys.add(key)) return CustomBodyValidationError.DuplicateKey(rowNumber, key)
        when (CustomBodyValueCodec.parse(draft.rawValue)) {
            is CustomBodyParseResult.Success -> Unit
            CustomBodyParseResult.Empty -> return CustomBodyValidationError.EmptyValue(rowNumber, key)
            CustomBodyParseResult.InvalidJson -> return CustomBodyValidationError.InvalidJsonValue(rowNumber, key)
        }
    }
    return null
}

internal fun toCustomBodyList(drafts: List<CustomBodyDraft>): List<CustomBody> =
    drafts.mapNotNull { draft ->
        val key = draft.effectiveKey
        val parsed = CustomBodyValueCodec.parse(draft.rawValue) as? CustomBodyParseResult.Success
        if (key.isEmpty() || parsed == null) null else CustomBody(key, parsed.element)
    }

internal fun resolveModelCustomBodyOverrides(
    providerDefaults: List<CustomBody>,
    modelDrafts: List<CustomBodyDraft>,
): List<CustomBody> {
    val defaultsByKey = deduplicateCustomBodies(providerDefaults).associate { it.key to it.value }
    return modelDrafts.mapNotNull { draft ->
        val key = draft.effectiveKey
        val parsed = CustomBodyValueCodec.parse(draft.rawValue) as? CustomBodyParseResult.Success
            ?: return@mapNotNull null
        if (key.isEmpty()) return@mapNotNull null
        val inheritedDefault = draft.inheritedKey?.let { defaultsByKey[it] }
        if (inheritedDefault != null && parsed.element == inheritedDefault) {
            null
        } else {
            CustomBody(key, parsed.element)
        }
    }
}
