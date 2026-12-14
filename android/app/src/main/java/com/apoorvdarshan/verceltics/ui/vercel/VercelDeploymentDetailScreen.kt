package com.apoorvdarshan.verceltics.ui.vercel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.verceltics.R
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.verceltics.ui.VercelDeploymentDetailUiState
import com.apoorvdarshan.verceltics.ui.VercelDeploymentEventUi
import com.apoorvdarshan.verceltics.ui.VercelDeploymentUi
import com.apoorvdarshan.verceltics.ui.VercelProjectUi
import com.apoorvdarshan.verceltics.ui.components.AppPullToRefresh
import com.apoorvdarshan.verceltics.ui.components.AppToolbar
import com.apoorvdarshan.verceltics.ui.components.AppToolbarAction
import com.apoorvdarshan.verceltics.ui.components.OffsetPanel
import com.apoorvdarshan.verceltics.ui.components.ThemedActionTone
import com.apoorvdarshan.verceltics.ui.components.ThemedAlertDialog
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Maximum build events rendered, matching iOS. */
const val VERCEL_MAX_RENDERED_EVENTS: Int = 80

/**
 * One deployment (iOS `DeploymentDetailView`): status, Open and Inspect links, details, and the
 * newest build events with a retry banner when a refresh fails over cached events.
 *
 * Pull down to reload the events (iOS `.refreshable`). Regular-width windows center the page at
 * 920dp and put the details beside the events when both columns fit; phones stack them.
 */
private enum class DeploymentPendingAction {
    REDEPLOY,
    CANCEL,
    DELETE,
}

private fun isCancellableVercelDeployment(state: String): Boolean =
    state.uppercase(Locale.ROOT) in setOf("BUILDING", "INITIALIZING", "QUEUED")

@Composable
fun VercelDeploymentDetailScreen(
    project: VercelProjectUi,
    deployment: VercelDeploymentUi,
    state: VercelDeploymentDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRedeploy: (() -> Unit)? = null,
    onCancelDeployment: (() -> Unit)? = null,
    onDeleteDeployment: (() -> Unit)? = null,
) {
    var pendingAction by remember(deployment.id) { mutableStateOf<DeploymentPendingAction?>(null) }
    val haptic = LocalHapticFeedback.current
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("workspace.hosting.deployment"),
    ) {
        AppToolbar(
            title = stringResource(R.string.deployment_title),
            leading = {
                AppToolbarAction(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onBack()
                    },
                    testTag = "workspace.hosting.deployment.back",
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to ${project.name} analytics")
                }
            },
            trailing = {
                AppToolbarAction(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onRefresh()
                    },
                    enabled = !state.isLoading,
                    testTag = "workspace.hosting.deployment.refresh",
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics {
                                contentDescription = if (state.isLoading) "Refreshing build events" else "Refresh build events"
                                if (state.isLoading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                        }
                    }
                }
            },
        )
        AppPullToRefresh(
            isRefreshing = state.isLoading,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            testTag = "workspace.hosting.deployment.pullToRefresh",
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val metrics = VercelLayout.page(
                    availableWidthDp = maxWidth.value,
                    windowWidthDp = vercelWindowWidthDp(),
                    compactPaddingDp = 18f,
                    maxContentWidthDp = VercelLayout.DETAIL_MAX_WIDTH_DP,
                )
                val twoColumns = VercelLayout.deploymentUsesTwoColumns(metrics)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("workspace.hosting.deployment.list")
                        .semantics { stateDescription = if (twoColumns) "Two columns" else "One column" },
                    contentPadding = PaddingValues(
                        start = metrics.horizontalPadding,
                        top = 6.dp,
                        end = metrics.horizontalPadding,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "header") {
                        DeploymentHeader(
                            project = project,
                            deployment = deployment,
                            state = state,
                            onOpenUrl = onOpenUrl,
                            onRequestRedeploy = onRedeploy?.let { { pendingAction = DeploymentPendingAction.REDEPLOY } },
                            onRequestCancel = onCancelDeployment
                                ?.takeIf { isCancellableVercelDeployment(deployment.state) }
                                ?.let { { pendingAction = DeploymentPendingAction.CANCEL } },
                            onRequestDelete = onDeleteDeployment?.let { { pendingAction = DeploymentPendingAction.DELETE } },
                        )
                    }
                    if (twoColumns) {
                        // iOS regular width: a fixed details column beside the build events.
                        item(key = "columns") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("workspace.hosting.deployment.columns"),
                                horizontalArrangement = Arrangement.spacedBy(VercelLayout.PANEL_SPACING_DP.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                DeploymentDetails(
                                    deployment = deployment,
                                    modifier = Modifier.width(VercelLayout.DEPLOYMENT_DETAILS_WIDTH_DP.dp),
                                )
                                DeploymentEvents(
                                    state = state,
                                    timeFormat = timeFormat,
                                    onRefresh = onRefresh,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        item(key = "details") { DeploymentDetails(deployment) }
                        item(key = "events-header") {
                            DeploymentEvents(state = state, timeFormat = timeFormat, onRefresh = onRefresh)
                        }
                    }
                }
            }
        }
    }

    pendingAction?.let { action ->
        val (title, message, confirmText, confirmTone) = when (action) {
            DeploymentPendingAction.REDEPLOY -> Quadruple(
                stringResource(R.string.deployment_confirm_redeploy_title, project.name),
                stringResource(R.string.deployment_confirm_redeploy_message),
                stringResource(R.string.deployment_confirm_redeploy_action),
                ThemedActionTone.PRIMARY,
            )
            DeploymentPendingAction.CANCEL -> Quadruple(
                stringResource(R.string.deployment_confirm_cancel_title),
                stringResource(R.string.deployment_confirm_cancel_message),
                stringResource(R.string.deployment_confirm_cancel_action),
                ThemedActionTone.DESTRUCTIVE,
            )
            DeploymentPendingAction.DELETE -> Quadruple(
                stringResource(R.string.deployment_confirm_delete_title),
                stringResource(R.string.deployment_confirm_delete_message),
                stringResource(R.string.deployment_confirm_delete_action),
                ThemedActionTone.DESTRUCTIVE,
            )
        }
        ThemedAlertDialog(
            onDismissRequest = { pendingAction = null },
            title = title,
            message = message,
            confirmText = confirmText,
            confirmTone = confirmTone,
            dismissText = stringResource(R.string.deployment_keep),
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                pendingAction = null
                when (action) {
                    DeploymentPendingAction.REDEPLOY -> onRedeploy?.invoke()
                    DeploymentPendingAction.CANCEL -> onCancelDeployment?.invoke()
                    DeploymentPendingAction.DELETE -> onDeleteDeployment?.invoke()
                }
            },
        )
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun DeploymentEvents(
    state: VercelDeploymentDetailUiState,
    timeFormat: DateFormat,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VercelInfoPanel(
        title = stringResource(R.string.deployment_build_events),
        icon = Icons.Rounded.Terminal,
        modifier = modifier,
        testTag = "workspace.hosting.deployment.events",
    ) {
        when {
            state.isLoading && !state.hasLoaded -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.deployment_loading_events),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.error != null && !state.hasLoaded -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 28.dp)
                    .testTag("workspace.hosting.deployment.events.error"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = vercelWarningColor())
                Text(
                    state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                if (state.error != null) {
                    VercelFeedbackBanner(
                        title = stringResource(R.string.deployment_event_refresh_failed),
                        message = "${state.error} Showing the last successful result.",
                        tint = vercelWarningColor(),
                        actionTitle = stringResource(R.string.deployment_retry),
                        onAction = onRefresh,
                        modifier = Modifier.padding(12.dp),
                        testTag = "workspace.hosting.deployment.events.retry",
                    )
                }
                if (state.events.isEmpty()) {
                    Text(
                        stringResource(R.string.deployment_no_events),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 30.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    state.events.take(VERCEL_MAX_RENDERED_EVENTS).forEach { event ->
                        DeploymentEventRow(event, timeFormat.format(Date(event.createdAtMillis)))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeploymentHeader(
    project: VercelProjectUi,
    deployment: VercelDeploymentUi,
    state: VercelDeploymentDetailUiState,
    onOpenUrl: (String) -> Unit,
    onRequestRedeploy: (() -> Unit)?,
    onRequestCancel: (() -> Unit)?,
    onRequestDelete: (() -> Unit)?,
) {
    OffsetPanel(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        testTag = "workspace.hosting.deployment.header",
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                VercelProjectIcon(domain = project.primaryDomain, name = project.name)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        project.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        deployment.url ?: project.primaryDomain ?: "Deployment",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                VercelStatusBadge(
                    text = capitalizedVercelState(deployment.state),
                    tone = vercelStatusTone(deployment.state),
                )
            }
            val openUrl = vercelWebsiteUrl(deployment.url)
            val inspectUrl = vercelInspectorUrl(deployment.inspectorUrl)
            if (openUrl != null || inspectUrl != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    openUrl?.let {
                        DeploymentLinkButton(stringResource(R.string.deployment_open), Icons.AutoMirrored.Rounded.OpenInNew, "workspace.hosting.deployment.open") {
                            onOpenUrl(it)
                        }
                    }
                    inspectUrl?.let {
                        DeploymentLinkButton(stringResource(R.string.deployment_inspect), Icons.Rounded.Search, "workspace.hosting.deployment.inspect") {
                            onOpenUrl(it)
                        }
                    }
                }
            }
            if (onRequestRedeploy != null || onRequestCancel != null || onRequestDelete != null) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    onRequestRedeploy?.let { onClick ->
                        DeploymentActionButton(
                            title = stringResource(R.string.deployment_redeploy),
                            icon = Icons.Rounded.Refresh,
                            enabled = !state.isMutating,
                            tint = MaterialTheme.colorScheme.onSurface,
                            testTag = "workspace.hosting.deployment.redeploy",
                            onClick = onClick,
                        )
                    }
                    onRequestCancel?.let { onClick ->
                        DeploymentActionButton(
                            title = stringResource(R.string.deployment_cancel),
                            icon = Icons.Rounded.Close,
                            enabled = !state.isMutating,
                            tint = vercelWarningColor(),
                            testTag = "workspace.hosting.deployment.cancel",
                            onClick = onClick,
                        )
                    }
                    onRequestDelete?.let { onClick ->
                        DeploymentActionButton(
                            title = stringResource(R.string.deployment_delete),
                            icon = Icons.Rounded.Delete,
                            enabled = !state.isMutating,
                            tint = MaterialTheme.colorScheme.error,
                            testTag = "workspace.hosting.deployment.delete",
                            onClick = onClick,
                        )
                    }
                }
            }
            state.actionError?.let { error ->
                VercelFeedbackBanner(
                    title = stringResource(R.string.deployment_action_failed),
                    message = error,
                    tint = MaterialTheme.colorScheme.error,
                    testTag = "workspace.hosting.deployment.actionError",
                )
            }
            state.actionMessage?.let { message ->
                VercelFeedbackBanner(
                    title = stringResource(R.string.deployment_action_done),
                    message = message,
                    icon = Icons.Rounded.CheckCircle,
                    tint = MaterialTheme.colorScheme.tertiary,
                    testTag = "workspace.hosting.deployment.actionSuccess",
                )
            }
        }
    }
}

@Composable
private fun DeploymentActionButton(
    title: String,
    icon: ImageVector,
    enabled: Boolean,
    tint: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        enabled = enabled,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .testTag(testTag),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = tint)
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
        }
    }
}

@Composable
private fun DeploymentLinkButton(title: String, icon: ImageVector, testTag: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        modifier = Modifier
            .heightIn(min = 44.dp)
            .testTag(testTag),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DeploymentDetails(deployment: VercelDeploymentUi, modifier: Modifier = Modifier) {
    VercelInfoPanel(
        title = stringResource(R.string.deployment_details),
        icon = Icons.Rounded.Inventory2,
        modifier = modifier,
        testTag = "workspace.hosting.deployment.details",
    ) {
        VercelDetailRow(Icons.Rounded.TrackChanges, stringResource(R.string.deployment_target), deployment.target)
        VercelDetailRow(
            Icons.Rounded.Schedule,
            stringResource(R.string.deployment_created),
            deployment.createdAtMillis?.let { vercelRelativeTime(it) } ?: stringResource(R.string.deployment_unknown),
        )
        deployment.creator?.let { VercelDetailRow(Icons.Rounded.Person, stringResource(R.string.deployment_creator), it) }
        deployment.repository?.let { VercelDetailRow(Icons.Rounded.Code, stringResource(R.string.deployment_repository), it) }
        deployment.branch?.let { VercelDetailRow(Icons.AutoMirrored.Rounded.CallSplit, stringResource(R.string.deployment_branch), it) }
        shortVercelSha(deployment.commitSha, length = 12)?.let { VercelDetailRow(Icons.Rounded.Numbers, stringResource(R.string.deployment_commit), it) }
        deployment.commitMessage?.let { VercelDetailRow(Icons.Rounded.ChatBubble, stringResource(R.string.deployment_message), it) }
    }
}

@Composable
private fun DeploymentEventRow(event: VercelDeploymentEventUi, time: String) {
    val color = vercelToneColor(vercelEventTone(event.type, event.statusCode))
    Box(Modifier.fillMaxWidth().testTag("workspace.hosting.deployment.event")) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            VercelStatusDot(color = color, size = 7.dp, modifier = Modifier.padding(top = 6.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        event.type.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                        maxLines = 1,
                    )
                    Text(
                        time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SelectionContainer {
                    Text(
                        event.message,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
