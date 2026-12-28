package at.ittrail.werkbank.device

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.text.t

/** App-Sperre: Fingerabdruck, Gesicht oder der Code des Geräts. Ohne Bildschirmsperre am Gerät gibt es auch hier keine. */
class Lock(private val ctx: Context, private val store: Store) {
  var locked by mutableStateOf(true); private set
  private var left = 0L
  private var asking: CancellationSignal? = null
  /** Abgewinkt: Dann fragt erst der Knopf wieder oder die nächste Rückkehr. Unter Android 10 käme die Frage sonst nach jedem Abbruch sofort zurück. */
  var refused = false; private set
  val possible: Boolean get() = ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure
  /** Gemessen an der Uhr, die auch im Schlaf läuft: Die Uhrzeit könnte jemand verstellen */
  fun back() { refused = false; left = SystemClock.elapsedRealtime() }
  fun front() { if (left > 0 && SystemClock.elapsedRealtime() - left >= store.prefs.lockAfter * 1000L) locked = true }
  fun now() { locked = true }

  fun ask(activity: Activity, done: () -> Unit = {}) {
    if (asking != null) return
    val stop = CancellationSignal(); asking = stop; val res = store.res
    val prompt = BiometricPrompt.Builder(activity).setTitle(res.t("app.unlock")).setDescription(res.t("app.unlockReason")).apply {
      if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
      setConfirmationRequired(false)
    }.build()
    prompt.authenticate(stop, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
      override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { asking = null; locked = false; left = 0; done() }
      override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { asking = null; refused = true }
    })
  }
  /**
   * Verdeckt den Inhalt in der Übersicht der offenen Apps und sperrt Bildschirmfotos, beides nur auf Wunsch. Bis Android 12 gibt es dafür nur eine gemeinsame Sperre:
   * Solange die App vorne ist, gilt sie nur den Bildschirmfotos, erst beim Weggehen (`front` = false) der Übersicht.
   */
  fun cover(activity: Activity, front: Boolean) {
    val hide = store.prefs.hideInRecents; val old = Build.VERSION.SDK_INT < 33
    if (!old) activity.setRecentsScreenshotEnabled(!hide)
    activity.window.run { if (!store.prefs.screenshots || old && hide && !front) addFlags(WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }
}
