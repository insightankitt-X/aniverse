package app.aniverse.local.ui.screens.extensions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.aniverse.local.data.source.SourceRegistry
import app.aniverse.local.domain.model.InstalledExtension
import app.aniverse.local.domain.model.RepoExtension
import app.aniverse.local.domain.model.RepoExtensions
import app.aniverse.local.domain.model.SourceRef
import app.aniverse.local.domain.repository.AddRepoResult
import app.aniverse.local.domain.repository.ConfirmationReason
import app.aniverse.local.domain.repository.ExtensionRepository
import app.aniverse.local.domain.repository.InstallFailure
import app.aniverse.local.domain.repository.InstallOutcome
import app.aniverse.local.domain.repository.RepoRepository
import app.aniverse.local.domain.repository.UpdateProgress
import app.aniverse.local.ui.components.AddRepositoryDialog
import app.aniverse.local.ui.components.AniGroup
import app.aniverse.local.ui.components.AniTopBar
import app.aniverse.local.ui.components.Badge
import app.aniverse.local.ui.components.EmptyState
import app.aniverse.local.ui.components.LoadingState
import app.aniverse.local.ui.components.PillButton
import app.aniverse.local.ui.components.PillStyle
import app.aniverse.local.ui.components.SectionHeader
import coil.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

fun installFailureText(failure: InstallFailure, message: String): String = when (failure) {
    InstallFailure.CANCELLED -> "Install cancelled"
    InstallFailure.SIGNATURE_MISMATCH -> "Signature mismatch: $message"
    InstallFailure.DOWNGRADE -> "Downgrade blocked: $message"
    InstallFailure.CORRUPT_APK -> "The downloaded APK is corrupt"
    InstallFailure.PACKAGE_MISMATCH -> "The APK does not match the index"
    InstallFailure.DOWNLOAD_FAILED -> "The download failed"
    InstallFailure.INCOMPATIBLE_API -> message
    InstallFailure.INSTALLER_BLOCKED -> "Android blocked the install. Allow unknown apps for AniVerse."
    InstallFailure.NOT_FOUND -> message
    InstallFailure.UNKNOWN -> message
}

/** Matches an extension by display name or package id, case-insensitively. */
private fun matches(query: String, name: String, pkg: String): Boolean =
    query.isBlank() ||
        name.contains(query, ignoreCase = true) ||
        pkg.contains(query, ignoreCase = true)

@HiltViewModel
class ExtensionsViewModel @Inject constructor(
    private val extensionRepository: ExtensionRepository,
    private val repoRepository: RepoRepository,
    private val registry: SourceRegistry,
) : ViewModel() {

    data class PendingConfirmation(
        val pkg: String,
        val repoId: Long?,
        val reasons: List<ConfirmationReason>,
        val permissions: List<String>,
        val isUpdate: Boolean,
    )

    data class State(
        val loaded: Boolean = false,
        val installed: List<InstalledExtension> = emptyList(),
        val available: List<RepoExtensions> = emptyList(),
        val updateCount: Int = 0,
        val busyPkg: String? = null,
        val progress: Float = 0f,
        val pending: PendingConfirmation? = null,
        val message: String? = null,
        val updateProgress: UpdateProgress? = null,
        val updateReport: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.observeInstalled().collect { installed ->
                _state.update { it.copy(installed = installed, loaded = true) }
            }
        }
        viewModelScope.launch {
            extensionRepository.observeAvailable().collect { available ->
                _state.update { it.copy(available = available) }
            }
        }
        viewModelScope.launch {
            extensionRepository.observeUpdateCount().collect { count ->
                _state.update { it.copy(updateCount = count) }
            }
        }
    }

    fun install(pkg: String, repoId: Long?) {
        if (_state.value.busyPkg != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyPkg = pkg, progress = 0f) }
            val outcome = extensionRepository.install(pkg, repoId, confirmed = false) { fraction ->
                _state.update { it.copy(progress = fraction) }
            }
            handle(outcome, repoId, isUpdate = false)
        }
    }

    fun update(pkg: String) {
        if (_state.value.busyPkg != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyPkg = pkg, progress = 0f) }
            val outcome = extensionRepository.update(pkg, confirmed = false) { fraction ->
                _state.update { it.copy(progress = fraction) }
            }
            handle(outcome, null, isUpdate = true)
        }
    }

    private fun handle(outcome: InstallOutcome, repoId: Long?, isUpdate: Boolean) {
        when (outcome) {
            is InstallOutcome.Installed -> _state.update { it.copy(busyPkg = null, progress = 0f, message = "Installed") }
            is InstallOutcome.Cancelled -> _state.update { it.copy(busyPkg = null, progress = 0f, message = "Install cancelled") }
            is InstallOutcome.NeedsConfirmation -> _state.update {
                it.copy(busyPkg = null, progress = 0f, pending = PendingConfirmation(outcome.pkg, repoId, outcome.reasons, outcome.permissions, isUpdate))
            }
            is InstallOutcome.Failed -> _state.update {
                it.copy(busyPkg = null, progress = 0f, message = installFailureText(outcome.reason, outcome.message))
            }
        }
    }

    fun confirmPending(confirmed: Boolean) {
        val pending = _state.value.pending ?: return
        _state.update { it.copy(pending = null) }
        if (!confirmed) return
        viewModelScope.launch {
            _state.update { it.copy(busyPkg = pending.pkg, progress = 0f) }
            val outcome = if (pending.isUpdate) {
                extensionRepository.update(pending.pkg, confirmed = true) { fraction -> _state.update { it.copy(progress = fraction) } }
            } else {
                extensionRepository.install(pending.pkg, pending.repoId, confirmed = true) { fraction -> _state.update { it.copy(progress = fraction) } }
            }
            handle(outcome, pending.repoId, pending.isUpdate)
        }
    }

    fun cancelInstall() {
        viewModelScope.launch { extensionRepository.cancelInstall() }
    }

    fun updateAll() {
        if (_state.value.busyPkg != null) return
        viewModelScope.launch {
            val report = extensionRepository.updateAll { progress ->
                _state.update { it.copy(updateProgress = progress, busyPkg = progress.pkg.ifBlank { null }, progress = progress.fraction) }
            }
            val failures = report.failed + report.skipped
            _state.update {
                it.copy(
                    busyPkg = null,
                    updateProgress = null,
                    updateReport = buildString {
                        append("Updated ${report.updated.size}. ")
                        if (failures.isNotEmpty()) {
                            append(failures.size)
                            append(" needed attention: ")
                            append(failures.take(3).joinToString("; ") { failure -> "${failure.name}: ${failure.message}" })
                        }
                    },
                )
            }
        }
    }

    fun setEnabled(pkg: String, enabled: Boolean) = viewModelScope.launch { extensionRepository.setEnabled(pkg, enabled) }

    fun setNsfw(pkg: String, nsfw: Boolean) = viewModelScope.launch { extensionRepository.setNsfw(pkg, nsfw) }

    fun uninstall(pkg: String) = viewModelScope.launch {
        extensionRepository.uninstall(pkg)
        _state.update { it.copy(message = "Removed from this app") }
    }

    fun open(pkg: String, onOpen: (SourceRef) -> Unit) {
        viewModelScope.launch {
            registry.handlesFor(pkg)
                .onSuccess { handles ->
                    val handle = handles.firstOrNull()
                    if (handle == null) {
                        _state.update { it.copy(message = "No sources from this extension are available") }
                    } else {
                        onOpen(handle.ref)
                    }
                }
                .onFailure { error ->
                    // The extension host reports why an APK could not be loaded; showing it is the
                    // difference between "this extension is empty" and "this extension is broken".
                    val reason = error.message?.takeIf { it.isNotBlank() }
                    _state.update { it.copy(message = reason ?: "This extension could not be loaded") }
                }
        }
    }

    suspend fun addRepository(url: String): AddRepoResult = repoRepository.addRepo(url)

    fun confirmTrust(repoId: Long, trusted: Boolean) = viewModelScope.launch { repoRepository.setTrusted(repoId, trusted) }

    fun clearMessage() = _state.update { it.copy(message = null, updateReport = null) }

    fun dismissUpdateReport() = _state.update { it.copy(updateReport = null) }
}

@Composable
fun ExtensionsScreen(
    onOpenRepositories: () -> Unit,
    onOpenSource: (SourceRef) -> Unit,
    onBack: () -> Unit,
    viewModel: ExtensionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }
    var trustPrompt by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    val installedItems = state.installed.filter { matches(query, it.name, it.pkg) }
    val availableRepos = state.available.mapNotNull { repo ->
        val extensions = repo.extensions.filter { matches(query, it.name, it.pkg) }
        if (extensions.isEmpty()) null else repo.copy(extensions = extensions)
    }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbar.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        AniTopBar(
            title = "Extensions",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenRepositories) { Text("Repositories") }
                IconButton(onClick = { adding = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add repository")
                }
            },
        )

        if (state.loaded && (state.installed.isNotEmpty() || state.available.isNotEmpty())) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter by name or package") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear filter")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !state.loaded -> LoadingState()
                state.installed.isEmpty() && state.available.isEmpty() -> EmptyState(
                    title = "No extensions yet",
                    message = "Add an extension repository by pasting its index URL, then install a source.",
                    actionLabel = "Add repository",
                    onAction = { adding = true },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "installedHeader") {
                        SectionHeader(
                            title = "Installed",
                            subtitle = if (query.isBlank()) {
                                "${state.installed.size} extension(s) · ${state.updateCount} update(s) available"
                            } else {
                                "${installedItems.size} of ${state.installed.size} installed · ${state.updateCount} update(s) available"
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (installedItems.isEmpty()) {
                        item(key = "noInstalled") {
                            Text(
                                if (query.isNotBlank()) {
                                    "No installed extensions match \"$query\"."
                                } else {
                                    "Nothing installed yet. Pick a source from a repository below."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                    items(installedItems, key = { it.pkg }) { extension ->
                        InstalledCard(
                            extension = extension,
                            busy = state.busyPkg == extension.pkg,
                            progress = state.progress,
                            onEnabled = { enabled -> viewModel.setEnabled(extension.pkg, enabled) },
                            onNsfw = { nsfw -> viewModel.setNsfw(extension.pkg, nsfw) },
                            onUpdate = { viewModel.update(extension.pkg) },
                            onOpen = { viewModel.open(extension.pkg, onOpenSource) },
                            onUninstall = {
                                val intent = android.content.Intent(
                                    android.content.Intent.ACTION_DELETE,
                                    android.net.Uri.parse("package:${extension.pkg}"),
                                )
                                runCatching { context.startActivity(intent) }
                                viewModel.uninstall(extension.pkg)
                            },
                        )
                    }

                    if (query.isNotBlank() && availableRepos.isEmpty()) {
                        item(key = "noAvailableMatch") {
                            Text(
                                "No available extensions match \"$query\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    }

                    availableRepos.forEach { repo ->
                        item(key = "repo-${repo.repoId}") {
                            SectionHeader(
                                title = repo.repoName,
                                subtitle = "${repo.extensions.size} available" + if (repo.trusted) "" else " · untrusted",
                                actionLabel = if (repo.updateCount > 0) "Update all (${repo.updateCount})" else null,
                                onAction = if (repo.updateCount > 0) ({ viewModel.updateAll() }) else null,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                        items(repo.extensions, key = { "${repo.repoId}-${it.pkg}" }) { extension ->
                            AvailableCard(
                                extension = extension,
                                trusted = repo.trusted,
                                installedVersionCode = state.installed.firstOrNull { it.pkg == extension.pkg }?.versionCode ?: 0,
                                busy = state.busyPkg == extension.pkg,
                                progress = state.progress,
                                onInstall = { viewModel.install(extension.pkg, repo.repoId) },
                                onUpdate = { viewModel.update(extension.pkg) },
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
    }

    if (adding) {
        AddRepositoryDialog(
            onDismiss = { adding = false },
            onSubmit = { url -> viewModel.addRepository(url) },
            onAdded = { repo ->
                adding = false
                trustPrompt = repo.id to repo.name
            },
        )
    }

    trustPrompt?.let { (repoId, name) ->
        AlertDialog(
            onDismissRequest = { trustPrompt = null },
            title = { Text("Trust $name?") },
            text = { Text("Extensions are third-party code. They can fetch whatever they want from the internet while you use them. Only add repositories you trust.") },
            confirmButton = {
                PillButton("I understand, trust it", { viewModel.confirmTrust(repoId, true); trustPrompt = null })
            },
            dismissButton = {
                TextButton(onClick = { viewModel.confirmTrust(repoId, false); trustPrompt = null }) { Text("Keep untrusted") }
            },
        )
    }

    state.pending?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.confirmPending(false) },
            title = { Text(if (pending.isUpdate) "Confirm update" else "Confirm install") },
            text = {
                Column {
                    if (pending.reasons.contains(ConfirmationReason.UNTRUSTED_REPOSITORY)) {
                        Text("This extension comes from an untrusted repository.")
                        Spacer(Modifier.height(8.dp))
                    }
                    if (pending.reasons.contains(ConfirmationReason.UNUSUAL_PERMISSIONS)) {
                        Text("It requests permissions extensions normally do not need:")
                        pending.permissions.forEach { permission ->
                            Text("\u2022 $permission", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { PillButton("Install anyway", { viewModel.confirmPending(true) }) },
            dismissButton = { TextButton(onClick = { viewModel.confirmPending(false) }) { Text("Cancel") } },
        )
    }

    state.updateReport?.let { report ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdateReport,
            title = { Text("Updates finished") },
            text = { Text(report) },
            confirmButton = { PillButton("OK", viewModel::dismissUpdateReport) },
        )
    }
}

@Composable
private fun ExtensionIcon(iconUrl: String?, name: String) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (iconUrl != null) {
            AsyncImage(
                model = iconUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun InstalledCard(
    extension: InstalledExtension,
    busy: Boolean,
    progress: Float,
    onEnabled: (Boolean) -> Unit,
    onNsfw: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    AniGroup(Modifier.padding(horizontal = 20.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExtensionIcon(extension.iconUrl, extension.name)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        extension.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "v${extension.versionName} · ${extension.lang.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!extension.trusted) Badge("Untrusted")
                        if (extension.nsfw) {
                            Badge(
                                "NSFW",
                                container = MaterialTheme.colorScheme.errorContainer,
                                content = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        if (extension.hasUpdate) {
                            Badge(
                                "Update",
                                container = MaterialTheme.colorScheme.primary,
                                content = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
                Switch(checked = extension.enabled, onCheckedChange = onEnabled)
            }

            if (busy) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }

            extension.disabledReason?.let { reason ->
                Spacer(Modifier.height(6.dp))
                Text(reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "NSFW",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Switch(checked = extension.nsfw, onCheckedChange = onNsfw)
                Spacer(Modifier.weight(1f))
                PillButton(
                    text = if (extension.enabled) "Open" else "Enable",
                    onClick = { if (extension.enabled) onOpen() else onEnabled(true) },
                    style = PillStyle.Tonal,
                    icon = if (extension.enabled) Icons.Outlined.PlayArrow else null,
                )
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (extension.hasUpdate) {
                            DropdownMenuItem(
                                text = { Text("Update to ${extension.latestVersionName}") },
                                onClick = { menu = false; onUpdate() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Uninstall") },
                            onClick = { menu = false; onUninstall() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AvailableCard(
    extension: RepoExtension,
    trusted: Boolean,
    installedVersionCode: Int,
    busy: Boolean,
    progress: Float,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
) {
    val installed = installedVersionCode > 0
    val updateAvailable = installed && extension.versionCode > installedVersionCode
    AniGroup(Modifier.padding(horizontal = 20.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExtensionIcon(extension.iconUrl, extension.name)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        extension.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "v${extension.versionName} · ${extension.lang.uppercase()}" + if (trusted) "" else " · untrusted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    busy -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    updateAvailable -> PillButton("Update", onUpdate)
                    installed -> PillButton("Reinstall", onInstall, style = PillStyle.Outlined)
                    else -> PillButton("Install", onInstall, style = PillStyle.Tonal)
                }
            }

            extension.description?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(Modifier.height(8.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (busy) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }
    }
}
