package io.github.mangi.eta.ui.screens.providers

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import kotlinx.serialization.json.JsonElement
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun formatCustomBodyValidationError(
    context: Context,
    error: CustomBodyValidationError,
): String = when (error) {
    is CustomBodyValidationError.EmptyKey ->
        context.getString(R.string.provider_custom_body_err_empty_key, error.rowIndex)
    is CustomBodyValidationError.DuplicateKey ->
        context.getString(R.string.provider_custom_body_err_duplicate_key, error.rowIndex, error.key)
    is CustomBodyValidationError.EmptyValue ->
        context.getString(R.string.provider_custom_body_err_empty_value, error.rowIndex, error.key)
    is CustomBodyValidationError.InvalidJsonValue ->
        context.getString(R.string.provider_custom_body_err_invalid_json, error.rowIndex, error.key)
}

@Composable
private fun customBodyKindLabel(kind: CustomBodyValueKind): String = stringResource(
    when (kind) {
        CustomBodyValueKind.NUMBER -> R.string.provider_custom_body_type_number
        CustomBodyValueKind.BOOLEAN -> R.string.provider_custom_body_type_boolean
        CustomBodyValueKind.NULL -> R.string.provider_custom_body_type_null
        CustomBodyValueKind.STRING -> R.string.provider_custom_body_type_string
        CustomBodyValueKind.OBJECT -> R.string.provider_custom_body_type_object
        CustomBodyValueKind.ARRAY -> R.string.provider_custom_body_type_array
    },
)

internal fun LazyListScope.providerCustomBodyEditor(
    entries: List<CustomBodyDraft>,
    onEntriesChange: (List<CustomBodyDraft>) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    item(key = "custom_body") {
        ProviderCustomBodySection(
            entries = entries,
            onEntriesChange = onEntriesChange,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
        )
    }
}

@Composable
private fun ProviderCustomBodySection(
    entries: List<CustomBodyDraft>,
    onEntriesChange: (List<CustomBodyDraft>) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    ProviderSection(title = stringResource(R.string.provider_custom_body_title)) {
        val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f)
        val countTitle = if (entries.isEmpty()) {
            stringResource(R.string.provider_i18n_headers_unset)
        } else {
            pluralStringResource(R.plurals.provider_i18n_headers_count, entries.size, entries.size)
        }
        BasicComponent(
            title = countTitle,
            summary = stringResource(R.string.provider_custom_body_summary),
            endActions = {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(if (expanded) R.string.speech_collapse else R.string.speech_expand),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    modifier = Modifier.rotate(chevronRotation),
                )
            },
            onClick = { onExpandedChange(!expanded) },
        )
        if (expanded) {
            entries.forEach { row ->
                key(row.id) {
                    ProviderCustomBodyRow(
                        row = row,
                        onKeyChange = { value ->
                            onEntriesChange(entries.map {
                                if (it.id == row.id) it.copy(key = value) else it
                            })
                        },
                        onValueChange = { value ->
                            onEntriesChange(entries.map {
                                if (it.id == row.id) it.copy(rawValue = value) else it
                            })
                        },
                        onRemove = { onEntriesChange(entries.filterNot { it.id == row.id }) },
                    )
                }
            }
            BasicComponent(
                title = stringResource(R.string.provider_custom_body_add),
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.primary),
                startAction = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
                onClick = { onEntriesChange(entries + CustomBodyDraft()) },
            )
        }
    }
}

@Composable
private fun ProviderCustomBodyRow(
    row: CustomBodyDraft,
    onKeyChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val keyState = rememberDraftTextFieldState(row.key, onKeyChange)
    val valueState = rememberDraftTextFieldState(row.rawValue, onValueChange)
    val parseResult = remember(row.rawValue) { CustomBodyValueCodec.parse(row.rawValue) }
    val hintText = when (parseResult) {
        is CustomBodyParseResult.Success ->
            stringResource(R.string.provider_custom_body_value_type_hint, customBodyKindLabel(parseResult.kind))
        CustomBodyParseResult.Empty ->
            stringResource(R.string.provider_custom_body_value_placeholder)
        CustomBodyParseResult.InvalidJson ->
            stringResource(R.string.provider_custom_body_invalid_json_inline)
    }
    Row(
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                state = keyState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.provider_custom_body_key),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                state = valueState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.provider_custom_body_value),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = hintText,
                style = MiuixTheme.textStyles.footnote2,
                color = if (parseResult == CustomBodyParseResult.InvalidJson) {
                    StatusError
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.ui_delete_3755f5),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
    }
}

@Composable
internal fun ModelCustomBodySection(
    providerDefaults: List<CustomBody>,
    entries: List<CustomBodyDraft>,
    onEntriesChange: (List<CustomBodyDraft>) -> Unit,
    enabled: Boolean,
    validationError: CustomBodyValidationError?,
) {
    val context = LocalContext.current
    val defaultsByKey = remember(providerDefaults) {
        deduplicateCustomBodies(providerDefaults).associate { it.key to it.value }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.provider_custom_body_title),
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.provider_custom_body_model_summary),
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        entries.forEach { row ->
            key(row.id) {
                ModelCustomBodyRow(
                    row = row,
                    providerDefault = row.inheritedKey?.let { defaultsByKey[it] },
                    enabled = enabled,
                    onKeyChange = { value ->
                        onEntriesChange(entries.map {
                            if (it.id == row.id) it.copy(key = value) else it
                        })
                    },
                    onValueChange = { value ->
                        onEntriesChange(entries.map {
                            if (it.id == row.id) it.copy(rawValue = value) else it
                        })
                    },
                    onReset = {
                        row.inheritedKey?.let { inherited -> defaultsByKey[inherited] }?.let { defaultValue ->
                            onEntriesChange(entries.map {
                                if (it.id == row.id) it.copy(rawValue = CustomBodyValueCodec.format(defaultValue)) else it
                            })
                        }
                    },
                    onRemove = { onEntriesChange(entries.filterNot { it.id == row.id }) },
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
        validationError?.let { error ->
            Text(
                text = formatCustomBodyValidationError(context, error),
                style = MiuixTheme.textStyles.footnote2,
                color = StatusError,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = enabled) {
                    onEntriesChange(entries + CustomBodyDraft())
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.provider_custom_body_add),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ModelCustomBodyRow(
    row: CustomBodyDraft,
    providerDefault: JsonElement?,
    enabled: Boolean,
    onKeyChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onReset: () -> Unit,
    onRemove: () -> Unit,
) {
    val keyState = rememberDraftTextFieldState(row.key, onKeyChange)
    val valueState = rememberDraftTextFieldState(row.rawValue, onValueChange)
    val parseResult = remember(row.rawValue) { CustomBodyValueCodec.parse(row.rawValue) }
    val overridden = row.inheritedKey != null && providerDefault != null &&
        when (parseResult) {
            is CustomBodyParseResult.Success -> parseResult.element != providerDefault
            CustomBodyParseResult.Empty, CustomBodyParseResult.InvalidJson -> true
        }
    val statusText = when {
        row.inheritedKey != null && overridden && providerDefault != null ->
            stringResource(
                R.string.provider_custom_body_overridden,
                CustomBodyValueCodec.format(providerDefault),
            )
        row.inheritedKey != null ->
            stringResource(R.string.provider_custom_body_inherited)
        else ->
            stringResource(R.string.provider_custom_body_model_only)
    }
    val typeHint = when (parseResult) {
        is CustomBodyParseResult.Success ->
            stringResource(R.string.provider_custom_body_value_type_hint, customBodyKindLabel(parseResult.kind))
        CustomBodyParseResult.Empty ->
            stringResource(R.string.provider_custom_body_value_placeholder)
        CustomBodyParseResult.InvalidJson ->
            stringResource(R.string.provider_custom_body_invalid_json_inline)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (row.isInherited) {
                    Text(
                        text = row.effectiveKey,
                        style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                    )
                } else {
                    GlassTextField(
                        state = keyState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(R.string.provider_custom_body_key),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                GlassTextField(
                    state = valueState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = stringResource(R.string.provider_custom_body_value),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (row.isInherited && overridden) {
                IconButton(onClick = onReset, enabled = enabled) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = stringResource(R.string.provider_custom_body_reset),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            } else if (!row.isInherited) {
                IconButton(onClick = onRemove, enabled = enabled) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.ui_delete_3755f5),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                }
            }
        }
        Text(
            text = "$statusText · $typeHint",
            style = MiuixTheme.textStyles.footnote2,
            color = if (parseResult == CustomBodyParseResult.InvalidJson) {
                StatusError
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )
    }
}
