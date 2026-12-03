package app.farvater.vpn.vpn

import app.farvater.vpn.data.localizedString
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.farvater.vpn.R
import app.farvater.vpn.data.AppIcons

class VpnWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, VpnBus.state.value)
    }

    companion object {
        private const val OFF_TINT = 0xFF9AA0A6.toInt()

        fun refresh(context: Context, state: VpnState) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, VpnWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, state)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, state: VpnState) {
            val on = state is VpnState.Connected || state is VpnState.Connecting
            val toggle = PendingIntent.getActivity(
                context,
                0,
                Intent(context, ToggleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val icon = AppIcons.current(context)
            val views = RemoteViews(context.packageName, R.layout.widget_vpn).apply {
                setInt(R.id.widget_button, "setBackgroundResource", if (on) icon.widget else R.drawable.widget_off)
                setImageViewResource(R.id.widget_icon, if (on) icon.foreground else icon.monochrome)
                setInt(R.id.widget_icon, "setColorFilter", if (on) 0 else OFF_TINT)
                setContentDescription(
                    R.id.widget_button,
                    if (on) context.localizedString(R.string.widget_on) else context.localizedString(R.string.widget_off),
                )
                setOnClickPendingIntent(R.id.widget_button, toggle)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
