package com.saan.mousepro

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku

object Svc {
    @Volatile var service: IUserService? = null
    var onChange: (() -> Unit)? = null

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            service = IUserService.Stub.asInterface(b); onChange?.invoke()
        }
        override fun onServiceDisconnected(n: ComponentName) { service = null; onChange?.invoke() }
    }

    fun ready() = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun bind(ctx: Context) {
        if (service != null || !ready()) return
        val a = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, UserService::class.java.name))
            .daemon(false).processNameSuffix("saan").version(1)
        Shizuku.bindUserService(a, conn)
    }
}
