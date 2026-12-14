package com.apoorvdarshan.verceltics.ui.screens.about

import com.apoorvdarshan.verceltics.data.network.ProviderEndpointPolicy
import com.apoorvdarshan.verceltics.data.network.ProviderHttpsRequest
import com.apoorvdarshan.verceltics.data.network.ProviderHttpsTransport
import com.apoorvdarshan.verceltics.data.network.ProviderJsonParser
import com.apoorvdarshan.verceltics.data.network.SecureProviderHttpsTransport
import com.apoorvdarshan.verceltics.data.network.arrayValue
import com.apoorvdarshan.verceltics.data.network.booleanValue
import com.apoorvdarshan.verceltics.data.network.get
import com.apoorvdarshan.verceltics.data.network.stringValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Checks GitHub Pre-releases on `zitons/verceltics` (`preview-<sha>` tags) so sideloaded CI
 * builds can detect newer preview commits without Google Play.
 */
class GitHubPreReleaseUpdateChecker internal constructor(
    private val currentCommitSha: String,
    private val transport: ProviderHttpsTransport = SecureProviderHttpsTransport(),
) : AboutUpdateChecker {
    override val isConfigured: Boolean = true

    override suspend fun check(currentVersion: AboutAppVersion): AboutUpdateResult {
        val releases = try {
            withContext(Dispatchers.IO) {
                val uri = ProviderEndpointPolicy(GITHUB_API_BASE)
                    .resolve(RELEASES_PATH, listOf("per_page" to "10"))
                val request = ProviderHttpsRequest(
                    method = "GET",
                    uri = uri,
                    headers = mapOf(
                        "Accept" to "application/vnd.github+json",
                        "User-Agent" to "Verceltics-Android",
                    ),
                    maximumResponseBytes = 1_000_000,
                )
                val response = transport.newCall(request).execute()
                val data = response.takeBody()
                try {
                    check(response.statusCode in 200..299) {
                        "GitHub Releases returned HTTP ${response.statusCode}"
                    }
                    ProviderJsonParser.parse(data)
                } finally {
                    data.fill(0)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return AboutUpdateResult.Failed(AboutScreenController.UPDATE_CHECK_FAILED_MESSAGE)
        }

        val latestPreview = releases.arrayValue
            .orEmpty()
            .firstOrNull { item ->
                val isDraft = item["draft"]?.booleanValue == true
                val tag = item["tag_name"]?.stringValue.orEmpty()
                !isDraft && tag.startsWith(PREVIEW_TAG_PREFIX, ignoreCase = true)
            }
            ?: return AboutUpdateResult.Current

        val tagName = latestPreview["tag_name"]?.stringValue.orEmpty()
        val latestSha = tagName.removePrefix(PREVIEW_TAG_PREFIX).trim()
        val normalizedCurrentSha = currentCommitSha.trim()
        if (normalizedCurrentSha.isEmpty() ||
            latestSha.equals(normalizedCurrentSha, ignoreCase = true)
        ) {
            return AboutUpdateResult.Current
        }

        val releaseUrl = latestPreview["html_url"]?.stringValue
            ?.takeIf { it.startsWith("https://") }
            ?: FALLBACK_RELEASES_URL

        return AboutUpdateResult.Available(
            latestVersion = tagName.lowercase(Locale.ROOT),
            destinationUri = releaseUrl,
        )
    }

    private companion object {
        const val GITHUB_API_BASE = "https://api.github.com"
        const val RELEASES_PATH = "/repos/zitons/verceltics/releases"
        const val PREVIEW_TAG_PREFIX = "preview-"
        const val FALLBACK_RELEASES_URL = "https://github.com/zitons/verceltics/releases"
    }
}
