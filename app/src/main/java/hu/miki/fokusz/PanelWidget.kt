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
        private const val LABEL = "panel_widget_label"
    }

    /** A widget saját görgetése elsőbbséget kap a panel görgetésével szemben. */
    private class GrabView(c: Context) : AppWidgetHostView(c) {
        private val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop
        private var x0 = 0f
        private var y0 = 0f
        private var decided = false

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = ev.x; y0 = ev.y; decided = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> if (!decided) {
                    val dx = ev.x - x0
                    val dy = ev.y - y0
                    if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) {
                        decided = true
                        // oldalra húzás (panel bezárása), vagy nincs mit görgetni a widgetben: a panelé
                        val own = kotlin.math.abs(dy) >= kotlin.math.abs(dx) && canScroll(this, if (dy < 0) 1 else -1)
                        if (!own) parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
            }
            return super.dispatchTouchEvent(ev)
        }

        private fun canScroll(v: View, dir: Int): Boolean {
            if (v !== this && v.canScrollVertically(dir)) return true
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) if (canScroll(v.getChildAt(i), dir)) return true
            return false
        }
    }

    private val host = object : AppWidgetHost(act.applicationContext, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = GrabView(context)
    }
    private val mgr = AppWidgetManager.getInstance(act)
    private val prefs = act.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
    private var pending = -1

    val currentId: Int get() = prefs.getInt(KEY, -1)

    /** Tényleg látszik-e most widget (a mentett azonosító önmagában nem elég). */
    var attached = false
        private set

    fun start() {
        try { host.startListening() } catch (_: Throwable) {}
        if (!attached && currentId >= 0) attach()
    }
    fun stop() { try { host.stopListening() } catch (_: Throwable) {} }

    /** A mentett widget felrajzolása; ha most nem elérhető (pl. épp frissül az appja), üres hely, és később újra próbáljuk. */
    fun attach() {
        slot.removeAllViews()
        attached = false
        val id = currentId
        val info = if (id >= 0) mgr.getAppWidgetInfo(id) else null
        if (info == null) {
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
        attached = true
        title = prefs.getString(LABEL, null) ?: info.loadLabel(act.packageManager) ?: "Widget"
        onChange(title)
    }

    /** A widget fölötti felirat. */
    var title = ""
        private set

    /** Saját felirat; üresen a widget eredeti neve jön vissza. */
    fun rename(name: String) {
        if (name.isBlank()) prefs.edit().remove(LABEL).apply()
        else prefs.edit().putString(LABEL, name.trim()).apply()
        attach()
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
        prefs.edit().putInt(KEY, id).remove(LABEL).apply()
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
        prefs.edit().remove(KEY).remove(LABEL).apply()
        attach()
    }
}
