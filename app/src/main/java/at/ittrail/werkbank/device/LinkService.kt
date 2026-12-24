package at.ittrail.werkbank.device

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import at.ittrail.werkbank.App
import at.ittrail.werkbank.werkbank

/** „Im Hintergrund verbunden bleiben“: hält den Prozess und die Leitung zu den PCs, damit Meldungen sofort kommen. Ohne Google-Dienste geht es nicht anders. */
class LinkService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = werkbank
    // Holt das System den Dienst nach einem Absturz im Hintergrund wieder, verbietet es ihm ab Android 12 den Vordergrund. Dann ruht er, bis jemand die App öffnet.
    try { startForeground(Notices.LINKED, app.notices.link(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) } catch (e: IllegalStateException) { if (!banned(e)) throw e; stopSelf(); return START_NOT_STICKY }
    // Erst danach: Wer sofort wieder ausschaltet, darf den Dienst nicht ohne Meldung zurücklassen, sonst beendet das System die App
    if (!app.store.prefs.background) { stopSelf(); return START_NOT_STICKY }
    on = true; follow(app)
    return START_STICKY
  }
  override fun onDestroy() { on = false }

  companion object {
    private var on = false
    /**
     * Nach jeder Änderung an den Gegenstellen, und sobald der Kern da ist: Nach einem Neustart des Geräts steht er erst nach dem Dienst bereit. Gerufen wird es unmittelbar und nicht über
     * `snapshotFlow`: Der erfährt nur etwas, solange es in diesem Prozess eine Oberfläche gibt, und der Dienst läuft oft ohne.
     */
    fun follow(app: App) { if (on) { app.store.client?.foreground(true); app.notices.relink() } }
    fun start(ctx: Context) { try { ctx.startForegroundService(Intent(ctx, LinkService::class.java)) } catch (e: IllegalStateException) { if (!banned(e)) throw e } }
    private fun banned(e: IllegalStateException) = Build.VERSION.SDK_INT >= 31 && e is ForegroundServiceStartNotAllowedException
    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, LinkService::class.java)) }
  }
}

/** Nach einem Neustart des Geräts und nach einem Update der App weitermachen, wenn der Mensch das eingeschaltet hat */
class Wakeup : BroadcastReceiver() {
  override fun onReceive(ctx: Context, intent: Intent) { if ((intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) && ctx.werkbank.store.prefs.background) LinkService.start(ctx) }
}
