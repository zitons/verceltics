package com.apoorvdarshan.verceltics

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import com.apoorvdarshan.verceltics.ui.sample.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.apoorvdarshan.verceltics.ui.VercelConnectionViewModel
import com.apoorvdarshan.verceltics.ui.VercelticsApp
import com.apoorvdarshan.verceltics.ui.cloudflare.CloudflareViewModel
import com.apoorvdarshan.verceltics.ui.screens.about.AboutDestination
import com.apoorvdarshan.verceltics.ui.screens.about.AboutScreenAction
import com.apoorvdarshan.verceltics.ui.screens.about.AboutScreenController
import com.apoorvdarshan.verceltics.ui.screens.about.PlayInAppReviewLauncher
import com.apoorvdarshan.verceltics.ui.screens.about.ReviewPrompter
import com.apoorvdarshan.verceltics.ui.screens.about.SharedPreferencesReviewPromptStore
import com.apoorvdarshan.verceltics.ui.theme.VercelticsTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vercelGateway
        get() = (application as VercelticsApplication).vercelGateway
    private val vercelConnectionViewModel by viewModels<VercelConnectionViewModel> {
        VercelConnectionViewModel.Factory(vercelGateway)
    }
    private val cloudflareGateway
        get() = (application as VercelticsApplication).cloudflareGateway
    private val cloudflareViewModel by viewModels<CloudflareViewModel> {
        CloudflareViewModel.Factory(cloudflareGateway)
    }
    private val sampleVercelViewModel by lazy {
        ViewModelProvider(this, VercelConnectionViewModel.Factory(SampleVercelGateway))["sample.vercel", VercelConnectionViewModel::class.java]
    }
    private val sampleCloudflareViewModel by lazy {
        ViewModelProvider(this, CloudflareViewModel.Factory(SampleCloudflareGateway))["sample.cloudflare", CloudflareViewModel::class.java]
    }
    private var ownsProviderSecureFlag = false
    private val app: VercelticsApplication
        get() = application as VercelticsApplication
    private val aboutController: AboutScreenController
        get() = app.aboutController

    private val reviewPrompter by lazy(LazyThreadSafetyMode.NONE) {
        ReviewPrompter(
            store = SharedPreferencesReviewPromptStore(this),
            launcher = PlayInAppReviewLauncher(this),
            scope = lifecycleScope,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        observeProviderCredentialProtection()
        setContent {
            val aboutState = aboutController.state
            val aboutScope = rememberCoroutineScope()
            val samplePreferences = getSharedPreferences("verceltics.sample", MODE_PRIVATE)
            var showSampleData by rememberSaveable {
                mutableStateOf(samplePreferences.getBoolean("enabled", false))
            }
            VercelticsTheme(appearance = aboutState.appearance) {
                key(showSampleData) {
                    VercelticsApp(
                        vercelConnectionViewModel = if (showSampleData) sampleVercelViewModel else vercelConnectionViewModel,
                        cloudflareViewModel = if (showSampleData) sampleCloudflareViewModel else cloudflareViewModel,
                        aboutState = aboutState,
                        onAboutAction = { dispatchAboutAction(it, aboutScope) },
                        firstLaunchExperience = app.firstLaunchExperience,
                        onProjectsFirstLoaded = {
                            // Sample projects are fictional; only real accounts earn the prompt.
                            if (!showSampleData) reviewPrompter.onProjectsFirstLoaded(this@MainActivity)
                        },
                        isSampleData = showSampleData,
                        onToggleSampleData = {
                            if (!showSampleData) {
                                sampleVercelViewModel.restore()
                                sampleCloudflareViewModel.restore()
                            }
                            showSampleData = !showSampleData
                            samplePreferences.edit().putBoolean("enabled", showSampleData).apply()
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            // Play requires resuming an immediate update the user started before leaving.
            app.playUpdateChecker.resumeInterruptedUpdate(this@MainActivity)
            // Like iOS MainTabView's launch check: automatic and throttled to once an hour.
            aboutController.checkForUpdates(force = false)
        }
    }

    private fun observeProviderCredentialProtection() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                cloudflareViewModel.uiState
                    .map { it.requiresSecureWindow }
                    .distinctUntilChanged()
                    .collect(::setProviderCredentialProtection)
            }
        }
    }

    private fun setProviderCredentialProtection(required: Boolean) {
        val secureFlag = WindowManager.LayoutParams.FLAG_SECURE
        if (required) {
            if (window.attributes.flags and secureFlag == 0) {
                window.addFlags(secureFlag)
                ownsProviderSecureFlag = true
            }
        } else if (ownsProviderSecureFlag) {
            window.clearFlags(secureFlag)
            ownsProviderSecureFlag = false
        }
    }

    private fun dispatchAboutAction(action: AboutScreenAction, scope: CoroutineScope) {
        when (action) {
            is AboutScreenAction.SelectAppearance -> aboutController.selectAppearance(action.appearance)
            AboutScreenAction.CheckForUpdates -> scope.launch { aboutController.checkForUpdates() }
            is AboutScreenAction.OpenDestination -> openAboutUri(action.destination.uri)
            is AboutScreenAction.OpenExternalUri -> openAboutUri(action.uri)
            AboutScreenAction.ShareApp -> shareApp()
            is AboutScreenAction.InstallUpdate -> lifecycleScope.launch {
                if (!app.playUpdateChecker.startUpdate(this@MainActivity)) openAboutUri(action.fallbackUri)
            }
            AboutScreenAction.RateApp -> reviewPrompter.requestReviewNow(this) {
                openAboutUri(AboutDestination.RATE_APP.uri)
            }
        }
    }

    private fun openAboutUri(uri: String) {
        val parsedUri = Uri.parse(uri)
        if (parsedUri.scheme !in SUPPORTED_ABOUT_URI_SCHEMES) return
        val opened = runCatching { startActivity(Intent(Intent.ACTION_VIEW, parsedUri)) }.isSuccess
        // Devices without the Play Store app cannot open market:// links; use the web listing.
        if (!opened && parsedUri.scheme == "market") {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AboutDestination.PLAY_STORE_LISTING.uri)))
            }
        }
    }

    private fun shareApp() {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, getString(R.string.about_share_message))
        }
        runCatching {
            startActivity(Intent.createChooser(shareIntent, getString(R.string.about_share)))
        }
    }

    private companion object {
        val SUPPORTED_ABOUT_URI_SCHEMES = setOf("https", "mailto", "market")
    }
}
