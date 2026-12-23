package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.CharacterSlotCatalog
import com.example.domain.CharacterSlotConfigCodec
import com.example.domain.CharacterSlotSpec
import com.example.domain.CustomCharacterOverride
import com.example.domain.formatNumberLocalized
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Phone-friendly, zero-permission Settings card allowing players to pick custom `.glb` 3D models
 * from device storage via Android's Document Picker (`OpenDocument`), adjust facing angle and
 * height scale live, or reset any of the 6 slots back to its bundled starter villager.
 */
@Composable
fun CustomCharacterSettingsCard(
    overrides: Map<String, CustomCharacterOverride>,
    importingSlotId: String?,
    isBengali: Boolean,
    onImportModel: (slotId: String, uri: Uri) -> Unit,
    onRotateModel: (slotId: String) -> Unit,
    onAdjustHeight: (slotId: String, delta: Float) -> Unit,
    onResetModel: (slotId: String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchFailed: () -> Unit = {},
) {
    var pendingSlotId by remember { mutableStateOf<String?>(null) }
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val slot = pendingSlotId
        pendingSlotId = null
        if (uri != null && slot != null) {
            onImportModel(slot, uri)
        }
    }

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_custom_characters_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = colors.outline.copy(alpha = 0.4f),
        )
        Text(
            text = stringResource(R.string.settings_custom_chars_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.settings_custom_chars_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )

        for (spec in CharacterSlotCatalog.allSlots) {
            val override = overrides[spec.slotId]
            val isImporting = importingSlotId == spec.slotId
            CharacterSlotRow(
                spec = spec,
                override = override,
                isImporting = isImporting,
                isAnyImporting = importingSlotId != null,
                isBengali = isBengali,
                onPick = {
                    pendingSlotId = spec.slotId
                    runCatching {
                        pickerLauncher.launch(arrayOf("model/gltf-binary", "application/octet-stream", "*/*"))
                    }.onFailure {
                        pendingSlotId = null
                        onLaunchFailed()
                    }
                },
                onRotate = { onRotateModel(spec.slotId) },
                onScaleDown = { onAdjustHeight(spec.slotId, -CharacterSlotConfigCodec.HEIGHT_STEP) },
                onScaleUp = { onAdjustHeight(spec.slotId, CharacterSlotConfigCodec.HEIGHT_STEP) },
                onReset = { onResetModel(spec.slotId) },
            )
        }

        Text(
            text = stringResource(R.string.settings_custom_chars_storage_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun CharacterSlotRow(
    spec: CharacterSlotSpec,
    override: CustomCharacterOverride?,
    isImporting: Boolean,
    isAnyImporting: Boolean,
    isBengali: Boolean,
    onPick: () -> Unit,
    onRotate: () -> Unit,
    onScaleDown: () -> Unit,
    onScaleUp: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isCustom = override != null
    val slotName = stringResource(spec.labelRes)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_char_row_${spec.slotId}"),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer.copy(alpha = 0.9f),
        contentColor = colors.onSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCustom) colors.tertiary.copy(alpha = 0.55f) else colors.outline.copy(alpha = 0.35f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = slotName,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isCustom) colors.primaryContainer else colors.surfaceVariant,
                        ) {
                            Text(
                                text = stringResource(
                                    if (isCustom) R.string.settings_custom_chars_badge_custom
                                    else R.string.settings_custom_chars_badge_default,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCustom) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (override != null) {
                        val sizeText = formatFileSizeLabel(override.sizeBytes, isBengali)
                        Text(
                            text = "${override.displayName} · $sizeText",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = spec.bundledFileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (isCustom) {
                    FilledTonalButton(
                        onClick = onPick,
                        enabled = !isAnyImporting,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("custom_char_pick_${spec.slotId}"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_custom_chars_replace),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onPick,
                        enabled = !isAnyImporting,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("custom_char_pick_${spec.slotId}"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_custom_chars_choose),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (override != null) {
                val yawText = formatNumberLocalized(override.yawOffsetDeg, isBengali)
                val heightPct = (override.heightMultiplier * 100f).roundToInt()
                val heightText = formatNumberLocalized(heightPct, isBengali)
                val canShrink = override.heightMultiplier > CharacterSlotConfigCodec.MIN_HEIGHT_MULT + 0.005f
                val canGrow = override.heightMultiplier < CharacterSlotConfigCodec.MAX_HEIGHT_MULT - 0.005f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onRotate,
                        enabled = !isAnyImporting,
                        modifier = Modifier.testTag("custom_char_rotate_${spec.slotId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.RotateRight,
                            contentDescription = stringResource(R.string.cd_custom_char_rotate, slotName),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = "$yawText°",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = onScaleDown,
                        enabled = !isAnyImporting && canShrink,
                        modifier = Modifier.testTag("custom_char_scale_down_${spec.slotId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.cd_custom_char_shorter, slotName),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = "$heightText%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    IconButton(
                        onClick = onScaleUp,
                        enabled = !isAnyImporting && canGrow,
                        modifier = Modifier.testTag("custom_char_scale_up_${spec.slotId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_custom_char_taller, slotName),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = onReset,
                        enabled = !isAnyImporting,
                        modifier = Modifier.testTag("custom_char_reset_${spec.slotId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = stringResource(R.string.cd_custom_char_reset, slotName),
                            tint = colors.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatFileSizeLabel(bytes: Long, isBengali: Boolean): String {
    return if (bytes >= 1024L * 1024L) {
        val mb = String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0))
        if (isBengali) "${com.example.domain.toBengaliDigits(mb)} MB" else "$mb MB"
    } else {
        val kb = (bytes / 1024L).coerceAtLeast(1L)
        "${formatNumberLocalized(kb, isBengali)} KB"
    }
}
