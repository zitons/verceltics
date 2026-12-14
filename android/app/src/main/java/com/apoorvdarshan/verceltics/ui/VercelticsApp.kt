package com.apoorvdarshan.verceltics.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apoorvdarshan.verceltics.R
import com.apoorvdarshan.verceltics.domain.IntegrationCatalog
import com.apoorvdarshan.verceltics.domain.Workspace
import com.apoorvdarshan.verceltics.ui.cloudflare.CloudflareConnectionCard
import com.apoorvdarshan.verceltics.ui.cloudflare.CloudflareConnectionStatus
import com.apoorvdarshan.verceltics.ui.cloudflare.CloudflareRoute
import com.apoorvdarshan.verceltics.ui.cloudflare.CloudflareViewModel
import com.apoorvdarshan.verceltics.ui.components.AdaptiveNavigationScaffold
import com.apoorvdarshan.verceltics.ui.components.AppNavigationDestination
import com.apoorvdarshan.verceltics.ui.onboarding.FirstConnectionFlow
import com.apoorvdarshan.verceltics.ui.onboarding.FirstLaunchExperienceStore
import com.apoorvdarshan.verceltics.ui.onboarding.FirstLaunchPresentation
import com.apoorvdarshan.verceltics.ui.onboarding.firstLaunchPresentation
import com.apoorvdarshan.verceltics.ui.screens.AboutScreen
import com.apoorvdarshan.verceltics.ui.screens.ProviderDetailScreen
import com.apoorvdarshan.verceltics.ui.screens.VercelWorkspaceScreen
import com.apoorvdarshan.verceltics.ui.screens.about.AboutAppearance
import com.apoorvdarshan.verceltics.ui.screens.about.AboutScreenAction
import com.apoorvdarshan.verceltics.ui.screens.about.AboutScreenState
import com.apoorvdarshan.verceltics.ui.screens.about.AboutUpdateState
import com.apoorvdarshan.verceltics.ui.screens.about.currentAndroidAppVersion
import com.apoorvdarshan.verceltics.ui.screens.about.showsUpdateBadge
import kotlinx.coroutines.delay

private const val UI_PREFERENCES = "verceltics.ui"
private const val LAST_PRIMARY_WORKSPACE = "lastPrimaryWorkspace"
private const val CLOUDFLARE_PROVIDER_ID = "cloudflare"

/** Upper bound on the first-launch loading screen if a saved connection is slow to restore. */
private const val RESTORE_WAIT_MILLIS = 2_500L

private enum class MainDestination(
    val id: String,
    val navigationDestination: AppNavigationDestination,
    val workspace: Workspace? = null,
) {
    HOSTING("hosting", AppNavigationDestination.HOSTING, Workspace.HOSTING),
    ABOUT("about", AppNavigationDestination.ABOUT),
    ;

    companion object {
        fun fromId(id: String?): MainDestination = when (id) {
            ABOUT.id -> ABOUT
            else -> HOSTING
        }

        fun fromNavigation(destination: AppNavigationDestination): MainDestination = when (destination) {
            AppNavigationDestination.ABOUT -> ABOUT
            else -> HOSTING
        }
    }
}

/**
 * Native Android app shell restricted to Vercel and Cloudflare workspaces plus About.
 *
 * When [firstLaunchExperience] is supplied and nothing is connected, the tabs are hidden and the
 * first-connection flow (one-time welcome, then the connect catalog) is shown instead, like iOS.
 * [onProjectsFirstLoaded] is forwarded from the Vercel workspace for the one-time rating prompt.
 */
@Composable
fun VercelticsApp(
    vercelConnectionViewModel: VercelConnectionViewModel,
    cloudflareViewModel: CloudflareViewModel,
    aboutState: AboutScreenState = defaultAboutScreenState(),
    onAboutAction: (AboutScreenAction) -> Unit = {},
    modifier: Modifier = Modifier,
    isSampleData: Boolean = false,
    onToggleSampleData: (() -> Unit)? = null,
    firstLaunchExperience: FirstLaunchExperienceStore? = null,
    onProjectsFirstLoaded: () -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(UI_PREFERENCES, Context.MODE_PRIVATE)
    }
    val restoredWorkspace = remember(preferences) {
        Workspace.entries.firstOrNull {
            it.id == preferences.getString(LAST_PRIMARY_WORKSPACE, Workspace.HOSTING.id)
        } ?: Workspace.HOSTING
    }
    var destinationId by rememberSaveable {
        mutableStateOf(MainDestination.HOSTING.id)
    }
    var lastWorkspaceId by rememberSaveable { mutableStateOf(restoredWorkspace.id) }
    var providerId by rememberSaveable { mutableStateOf<String?>(null) }
    var hostingSearchRequestId by rememberSaveable { mutableIntStateOf(0) }
    var cloudflareSearchRequestId by rememberSaveable { mutableIntStateOf(0) }
    var hostingRefreshRequestId by rememberSaveable { mutableIntStateOf(0) }
    var restoreWaitExpired by remember { mutableStateOf(false) }
    val connectionState by vercelConnectionViewModel.uiState.collectAsStateWithLifecycle()
    val cloudflareState by cloudflareViewModel.uiState.collectAsStateWithLifecycle()

    // First-launch gating, from the view models the shell already owns.
    val hasAnyConnection = connectionState.status.let {
        it == VercelConnectionStatus.CONNECTED || it == VercelConnectionStatus.SAVED_UNAVAILABLE
    } || cloudflareState.isConnected
    val isRestoringConnections = connectionState.status == VercelConnectionStatus.RESTORING ||
        cloudflareState.status == CloudflareConnectionStatus.RESTORING
    val presentation = firstLaunchPresentation(
        isEnabled = firstLaunchExperience != null,
        isSampleData = isSampleData,
        hasAnyConnection = hasAnyConnection,
        isRestoringConnections = isRestoringConnections && !restoreWaitExpired,
        hasCompletedWelcome = firstLaunchExperience?.hasCompletedWelcome == true,
    )

    val destination = MainDestination.fromId(destinationId)
    val provider = providerId?.let(IntegrationCatalog::provider)
    val destinationState = rememberSaveableStateHolder()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        delay(RESTORE_WAIT_MILLIS)
        restoreWaitExpired = true
    }

    // Existing connected or sample-data users never see the new welcome.
    LaunchedEffect(firstLaunchExperience, hasAnyConnection, isSampleData) {
        firstLaunchExperience?.migrateIfNeeded(
            hasAnyConnection = hasAnyConnection,
            isSampleData = isSampleData,
        )
    }

    fun closeProvider() {
        providerId = null
        cloudflareSearchRequestId = 0
    }

    fun selectDestination(selected: MainDestination) {
        closeProvider()
        destinationId = selected.id
        selected.workspace?.let { workspace ->
            lastWorkspaceId = workspace.id
            if (!isSampleData) preferences.edit { putString(LAST_PRIMARY_WORKSPACE, workspace.id) }
        }
    }

    fun requestSearch() {
        if (provider?.id == CLOUDFLARE_PROVIDER_ID && cloudflareState.dashboard != null) {
            cloudflareSearchRequestId += 1
            return
        }
        selectDestination(MainDestination.HOSTING)
        hostingSearchRequestId += 1
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hostingRefreshRequestId += 1
        cloudflareViewModel.onForeground()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        cloudflareViewModel.onBackground()
    }

    BackHandler(
        enabled = provider != null && provider.id != CLOUDFLARE_PROVIDER_ID,
    ) {
        closeProvider()
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (presentation != FirstLaunchPresentation.SHELL && provider == null) {
            FirstConnectionFlow(
                presentation = presentation,
                onContinue = { firstLaunchExperience?.completeWelcome() },
                onConnectProvider = { selected ->
                    selectDestination(MainDestination.HOSTING)
                    providerId = selected.id
                },
                onPreviewSampleData = onToggleSampleData,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AdaptiveNavigationScaffold(
                selectedDestination = destination.navigationDestination,
                onDestinationSelected = { selected ->
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    selectDestination(MainDestination.fromNavigation(selected))
                },
                onSearch = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    requestSearch()
                },
                // While the first connection is being made, provider routes stay full screen.
                showsNavigation = presentation == FirstLaunchPresentation.SHELL,
                showsAboutBadge = aboutState.update.showsUpdateBadge,
                topBar = {
                    if (isSampleData) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.sample_data_banner),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onToggleSampleData?.invoke() }) {
                                Text(stringResource(R.string.sample_data_exit), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                if (provider != null) {
                    when (provider.id) {
                        CLOUDFLARE_PROVIDER_ID -> CloudflareRoute(
                            viewModel = cloudflareViewModel,
                            onBack = ::closeProvider,
                            searchRequestId = cloudflareSearchRequestId,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> ProviderDetailScreen(
                            provider = provider,
                            vercelConnectionViewModel = vercelConnectionViewModel,
                            onBack = ::closeProvider,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    destinationState.SaveableStateProvider(destination.id) {
                        when (destination) {
                            MainDestination.HOSTING -> VercelWorkspaceScreen(
                                vercelConnectionViewModel = vercelConnectionViewModel,
                                onProjectsFirstLoaded = onProjectsFirstLoaded,
                                searchRequestId = hostingSearchRequestId,
                                refreshRequestId = hostingRefreshRequestId,
                                onConnectProvider = { providerId = it.id },
                                connectedProviderIds = buildSet {
                                    if (cloudflareState.isConnected) add(CLOUDFLARE_PROVIDER_ID)
                                },
                                connectedProviderContent = if (cloudflareState.isConnected) {
                                    {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            CloudflareConnectionCard(
                                                state = cloudflareState,
                                                onClick = { providerId = CLOUDFLARE_PROVIDER_ID },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxSize(),
                            )

                            MainDestination.ABOUT -> AboutScreen(
                                state = aboutState,
                                onAction = onAboutAction,
                                isSampleData = isSampleData,
                                onToggleSampleData = onToggleSampleData,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun defaultAboutScreenState() = AboutScreenState(
    version = currentAndroidAppVersion(),
    appearance = AboutAppearance.SYSTEM,
    update = AboutUpdateState.NotConfigured,
)
