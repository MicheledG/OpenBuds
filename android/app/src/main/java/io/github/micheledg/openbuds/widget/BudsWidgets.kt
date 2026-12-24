// SPDX-License-Identifier: GPL-3.0-or-later
// Home-screen widgets: a small one (mode toggle and battery) and a medium one
// (battery rings, the three modes and the noise-cancelling level). Both use
// the wallpaper's dynamic colors through GlanceTheme.
package io.github.micheledg.openbuds.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.ui.MainActivity
import io.github.micheledg.openbuds.ui.Samples

object BudsWidgets {
    suspend fun refreshAll(context: Context) {
        SmallBudsWidget().updateAll(context)
        MediumBudsWidget().updateAll(context)
    }

    /**
     * What the widget picker shows, from Android 15; earlier it shows the app's icon. Android
     * allows few of these calls an hour, so one follows each installed version.
     */
    suspend fun publishPreviews(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val prefs = context.getSharedPreferences("widget_previews", Context.MODE_PRIVATE)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        if (prefs.getLong("installed", 0) == version) return
        val manager = GlanceAppWidgetManager(context)
        val done = runCatching {
            listOf(SmallBudsWidgetReceiver::class, BudsWidgetReceiver::class)
                .all { manager.setWidgetPreviews(it) == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }
        }.getOrDefault(false)
        if (done) prefs.edit().putLong("installed", version).apply()
    }
}

class SmallBudsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 48.dp), DpSize(180.dp, 48.dp), DpSize(110.dp, 110.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        BudsController.init(context)
        provideContent {
            val snapshot by BudsRepository.snapshot.collectAsState()
            GlanceTheme { SmallContent(snapshot) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { GlanceTheme { SmallContent(Samples.both) } }
    }
}

class MediumBudsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 110.dp), DpSize(250.dp, 180.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        BudsController.init(context)
        provideContent {
            val snapshot by BudsRepository.snapshot.collectAsState()
            GlanceTheme { MediumContent(snapshot) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { GlanceTheme { MediumContent(Samples.both) } }
    }
}

@Composable
fun SmallContent(snapshot: BudsSnapshot) {
    val context = LocalContext.current
    val presence = DevicePresence.of(snapshot)
    val state = snapshot.state
    val mode = state?.listeningMode.takeIf { presence.isConnected }
    val size = LocalSize.current
    val tall = size.height >= 100.dp
    val canToggle = mode != null && WritePolicy.canSetMode(state)
    val toggle = if (presence.isConnected) {
        if (canToggle) actionRunCallback<CycleModeAction>() else actionStartActivity<MainActivity>()
    } else {
        actionRunCallback<ConnectAction>()
    }
    val iconLabel = mode?.let { context.getString(Format.modeLabel(it)) } ?: context.getString(Format.presenceLabel(presence))

    val button = @Composable {
        Box(
            GlanceModifier
                .size(if (tall) 56.dp else 40.dp)
                .background(if (mode != null && mode != ListeningMode.Normal) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
                .cornerRadius(if (tall) 20.dp else 14.dp)
                .clickable(toggle)
                .semantics { contentDescription = iconLabel },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(mode?.let(Format::modeIcon) ?: Format.presenceIcon(presence)),
                contentDescription = null,
                modifier = GlanceModifier.size(if (tall) 28.dp else 22.dp),
                colorFilter = ColorFilter.tint(
                    if (mode != null && mode != ListeningMode.Normal) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer,
                ),
            )
        }
    }
    val title = mode?.let { context.getString(Format.modeLabel(it)) } ?: Format.deviceName(context, snapshot.profile)
    val subtitle = if (presence.isConnected && state != null) smallBattery(context, state.left?.percent, state.right?.percent, state.case?.percent)
    else context.getString(Format.presenceLabel(presence))

    val root = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp)
        .padding(10.dp).clickable(actionStartActivity<MainActivity>())
    if (tall) {
        Column(root, horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
            button()
            Spacer(GlanceModifier.height(8.dp))
            Text(title, maxLines = 1, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface, textAlign = TextAlign.Center))
            Text(subtitle, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant, textAlign = TextAlign.Center))
        }
    } else {
        Row(root, verticalAlignment = Alignment.CenterVertically) {
            button()
            Spacer(GlanceModifier.width(10.dp))
            Column {
                Text(title, maxLines = 1, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface))
                Text(subtitle, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
            }
        }
    }
}

private fun smallBattery(context: Context, left: Int?, right: Int?, case: Int?): String {
    val buds = listOfNotNull(left, right).minOrNull()
    return when {
        buds != null && case != null -> context.getString(R.string.tile_battery, buds, case)
        buds != null -> "$buds%"
        case != null -> context.getString(R.string.tile_case_only, case)
        else -> "–"
    }
}

@Composable
fun MediumContent(snapshot: BudsSnapshot) {
    val context = LocalContext.current
    val presence = DevicePresence.of(snapshot)
    val state = snapshot.state
    val tall = LocalSize.current.height >= 170.dp
    Column(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(28.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp).clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(Format.presenceIcon(presence)), contentDescription = null,
                modifier = GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                Format.deviceName(context, snapshot.profile), maxLines = 1,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
            )
            // Without batteries the line below says the status; twice would cut it off here.
            if (presence.isConnected && state != null) {
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    context.getString(Format.presenceLabel(presence)), maxLines = 1,
                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        if (!presence.isConnected || state == null) {
            Text(
                Format.summary(context, snapshot),
                style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
            )
            Spacer(GlanceModifier.height(8.dp))
            Pill(context.getString(R.string.action_connect), selected = true, actionRunCallback<ConnectAction>())
            return@Column
        }
        Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Ring(context, R.string.left, BatteryReading.bud(state.left, presence))
            Spacer(GlanceModifier.width(14.dp))
            Ring(context, R.string.right, BatteryReading.bud(state.right, presence))
            Spacer(GlanceModifier.width(14.dp))
            Ring(context, R.string.case_label, BatteryReading.case(state.case))
        }
        Spacer(GlanceModifier.height(8.dp))
        val canSetMode = WritePolicy.canSetMode(state)
        Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ListeningMode.entries.forEachIndexed { i, mode ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                ModeButton(context, mode, selected = state.listeningMode == mode, enabled = canSetMode)
            }
        }
        val level = state.noiseCancelingLevel
        if (tall && level != null && state.listeningMode == ListeningMode.NoiseCanceling) {
            Spacer(GlanceModifier.height(6.dp))
            val canSetLevel = WritePolicy.canSetLevel(state)
            Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                if (canSetLevel && level > 1) LevelButton("−", context.getString(R.string.a11y_level_down), level - 1)
                Text(
                    context.getString(R.string.anc_short, level),
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
                    modifier = GlanceModifier.padding(horizontal = 12.dp),
                )
                if (canSetLevel && level < 5) LevelButton("+", context.getString(R.string.a11y_level_up), level + 1)
            }
        }
    }
}

@Composable
private fun Ring(context: Context, part: Int, reading: BatteryReading) {
    val color = when {
        reading.isLow -> GlanceTheme.colors.error
        reading.isCharging -> GlanceTheme.colors.tertiary
        else -> GlanceTheme.colors.primary
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = GlanceModifier.semantics { contentDescription = Format.readingDescription(context, part, reading) },
    ) {
        Box(GlanceModifier.size(48.dp), contentAlignment = Alignment.Center) {
            Image(
                ImageProvider(RingBitmaps.track), contentDescription = null, modifier = GlanceModifier.size(48.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.secondaryContainer),
            )
            Image(
                ImageProvider(RingBitmaps.arc(reading.percent ?: 0)), contentDescription = null, modifier = GlanceModifier.size(48.dp),
                colorFilter = ColorFilter.tint(color),
            )
            Text(
                Format.reading(context, reading).let { if (reading.percent == null && reading.inCase) "—" else it },
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
            )
        }
        Text(context.getString(part), style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
    }
}

@Composable
private fun ModeButton(context: Context, mode: ListeningMode, selected: Boolean, enabled: Boolean) {
    val label = context.getString(Format.modeLabel(mode))
    var modifier = GlanceModifier
        .width(64.dp).height(40.dp)
        .background(if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
        .cornerRadius(if (selected) 14.dp else 20.dp)
        .semantics { contentDescription = label }
    if (enabled && !selected) modifier = modifier.clickable(actionRunCallback<SetModeAction>(actionParametersOf(SetModeAction.mode to mode.name)))
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(Format.modeIcon(mode)), contentDescription = null, modifier = GlanceModifier.size(22.dp),
            colorFilter = ColorFilter.tint(if (selected) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer),
        )
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, action: androidx.glance.action.Action) {
    Box(
        GlanceModifier.height(40.dp).padding(horizontal = 20.dp)
            .background(if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
            .cornerRadius(20.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (selected) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer))
    }
}

@Composable
private fun LevelButton(text: String, description: String, target: Int) {
    Box(
        GlanceModifier.size(32.dp).background(GlanceTheme.colors.secondaryContainer).cornerRadius(16.dp)
            .clickable(actionRunCallback<SetLevelAction>(actionParametersOf(SetLevelAction.level to target)))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = 18.sp, color = GlanceTheme.colors.onSecondaryContainer))
    }
}

/** White rings, tinted by the widget's colors; drawn once per level. */
internal object RingBitmaps {
    private const val SIZE = 144
    private const val STROKE = 14f
    private val cache = HashMap<Int, Bitmap>()

    val track: Bitmap by lazy { draw(sweep = 360f) }

    fun arc(percent: Int): Bitmap {
        val p = percent.coerceIn(0, 100) / 5 * 5
        return synchronized(cache) { cache.getOrPut(p) { draw(sweep = 360f * p / 100f) } }
    }

    private fun draw(sweep: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE
            strokeCap = Paint.Cap.ROUND
            color = android.graphics.Color.WHITE
        }
        val inset = STROKE / 2 + 1
        if (sweep > 0f) Canvas(bitmap).drawArc(RectF(inset, inset, SIZE - inset, SIZE - inset), -90f, sweep, false, paint)
        return bitmap
    }
}

class ConnectAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsController.connectOrRefresh(context)
    }
}

class CycleModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsController.init(context)
        BudsController.cycleMode()
    }
}

class SetModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsController.init(context)
        val target = parameters[mode]?.let { name -> ListeningMode.entries.firstOrNull { it.name == name } } ?: return
        BudsController.setMode(target)
    }

    companion object {
        val mode = ActionParameters.Key<String>("mode")
    }
}

class SetLevelAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsController.init(context)
        BudsController.setLevel(parameters[level] ?: return)
    }

    companion object {
        val level = ActionParameters.Key<Int>("level")
    }
}

class SmallBudsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallBudsWidget()
}

/** Keeps the name of the earlier single widget, so widgets already placed survive the update. */
class BudsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediumBudsWidget()
}
