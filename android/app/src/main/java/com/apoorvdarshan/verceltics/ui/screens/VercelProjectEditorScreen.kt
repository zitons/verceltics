package com.apoorvdarshan.verceltics.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.verceltics.R
import com.apoorvdarshan.verceltics.data.vercel.*
import com.apoorvdarshan.verceltics.ui.VercelConnectionViewModel
import com.apoorvdarshan.verceltics.ui.VercelProjectUi
import kotlinx.coroutines.launch

@Composable
internal fun VercelProjectEditorScreen(
    project: VercelProjectUi, accountId: String, viewModel: VercelConnectionViewModel,
    onBack: () -> Unit, onChanged: () -> Unit, modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf<VercelEditableProject?>(null) }
    var environments by remember { mutableStateOf<List<VercelEnvironmentEntry>?>(null) }
    var domains by remember { mutableStateOf<List<VercelEditableDomain>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<VercelProjectChange?>(null) }
    var confirmation by remember { mutableStateOf("") }
    var environmentId by remember { mutableStateOf<String?>(null) }
    var environmentType by remember { mutableStateOf("encrypted") }
    var variableKey by remember { mutableStateOf("") }
    // Secrets must not enter saved instance state.
    var variableValue by remember { mutableStateOf("") }
    var targets by remember { mutableStateOf(setOf("production")) }
    var domain by remember { mutableStateOf("") }
    BackHandler { if (!saving) onBack() }
    LaunchedEffect(project.id, accountId, tab, refresh) {
        loading = true; error = null
        try {
            when (tab) {
                0 -> viewModel.loadEditorSettings(accountId, project).onSuccess { settings = it }.onFailure { settings = null; error = it.message }
                1 -> viewModel.loadEditorEnvironments(accountId, project).onSuccess { environments = it }.onFailure { environments = null; error = it.message }
                2 -> viewModel.loadEditorDomains(accountId, project).onSuccess { domains = it }.onFailure { domains = null; error = it.message }
            }
        } finally { loading = false }
    }
    fun confirm(change: VercelProjectChange, text: String) { pending = change; confirmation = text; error = null }
    fun clearVariable() { environmentId = null; variableKey = ""; variableValue = ""; environmentType = "encrypted"; targets = setOf("production") }
    pending?.let { change ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.vercel_editor_confirm_title)) },
            text = { Text("${stringResource(R.string.vercel_editor_project_prefix, project.name)}\n$confirmation") },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.vercel_editor_cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    pending = null; saving = true; notice = null
                    scope.launch {
                        try {
                            viewModel.changeProject(accountId, project, change).onSuccess {
                                notice = context.getString(R.string.vercel_editor_saved)
                                if (change is VercelProjectChange.SaveEnvironment || change is VercelProjectChange.DeleteEnvironment) clearVariable()
                                domain = ""; onChanged(); refresh++
                            }.onFailure { error = it.message ?: context.getString(R.string.vercel_editor_save_error) }
                        } finally { saving = false }
                    }
                }) { Text(stringResource(R.string.vercel_editor_confirm)) }
            },
        )
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack, enabled = !saving) { Text(stringResource(R.string.vercel_editor_back)) }
            TextButton(onClick = { refresh++ }, enabled = !loading && !saving) { Text(stringResource(R.string.vercel_editor_refresh)) }
        }
        Text(stringResource(R.string.vercel_editor_title, settings?.name ?: project.name), style = MaterialTheme.typography.titleLarge)
        Text(project.scope?.name ?: stringResource(R.string.vercel_editor_personal_account), style = MaterialTheme.typography.bodySmall)
        val tabLabels = listOf(
            stringResource(R.string.vercel_editor_tab_settings),
            stringResource(R.string.vercel_editor_tab_variables),
            stringResource(R.string.vercel_editor_tab_domains),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            tabLabels.forEachIndexed { index, label ->
                TextButton(onClick = { tab = index; notice = null }, enabled = !saving && !loading) { Text(if (tab == index) "[$label]" else label) }
            }
        }
        if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
        notice?.let { Text(it, modifier = Modifier.padding(vertical = 8.dp)) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val enabled = !loading && !saving
            when (tab) {
                0 -> settings?.let { s ->
                    EditorField(stringResource(R.string.vercel_editor_project_name), s.name, enabled) { settings = s.copy(name = it) }
                    EditorField(stringResource(R.string.vercel_editor_build_command), s.buildCommand.orEmpty(), enabled) { settings = s.copy(buildCommand = it) }
                    EditorField(stringResource(R.string.vercel_editor_install_command), s.installCommand.orEmpty(), enabled) { settings = s.copy(installCommand = it) }
                    EditorField(stringResource(R.string.vercel_editor_output_directory), s.outputDirectory.orEmpty(), enabled) { settings = s.copy(outputDirectory = it) }
                    EditorField(stringResource(R.string.vercel_editor_root_directory), s.rootDirectory.orEmpty(), enabled) { settings = s.copy(rootDirectory = it) }
                    Text(stringResource(R.string.vercel_editor_optional_hint))
                    Button(enabled = enabled && s.name.isNotBlank(), onClick = {
                        val updated = s.copy(name = s.name.trim(), buildCommand = s.buildCommand?.takeIf(String::isNotBlank),
                            installCommand = s.installCommand?.takeIf(String::isNotBlank), outputDirectory = s.outputDirectory?.trim()?.takeIf(String::isNotEmpty),
                            rootDirectory = s.rootDirectory?.trim()?.takeIf(String::isNotEmpty))
                        confirm(VercelProjectChange.Settings(updated), "Save settings:\nName: ${updated.name}\nBuild: ${updated.buildCommand ?: "Default"}\nInstall: ${updated.installCommand ?: "Default"}\nOutput: ${updated.outputDirectory ?: "Default"}\nRoot: ${updated.rootDirectory ?: "Default"}")
                    }) { Text(stringResource(R.string.vercel_editor_save_settings)) }
                }
                1 -> environments?.let { entries ->
                    Text(stringResource(R.string.vercel_editor_vars_hint))
                    entries.forEach { entry ->
                        Text("${entry.key} | ${entry.targets.joinToString()} | ${entry.type}")
                        if (entry.gitBranch != null) Text(stringResource(R.string.vercel_editor_var_branch, entry.gitBranch))
                        if (entry.customEnvironmentIds.isNotEmpty()) Text(stringResource(R.string.vercel_editor_var_custom_envs, entry.customEnvironmentIds.size))
                        Row {
                            TextButton(enabled = enabled && entry.type in setOf("encrypted", "plain", "sensitive") && entry.targets.isNotEmpty() && entry.gitBranch == null && entry.customEnvironmentIds.isEmpty(), onClick = {
                                environmentId = entry.id; variableKey = entry.key; variableValue = ""; targets = entry.targets.toSet(); environmentType = entry.type
                            }) { Text(stringResource(R.string.vercel_editor_edit)) }
                            TextButton(enabled = enabled, onClick = { confirm(VercelProjectChange.DeleteEnvironment(entry.id), context.getString(R.string.vercel_editor_confirm_delete_var, entry.key, entry.targets.joinToString(), entry.gitBranch ?: context.getString(R.string.vercel_editor_all), entry.customEnvironmentIds.joinToString().ifEmpty { context.getString(R.string.vercel_editor_none) })) }) { Text(stringResource(R.string.vercel_editor_delete)) }
                        }
                    }
                    HorizontalDivider()
                    Text(stringResource(if (environmentId == null) R.string.vercel_editor_add_variable else R.string.vercel_editor_replace_variable))
                    EditorField(stringResource(R.string.vercel_editor_variable_name), variableKey, enabled) { variableKey = it }
                    OutlinedTextField(value = variableValue, onValueChange = { variableValue = it }, enabled = enabled,
                        label = { Text(stringResource(R.string.vercel_editor_variable_value)) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    listOf("production", "preview", "development").forEach { target ->
                        val targetLabel = when (target) {
                            "production" -> stringResource(R.string.vercel_editor_target_production)
                            "preview" -> stringResource(R.string.vercel_editor_target_preview)
                            else -> stringResource(R.string.vercel_editor_target_development)
                        }
                        Row {
                            Checkbox(checked = target in targets, enabled = enabled && (environmentType != "sensitive" || target != "development"), onCheckedChange = { checked -> targets = if (checked) targets + target else targets - target })
                            Text(targetLabel, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    Button(enabled = enabled && variableKey.isNotBlank() && targets.isNotEmpty(), onClick = {
                        val valueHint = context.getString(if (variableValue.isEmpty()) R.string.vercel_editor_value_empty else R.string.vercel_editor_value_hidden)
                        confirm(
                            VercelProjectChange.SaveEnvironment(environmentId, variableKey.trim(), variableValue, targets.toList(), environmentType),
                            context.getString(
                                if (environmentId == null) R.string.vercel_editor_confirm_add_var else R.string.vercel_editor_confirm_replace_var,
                                variableKey.trim(),
                                targets.joinToString(),
                                valueHint,
                            ),
                        )
                    }) { Text(stringResource(R.string.vercel_editor_save_variable)) }
                    if (environmentId != null) TextButton(onClick = { clearVariable() }, enabled = enabled) { Text(stringResource(R.string.vercel_editor_cancel_edit)) }
                }
                2 -> domains?.let { entries ->
                    Text(stringResource(R.string.vercel_editor_domains_hint))
                    entries.forEach { entry ->
                        Text("${entry.name} | ${stringResource(if (entry.verified) R.string.vercel_editor_verified else R.string.vercel_editor_verification_required)}")
                        TextButton(enabled = enabled, onClick = { confirm(VercelProjectChange.RemoveDomain(entry.name), context.getString(R.string.vercel_editor_confirm_remove_domain, entry.name)) }) { Text(stringResource(R.string.vercel_editor_remove)) }
                    }
                    HorizontalDivider()
                    EditorField(stringResource(R.string.vercel_editor_domain_placeholder), domain, enabled) { domain = it }
                    Button(enabled = enabled && domain.isNotBlank(), onClick = { confirm(VercelProjectChange.AddDomain(domain.trim()), context.getString(R.string.vercel_editor_confirm_add_domain, domain.trim())) }) { Text(stringResource(R.string.vercel_editor_add_domain)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EditorField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        label = { Text(label) }, modifier = Modifier.fillMaxWidth())
}
