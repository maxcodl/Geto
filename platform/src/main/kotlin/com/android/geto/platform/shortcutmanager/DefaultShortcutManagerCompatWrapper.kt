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
package com.android.geto.platform.shortcutmanager

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.res.Resources
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.get
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.android.geto.domain.common.dispatcher.Dispatcher
import com.android.geto.domain.common.dispatcher.GetoDispatchers.Default
import com.android.geto.domain.model.GetoShortcutInfoCompat
import com.android.geto.domain.platform.ShortcutManagerCompatWrapper
import com.android.geto.domain.platform.ShortcutManagerCompatWrapper.Companion.SHORTCUT_EXTRA_COMPONENT_NAME
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class DefaultShortcutManagerCompatWrapper @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Dispatcher(Default) private val defaultDispatcher: CoroutineDispatcher,
) : ShortcutManagerCompatWrapper {
    override fun isRequestPinShortcutSupported(): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    override fun requestPinShortcut(
        componentName: String,
        icon: ByteArray?,
        id: String,
        shortLabel: String,
        longLabel: String,
    ): Boolean = ShortcutManagerCompat.requestPinShortcut(
        context,
        asShortcutInfoCompat(
            componentName = componentName,
            icon = icon,
            id = id,
            shortLabel = shortLabel,
            longLabel = longLabel,
        ),
        null,
    )

    override fun updateShortcuts(
        componentName: String,
        icon: ByteArray?,
        id: String,
        shortLabel: String,
        longLabel: String,
    ): Boolean = ShortcutManagerCompat.updateShortcuts(
        context,
        listOf(
            asShortcutInfoCompat(
                componentName = componentName,
                icon = icon,
                id = id,
                shortLabel = shortLabel,
                longLabel = longLabel,
            ),
        ),
    )

    override suspend fun getShortcuts(): List<GetoShortcutInfoCompat> = withContext(defaultDispatcher) {
        ShortcutManagerCompat.getShortcuts(
            context,
            ShortcutManagerCompat.FLAG_MATCH_PINNED,
        ).map { it.asGetoShortcutInfoCompat() }
    }

    private fun ShortcutInfoCompat.asGetoShortcutInfoCompat(): GetoShortcutInfoCompat = GetoShortcutInfoCompat(
        id = id,
        shortLabel = shortLabel.toString(),
        longLabel = longLabel.toString(),
    )

    private fun asShortcutInfoCompat(
        componentName: String,
        icon: ByteArray?,
        id: String,
        shortLabel: String,
        longLabel: String,
    ): ShortcutInfoCompat {
        val shortcutIntent = Intent().apply {
            action = Intent.ACTION_VIEW
            // TODO: Do not hard code the className for ShortcutActivity
            setClassName(context.packageName, "com.android.geto.activity.shortcut.ShortcutActivity")
            putExtra(SHORTCUT_EXTRA_COMPONENT_NAME, componentName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        return ShortcutInfoCompat.Builder(context, id).apply {
            val themedIcon = iconPackIcon(componentName) ?: themedIcon(componentName)

            if (themedIcon != null) {
                setIcon(themedIcon)
            } else {
                icon?.let {
                    val bitmapIcon = BitmapFactory.decodeByteArray(it, 0, it.size)

                    setIcon(IconCompat.createWithBitmap(bitmapIcon))
                }
            }

            setShortLabel(shortLabel)
            setLongLabel(longLabel)
            setIntent(shortcutIntent)
        }.build()
    }

    /**
     * Launchers don't apply icon packs to shortcuts, so look the app up in an installed
     * pack's appfilter (standard ADW/Nova format) and use that drawable directly.
     */
    private fun iconPackIcon(componentName: String): IconCompat? {
        val component = ComponentName.unflattenFromString(componentName) ?: return null

        for (pack in iconPackPackages()) {
            val resources = try {
                context.packageManager.getResourcesForApplication(pack)
            } catch (_: PackageManager.NameNotFoundException) {
                continue
            }

            val drawableName = findInAppFilter(resources, pack, component) ?: continue

            @SuppressLint("DiscouragedApi")
            val id = resources.getIdentifier(drawableName, "drawable", pack)
            if (id == 0) continue

            val drawable = ResourcesCompat.getDrawable(resources, id, null) ?: continue

            val bitmap = drawable.toBitmap(ICON_PACK_SIZE_PX, ICON_PACK_SIZE_PX, Bitmap.Config.ARGB_8888)

            return IconCompat.createWithBitmap(matchLauncherBackground(bitmap))
        }

        return null
    }

    /**
     * The launcher repaints pack icons onto its own background, but our shortcut bitmap
     * keeps the pack's stored colour. Shift every pixel by the difference between the
     * pack background (sampled near the top edge) and the launcher's, so edges stay smooth.
     */
    private fun matchLauncherBackground(source: Bitmap): Bitmap {
        val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
        val sample = bitmap[bitmap.width / 2, bitmap.height / 10]

        // Glyph-only drawable: nothing to recolour.
        if (Color.alpha(sample) < 200) return bitmap

        val dr = Color.red(LAUNCHER_ICON_BACKGROUND) - Color.red(sample)
        val dg = Color.green(LAUNCHER_ICON_BACKGROUND) - Color.green(sample)
        val db = Color.blue(LAUNCHER_ICON_BACKGROUND) - Color.blue(sample)

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = Color.argb(
                Color.alpha(p),
                (Color.red(p) + dr).coerceIn(0, 255),
                (Color.green(p) + dg).coerceIn(0, 255),
                (Color.blue(p) + db).coerceIn(0, 255),
            )
        }

        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return bitmap
    }

    private fun iconPackPackages(): List<String> {
        val fromIntents = ICON_PACK_ACTIONS.flatMap { action ->
            context.packageManager.queryIntentActivities(Intent(action), 0)
                .map { it.activityInfo.packageName }
        }

        // Nothing's pack doesn't register the standard intents; try it first since
        // it's what Nothing Launcher uses.
        return (listOf(NOTHING_ICON_PACK) + fromIntents).distinct()
    }

    /** Exact component match first, then any entry for the same package. */
    @SuppressLint("DiscouragedApi")
    private fun findInAppFilter(resources: Resources, pack: String, component: ComponentName): String? {
        val parser: XmlPullParser = resources.getIdentifier("appfilter", "xml", pack).let { xmlId ->
            if (xmlId != 0) {
                resources.getXml(xmlId)
            } else {
                try {
                    XmlPullParserFactory.newInstance().newPullParser().apply {
                        setInput(resources.assets.open("appfilter.xml"), null)
                    }
                } catch (_: IOException) {
                    return null
                }
            }
        }

        val exact = "ComponentInfo{${component.packageName}/${component.className}}"
        val packagePrefix = "ComponentInfo{${component.packageName}/"
        var packageMatch: String? = null

        try {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue

                val entry = parser.getAttributeValue(null, "component") ?: continue
                val drawable = parser.getAttributeValue(null, "drawable") ?: continue

                if (entry == exact) return drawable
                if (packageMatch == null && entry.startsWith(packagePrefix)) packageMatch = drawable
            }
        } catch (_: XmlPullParserException) {
            return packageMatch
        }

        return packageMatch
    }

    /**
     * Launchers can't theme a bitmap shortcut icon, so draw the themed look ourselves:
     * the app's monochrome layer tinted on a solid background, using the same system
     * colours as Launcher3's themed icons. Null when the app ships no monochrome layer.
     */
    private fun themedIcon(componentName: String): IconCompat? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null

        val drawable = try {
            context.packageManager.getActivityIcon(
                ComponentName.unflattenFromString(componentName) ?: return null,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }

        val monochrome = (drawable as? AdaptiveIconDrawable)?.monochrome?.mutate() ?: return null

        val isDark = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        val background = context.getColor(
            if (isDark) android.R.color.system_neutral1_800 else android.R.color.system_accent1_100,
        )
        val foreground = context.getColor(
            if (isDark) android.R.color.system_accent1_100 else android.R.color.system_neutral2_700,
        )

        // Full 108dp adaptive layer; the launcher masks it to its own shape.
        val bitmap = createBitmap(ADAPTIVE_ICON_SIZE_PX, ADAPTIVE_ICON_SIZE_PX)

        Canvas(bitmap).apply {
            drawColor(background)
            monochrome.setBounds(0, 0, ADAPTIVE_ICON_SIZE_PX, ADAPTIVE_ICON_SIZE_PX)
            monochrome.setTint(foreground)
            monochrome.draw(this)
        }

        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }
}

private const val ADAPTIVE_ICON_SIZE_PX = 432
private const val ICON_PACK_SIZE_PX = 192
private const val NOTHING_ICON_PACK = "com.nothing.icon"

/** Nothing Launcher's dark icon background, sampled from a home-screen screenshot. */
private const val LAUNCHER_ICON_BACKGROUND = 0xFF1E1B19.toInt()
private val ICON_PACK_ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
