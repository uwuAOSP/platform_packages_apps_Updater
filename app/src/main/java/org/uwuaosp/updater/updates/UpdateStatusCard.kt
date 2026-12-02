/*
 * SPDX-FileCopyrightText: The uwuAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.updater.updates

import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.uwuaosp.compose.widget.ui.SettingsStatusCard
import org.uwuaosp.compose.widget.ui.SettingsStatusCardProgress
import org.uwuaosp.compose.widget.ui.StatusCardAction
import org.uwuaosp.compose.widget.ui.StatusCardIconAction
import org.uwuaosp.compose.widget.ui.StatusCardLevel
import org.uwuaosp.compose.widget.ui.StatusCardDefaults
import org.uwuaosp.updater.R
import org.uwuaosp.updater.UpdaterApplication
import org.uwuaosp.updater.UpdatesScaffoldActivity
import org.uwuaosp.updater.controller.UpdaterController
import org.uwuaosp.updater.data.Update
import org.uwuaosp.updater.data.OfficialRelease
import org.uwuaosp.updater.deviceinfo.DeviceInfoUtils
import org.uwuaosp.updater.updates.action.AlertDialogState
import org.uwuaosp.updater.updates.action.UpdateAction
import org.uwuaosp.updater.updates.action.UpdateActionHandler
import org.uwuaosp.updater.updates.action.UpdateActionType
import org.uwuaosp.updater.updates.state.ProgressState
import org.uwuaosp.updater.updates.state.UpdateItemStateMapper
import org.uwuaosp.updater.updates.state.UpdateOperationPhase
import org.uwuaosp.updater.updates.state.UpdateOperationState
import org.uwuaosp.updater.updatescheck.UpdatesCheckModel
import org.uwuaosp.updater.updatescheck.UpdatesCheckState
import org.uwuaosp.updater.updatescheck.rememberUpdatesCheckUiState
import com.android.settingslib.widget.theme.R as ThemeR
import com.google.android.material.R as MaterialR

/** Adapts the existing controller and action handler; the SDK only renders supplied content. */
@Composable
internal fun UpdateStatusCard(
    model: UpdatesCheckModel,
    updates: List<Update>,
    updaterController: UpdaterController?,
    controllerStateVersion: Int,
    selectedUpdateId: String?,
    onSelectUpdate: (String) -> Unit,
    showDialog: (AlertDialogState) -> Unit,
    onControllerStateChanged: () -> Unit,
    onRefreshClick: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as UpdatesScaffoldActivity
    val application = context.applicationContext as UpdaterApplication
    val networkState by application.networkMonitor.networkState.collectAsState(
        initial = application.networkMonitor.currentNetworkState,
    )
    val streamEnabled by application.userPreferencesRepository.streamUpdatesFlow.collectAsState(
        initial = true,
    )
    val localUpdate = updates.firstOrNull { it.downloadId == Update.LOCAL_ID }
    val candidates = remember(updates, updaterController, controllerStateVersion) {
        val visibleUpdates = localUpdate?.let { listOf(it) } ?: updates
        visibleUpdates.mapNotNull { updaterController?.getUpdate(it.downloadId) }
    }
    // An active installation/download must not be hidden by browsing another build.
    val active = candidates.firstOrNull {
        val operation = UpdateOperationState.from(updaterController!!, it)
        operation.isInstalling || operation.isDownloading || operation.isVerifying ||
            operation.phase == UpdateOperationPhase.WAITING_FOR_REBOOT
    }
    val update = active ?: candidates.firstOrNull { it.downloadId == selectedUpdateId }
        ?: candidates.firstOrNull {
            UpdateOperationState.from(updaterController!!, it).isDownloadPaused
        }
        ?: candidates.firstOrNull()
    val otherUpdates = candidates.filter { it.downloadId != update?.downloadId }
    val operation = update?.let { UpdateOperationState.from(updaterController!!, it) }
    val item = update?.let {
        UpdateItemStateMapper(context, updaterController!!, streamEnabled).map(it, networkState)
    }
    val phase = operation?.phase
    val handler = remember(updaterController) {
        updaterController?.let {
            UpdateActionHandler(
                activity = activity, updaterController = it,
                exportUpdate = { exported -> activity.exportUpdate(exported) },
                showDialog = showDialog,
            )
        }
    }
    val perform: (UpdateAction) -> Unit = { action ->
        update?.let { handler?.perform(action, it) }
        onControllerStateChanged()
    }
    val check = rememberUpdatesCheckUiState(model.state).displayedState
    val showCheckStatus = localUpdate == null && active == null &&
        operation?.isDownloadPaused != true
    val checking = showCheckStatus && check == UpdatesCheckState.Checking
    val checkFailed = showCheckStatus &&
        (check == UpdatesCheckState.Error || check == UpdatesCheckState.NoInternet)
    val installing = operation?.isInstalling == true || operation?.isVerifying == true
    val officialRelease = model.officialRelease
    val websiteNewer = officialRelease?.relation == OfficialRelease.Relation.NEWER
    val titleRes = when {
        checking -> R.string.checking_for_updates
        checkFailed -> R.string.status_check_error_title
        installing -> R.string.status_installing_title
        phase == UpdateOperationPhase.WAITING_FOR_REBOOT -> R.string.status_reboot_title
        phase == UpdateOperationPhase.VERIFICATION_FAILED -> R.string.status_package_error_title
        phase == UpdateOperationPhase.INSTALLATION_FAILED -> R.string.installing_update_error
        phase == UpdateOperationPhase.DOWNLOADING -> R.string.status_downloading_title
        phase == UpdateOperationPhase.DOWNLOAD_PAUSED -> R.string.download_paused_notification
        phase == UpdateOperationPhase.DOWNLOAD_ERROR -> R.string.download_paused_error_notification
        phase == UpdateOperationPhase.VERIFIED -> R.string.status_ready_title
        operation?.canInstall == false -> R.string.status_blocked_title
        update != null -> R.string.status_available_title
        websiteNewer -> R.string.status_website_newer_title
        officialRelease?.relation == OfficialRelease.Relation.OLDER -> R.string.status_website_older_title
        officialRelease?.relation == OfficialRelease.Relation.CURRENT -> R.string.status_current_title
        else -> R.string.status_not_checked_title
    }
    val failed = checkFailed || phase in setOf(
        UpdateOperationPhase.VERIFICATION_FAILED, UpdateOperationPhase.INSTALLATION_FAILED,
        UpdateOperationPhase.DOWNLOAD_ERROR,
    )
    val ready = phase == UpdateOperationPhase.VERIFIED && !checking && !checkFailed
    val loading = checking || installing
    val iconRes = when {
        failed -> R.drawable.status_update_error
        phase == UpdateOperationPhase.WAITING_FOR_REBOOT -> R.drawable.status_update_reboot
        update != null || websiteNewer -> R.drawable.status_update_pending
        else -> R.drawable.status_update_current
    }
    val primary = item?.actions?.primary
    val cancelAction = item?.actions?.secondary?.takeIf {
        it.enabled && (
            (operation?.isDownloadPaused == true && it.type == UpdateActionType.CANCEL_DOWNLOAD) ||
                (phase == UpdateOperationPhase.INSTALLATION_SUSPENDED &&
                    it.type == UpdateActionType.CANCEL_INSTALL)
            )
    }
    val actionLabel = when {
        checking -> stringResource(R.string.checking_for_updates)
        checkFailed -> stringResource(R.string.status_retry_action)
        installing && primary?.enabled != true -> stringResource(R.string.status_installing_action)
        else -> primary?.let { action ->
            val label = when (action.type) {
                UpdateActionType.START_DOWNLOAD -> R.string.status_download_action
                UpdateActionType.PAUSE_DOWNLOAD -> R.string.status_pause_download_action
                UpdateActionType.RESUME_DOWNLOAD -> R.string.status_resume_download_action
                UpdateActionType.START_INSTALL ->
                    if (update?.downloadId == Update.LOCAL_ID) R.string.status_install_local_action
                    else R.string.status_install_action
                UpdateActionType.PAUSE_INSTALL -> R.string.status_pause_install_action
                UpdateActionType.RESUME_INSTALL -> R.string.status_resume_install_action
                else -> null
            }
            label?.let { context.getString(it) } ?: action.type.title(context)
        } ?: stringResource(
            if (localUpdate == null) R.string.status_check_action
            else R.string.status_install_local_action,
        )
    }
    val summary = when {
        checking -> null
        checkFailed -> stringResource(
            if (check == UpdatesCheckState.NoInternet) R.string.check_your_internet_connection
            else R.string.status_connection_error,
        )
        phase == UpdateOperationPhase.VERIFICATION_FAILED ->
            stringResource(R.string.status_package_error_summary)
        update != null -> listOfNotNull(
            update.version.takeIf { it.isNotBlank() }?.let {
                context.getString(R.string.status_version, it)
            },
            item?.fileSize,
        ).joinToString(" · ")
        websiteNewer -> stringResource(
            R.string.status_website_newer_summary, officialRelease!!.version,
        )
        officialRelease?.relation == OfficialRelease.Relation.OLDER -> stringResource(
            R.string.status_website_older_summary, officialRelease.version,
        )
        else -> DeviceInfoUtils.buildVersion.takeIf { it.isNotBlank() }?.let {
            stringResource(R.string.status_version, it)
        }
    }
    val progressState = item?.progress
    val progressContent: (@Composable () -> Unit)? =
        if (!checking && !checkFailed && progressState != null) {
            {
                when (val progress = progressState) {
                    is ProgressState.Determinate -> {
                        val percentage = "${progress.percent.toInt()}%"
                        val details = if (operation?.isDownloading == true ||
                            operation?.isDownloadPaused == true
                        ) {
                            val base = "$percentage · ${progress.downloadedSize}"
                            val speed = update?.speed ?: 0L
                            if (speed > 0) {
                                context.getString(
                                    R.string.status_download_speed, base,
                                    Formatter.formatShortFileSize(context, speed),
                                )
                            } else base
                        } else percentage
                        SettingsStatusCardProgress(
                            progress = { progress.percent / 100f }, text = details,
                            paused = operation?.isDownloadPaused == true ||
                                phase == UpdateOperationPhase.INSTALLATION_SUSPENDED,
                        )
                    }
                    ProgressState.Indeterminate -> LinearProgressIndicator(
                        Modifier.fillMaxWidth(),
                    )
                    null -> Unit
                }
            }
        } else null
    val level = when {
        loading -> StatusCardLevel.Default
        failed -> StatusCardLevel.Warning
        ready || phase == UpdateOperationPhase.WAITING_FOR_REBOOT -> StatusCardLevel.Positive
        phase == UpdateOperationPhase.IDLE || websiteNewer -> StatusCardLevel.Warning
        update == null && officialRelease != null -> StatusCardLevel.Positive
        else -> StatusCardLevel.Default
    }
    val baseColors = StatusCardDefaults.colors(level)
    // Use the stash's original SettingsLib tokens, independent of progress visibility.
    val colors = baseColors.copy(
        container = colorResource(ThemeR.color.settingslib_materialColorSurfaceBright),
        title = colorResource(ThemeR.color.settingslib_text_color_primary),
        summary = colorResource(ThemeR.color.settingslib_text_color_secondary),
        icon = if (level == StatusCardLevel.Default) {
            colorResource(ThemeR.color.settingslib_materialColorPrimary)
        } else baseColors.icon,
        iconContainer = if (level == StatusCardLevel.Default) {
            colorResource(ThemeR.color.settingslib_materialColorSurfaceContainerHigh)
        } else baseColors.iconContainer,
        actionContainer = colorResource(ThemeR.color.settingslib_materialColorPrimary),
        actionContent = colorResource(ThemeR.color.settingslib_expressive_color_button_filled_text_icon),
    )
    SettingsStatusCard(
        title = stringResource(titleRes),
        icon = if (ready) rememberVectorPainter(Icons.AutoMirrored.Outlined.PlaylistAddCheck)
        else painterResource(iconRes),
        summary = summary,
        level = level,
        colors = colors,
        loading = loading,
        iconKey = if (checking || checkFailed) check else Pair(update?.downloadId, phase),
        iconSize = if (failed) 40.dp else 48.dp,
        iconContentScale = if (ready) ContentScale.Fit else ContentScale.Inside,
        animateIcon = !ready,
        action = StatusCardAction(
            label = actionLabel,
            enabled = !checking && if (checkFailed || primary == null) {
                model.canCheckForUpdates
            } else primary.enabled,
            onClick = {
                if (checkFailed || primary == null) onRefreshClick() else perform(primary)
            },
        ),
        leadingAction = if (cancelAction != null && !checking && !checkFailed) {
            val dark = isSystemInDarkTheme()
            StatusCardIconAction(
                icon = Icons.Outlined.Delete,
                contentDescription = stringResource(
                    if (cancelAction.type == UpdateActionType.CANCEL_DOWNLOAD) {
                        R.string.status_cancel_download_action
                    } else R.string.status_cancel_install_action,
                ),
                containerColor = if (dark) {
                    colorResource(MaterialR.color.m3_ref_palette_red80).copy(alpha = 0.12f)
                } else colorResource(MaterialR.color.m3_ref_palette_red95),
                contentColor = colorResource(
                    if (dark) MaterialR.color.m3_ref_palette_red80
                    else MaterialR.color.m3_ref_palette_red40,
                ),
                onClick = { perform(cancelAction) },
            )
        } else null,
        progressContent = progressContent,
    )
    // Keep existing destructive/export/secondary actions, without retaining the old homepage.
    Row {
        if (!checking && !checkFailed) {
            item?.actions?.secondary?.takeUnless {
                it.type == UpdateActionType.CANCEL_DOWNLOAD || it.type == UpdateActionType.CANCEL_INSTALL
            }?.let { secondary ->
                TextButton(onClick = { perform(secondary) }, enabled = secondary.enabled) {
                    Text(secondary.type.title(context))
                }
            }
        }
        var expanded by remember { mutableStateOf(false) }
        if (otherUpdates.isNotEmpty() || item?.actions?.overflow?.isNotEmpty() == true) {
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Outlined.MoreVert, stringResource(R.string.status_more_actions))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    item?.actions?.overflow?.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.type.title(context)) },
                            enabled = action.enabled,
                            onClick = { expanded = false; perform(action) },
                        )
                    }
                    otherUpdates.forEach { candidate ->
                        DropdownMenuItem(
                            text = { Text(candidate.name.ifBlank { candidate.version }) },
                            enabled = active == null,
                            onClick = {
                                onSelectUpdate(candidate.downloadId)
                                expanded = false
                            },
                        )
                    }
                }
            }
        }
    }
}
