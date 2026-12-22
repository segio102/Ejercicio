package mx.ultron.voz

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context

/** Widget 2x2 del reactor. Aquí solo se entera de que lo pusieron o quitaron; lo demás está en Reactor. */
class ReactorWidget : AppWidgetProvider() {
    // También cada 30 min: si Android mató a ULTRON, el widget no se queda "encendido" de mentiras
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { Ajustes.init(c); Reactor.iniciar(c) }
    override fun onDeleted(c: Context, ids: IntArray) { Reactor.buscarWidgets() }
}
