package com.se.dev

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

enum class MockFeatureTab {
    COORDINATES,
    SAFE_MODE,
    PRIVACY,
    DEVICE
}

@Composable
fun MapTopHud(
    isActive: Boolean,
    guardTrusted: Boolean,
    hasPermission: Boolean,
    safeModeEnabled: Boolean,
    randomCoordinatesEnabled: Boolean,
    privacyHideRealLocation: Boolean,
    targetLat: Double,
    targetLng: Double,
    topCardAddress: String,
    rtkMode: MockBypassHelper.RtkMode,
    modifier: Modifier = Modifier
) {
    val badgeColor by animateColorAsState(
        targetValue = when {
            !guardTrusted -> MaterialTheme.colorScheme.error
            isActive -> MaterialTheme.colorScheme.secondary
            !hasPermission -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(),
        label = "hudBadgeColor"
    )
    val badgeLabel = when {
        !guardTrusted -> "Ditolak"
        isActive -> stringResource(R.string.status_active)
        !hasPermission -> stringResource(R.string.status_needs_setup)
        else -> stringResource(R.string.status_ready)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        tonalElevation = 6.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (safeModeEnabled) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        }
                    ) {
                        Text(
                            text = if (safeModeEnabled) "SAFE MODE" else rtkMode.name.replace('_', ' '),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (safeModeEnabled) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = stringResource(R.string.calibration_high_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (randomCoordinatesEnabled) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "RANDOM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (privacyHideRealLocation) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = stringResource(R.string.feature_privacy),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = String.format(Locale.US, "%.7f, %.7f", targetLat, targetLng),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val displayAddress = topCardAddress.ifBlank {
                    stringResource(R.string.address_resolving)
                }
                Text(
                    text = displayAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(iterations = Int.MAX_VALUE)
                        .testTag("top_hud_address_marquee")
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Surface(
                shape = CircleShape,
                color = badgeColor.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Canvas(modifier = Modifier.size(8.dp)) {
                        drawCircle(color = badgeColor)
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = badgeColor
                    )
                }
            }
        }
    }
}

@Composable
fun HookPopupNotificationBanner(
    popup: HookPopupNotification,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (popup.isSafe) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.error
    }
    val container = if (popup.isSafe) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.96f)
    }

    Surface(
        modifier = modifier
            .widthIn(max = 440.dp)
            .clip(CircleShape)
            .clickable(onClick = onDismiss)
            .testTag("hook_popup_banner"),
        shape = CircleShape,
        color = container,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (popup.isSafe) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(
                    if (popup.isSafe) R.string.hook_popup_safe else R.string.hook_popup_error
                ),
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = null,
                tint = accent.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun HookStatusIndicatorPill(
    isHookSafe: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent by animateColorAsState(
        targetValue = if (isHookSafe) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.error
        },
        animationSpec = spring(),
        label = "hookIndicatorAccent"
    )
    val label = stringResource(
        if (isHookSafe) R.string.hook_popup_safe else R.string.hook_popup_error
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("hook_status_indicator"),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(modifier = Modifier.size(7.dp)) {
                    drawCircle(color = accent)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MockGuardStatusPill(
    isSafe: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent by animateColorAsState(
        targetValue = if (isSafe) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.error
        },
        animationSpec = spring(),
        label = "mockGuardAccent"
    )
    val label = stringResource(
        if (isSafe) R.string.mock_guard_safe else R.string.mock_guard_detected
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("mock_guard_status_indicator"),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isSafe) Icons.Filled.GppGood else Icons.Filled.GppBad,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun GuardDetectionPopupDialog(
    guardTrusted: Boolean,
    fakeGpsDetected: Boolean,
    timeTamperDetected: Boolean,
    rootDetected: Boolean,
    nonRootMockDetected: Boolean,
    logs: List<GuardLogEntry>,
    onScanAgain: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasDetections = !guardTrusted ||
        fakeGpsDetected ||
        timeTamperDetected ||
        rootDetected ||
        nonRootMockDetected
    val accent = if (hasDetections) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.secondary
    }

    val detectedItems = buildList {
        if (fakeGpsDetected) add(stringResource(R.string.guard_check_fake_gps))
        if (timeTamperDetected) add(stringResource(R.string.guard_check_time_tamper))
        if (rootDetected) add(stringResource(R.string.guard_check_root))
        if (nonRootMockDetected) add(stringResource(R.string.guard_check_non_root))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 290.dp, max = 420.dp)
                .testTag("guard_detection_popup_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 10.dp,
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (hasDetections) Icons.Filled.GppBad else Icons.Filled.GppGood,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(
                                if (hasDetections) R.string.mock_guard_detected else R.string.mock_guard_safe
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = accent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                if (detectedItems.isEmpty() && !hasDetections) {
                    Text(
                        text = stringResource(R.string.guard_popup_no_detection),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    detectedItems.forEach { itemLabel ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = itemLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    logs.take(3).forEach { entry ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = "${entry.code}: ${entry.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onScanAgain,
                        modifier = Modifier.testTag("guard_popup_rescan_button")
                    ) {
                        Text(stringResource(R.string.guard_scan_button))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("guard_popup_close_button")
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}

@Composable
fun SearchDestinationBar(
    query: String,
    isSearching: Boolean,
    errorMessage: String?,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("search_destination_bar"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    trailingIcon = {
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(
                                onClick = onSubmitSearch,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("search_submit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = stringResource(R.string.cd_search_location),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_query_input")
                )

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("search_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
fun SearchDestinationBoxDialog(
    result: PlaceSearchResult,
    onPlayMock: (PlaceSearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(min = 310.dp, max = 460.dp)
                    .heightIn(min = 240.dp)
                    .testTag("search_destination_box_dialog"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 12.dp,
                shadowElevation = 14.dp,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = result.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 260.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("search_result_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${stringResource(R.string.search_detail_name)} : ${result.name}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${stringResource(R.string.search_detail_address)} : ${result.address}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%s : %.7f, %.7f",
                                stringResource(R.string.search_detail_coordinates),
                                result.latitude,
                                result.longitude
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlayMock(result) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_result_play_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.action_play_mock),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_play_mock),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MapQuickControls(
    showMapControls: Boolean,
    onOpenSearch: () -> Unit,
    onToggleMapType: () -> Unit,
    onCenterBlueDot: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.End
    ) {
        MapControlCircleButton(
            icon = Icons.Filled.Search,
            contentDescription = stringResource(R.string.cd_search_location),
            onClick = onOpenSearch,
            testTag = "map_search_button"
        )
        if (showMapControls) {
            MapControlCircleButton(
                icon = Icons.Filled.Layers,
                contentDescription = stringResource(R.string.cd_map_layer),
                onClick = onToggleMapType,
                testTag = "map_layer_button"
            )
            MapControlCircleButton(
                icon = Icons.Filled.MyLocation,
                contentDescription = stringResource(R.string.cd_my_location),
                onClick = onCenterBlueDot,
                testTag = "map_center_blue_dot_button"
            )
        }
    }
}

@Composable
private fun MapControlCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        tonalElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun RaisedCenterOnOffPill(
    isActive: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(),
        label = "raisedSwitchAccent"
    )
    val switchCd = stringResource(R.string.cd_main_switch)
    val statusIconCd = stringResource(R.string.cd_status_icon)

    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable { onCheckedChange(!isActive) },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 10.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(
            width = if (isActive) 2.dp else 1.2.dp,
            color = if (isActive) {
                accentColor.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = if (isActive) {
                    accentColor.copy(alpha = 0.22f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isActive) Icons.Filled.GpsFixed else Icons.Filled.LocationOff,
                        contentDescription = statusIconCd,
                        tint = if (isActive) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Text(
                text = stringResource(
                    if (isActive) R.string.switch_short_on else R.string.switch_short_off
                ),
                style = MaterialTheme.typography.titleMedium,
                color = if (isActive) accentColor else MaterialTheme.colorScheme.onSurface
            )

            Switch(
                checked = isActive,
                onCheckedChange = onCheckedChange,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("mock_bypass_switch")
                    .semantics { contentDescription = switchCd },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
        }
    }
}

@Composable
fun FeatureIconDock(
    selectedFeature: MockFeatureTab?,
    safeModeEnabled: Boolean,
    privacyHideRealLocation: Boolean,
    needsDeviceSetup: Boolean,
    onSelectFeature: (MockFeatureTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 540.dp),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FeatureDockItem(
                icon = Icons.Filled.SatelliteAlt,
                label = stringResource(R.string.feature_coordinates),
                selected = selectedFeature == MockFeatureTab.COORDINATES,
                badgeColor = null,
                testTag = "feature_icon_coordinates",
                onClick = { onSelectFeature(MockFeatureTab.COORDINATES) },
                modifier = Modifier.weight(1f)
            )
            FeatureDockItem(
                icon = if (safeModeEnabled) Icons.Filled.VerifiedUser else Icons.Filled.Shield,
                label = stringResource(R.string.feature_safe_mode),
                selected = selectedFeature == MockFeatureTab.SAFE_MODE,
                badgeColor = if (safeModeEnabled) MaterialTheme.colorScheme.secondary else null,
                iconTintOverride = if (safeModeEnabled) MaterialTheme.colorScheme.secondary else null,
                testTag = "feature_icon_safe_mode",
                onClick = { onSelectFeature(MockFeatureTab.SAFE_MODE) },
                modifier = Modifier.weight(1f)
            )
            FeatureDockItem(
                icon = if (privacyHideRealLocation) Icons.Filled.VisibilityOff else Icons.Filled.PrivacyTip,
                label = stringResource(R.string.feature_privacy),
                selected = selectedFeature == MockFeatureTab.PRIVACY,
                badgeColor = if (privacyHideRealLocation) MaterialTheme.colorScheme.secondary else null,
                iconTintOverride = if (privacyHideRealLocation) MaterialTheme.colorScheme.secondary else null,
                testTag = "feature_icon_privacy",
                onClick = { onSelectFeature(MockFeatureTab.PRIVACY) },
                modifier = Modifier.weight(1f)
            )
            FeatureDockItem(
                icon = Icons.Outlined.DeveloperMode,
                label = stringResource(R.string.feature_device),
                selected = selectedFeature == MockFeatureTab.DEVICE,
                badgeColor = if (needsDeviceSetup) MaterialTheme.colorScheme.tertiary else null,
                testTag = "feature_icon_environment",
                onClick = { onSelectFeature(MockFeatureTab.DEVICE) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FeatureDockItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badgeColor: Color?,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTintOverride: Color? = null
) {
    val activeBg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        Color.Transparent
    }
    val tint = iconTintOverride ?: if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(activeBg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp)
            )
            if (badgeColor != null) {
                Canvas(modifier = Modifier.size(8.dp)) {
                    drawCircle(color = badgeColor)
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SafeModeCard(
    isMockActive: Boolean,
    safeModeEnabled: Boolean,
    randomCoordinatesEnabled: Boolean,
    safeAccuracyInput: String,
    safeBearingInput: String,
    safeAltitudeInput: String,
    safeRefreshInput: String,
    onSafeAccuracyChange: (String) -> Unit,
    onSafeBearingChange: (String) -> Unit,
    onSafeAltitudeChange: (String) -> Unit,
    onSafeRefreshChange: (String) -> Unit,
    onSafeFieldFocusChange: (String, Boolean) -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onToggleRandomCoordinates: (Boolean) -> Unit
) {
    val engineActiveNow = safeModeEnabled && isMockActive
    val accent = if (engineActiveNow) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("safe_mode_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (engineActiveNow) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (engineActiveNow) Icons.Filled.VerifiedUser else Icons.Filled.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.safe_mode_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                if (engineActiveNow) R.string.safe_mode_status_on else R.string.safe_mode_status_off
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = accent
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SafeDecimalInputField(
                    label = stringResource(R.string.safe_mode_accuracy_label),
                    unit = "m",
                    value = safeAccuracyInput,
                    onValueChange = onSafeAccuracyChange,
                    onFocusChange = { focused -> onSafeFieldFocusChange("accuracy", focused) },
                    testTag = "safe_accuracy_input",
                    modifier = Modifier.weight(1f)
                )
                SafeDecimalInputField(
                    label = stringResource(R.string.safe_mode_bearing_label),
                    unit = "°",
                    value = safeBearingInput,
                    onValueChange = onSafeBearingChange,
                    onFocusChange = { focused -> onSafeFieldFocusChange("bearing", focused) },
                    testTag = "safe_bearing_input",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SafeDecimalInputField(
                    label = stringResource(R.string.safe_mode_altitude_label),
                    unit = "m",
                    value = safeAltitudeInput,
                    onValueChange = onSafeAltitudeChange,
                    onFocusChange = { focused -> onSafeFieldFocusChange("altitude", focused) },
                    testTag = "safe_altitude_input",
                    modifier = Modifier.weight(1f)
                )
                SafeDecimalInputField(
                    label = stringResource(R.string.safe_mode_refresh_label),
                    unit = "ms",
                    value = safeRefreshInput,
                    onValueChange = onSafeRefreshChange,
                    onFocusChange = { focused -> onSafeFieldFocusChange("refresh", focused) },
                    testTag = "safe_refresh_input",
                    imeAction = ImeAction.Done,
                    modifier = Modifier.weight(1f)
                )
            }

            SafeModeSwitchRow(
                enabled = safeModeEnabled,
                onToggle = onToggleSafeMode
            )

            RandomCoordinatesSwitchRow(
                enabled = randomCoordinatesEnabled,
                onToggle = onToggleRandomCoordinates
            )
        }
    }
}

@Composable
private fun SafeDecimalInputField(
    label: String,
    unit: String,
    value: String,
    onValueChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text("$label ($unit)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text(stringResource(R.string.safe_mode_auto_placeholder)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = imeAction
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .onFocusChanged { focusState -> onFocusChange(focusState.isFocused) }
            .testTag(testTag)
    )
}

@Composable
fun SafeModeSwitchRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.safe_mode_switch_label)
    val accent = if (enabled) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle(!enabled) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (enabled) Icons.Filled.VerifiedUser else Icons.Filled.Shield,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("safe_mode_switch")
                    .semantics { contentDescription = label },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
        }
    }
}

@Composable
fun RandomCoordinatesSwitchRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.random_coordinates_label)
    val accent = if (enabled) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle(!enabled) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("random_coordinates_switch")
                    .semantics { contentDescription = label },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
        }
    }
}

@Composable
private fun SafeMetricTile(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun PrivacyShieldCard(
    privacyHideRealLocation: Boolean,
    isMockActive: Boolean,
    onTogglePrivacyHideReal: (Boolean) -> Unit,
    onWipeTraces: () -> Unit
) {
    val hiddenNow = privacyHideRealLocation || isMockActive
    val accent = if (hiddenNow) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("privacy_shield_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (hiddenNow) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hiddenNow) Icons.Filled.VisibilityOff else Icons.Filled.PrivacyTip,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.privacy_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            if (hiddenNow) R.string.privacy_status_on else R.string.privacy_status_off
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = accent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SafeMetricTile(
                    label = stringResource(R.string.privacy_row_real_gps),
                    value = stringResource(
                        if (hiddenNow) R.string.privacy_val_hidden else R.string.privacy_val_normal
                    ),
                    highlight = hiddenNow,
                    modifier = Modifier.weight(1f)
                )
                SafeMetricTile(
                    label = stringResource(R.string.privacy_row_blue_dot),
                    value = stringResource(
                        if (privacyHideRealLocation && !isMockActive) R.string.privacy_val_blocked
                        else if (isMockActive) R.string.privacy_val_hidden
                        else R.string.privacy_val_normal
                    ),
                    highlight = hiddenNow,
                    modifier = Modifier.weight(1f)
                )
            }

            SafeMetricTile(
                label = stringResource(R.string.privacy_row_providers),
                value = stringResource(R.string.privacy_val_locked),
                highlight = isMockActive,
                modifier = Modifier.fillMaxWidth()
            )

            FilledTonalButton(
                onClick = { onTogglePrivacyHideReal(!privacyHideRealLocation) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_toggle_button"),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (privacyHideRealLocation) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                    },
                    contentColor = if (privacyHideRealLocation) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
            ) {
                Icon(
                    imageVector = if (privacyHideRealLocation) Icons.Filled.Lock else Icons.Filled.VisibilityOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (privacyHideRealLocation) R.string.privacy_disable else R.string.privacy_enable
                    )
                )
            }

            FilledTonalButton(
                onClick = onWipeTraces,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_wipe_traces_button"),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.privacy_wipe_traces))
            }
        }
    }
}

@Composable
fun MapsKeyNoticeBanner(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("maps_api_key_notice_banner"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.VpnKey,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.map_api_key_missing_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
fun InteractiveCartographicFallbackMap(
    targetLat: Double,
    targetLng: Double,
    isActive: Boolean,
    onCoordinateTap: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
    selectedPinLat: Double? = null,
    selectedPinLng: Double? = null
) {
    val bgTop = MaterialTheme.colorScheme.background
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val accentColor = if (isActive) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val pinColor = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgTop)
            .pointerInput(targetLat, targetLng) {
                detectTapGestures { offset ->
                    val dxNorm = (offset.x - size.width / 2f) / size.width.coerceAtLeast(1).toFloat()
                    val dyNorm = (size.height / 2f - offset.y) / size.height.coerceAtLeast(1).toFloat()
                    val newLat = (targetLat + dyNorm * 0.02).coerceIn(-89.9999999, 89.9999999)
                    val newLng = (targetLng + dxNorm * 0.02).coerceIn(-179.9999999, 179.9999999)
                    onCoordinateTap(newLat, newLng)
                }
            }
            .testTag("fallback_cartographic_map")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 64.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
            }

            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.42f
            listOf(0.25f, 0.55f, 0.85f).forEach { factor ->
                drawCircle(
                    color = accentColor.copy(alpha = 0.22f),
                    radius = maxR * factor,
                    center = center,
                    style = Stroke(width = 2f)
                )
            }
            drawCircle(
                color = accentColor.copy(alpha = 0.14f),
                radius = maxR * 0.25f,
                center = center
            )
            drawCircle(
                color = accentColor,
                radius = 9.dp.toPx(),
                center = center
            )
            drawCircle(
                color = bgTop,
                radius = 3.5.dp.toPx(),
                center = center
            )

            if (selectedPinLat != null && selectedPinLng != null) {
                val dxNorm = ((selectedPinLng - targetLng) / 0.02).toFloat().coerceIn(-0.46f, 0.46f)
                val dyNorm = ((selectedPinLat - targetLat) / 0.02).toFloat().coerceIn(-0.46f, 0.46f)
                val pinCenter = Offset(
                    x = size.width / 2f + dxNorm * size.width,
                    y = size.height / 2f - dyNorm * size.height
                )
                drawCircle(
                    color = pinColor.copy(alpha = 0.22f),
                    radius = 14.dp.toPx(),
                    center = pinCenter
                )
                drawCircle(
                    color = pinColor,
                    radius = 7.dp.toPx(),
                    center = pinCenter
                )
            }
        }
    }
}
