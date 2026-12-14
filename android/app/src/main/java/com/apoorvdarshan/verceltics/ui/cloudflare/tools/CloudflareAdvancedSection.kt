package com.apoorvdarshan.verceltics.ui.cloudflare.tools

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.verceltics.R

/**
 * Callbacks for the dashboard's iOS-style "Advanced" section and account-header tap. Every
 * callback opens the tool directly; nothing is gated behind a purchase.
 * Account-scoped entries are null when no Cloudflare account is selected.
 */
data class CloudflareAdvancedToolsUi(
    val onOpenAccount: (() -> Unit)?,
    val onOpenCompleteApi: (() -> Unit)?,
    val onOpenGraphQL: (() -> Unit)?,
    val onOpenProductCenter: (() -> Unit)?,
    val onOpenExplorer: () -> Unit,
    /**
     * Placeholder hook for "Storage & databases" (D1, Workers KV, R2), which is owned by the
     * Cloudflare storage port. The row stays hidden while this is null.
     */
    val onOpenStorage: (() -> Unit)? = null,
    /** iOS: Global API Key connections get "D1 SQL and Workers KV · R2 requires a scoped token". */
    val storageSubtitle: String = "D1 SQL, Workers KV and R2 object storage",
)

/** Port of the iOS `CloudflareDashboardView.advancedTools` panel. */
@Composable
fun CloudflareAdvancedSection(tools: CloudflareAdvancedToolsUi, modifier: Modifier = Modifier) {
    ToolPanel(modifier = modifier.fillMaxWidth(), accentAlpha = 0.045f, testTag = "cloudflare.advanced") {
        ToolSectionHeader(stringResource(R.string.cf_advanced_title), Icons.Rounded.Terminal)
        tools.onOpenCompleteApi?.let { open ->
            ToolNavigationRow(
                title = stringResource(R.string.cf_advanced_complete_api),
                subtitle = stringResource(R.string.cf_advanced_complete_api_sub),
                icon = Icons.Rounded.Hub,
                tint = CloudflareToolsColors.success(),
                onClick = open,
                testTag = "cloudflare.advanced.completeApi",
            )
            ToolDivider(start = 64.dp)
        }
        tools.onOpenGraphQL?.let { open ->
            ToolNavigationRow(
                title = stringResource(R.string.cf_advanced_graphql),
                subtitle = stringResource(R.string.cf_advanced_graphql_sub),
                icon = Icons.Rounded.QueryStats,
                onClick = open,
                testTag = "cloudflare.advanced.graphql",
            )
            ToolDivider(start = 64.dp)
        }
        tools.onOpenProductCenter?.let { open ->
            ToolNavigationRow(
                title = stringResource(R.string.cf_advanced_products),
                subtitle = stringResource(R.string.cf_advanced_products_sub),
                icon = Icons.Rounded.Thunderstorm,
                onClick = open,
                testTag = "cloudflare.advanced.productCenter",
            )
            ToolDivider(start = 64.dp)
        }
        tools.onOpenStorage?.let { open ->
            ToolNavigationRow(
                title = stringResource(R.string.cf_advanced_storage),
                subtitle = if (tools.storageSubtitle == "D1 SQL, Workers KV and R2 object storage") {
                    stringResource(R.string.cf_advanced_storage_sub)
                } else {
                    tools.storageSubtitle
                },
                icon = Icons.Rounded.Storage,
                tint = CloudflareToolsColors.warning(),
                onClick = open,
                testTag = "cloudflare.advanced.storage",
            )
            ToolDivider(start = 64.dp)
        }
        ToolNavigationRow(
            title = stringResource(R.string.cf_advanced_api),
            subtitle = stringResource(R.string.cf_advanced_api_sub),
            icon = Icons.Rounded.Terminal,
            onClick = tools.onOpenExplorer,
            testTag = "cloudflare.advanced.explorer",
        )
    }
}
