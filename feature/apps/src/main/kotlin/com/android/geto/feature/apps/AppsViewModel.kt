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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.geto.domain.model.SortLauncherAppsActivityInfo
import com.android.geto.domain.model.SortOrderLauncherAppsActivityInfo
import com.android.geto.domain.model.AppSetting
import com.android.geto.domain.model.SettingType
import com.android.geto.domain.model.AppSettingsResult
import com.android.geto.domain.repository.AppSettingsRepository
import com.android.geto.domain.repository.UserDataRepository
import com.android.geto.domain.usecase.ApplyAppSettingsUseCase
import com.android.geto.domain.usecase.GetLauncherAppsActivityInfosUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Key to label: the settings banking apps usually check. Off on launch, back on when leaving. */
private val DEFAULT_PINNED_SETTINGS = listOf(
    "development_settings_enabled" to "Hide Developer Options",
    "adb_enabled" to "Hide USB Debugging",
    "adb_wifi_enabled" to "Hide Wireless Debugging",
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    getLauncherAppsActivityInfosUseCase: GetLauncherAppsActivityInfosUseCase,
    private val applyAppSettingsUseCase: ApplyAppSettingsUseCase,
    private val appSettingsRepository: AppSettingsRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {
    private var _textFlow = MutableStateFlow<String?>(null)

    val appsUiState =
        getLauncherAppsActivityInfosUseCase(textFlow = _textFlow).map(AppsUiState::Success).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            AppsUiState.Loading,
        )

    fun search(text: String) {
        _textFlow.update { text }
    }

    fun updateSortLauncherAppsActivityInfo(sortLauncherAppsActivityInfo: SortLauncherAppsActivityInfo) {
        viewModelScope.launch {
            userDataRepository.updateSortLauncherAppsActivityInfo(sortLauncherAppsActivityInfo = sortLauncherAppsActivityInfo)
        }
    }

    fun updateSortOrderLauncherAppsActivityInfo(sortOrderLauncherAppsActivityInfo: SortOrderLauncherAppsActivityInfo) {
        viewModelScope.launch {
            userDataRepository.updateSortOrderLauncherAppsActivityInfo(
                sortOrderLauncherAppsActivityInfo = sortOrderLauncherAppsActivityInfo,
            )
        }
    }

    /** Applies the app's settings first, then opens it — so they're in place before it starts. */
    fun launchApp(componentName: String, startApp: (String) -> Unit, onNoPermission: () -> Unit) {
        viewModelScope.launch {
            if (applyAppSettingsUseCase(componentName = componentName) == AppSettingsResult.NoPermission) {
                onNoPermission()
            } else {
                startApp(componentName)
            }
        }
    }

    fun updatePinned(componentName: String, pinned: Boolean) {
        viewModelScope.launch {
            // A pinned app with nothing saved would trigger silently and do nothing,
            // so give it the usual banking-app set to start from.
            if (pinned && appSettingsRepository.getAppSettingsByComponentName(componentName).isEmpty()) {
                DEFAULT_PINNED_SETTINGS.forEach { (key, label) ->
                    appSettingsRepository.upsertAppSetting(
                        AppSetting(
                            enabled = true,
                            settingType = SettingType.GLOBAL,
                            componentName = componentName,
                            label = label,
                            key = key,
                            valueOnLaunch = "0",
                            valueOnRevert = "1",
                        ),
                    )
                }
            }

            userDataRepository.updatePinned(componentName = componentName, pinned = pinned)
        }
    }

    fun updateShowSystem(showSystem: Boolean) {
        viewModelScope.launch {
            userDataRepository.updateShowSystem(showSystem = showSystem)
        }
    }
}
