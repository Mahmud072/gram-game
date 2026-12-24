package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.CameraShowcaseSnapshot

/**
 * Floating cinematic spotlight banner shown during automatic 3D unlock camera tours.
 * Reserves a >= 48.dp Skip button and binds BackHandler so players are never stuck.
 */
@Composable
fun CameraShowcaseBanner(
    showcase: CameraShowcaseSnapshot?,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = showcase != null && showcase.request != null
    if (active) {
        BackHandler(onBack = onSkip)
    }
    AnimatedVisibility(
        visible = active,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        val req = showcase?.request ?: return@AnimatedVisibility
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .testTag("camera_showcase_banner"),
            shape = RoundedCornerShape(20.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.5.dp, colors.tertiary.copy(alpha = 0.85f)),
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(showcaseTitleRes(req.titleResKey)),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(showcaseSubtitleRes(req.subtitleResKey)),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = onSkip,
                        modifier = Modifier.height(48.dp).testTag("camera_showcase_skip_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.showcase_skip),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { showcase.progress01.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                    color = colors.tertiary,
                )
            }
        }
    }
}

private fun showcaseTitleRes(key: String): Int = when (key) {
    "sector_union_ganj", "union_ganj" -> R.string.sector_union_ganj
    "sector_river_port", "river_port_char" -> R.string.sector_river_port
    "sector_district_town", "district_town" -> R.string.sector_district_town
    "rice_mill" -> R.string.waypoint_rice_mill
    "orchard_store" -> R.string.waypoint_orchard_store
    "fishery_office" -> R.string.waypoint_fishery_office
    "farmland" -> R.string.v2_sprinkler_title
    "home" -> R.string.v2_solar_title
    "worker_rahim" -> R.string.worker_rahim
    "worker_amina" -> R.string.worker_amina
    "worker_salam" -> R.string.worker_salam
    "worker_karim" -> R.string.worker_karim
    "worker_babul" -> R.string.worker_babul
    else -> R.string.exp_hub_title
}

private fun showcaseSubtitleRes(key: String): Int = when (key) {
    "showcase_sub_sector" -> R.string.showcase_sub_sector
    "showcase_sub_worker" -> R.string.showcase_sub_worker
    "showcase_sub_sprinkler" -> R.string.showcase_sub_sprinkler
    "showcase_sub_solar" -> R.string.showcase_sub_solar
    "showcase_sub_boat" -> R.string.showcase_sub_boat
    "showcase_sub_factory" -> R.string.showcase_sub_factory
    else -> R.string.showcase_sub_locate
}
