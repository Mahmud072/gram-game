package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioCue
import com.example.data.db.AppLanguage
import com.example.data.db.BikeSteeringMode
import com.example.data.db.CameraMode
import com.example.data.db.GameSettingsEntity
import com.example.data.db.GraphicsQuality
import com.example.data.db.WeatherType
import com.example.domain.CustomCharacterOverride
import com.example.domain.formatNumberLocalized
import kotlin.math.roundToInt

@Composable
fun PauseOverlay(
    currentWeather: WeatherType,
    onResume: () -> Unit,
    onSave: () -> Unit,
    onSettings: () -> Unit,
    onCycleWeather: () -> Unit,
    onMainMenu: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPhotoMode: () -> Unit = {},
) {
    BackHandler(onBack = onResume)
    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 380.dp)
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.pause_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_resume_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pause_resume), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_save_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pause_save), style = MaterialTheme.typography.labelLarge)
                }
                val weatherText = stringResource(
                    when (currentWeather) {
                        WeatherType.SUNNY -> R.string.weather_sunny
                        WeatherType.CLOUDY -> R.string.weather_cloudy
                        WeatherType.RAINY -> R.string.weather_rainy
                    }
                )
                OutlinedButton(
                    onClick = onCycleWeather,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_weather_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pause_cycle_weather, weatherText), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onOpenPhotoMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_photo_mode_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pause_photo_mode), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_settings_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.menu_settings), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onMainMenu,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pause_main_menu_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                ) {
                    Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pause_main_menu), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    text = stringResource(R.string.pause_offline_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
fun SettingsOverlay(
    settings: GameSettingsEntity,
    presentAudioCount: Int,
    onLanguageChange: (AppLanguage) -> Unit,
    onGraphicsChange: (GraphicsQuality) -> Unit,
    onCameraModeChange: (CameraMode) -> Unit,
    onBikeSteeringModeChange: (String) -> Unit = {},
    onSensitivityChange: (Float) -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onSfxVolumeChangeFinished: () -> Unit = {},
    onToggleHaptics: (Boolean) -> Unit = {},
    onToggleShowMinimap: (Boolean) -> Unit = {},
    smartCleanHud: Boolean = true,
    onToggleSmartCleanHud: (Boolean) -> Unit = {},
    npcVoiceEnabled: Boolean = true,
    onToggleNpcVoice: (Boolean) -> Unit = {},
    invertCameraY: Boolean = false,
    onToggleInvertCameraY: (Boolean) -> Unit = {},
    cameraSmoothing: Float = 0.65f,
    onCameraSmoothingChange: (Float) -> Unit = {},
    customCharacters: Map<String, CustomCharacterOverride> = emptyMap(),
    importingCharacterSlotId: String? = null,
    onImportCustomCharacter: (slotId: String, uri: Uri) -> Unit = { _, _ -> },
    onRotateCustomCharacter: (slotId: String) -> Unit = {},
    onAdjustCustomCharacterHeight: (slotId: String, delta: Float) -> Unit = { _, _ -> },
    onResetCustomCharacter: (slotId: String) -> Unit = {},
    isSafeMode: Boolean = false,
    lastCrashReport: String? = null,
    onExitSafeMode: () -> Unit = {},
    onCopyCrashReport: () -> Unit = {},
    onClearCrashReport: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    val language = AppLanguage.fromCode(settings.languageCode)
    val isBengali = language == AppLanguage.BENGALI

    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 360.dp, max = 560.dp)
                .fillMaxWidth(0.82f)
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Button(
                        onClick = onClose,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_done_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.action_done), style = MaterialTheme.typography.labelLarge)
                    }
                }

                // Language
                SettingSectionLabel(stringResource(R.string.settings_language))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionChip(
                        label = stringResource(R.string.menu_lang_switch_bn),
                        selected = language == AppLanguage.BENGALI,
                        testTag = "settings_lang_bn",
                        onClick = { onLanguageChange(AppLanguage.BENGALI) },
                    )
                    SelectionChip(
                        label = stringResource(R.string.menu_lang_switch_en),
                        selected = language == AppLanguage.ENGLISH,
                        testTag = "settings_lang_en",
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                    )
                }

                // Graphics Quality
                SettingSectionLabel(stringResource(R.string.settings_graphics))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionChip(
                        label = stringResource(R.string.graphics_low),
                        selected = settings.graphicsQuality == GraphicsQuality.LOW,
                        testTag = "settings_gfx_low",
                        onClick = { onGraphicsChange(GraphicsQuality.LOW) },
                    )
                    SelectionChip(
                        label = stringResource(R.string.graphics_medium),
                        selected = settings.graphicsQuality == GraphicsQuality.MEDIUM,
                        testTag = "settings_gfx_medium",
                        onClick = { onGraphicsChange(GraphicsQuality.MEDIUM) },
                    )
                    SelectionChip(
                        label = stringResource(R.string.graphics_high),
                        selected = settings.graphicsQuality == GraphicsQuality.HIGH,
                        testTag = "settings_gfx_high",
                        onClick = { onGraphicsChange(GraphicsQuality.HIGH) },
                    )
                }
                val graphicsNoteRes = when (settings.graphicsQuality) {
                    GraphicsQuality.LOW -> R.string.settings_graphics_low_note
                    GraphicsQuality.MEDIUM -> R.string.settings_graphics_medium_note
                    GraphicsQuality.HIGH -> R.string.settings_graphics_high_note
                }
                Text(
                    text = stringResource(graphicsNoteRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_graphics_profile_note"),
                )
                if (isSafeMode) {
                    Text(
                        text = stringResource(R.string.safety_graphics_safe_mode_override),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }

                // Camera Mode
                SettingSectionLabel(stringResource(R.string.settings_camera))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionChip(
                        label = stringResource(R.string.camera_first_person),
                        selected = settings.cameraMode == CameraMode.FIRST_PERSON,
                        testTag = "settings_cam_1p",
                        onClick = { onCameraModeChange(CameraMode.FIRST_PERSON) },
                    )
                    SelectionChip(
                        label = stringResource(R.string.camera_third_person),
                        selected = settings.cameraMode == CameraMode.THIRD_PERSON,
                        testTag = "settings_cam_3p",
                        onClick = { onCameraModeChange(CameraMode.THIRD_PERSON) },
                    )
                }

                // Bike Steering Mode
                val normalizedBikeSteer = BikeSteeringMode.normalize(settings.bikeSteeringMode)
                SettingSectionLabel(stringResource(R.string.settings_bike_steering))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionChip(
                        label = stringResource(R.string.settings_bike_steer_joystick),
                        selected = normalizedBikeSteer == BikeSteeringMode.JOYSTICK,
                        testTag = "settings_bike_steer_joystick",
                        onClick = { onBikeSteeringModeChange(BikeSteeringMode.JOYSTICK) },
                    )
                    SelectionChip(
                        label = stringResource(R.string.settings_bike_steer_buttons),
                        selected = normalizedBikeSteer == BikeSteeringMode.BUTTONS,
                        testTag = "settings_bike_steer_buttons",
                        onClick = { onBikeSteeringModeChange(BikeSteeringMode.BUTTONS) },
                    )
                }

                // Sensitivity & Audio Sliders
                val sensPct = (settings.controlSensitivity * 100f).roundToInt()
                SettingSectionLabel(
                    stringResource(R.string.settings_sensitivity, formatNumberLocalized(sensPct, isBengali))
                )
                Slider(
                    value = settings.controlSensitivity,
                    onValueChange = onSensitivityChange,
                    valueRange = 0.4f..2.0f,
                    modifier = Modifier.testTag("settings_sensitivity_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                val smoothPct = (cameraSmoothing * 100f).roundToInt()
                SettingSectionLabel(
                    stringResource(R.string.settings_camera_smoothing, formatNumberLocalized(smoothPct, isBengali))
                )
                Slider(
                    value = cameraSmoothing,
                    onValueChange = onCameraSmoothingChange,
                    valueRange = 0f..1f,
                    modifier = Modifier.testTag("settings_camera_smoothing_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(stringResource(R.string.settings_invert_camera_y))
                        Text(
                            text = stringResource(R.string.settings_invert_camera_y_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = invertCameraY,
                        onCheckedChange = onToggleInvertCameraY,
                        modifier = Modifier.testTag("settings_invert_camera_y_switch"),
                    )
                }

                val musicPct = (settings.musicVolume * 100f).roundToInt()
                SettingSectionLabel(
                    stringResource(R.string.settings_music_volume, formatNumberLocalized(musicPct, isBengali))
                )
                Slider(
                    value = settings.musicVolume,
                    onValueChange = onMusicVolumeChange,
                    valueRange = 0f..1f,
                    modifier = Modifier.testTag("settings_music_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                val sfxPct = (settings.sfxVolume * 100f).roundToInt()
                SettingSectionLabel(
                    stringResource(R.string.settings_sfx_volume, formatNumberLocalized(sfxPct, isBengali))
                )
                Slider(
                    value = settings.sfxVolume,
                    onValueChange = onSfxVolumeChange,
                    onValueChangeFinished = onSfxVolumeChangeFinished,
                    valueRange = 0f..1f,
                    modifier = Modifier.testTag("settings_sfx_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                // Haptic Vibration toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(stringResource(R.string.settings_haptics))
                        Text(
                            text = stringResource(R.string.settings_haptics_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.hapticsEnabled,
                        onCheckedChange = onToggleHaptics,
                        modifier = Modifier.testTag("settings_haptics_switch"),
                    )
                }

                // Minimap visibility toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(stringResource(R.string.settings_show_minimap))
                        Text(
                            text = stringResource(R.string.settings_show_minimap_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.showMinimap,
                        onCheckedChange = onToggleShowMinimap,
                        modifier = Modifier.testTag("settings_show_minimap_switch"),
                    )
                }

                // Smart Clean / Classic HUD mode toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(stringResource(R.string.settings_smart_clean_hud))
                        Text(
                            text = stringResource(R.string.settings_smart_clean_hud_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = smartCleanHud,
                        onCheckedChange = onToggleSmartCleanHud,
                        modifier = Modifier.testTag("settings_smart_clean_hud_switch"),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(stringResource(R.string.settings_npc_voice))
                        Text(
                            text = stringResource(R.string.settings_npc_voice_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = npcVoiceEnabled,
                        onCheckedChange = onToggleNpcVoice,
                        modifier = Modifier.testTag("settings_npc_voice_switch"),
                    )
                }

                CustomCharacterSettingsCard(
                    overrides = customCharacters,
                    importingSlotId = importingCharacterSlotId,
                    isBengali = isBengali,
                    onImportModel = onImportCustomCharacter,
                    onRotateModel = onRotateCustomCharacter,
                    onAdjustHeight = onAdjustCustomCharacterHeight,
                    onResetModel = onResetCustomCharacter,
                )

                if (isSafeMode && customCharacters.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.safety_custom_chars_safe_mode_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }

                StartupSafetySettingsCard(
                    isSafeMode = isSafeMode,
                    savedQuality = settings.graphicsQuality,
                    lastCrashReport = lastCrashReport,
                    onExitSafeMode = onExitSafeMode,
                    onCopyReport = onCopyCrashReport,
                    onClearReport = onClearCrashReport,
                )

                val totalAudio = AudioCue.entries.size
                val audioNoteRes = if (presentAudioCount >= totalAudio) {
                    R.string.settings_audio_ready_note
                } else {
                    R.string.settings_audio_placeholder_note
                }
                Text(
                    text = stringResource(
                        audioNoteRes,
                        formatNumberLocalized(presentAudioCount, isBengali),
                        formatNumberLocalized(totalAudio, isBengali),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_audio_status_note"),
                )
            }
        }
    }
}

@Composable
private fun SettingSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun SelectionChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
fun ModalScrimBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.62f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
