package at.ittrail.werkbank.device

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import at.ittrail.werkbank.MainActivity
import at.ittrail.werkbank.R
import at.ittrail.werkbank.kern.AttentionReason
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.text.t

/** Meldet, was auf den Menschen wartet, solange er woanders ist. Jede Sitzung höchstens einmal je Anlass. */
class Notices(private val ctx: Context, private val store: Store) {
  private val man = ctx.getSystemService(NotificationManager::class.java)
  private val p = ctx.getSharedPreferences("gemeldet", Context.MODE_PRIVATE)
  var front = false
  val allowed: Boolean get() = (Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && man.areNotificationsEnabled()

  /** Namen der Kanäle stehen in den Einstellungen des Systems, darum bei jedem Anlegen in der gewählten Sprache */
  fun channels() {
    val res = store.res
    man.createNotificationChannels(listOf(
      NotificationChannel(NEEDS, res.t("common.needsYou"), NotificationManager.IMPORTANCE_HIGH).apply { description = res.t("android.channelNeeds"); lockscreenVisibility = Notification.VISIBILITY_PRIVATE },
      NotificationChannel(DONE, res.t("android.channelDoneName"), NotificationManager.IMPORTANCE_DEFAULT).apply { description = res.t("android.channelDone"); lockscreenVisibility = Notification.VISIBILITY_PRIVATE },
      NotificationChannel(LINK, res.t("remote.title"), NotificationManager.IMPORTANCE_LOW).apply { description = res.t("android.channelLink"); setShowBadge(false) },
    ))
  }

  /** Nach jeder Änderung an den Sitzungen, auch ohne Fenster */
  fun update() {
    val c = store.client ?: return; if (store.prefs.demo) return
    val needs = c.needsYou(); val told = p.all
    val fresh = needs.filter { told[it.id] != it.attention?.at }; val gone = told.keys - needs.map { it.id }.toSet()
    // Was hier nicht mehr wartet, hat jemand gesehen, vielleicht am PC: Dann hat auch die Meldung ausgedient. Ist der PC nur gerade weg, bleibt sie.
    val away = c.peers().filter { it.status != PeerStatus.CONNECTED }.map { "@${it.id.take(10)}~" }; val over = gone.filter { id -> away.none(id::startsWith) }
    if (fresh.isEmpty() && over.isEmpty()) return
    p.edit { for (s in fresh) putLong(s.id, s.attention?.at ?: 0L); over.forEach(::remove) }
    over.forEach { man.cancel(it, 1) }
    if (front || !store.prefs.background || !allowed) return
    channels(); val res = store.res
    for (s in fresh.filter { it.id != store.looking }.take(8)) {
      val project = c.project(s.projectId)?.name.orEmpty(); val done = s.attention?.reason == AttentionReason.DONE
      man.notify(s.id, 1, builder(if (done) DONE else NEEDS, open(s.id)).setContentTitle(res.t(if (done) "main.notifyDone" else "main.notifyWaiting", "project" to project)).setContentText(s.title).setWhen(s.attention?.at ?: 0L).setShowWhen(true).setAutoCancel(true).setGroup(NEEDS).setCategory(Notification.CATEGORY_MESSAGE)
        .setVisibility(if (store.prefs.discreet) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC).setPublicVersion(builder(if (done) DONE else NEEDS, open(null)).setContentTitle(res.t("app.notifyPlain")).build()).build())
    }
    if (needs.size > 1) man.notify(ALL, builder(NEEDS, open(null)).setContentTitle(res.t("main.needsYou", "n" to needs.size)).setGroup(NEEDS).setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setAutoCancel(true).build())
    else man.cancel(ALL)
  }
  /** Offen in der App: Dann braucht es die Meldungen nicht mehr */
  fun clear() { for (n in man.activeNotifications) if (n.id != LINKED) man.cancel(n.tag, n.id) }

  /** Was die Dauermeldung gerade sagt */
  private var linked = ""
  /** Stille Dauermeldung des Vordergrunddienstes */
  fun link(): Notification {
    channels(); val res = store.res; val peers = store.client?.peers().orEmpty(); val on = peers.filter { it.status == PeerStatus.CONNECTED }
    linked = if (on.isEmpty()) res.t("android.linkNone") else res.t("android.linkOn", "names" to on.joinToString { it.name })
    return builder(LINK, open(null)).setContentTitle(linked).setOngoing(true).setShowWhen(false).setVisibility(Notification.VISIBILITY_SECRET).setCategory(Notification.CATEGORY_SERVICE).build()
  }
  /** Nur wenn sie etwas anderes sagt: Zu viele Änderungen hintereinander verwirft das System, und dann bliebe womöglich die vorletzte stehen */
  fun relink() { val old = linked; val now = link(); if (linked != old) man.notify(LINKED, now) }

  private fun builder(channel: String, tap: PendingIntent) = Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_meldung).setColor(ctx.getColor(R.color.lack)).setContentIntent(tap)
  private fun open(session: String?): PendingIntent = PendingIntent.getActivity(ctx, session.hashCode(), Intent(ctx, MainActivity::class.java).setAction(if (session == null) Intent.ACTION_MAIN else OPEN).putExtra(SESSION, session).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

  companion object {
    private const val NEEDS = "braucht-dich"; private const val DONE = "fertig"; private const val LINK = "verbindung"
    private const val ALL = 2; const val LINKED = 3
    const val OPEN = "at.ittrail.werkbank.SITZUNG"; const val SESSION = "sitzung"
  }
}
