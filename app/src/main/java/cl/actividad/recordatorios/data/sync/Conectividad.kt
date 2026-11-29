package cl.actividad.recordatorios.data.sync

import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

fun observarConexion(conectividad: ConnectivityManager): Flow<Boolean> = callbackFlow {
    var redActual = conectividad.activeNetwork
    trySend(redActual != null)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            redActual = network
            trySend(true)
        }

        override fun onLost(network: Network) {
            if (redActual == network) {
                redActual = null
                trySend(false)
            }
        }
    }
    conectividad.registerDefaultNetworkCallback(callback)
    awaitClose { conectividad.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()
