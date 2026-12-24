package at.ittrail.werkbank.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Achtet auf Netzwechsel: Der Kern soll sofort neu wählen, statt auf das Schweigen der alten Leitung zu warten. */
class Connectivity(ctx: Context, private val changed: () -> Unit) : ConnectivityManager.NetworkCallback() {
  var metered by mutableStateOf(false); private set
  private var now: Network? = null
  init { ctx.getSystemService(ConnectivityManager::class.java).run { metered = isActiveNetworkMetered; registerDefaultNetworkCallback(this@Connectivity) } }
  override fun onAvailable(network: Network) { if (network != now) { now = network; changed() } }
  override fun onLost(network: Network) { if (network == now) { now = null; changed() } }
  override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) { metered = !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
}
