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
package com.android.geto.platform.launcherapps

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.Process.myUserHandle
import android.os.UserHandle
import com.android.geto.common.ApplicationScope
import com.android.geto.domain.common.dispatcher.Dispatcher
import com.android.geto.domain.common.dispatcher.GetoDispatchers.Default
import com.android.geto.domain.model.LauncherAppsActivityInfo
import com.android.geto.domain.platform.LauncherAppsWrapper
import com.android.geto.domain.platform.PackageManagerWrapper
import com.android.geto.platform.drawable.AndroidDrawableWrapper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

private const val ICON_SIZE_DP = 56

internal class DefaultLauncherAppsWrapper @Inject constructor(
    @param:Dispatcher(Default) private val defaultDispatcher: CoroutineDispatcher,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:ApplicationContext private val context: Context,
    private val androidDrawableWrapper: AndroidDrawableWrapper,
    private val packageManagerWrapper: PackageManagerWrapper,
) : LauncherAppsWrapper,
    AndroidLauncherAppsWrapper {
    private val launcherApps =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    /** Encoded icons, keyed by component + update time so app updates refresh them. */
    private val iconCache = ConcurrentHashMap<String, ByteArray>()

    private val iconSizePx = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt()

    // Shared and replayed so reopening the apps screen shows the last list instantly.
    private val activityListFlow = callbackFlow {
        // Conflated: a burst of package events triggers one reload, not one per event.
        val reload = Channel<Unit>(Channel.CONFLATED).apply { trySend(Unit) }

        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String?, user: UserHandle?) {
                reload.trySend(Unit)
            }

            override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
                reload.trySend(Unit)
            }

            override fun onPackageChanged(packageName: String?, user: UserHandle?) {
                reload.trySend(Unit)
            }

            override fun onPackagesAvailable(
                packageNames: Array<out String>?,
                user: UserHandle?,
                replacing: Boolean,
            ) {
                reload.trySend(Unit)
            }

            override fun onPackagesUnavailable(
                packageNames: Array<out String>?,
                user: UserHandle?,
                replacing: Boolean,
            ) {
                reload.trySend(Unit)
            }
        }

        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))

        launch {
            for (unit in reload) loadActivityList()
        }

        awaitClose {
            launcherApps.unregisterCallback(callback)
        }
    }.distinctUntilChanged()
        .flowOn(defaultDispatcher)
        .shareIn(appScope, SharingStarted.WhileSubscribed(60_000), replay = 1)

    override fun getActivityListFlow(): Flow<List<LauncherAppsActivityInfo>> = activityListFlow

    /** Sends names first (icons from cache only), then the full list once missing icons are built in parallel. */
    private suspend fun ProducerScope<List<LauncherAppsActivityInfo>>.loadActivityList() = coroutineScope {
        val launcherActivityInfos = launcherApps.getActivityList(null, myUserHandle())

        val apps = launcherActivityInfos.map { async { it.toLauncherAppsActivityInfo() } }.awaitAll()

        send(apps)

        if (apps.none { it.activityIcon == null }) return@coroutineScope

        val withIcons = apps.zip(launcherActivityInfos).map { (app, launcherActivityInfo) ->
            async {
                if (app.activityIcon != null) return@async app

                val icon = androidDrawableWrapper.toByteArray(
                    drawable = launcherActivityInfo.getIcon(0),
                    size = iconSizePx,
                )
                iconCache[iconKey(app)] = icon
                app.copy(activityIcon = icon)
            }
        }.awaitAll()

        send(withIcons)
    }

    private suspend fun LauncherActivityInfo.toLauncherAppsActivityInfo(): LauncherAppsActivityInfo {
        val app = LauncherAppsActivityInfo(
            componentName = componentName.flattenToString(),
            packageName = applicationInfo.packageName,
            activityIcon = null,
            activityLabel = label.toString(),
            firstInstallTime = firstInstallTime,
            lastUpdateTime = packageManagerWrapper.getLastInstallTime(packageName = applicationInfo.packageName),
            isSystem = packageManagerWrapper.isSystem(flags = applicationInfo.flags),
        )

        return app.copy(activityIcon = iconCache[iconKey(app)])
    }

    private fun iconKey(app: LauncherAppsActivityInfo) = "${app.componentName}@${app.lastUpdateTime}"

    override fun startMainActivity(componentName: String) {
        try {
            launcherApps.startMainActivity(
                ComponentName.unflattenFromString(componentName),
                myUserHandle(),
                null,
                null,
            )
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
}
