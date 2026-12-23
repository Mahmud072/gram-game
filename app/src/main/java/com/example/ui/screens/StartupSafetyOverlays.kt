package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.GraphicsQuality
import com.example.domain.formatNumberLocalized

/**
 * Copies plain-text crash diagnostics to the Android system clipboard with zero extra permissions.
 */
fun copyCrashReportToClipboard(context: Context, label: String, text: String): Boolean =
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)

/**
 * Pre-3D recovery screen displayed *before* mounting `VillageSurfaceView` whenever 2 or more
 * consecutive unexpected startup exits are detected. Lets players open safely in Safe Mode,
 * retry Normal Mode, or copy the offline diagnostic report straight from their phone.
 */
@Composable
fun StartupRecoveryGateOverlay(
    crashReport: String?,
    failureCount: Int,
    isBengali: Boolean,
    onCopyReport: () -> Unit,
    onOpenSafeMode: () -> Unit,
    onTryNormalMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val countText = formatNumberLocalized(failureCount.coerceAtLeast(2), isBengali)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.background,
                        colors.surfaceContainerHigh,
                        colors.background,
                    ),
                ),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("recovery_gate_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val isWide = maxWidth >= 600.dp
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isWide) 820.dp else 520.dp)
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
            ) {
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RecoveryGateHeaderAndCopy(countText = countText)
                            Spacer(Modifier.height(4.dp))
                            RecoveryGateActionButtons(
                                onOpenSafeMode = onOpenSafeMode,
                                onTryNormalMode = onTryNormalMode,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.safety_report_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            DiagnosticReportBox(
                                report = crashReport ?: stringResource(R.string.safety_report_empty),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 210.dp),
                            )
                            if (!crashReport.isNullOrBlank()) {
                                FilledTonalButton(
                                    onClick = onCopyReport,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("recovery_copy_report_button"),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.safety_copy_report),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RecoveryGateHeaderAndCopy(countText = countText)
                        DiagnosticReportBox(
                            report = crashReport ?: stringResource(R.string.safety_report_empty),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 84.dp, max = 140.dp),
                        )
                        if (!crashReport.isNullOrBlank()) {
                            FilledTonalButton(
                                onClick = onCopyReport,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("recovery_copy_report_button"),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.safety_copy_report),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                        RecoveryGateActionButtons(
                            onOpenSafeMode = onOpenSafeMode,
                            onTryNormalMode = onTryNormalMode,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryGateHeaderAndCopy(countText: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = colors.tertiaryContainer,
            border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.65f)),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.HealthAndSafety,
                    contentDescription = stringResource(R.string.cd_safe_mode),
                    tint = colors.onTertiaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.safety_recovery_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
        )
    }
    Text(
        text = stringResource(R.string.safety_recovery_body, countText),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
    )
    Text(
        text = stringResource(R.string.safety_recovery_hint),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun RecoveryGateActionButtons(
    onOpenSafeMode: () -> Unit,
    onTryNormalMode: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onOpenSafeMode,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("recovery_open_safe_mode_button"),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
        ),
        border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.55f)),
    ) {
        Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.safety_open_safe_mode),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
    OutlinedButton(
        onClick = onTryNormalMode,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("recovery_try_normal_button"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.safety_try_normal_mode),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * Dismissible modal card displayed over the Main Menu after a single unexpected crash pushed
 * the app automatically into Safe Mode.
 */
@Composable
fun MenuCrashReportBanner(
    crashReport: String,
    isSafeMode: Boolean,
    onCopyReport: () -> Unit,
    onExitSafeMode: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    val colors = MaterialTheme.colorScheme
    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 320.dp, max = 560.dp)
                .verticalScroll(rememberScrollState())
                .testTag("menu_crash_report_card"),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.97f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.tertiaryContainer,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = stringResource(R.string.cd_safe_mode),
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.safety_banner_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                    )
                }
                Text(
                    text = stringResource(R.string.safety_banner_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                DiagnosticReportBox(
                    report = crashReport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 128.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onCopyReport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("menu_crash_copy_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.safety_copy_report),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isSafeMode) {
                        OutlinedButton(
                            onClick = onExitSafeMode,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("menu_crash_exit_safe_button"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.safety_exit_safe_mode),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("menu_crash_dismiss_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.safety_dismiss),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Settings section showing current startup mode (Normal vs. Safe Mode), an Exit Safe Mode action,
 * and the latest offline crash diagnostic report with Copy and Clear buttons.
 */
@Composable
fun StartupSafetySettingsCard(
    isSafeMode: Boolean,
    savedQuality: GraphicsQuality,
    lastCrashReport: String?,
    onExitSafeMode: () -> Unit,
    onCopyReport: () -> Unit,
    onClearReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val savedQualityLabel = stringResource(
        when (savedQuality) {
            GraphicsQuality.LOW -> R.string.graphics_low
            GraphicsQuality.MEDIUM -> R.string.graphics_medium
            GraphicsQuality.HIGH -> R.string.graphics_high
        },
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_safety_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = colors.outline.copy(alpha = 0.4f),
        )
        Text(
            text = stringResource(R.string.safety_settings_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceContainer.copy(alpha = 0.9f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                width = 1.dp,
                color = if (isSafeMode) colors.tertiary.copy(alpha = 0.65f) else colors.outline.copy(alpha = 0.35f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.safety_settings_mode_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isSafeMode) colors.tertiaryContainer else colors.primaryContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isSafeMode) colors.tertiary.copy(alpha = 0.7f) else colors.primary.copy(alpha = 0.45f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (isSafeMode) Icons.Default.Shield else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isSafeMode) colors.onTertiaryContainer else colors.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (isSafeMode) R.string.safety_safe_mode_badge
                                    else R.string.safety_normal_mode_badge,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSafeMode) colors.onTertiaryContainer else colors.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Text(
                    text = if (isSafeMode) {
                        stringResource(R.string.safety_settings_safe_desc, savedQualityLabel)
                    } else {
                        stringResource(R.string.safety_settings_normal_desc)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (isSafeMode) {
                    Button(
                        onClick = onExitSafeMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("settings_exit_safe_mode_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.safety_exit_safe_mode),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                HorizontalDivider(color = colors.outline.copy(alpha = 0.25f))
                Text(
                    text = stringResource(R.string.safety_report_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                if (lastCrashReport.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.safety_report_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    DiagnosticReportBox(
                        report = lastCrashReport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp, max = 148.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onCopyReport,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_copy_crash_report_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.safety_copy_report),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        OutlinedButton(
                            onClick = onClearReport,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_clear_crash_report_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary),
                            border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.6f)),
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.safety_clear_report),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticReportBox(
    report: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.background.copy(alpha = 0.85f),
        contentColor = colors.onBackground,
        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.4f)),
    ) {
        Text(
            text = report,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            ),
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
        )
    }
}
