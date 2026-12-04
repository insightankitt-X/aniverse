package app.aniverse.local.ui.screens.repositories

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.aniverse.local.domain.model.RepoSummary
import app.aniverse.local.domain.repository.AddRepoResult
import app.aniverse.local.domain.repository.RepoRepository
import app.aniverse.local.ui.components.AddRepositoryDialog
import app.aniverse.local.ui.components.AniGroup
import app.aniverse.local.ui.components.AniTopBar
import app.aniverse.local.ui.components.Badge
import app.aniverse.local.ui.components.EmptyState
import app.aniverse.local.ui.components.LoadingState
import app.aniverse.local.ui.components.PillButton
import app.aniverse.local.ui.components.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RepositoriesViewModel @Inject constructor(
    private val repoRepository: RepoRepository,
) : ViewModel() {

    data class State(
        val loading: Boolean = true,
        val repos: List<RepoSummary> = emptyList(),
        val refreshing: Set<Long> = emptySet(),
        val refreshingAll: Boolean = false,
        val message: String? = null,
        val pendingTrust: RepoSummary? = null,
        val pendingDelete: RepoSummary? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repoRepository.observeRepos().collect { repos ->
                _state.update { it.copy(repos = repos, loading = false) }
            }
        }
    }

    suspend fun add(url: String): AddRepoResult = repoRepository.addRepo(url)

    fun afterAdd(repo: RepoSummary) = _state.update { it.copy(pendingTrust = repo) }

    fun setTrust(repo: RepoSummary, trusted: Boolean) {
        viewModelScope.launch {
            repoRepository.setTrusted(repo.id, trusted)
            _state.update { it.copy(pendingTrust = null) }
        }
    }

    fun dismissTrust() = _state.update { it.copy(pendingTrust = null) }

    fun refresh(repo: RepoSummary) {
        if (_state.value.refreshing.contains(repo.id)) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = it.refreshing + repo.id) }
            val fresh = runCatching { repoRepository.refresh(repo.id) }.getOrDefault(false)
            _state.update {
                it.copy(
                    refreshing = it.refreshing - repo.id,
                    message = if (fresh) "Index updated" else "Showing the cached index. Check your connection.",
                )
            }
        }
    }

    fun refreshAll() {
        if (_state.value.refreshingAll) return
        viewModelScope.launch {
            _state.update { it.copy(refreshingAll = true) }
            val failures = runCatching { repoRepository.refreshAll() }.getOrDefault(0)
            _state.update {
                it.copy(
                    refreshingAll = false,
                    message = if (failures == 0) "All repositories updated" else "$failures repository(ies) could not be updated",
                )
            }
        }
    }

    fun setPinned(repo: RepoSummary, pinned: Boolean) = viewModelScope.launch { repoRepository.setPinned(repo.id, pinned) }

    fun askDelete(repo: RepoSummary) = _state.update { it.copy(pendingDelete = repo) }

    fun dismissDelete() = _state.update { it.copy(pendingDelete = null) }

    fun delete(repo: RepoSummary) {
        viewModelScope.launch {
            repoRepository.delete(repo.id)
            _state.update { it.copy(pendingDelete = null, message = "Repository removed. Installed extensions stay installed.") }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}

@Composable
fun RepositoriesScreen(
    onBack: () -> Unit,
    viewModel: RepositoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbar.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        AniTopBar(
            title = "Repositories",
            onBack = onBack,
            actions = {
                if (state.refreshingAll) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(horizontal = 14.dp).size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = viewModel::refreshAll, enabled = state.repos.isNotEmpty()) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh all")
                    }
                }
                IconButton(onClick = { adding = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add repository")
                }
            },
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading -> LoadingState()
                state.repos.isEmpty() -> EmptyState(
                    title = "No repositories",
                    message = "Add a repository by pasting its GitHub-hosted index URL. Nothing is bundled with the app.",
                    actionLabel = "Add repository",
                    onAction = { adding = true },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "reposHeader") {
                        SectionHeader(
                            title = "Extension indexes",
                            subtitle = "${state.repos.size} repository(ies)",
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(state.repos, key = { it.id }) { repo ->
                        RepoCard(
                            repo = repo,
                            refreshing = state.refreshing.contains(repo.id),
                            onRefresh = { viewModel.refresh(repo) },
                            onPinned = { pinned -> viewModel.setPinned(repo, pinned) },
                            onTrust = { trusted -> viewModel.setTrust(repo, trusted) },
                            onDelete = { viewModel.askDelete(repo) },
                        )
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
            onSubmit = viewModel::add,
            onAdded = { repo ->
                adding = false
                viewModel.afterAdd(repo)
            },
        )
    }

    state.pendingTrust?.let { repo ->
        AlertDialog(
            onDismissRequest = viewModel::dismissTrust,
            title = { Text("Trust ${repo.name}?") },
            text = {
                Text(
                    "Extensions from this repository are third-party code that runs inside the app. " +
                        "Trusted repositories install with one tap and can be auto-updated. " +
                        "Untrusted ones always ask before installing.",
                )
            },
            confirmButton = { PillButton("Trust", { viewModel.setTrust(repo, true) }) },
            dismissButton = { TextButton(onClick = { viewModel.setTrust(repo, false) }) { Text("Keep untrusted") } },
        )
    }

    state.pendingDelete?.let { repo ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text("Remove ${repo.name}?") },
            text = { Text("Its index is deleted from this device. Extensions you already installed stay installed until you uninstall them.") },
            confirmButton = { PillButton("Remove", { viewModel.delete(repo) }) },
            dismissButton = { TextButton(onClick = viewModel::dismissDelete) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RepoCard(
    repo: RepoSummary,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onPinned: (Boolean) -> Unit,
    onTrust: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    AniGroup(Modifier.padding(horizontal = 20.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            repo.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (repo.pinned) {
                            Spacer(Modifier.size(6.dp))
                            Icon(
                                Icons.Outlined.PushPin,
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    Text(
                        repo.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (refreshing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Options")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Refresh index") }, onClick = { menu = false; onRefresh() })
                            DropdownMenuItem(
                                text = { Text(if (repo.pinned) "Unpin" else "Pin to top") },
                                onClick = { menu = false; onPinned(!repo.pinned) },
                            )
                            DropdownMenuItem(text = { Text("Remove repository") }, onClick = { menu = false; onDelete() })
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(if (repo.trusted) "Trusted" else "Untrusted")
                if (repo.pinned) Badge("Pinned")
                Text(
                    "${repo.extensionCount} extension(s)" +
                        if (repo.lastUpdatedAt > 0L) " · updated ${formatAgo(repo.lastUpdatedAt)}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            repo.lastError?.let { error ->
                Spacer(Modifier.height(6.dp))
                Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Trust this repository", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (repo.trusted) "Installs with one tap, can auto-update" else "Always asks before installing",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = repo.trusted, onCheckedChange = onTrust)
            }
        }
    }
}

private fun formatAgo(timestamp: Long): String {
    val delta = System.currentTimeMillis() - timestamp
    return when {
        delta < 60_000L -> "just now"
        delta < 3_600_000L -> "${delta / 60_000L} min ago"
        delta < 86_400_000L -> "${delta / 3_600_000L} h ago"
        else -> "${delta / 86_400_000L} d ago"
    }
}
