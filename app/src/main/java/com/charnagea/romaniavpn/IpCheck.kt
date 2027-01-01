package com.charnagea.romaniavpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class IpCheck(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    /**
     * Asks through the VPN only. Right after connecting, a plain request can still slip out over Wi-Fi
     * and report the normal IP, so the request is tied to the VPN network.
     */
    fun throughVpn(): PublicIp? {
        val vpn = vpnNetwork() ?: return null
        for (host in listOf("www.cloudflare.com", "one.one.one.one")) {
            try {
                parseTrace(get(vpn, "https://$host/cdn-cgi/trace"))?.let { return it }
            } catch (_: IOException) {
                // Try the next one.
            }
        }
        return null
    }

    private fun vpnNetwork(): Network? = connectivity.activeNetwork?.takeIf {
        connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }

    private fun get(network: Network, url: String): String {
        val connection = network.openConnection(URL(url)) as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.useCaches = false
            connection.setRequestProperty("Connection", "close")
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
