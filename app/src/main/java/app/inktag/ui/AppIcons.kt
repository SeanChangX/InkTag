package app.inktag.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Launcher icon variants, each backed by an <activity-alias> in the manifest. */
enum class AppIcon(val alias: String, val mipmap: String) {
    Paper("IconPaper", "ic_launcher_paper"),
    Ink("IconInk", "ic_launcher_ink"),
    Crimson("IconCrimson", "ic_launcher_crimson"),
    Ocean("IconOcean", "ic_launcher_ocean");

    fun component(ctx: Context) = ComponentName(ctx.packageName, "app.inktag.$alias")

    companion object {
        fun current(ctx: Context): AppIcon {
            val pm = ctx.packageManager
            return entries.firstOrNull { icon ->
                when (pm.getComponentEnabledSetting(icon.component(ctx))) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == Paper
                    else -> false
                }
            } ?: Paper
        }

        /** Enable the chosen alias first, then disable the rest, so there is always a launcher entry. */
        fun set(ctx: Context, icon: AppIcon) {
            val pm = ctx.packageManager
            pm.setComponentEnabledSetting(icon.component(ctx), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(it.component(ctx), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }
}

/**
 * Renders an adaptive icon the way launchers do: both layers drawn at 108/72 scale (only the inner
 * 72dp is visible) and clipped to a rounded square, as most launchers show it.
 */
@Composable
fun LauncherIconImage(icon: AppIcon, modifier: Modifier = Modifier, corner: androidx.compose.ui.unit.Dp = 16.dp) {
    val (bg, fg) = when (icon) {
        AppIcon.Paper -> app.inktag.R.drawable.ic_launcher_paper_background to app.inktag.R.drawable.ic_launcher_paper_foreground
        AppIcon.Ink -> app.inktag.R.drawable.ic_launcher_ink_background to app.inktag.R.drawable.ic_launcher_ink_foreground
        AppIcon.Crimson -> app.inktag.R.drawable.ic_launcher_crimson_background to app.inktag.R.drawable.ic_launcher_crimson_foreground
        AppIcon.Ocean -> app.inktag.R.drawable.ic_launcher_ocean_background to app.inktag.R.drawable.ic_launcher_ocean_foreground
    }
    Box(modifier.clip(RoundedCornerShape(corner))) {
        listOf(bg, fg).forEach { id ->
            Image(
                androidx.compose.ui.res.painterResource(id), null,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f),
            )
        }
    }
}

