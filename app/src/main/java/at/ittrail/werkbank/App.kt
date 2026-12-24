package at.ittrail.werkbank

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import at.ittrail.werkbank.device.LinkService
import at.ittrail.werkbank.device.Lock
import at.ittrail.werkbank.device.Notices
import at.ittrail.werkbank.kern.Kern
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.tidy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Context.werkbank: App get() = applicationContext as App

class App : Application() {
  lateinit var store: Store private set
  lateinit var notices: Notices private set
  lateinit var lock: Lock private set
  private var resting: Job? = null

  override fun onCreate() {
    super.onCreate()
    Kern.init(this)
    store = Store(this); notices = Notices(this, store); lock = Lock(this, store); store.onSessions = notices::update; store.onPeers = { LinkService.follow(this) }; store.tidy()
    ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
      override fun onStart(owner: LifecycleOwner) { resting?.cancel(); lock.front(); notices.front = true; store.client?.foreground(true); if (store.prefs.background) LinkService.start(this@App) }
      // Kurz woanders nachsehen und zurückkommen soll nichts kosten; danach ruht die Verbindung, außer der Mensch will es anders
      override fun onStop(owner: LifecycleOwner) { lock.back(); notices.front = false; resting = store.scope.launch { do delay(20_000) while (store.uploads.isNotEmpty() || store.savings.isNotEmpty()); if (!store.prefs.background) store.client?.let { withContext(Dispatchers.IO) { it.foreground(false) } } } }
    })
  }
}
