package com.mundymorning.touchtorrent

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Decides whether transfers may run on the current network. Default is wifi only: transfers are held (the whole
 * session is paused, individual pause states are untouched) unless the device is on an unmetered wifi or ethernet
 * connection, or the user has switched on "allow mobile data".
 */
object NetworkPolicy {
    private const val PREFS = "settings"
    private const val KEY_ALLOW_MOBILE = "allow_mobile_data"

    private val _allowMobile = MutableStateFlow(false)
    private val _onUnmetered = MutableStateFlow(false)
    private val _description = MutableStateFlow("checking network...")
    private var started = false

    val allowMobile: StateFlow<Boolean> = _allowMobile

    /** Short human-readable description of the current connection. */
    val description: StateFlow<String> = _description

    fun transfersAllowed(): Boolean = _allowMobile.value || _onUnmetered.value

    /** Call once from the Application. Registers for connectivity changes and loads the saved choice. */
    fun start(context: Context) {
        val app = context.applicationContext
        _allowMobile.value = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALLOW_MOBILE, false)
        if (started) return
        started = true
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        try {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    _onUnmetered.value = wifi && unmetered
                    _description.value = when {
                        wifi && unmetered -> "wifi"
                        wifi -> "wifi (marked as metered)"
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
                        else -> "other network"
                    }
                    apply()
                }

                override fun onLost(network: Network) {
                    _onUnmetered.value = false
                    _description.value = "no network"
                    apply()
                }
            })
        } catch (t: Throwable) {
            EngineHolder.logger?.invoke("network callback failed: ${t.javaClass.simpleName} ${t.message}")
        }
        apply()
    }

    fun setAllowMobile(context: Context, value: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ALLOW_MOBILE, value).apply()
        _allowMobile.value = value
        apply()
    }

    private var lastApplied = ""

    private fun apply() {
        val allowed = transfersAllowed()
        val summary = "${_description.value}|${_allowMobile.value}|$allowed"
        if (summary == lastApplied) return
        lastApplied = summary
        EngineHolder.networkAllowed = allowed
        if (EngineHolder.created) {
            try {
                EngineHolder.engine.setNetworkAllowed(allowed)
            } catch (t: Throwable) {
                EngineHolder.logger?.invoke("network policy apply failed: ${t.javaClass.simpleName} ${t.message}")
            }
        }
        EngineHolder.logger?.invoke("network: ${_description.value}, mobile data allowed=${_allowMobile.value}, transfers allowed=$allowed")
    }
}
