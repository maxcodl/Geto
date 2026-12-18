/*
 *
 *   Copyright 2023 Einstein Blanco
 *
 *   Licensed under the GNU General Public License v3.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *       https://www.gnu.org/licenses/gpl-3.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 *
 */
package com.android.geto.feature.apps

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.android.geto.ui.local.LocalLauncherApps
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.geto.common.hasUsageAccess
import com.android.geto.common.openUsageAccessSettings
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.android.geto.designsystem.icon.GetoIcons
import com.android.geto.domain.model.LauncherAppsActivityInfo
import com.android.geto.domain.model.LauncherAppsActivityInfoData
import com.android.geto.domain.model.SortLauncherAppsActivityInfo
import com.android.geto.domain.model.SortOrderLauncherAppsActivityInfo
import com.android.geto.feature.apps.dialog.SortLauncherAppsActivityInfoDialog
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun AppsRoute(
    modifier: Modifier = Modifier,
    viewModel: AppsViewModel = hiltViewModel(),
    onClickApp: (
        componentName: String,
        activityLabel: String,
    ) -> Unit,
) {
    val appListUiState by viewModel.appsUiState.collectAsStateWithLifecycle()

    val launcherApps = LocalLauncherApps.current

    var showNoPermission by remember { mutableStateOf(false) }

    if (showNoPermission) {
        AlertDialog(
            onDismissRequest = { showNoPermission = false },
            title = { Text("Permission needed") },
            text = {
                Column {
                    Text("Run this once via ADB, then try again:")
                    SelectionContainer {
                        Text("adb shell pm grant com.android.geto android.permission.WRITE_SECURE_SETTINGS")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showNoPermission = false }) { Text("Okay") } },
        )
    }

    AppsScreen(
        modifier = modifier,
        appsUiState = appListUiState,
        onClickApp = onClickApp,
        onSearch = viewModel::search,
        onUpdateSortLauncherAppsActivityInfo = viewModel::updateSortLauncherAppsActivityInfo,
        onUpdateSortOrderLauncherAppsActivityInfo = viewModel::updateSortOrderLauncherAppsActivityInfo,
        onUpdateShowSystem = viewModel::updateShowSystem,
        onUpdatePinned = viewModel::updatePinned,
        onLaunchApp = { componentName ->
            viewModel.launchApp(
                componentName,
                launcherApps::startMainActivity,
                onNoPermission = { showNoPermission = true },
            )
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@VisibleForTesting
@Composable
internal fun AppsScreen(
    modifier: Modifier = Modifier,
    appsUiState: AppsUiState,
    onClickApp: (
        componentName: String,
        activityLabel: String,
    ) -> Unit,
    onSearch: (String) -> Unit,
    onUpdateSortLauncherAppsActivityInfo: (SortLauncherAppsActivityInfo) -> Unit,
    onUpdateSortOrderLauncherAppsActivityInfo: (SortOrderLauncherAppsActivityInfo) -> Unit,
    onUpdateShowSystem: (Boolean) -> Unit,
    onUpdatePinned: (componentName: String, pinned: Boolean) -> Unit = { _, _ -> },
    onLaunchApp: (componentName: String) -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (appsUiState) {
            AppsUiState.Loading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }

            is AppsUiState.Success -> {
                Success(
                    modifier = modifier,
                    launcherAppsActivityInfoData = appsUiState.launcherAppsActivityInfoData,
                    onClickApp = onClickApp,
                    onSearch = onSearch,
                    onUpdateSortLauncherAppsActivityInfo = onUpdateSortLauncherAppsActivityInfo,
                    onUpdateSortOrderLauncherAppsActivityInfo = onUpdateSortOrderLauncherAppsActivityInfo,
                    onUpdateShowSystem = onUpdateShowSystem,
                    onUpdatePinned = onUpdatePinned,
                    onLaunchApp = onLaunchApp,
                )
            }
        }
    }
}

@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
private fun Success(
    modifier: Modifier = Modifier,
    launcherAppsActivityInfoData: LauncherAppsActivityInfoData,
    onClickApp: (
        componentName: String,
        activityLabel: String,
    ) -> Unit,
    onSearch: (String) -> Unit,
    onUpdateSortLauncherAppsActivityInfo: (SortLauncherAppsActivityInfo) -> Unit,
    onUpdateSortOrderLauncherAppsActivityInfo: (SortOrderLauncherAppsActivityInfo) -> Unit,
    onUpdateShowSystem: (Boolean) -> Unit,
    onUpdatePinned: (componentName: String, pinned: Boolean) -> Unit,
    onLaunchApp: (componentName: String) -> Unit,
) {
    val context = LocalContext.current

    val (pinnedApps, otherApps) = launcherAppsActivityInfoData.launcherAppsActivityInfos.partition {
        it.componentName in launcherAppsActivityInfoData.userData.pinnedComponentNames
    }

    val searchBarState = rememberSearchBarState()

    val textFieldState = rememberTextFieldState()

    val scope = rememberCoroutineScope()

    var showSortLauncherAppsActivityInfoDialog by remember { mutableStateOf(false) }

    LaunchedEffect(key1 = textFieldState) {
        snapshotFlow { textFieldState.text }.debounce(500.milliseconds)
            .distinctUntilChanged()
            .onEach {
                onSearch(it.toString())
            }.collect()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SearchBar(
            modifier = modifier
                .fillMaxWidth()
                .padding(5.dp),
            state = searchBarState,
            inputField = {
                SearchBarDefaults.InputField(
                    textFieldState = textFieldState,
                    searchBarState = searchBarState,
                    leadingIcon = {
                        Icon(
                            imageVector = GetoIcons.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                showSortLauncherAppsActivityInfoDialog = true
                            },
                        ) {
                            Icon(
                                imageVector = GetoIcons.Sort,
                                contentDescription = null,
                            )
                        }
                    },
                    onSearch = {
                        scope.launch {
                            searchBarState.animateToCollapsed()
                        }
                    },
                    placeholder = {
                        Text(text = stringResource(R.string.search))
                    },
                )
            },
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(300.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (pinnedApps.isNotEmpty()) {
                item(key = "pinned", span = { GridItemSpan(maxLineSpan) }) {
                    PinnedApps(
                        apps = pinnedApps,
                        onLaunchApp = onLaunchApp,
                        onClickSettings = onClickApp,
                        onUnpin = { onUpdatePinned(it, false) },
                    )
                }
            }

            items(
                items = otherApps,
                key = { it.componentName },
            ) { launcherAppsActivityInfo ->
                AppItem(
                    launcherAppsActivityInfo = launcherAppsActivityInfo,
                    onClickApp = onClickApp,
                    onClickPin = {
                        // Pinned apps trigger automatically, which needs usage access.
                        if (!context.hasUsageAccess()) context.openUsageAccessSettings()
                        onUpdatePinned(launcherAppsActivityInfo.componentName, true)
                    },
                )
            }
        }
    }

    if (showSortLauncherAppsActivityInfoDialog) {
        SortLauncherAppsActivityInfoDialog(
            sortLauncherAppsActivityInfo = launcherAppsActivityInfoData.userData.sortLauncherAppsActivityInfo,
            sortOrderLauncherAppsActivityInfo = launcherAppsActivityInfoData.userData.sortOrderLauncherAppsActivityInfo,
            showSystem = launcherAppsActivityInfoData.userData.showSystem,
            onDismissRequest = {
                showSortLauncherAppsActivityInfoDialog = false
            },
            onUpdateSortLauncherAppsActivityInfo = onUpdateSortLauncherAppsActivityInfo,
            onUpdateSortOrderLauncherAppsActivityInfo = onUpdateSortOrderLauncherAppsActivityInfo,
            onUpdateShowSystem = onUpdateShowSystem,
        )
    }
}

@Composable
private fun AppItem(
    modifier: Modifier = Modifier,
    launcherAppsActivityInfo: LauncherAppsActivityInfo,
    onClickApp: (
        componentName: String,
        activityLabel: String,
    ) -> Unit,
    onClickPin: () -> Unit,
) {
    ListItem(
        modifier = modifier
            .clickable {
                onClickApp(
                    launcherAppsActivityInfo.componentName,
                    launcherAppsActivityInfo.activityLabel,
                )
            },
        headlineContent = {
            Text(
                text = launcherAppsActivityInfo.activityLabel,
            )
        },
        supportingContent = {
            Text(
                text = launcherAppsActivityInfo.packageName,
            )
        },
        leadingContent = {
            AsyncImage(
                modifier = Modifier.size(50.dp),
                model = launcherAppsActivityInfo.activityIcon,
                contentDescription = null,
            )
        },
        trailingContent = {
            IconButton(onClick = onClickPin) {
                Icon(
                    imageVector = GetoIcons.Unpinned,
                    contentDescription = stringResource(R.string.pin),
                )
            }
        },
    )
}

private const val PINNED_COLUMNS = 4

/** Launcher-style grid: tap opens the app with its settings applied, long-press shows options. */
@Composable
private fun PinnedApps(
    apps: List<LauncherAppsActivityInfo>,
    onLaunchApp: (componentName: String) -> Unit,
    onClickSettings: (componentName: String, activityLabel: String) -> Unit,
    onUnpin: (componentName: String) -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        apps.chunked(PINNED_COLUMNS).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { app ->
                    PinnedApp(
                        modifier = Modifier.weight(1f),
                        app = app,
                        onLaunchApp = onLaunchApp,
                        onClickSettings = onClickSettings,
                        onUnpin = onUnpin,
                    )
                }
                // Keep icons in their columns when the last row isn't full.
                repeat(PINNED_COLUMNS - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }

        HorizontalDivider()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedApp(
    modifier: Modifier = Modifier,
    app: LauncherAppsActivityInfo,
    onLaunchApp: (componentName: String) -> Unit,
    onClickSettings: (componentName: String, activityLabel: String) -> Unit,
    onUnpin: (componentName: String) -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AsyncImage(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = { onLaunchApp(app.componentName) },
                        onLongClick = { showMenu = true },
                    ),
                model = app.activityIcon,
                contentDescription = app.activityLabel,
            )

            Text(
                modifier = Modifier.padding(top = 4.dp),
                text = app.activityLabel,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.app_settings)) },
                onClick = {
                    showMenu = false
                    onClickSettings(app.componentName, app.activityLabel)
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.unpin)) },
                onClick = {
                    showMenu = false
                    onUnpin(app.componentName)
                },
            )
        }
    }
}
