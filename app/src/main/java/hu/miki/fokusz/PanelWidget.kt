package hu.miki.fokusz

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/** A bal panel tetején ülő egyetlen widget-hely: kiválasztás, engedély, beállítás, megjelenítés. */
class PanelWidget(private val act: Activity, private val slot: FrameLayout, private val heightDp: Int,
                  private val onChange: (String?) -> Unit) {

    companion object {
        const val REQ_BIND = 7101
        const val REQ_CONF = 7102
        private const val HOST_ID = 2026
        private const val KEY = "panel_widget_id"
    }

    /** A widget saját görgetése elsőbbséget kap a panel görgetésével szemben. */
    private class GrabView(c: Context) : AppWidgetHostView(c) {
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
            return super.onInterceptTouchEvent(ev)
        }
    }

    private val host = object : AppWidgetHost(act.applicationContext, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = GrabView(context)
    }
    private val mgr = AppWidgetManager.getInstance(act)
    private val prefs = act.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
    private var pending = -1

    val currentId: Int get() = prefs.getInt(KEY, -1)

    fun start() { try { host.startListening() } catch (_: Throwable) {} }
    fun stop() { try { host.stopListening() } catch (_: Throwable) {} }

    /** A mentett widget felrajzolása; ha eltűnt (az app törölte), üres hely. */
    fun attach() {
        slot.removeAllViews()
        val id = currentId
        val info = if (id >= 0) mgr.getAppWidgetInfo(id) else null
        if (info == null) {
            if (id >= 0) { prefs.edit().remove(KEY).apply() }
            slot.visibility = View.GONE
            onChange(null)
            return
        }
        val v = host.createView(act.applicationContext, id, info)
        v.setAppWidget(id, info)
        val dm = act.resources.displayMetrics
        val wDp = dm.widthPixels / dm.density - 72f
        try { v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, heightDp.toFloat()))) } catch (_: Throwable) {}
        slot.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (heightDp * dm.density).toInt()))
        slot.visibility = View.VISIBLE
        onChange(info.loadLabel(act.packageManager))
    }

    /** Saját választó: az összes telepített widget, a Claude-éi elöl. */
    fun pick() {
        val pm = act.packageManager
        val list = mgr.installedProviders.map { p ->
            val app = try { pm.getApplicationLabel(pm.getApplicationInfo(p.provider.packageName, 0)).toString() } catch (_: Throwable) { p.provider.packageName }
            Triple(p, app, p.loadLabel(pm) ?: "")
        }.sortedWith(compareBy({ !it.second.contains("Claude", true) }, { it.second.lowercase() }, { it.third.lowercase() }))
        if (list.isEmpty()) return
        val names = list.map { (_, app, label) -> if (label.isBlank() || label == app) app else "$app — $label" }.toTypedArray()
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Widget a panel tetejére")
            .setItems(names) { _, i -> bind(list[i].first) }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun bind(info: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        pending = id
        if (mgr.bindAppWidgetIdIfAllowed(id, info.provider)) configure(id)
        else act.startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        }, REQ_BIND)
    }

    private fun configure(id: Int) {
        val info = mgr.getAppWidgetInfo(id)
        if (info?.configure != null) {
            try { host.startAppWidgetConfigureActivityForResult(act, id, 0, REQ_CONF, null); return } catch (_: Throwable) {}
        }
        commit(id)
    }

    private fun commit(id: Int) {
        val old = currentId
        if (old >= 0 && old != id) try { host.deleteAppWidgetId(old) } catch (_: Throwable) {}
        prefs.edit().putInt(KEY, id).apply()
        pending = -1
        attach()
    }

    /** true, ha ez az eredmény a widget-helyé volt. */
    fun onResult(req: Int, res: Int, data: Intent?): Boolean {
        if (req != REQ_BIND && req != REQ_CONF) return false
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending) ?: pending
        if (id < 0) return true
        if (res == Activity.RESULT_OK) { if (req == REQ_BIND) configure(id) else commit(id) }
        else { try { host.deleteAppWidgetId(id) } catch (_: Throwable) {}; pending = -1 }
        return true
    }

    fun remove() {
        val id = currentId
        if (id >= 0) try { host.deleteAppWidgetId(id) } catch (_: Throwable) {}
        prefs.edit().remove(KEY).apply()
        attach()
    }
}
