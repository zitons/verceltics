package com.apoorvdarshan.verceltics

import android.app.Application
import com.apoorvdarshan.verceltics.ui.NativeVercelUiGateway
import com.apoorvdarshan.verceltics.ui.cloudflare.NativeCloudflareUiGateway
import com.apoorvdarshan.verceltics.ui.onboarding.FirstLaunchExperienceStore
import com.apoorvdarshan.verceltics.ui.onboarding.SharedPreferencesFirstLaunchPreferences
import com.apoorvdarshan.verceltics.ui.screens.about.AboutScreenController
import com.apoorvdarshan.verceltics.ui.screens.about.GitHubPreReleaseUpdateChecker
import com.apoorvdarshan.verceltics.ui.screens.about.PlayInAppUpdateChecker
import com.apoorvdarshan.verceltics.ui.screens.about.SharedPreferencesAppearancePreferenceStore
import com.apoorvdarshan.verceltics.ui.screens.about.currentAndroidAppVersion

class VercelticsApplication : Application() {
    val vercelGateway: NativeVercelUiGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NativeVercelUiGateway.create(this)
    }

    val cloudflareGateway: NativeCloudflareUiGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NativeCloudflareUiGateway.create(this)
    }

    /** Google Play In-App Updates; unconfigured (never calls Play) for sideloaded builds. */
    val playUpdateChecker: PlayInAppUpdateChecker by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PlayInAppUpdateChecker(this)
    }

    /**
     * Process-wide About state so the update result, its hourly throttle, and the navigation
     * badge survive activity recreation.
     */
    val aboutController: AboutScreenController by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AboutScreenController(
            appearanceStore = SharedPreferencesAppearancePreferenceStore(this),
            updateChecker = GitHubPreReleaseUpdateChecker(BuildConfig.GIT_COMMIT_SHA),
            version = currentAndroidAppVersion(),
        )
    }

    /** One-time first-launch welcome completion, shared by every activity instance. */
    val firstLaunchExperience: FirstLaunchExperienceStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FirstLaunchExperienceStore(SharedPreferencesFirstLaunchPreferences(this))
    }
}
