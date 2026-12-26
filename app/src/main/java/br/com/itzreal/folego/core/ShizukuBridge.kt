package br.com.itzreal.folego.core

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import br.com.itzreal.folego.BuildConfig
import br.com.itzreal.folego.data.TurboStatus
import br.com.itzreal.folego.shizuku.IShellService
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArrayList

object ShizukuBridge {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU = 7011

    @Volatile
    private var shellService: IShellService? = null

    @Volatile
    private var isBinding: Boolean = false

    private var boundArgs: Shizuku.UserServiceArgs? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        notifyListeners()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        isBinding = false
        notifyListeners()
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU && grantResult == PackageManager.PERMISSION_GRANTED) {
            lastContext?.let { ensureServiceBound(it) }
        }
        notifyListeners()
    }

    @Volatile
    private var lastContext: Context? = null

    @Volatile
    private var initialized: Boolean = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            isBinding = false
            shellService = if (service != null && service.isBinderAlive) {
                IShellService.Stub.asInterface(service)
            } else {
                null
            }
            notifyListeners()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBinding = false
            shellService = null
            notifyListeners()
        }
    }

    fun init(context: Context) {
        lastContext = context.applicationContext
        if (initialized) return
        initialized = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.forEach { runCatching { it.invoke() } }
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun getStatus(context: Context): TurboStatus {
        init(context)
        if (!isShizukuInstalled(context)) return TurboStatus.NOT_INSTALLED
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return TurboStatus.NOT_RUNNING
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) return TurboStatus.PERMISSION_NEEDED
        val service = shellService
        if (service != null && service.asBinder().isBinderAlive) return TurboStatus.READY
        ensureServiceBound(context)
        return TurboStatus.CONNECTING
    }

    fun requestPermission(context: Context) {
        init(context)
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return
        if (runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)) {
            ensureServiceBound(context)
            notifyListeners()
            return
        }
        runCatching { Shizuku.requestPermission(REQUEST_CODE_SHIZUKU) }
    }

    fun ensureServiceBound(context: Context) {
        val current = shellService
        if (current != null && current.asBinder().isBinderAlive) return
        if (isBinding) return
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!alive || !granted) return

        val appContext = context.applicationContext
        lastContext = appContext
        isBinding = true
        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, FolegoShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
        boundArgs = args

        runCatching {
            Shizuku.bindUserService(args, serviceConnection)
        }.onFailure {
            isBinding = false
        }
    }

    fun getService(context: Context): IShellService? {
        val current = shellService
        if (current != null && current.asBinder().isBinderAlive) return current
        if (getStatus(context) == TurboStatus.READY) {
            return shellService
        }
        return null
    }

    fun awaitService(context: Context, timeoutMs: Long = 2200L): IShellService? {
        val existing = getService(context)
        if (existing != null) return existing
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val svc = shellService
            if (svc != null && svc.asBinder().isBinderAlive) return svc
            runCatching { Thread.sleep(80) }
        }
        return shellService?.takeIf { it.asBinder().isBinderAlive }
    }

    fun unbindIfNeeded() {
        val args = boundArgs ?: return
        runCatching { Shizuku.unbindUserService(args, serviceConnection, false) }
        shellService = null
        isBinding = false
    }
}
