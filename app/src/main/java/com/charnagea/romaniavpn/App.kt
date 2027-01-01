package com.charnagea.romaniavpn

import android.app.Application

class App : Application() {
    lateinit var vpn: VpnController
        private set

    override fun onCreate() {
        super.onCreate()
        vpn = VpnController(this)
    }
}
