package com.mccal.folio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec

/*
 * Tellerium's own toggle engine, with nothing else to install (the job Shizuku does, built in).
 *
 * 1. Once: Tellerium pairs with Android's Wireless debugging on the phone itself (the code goes into a notification),
 *    over the same protocol a computer's `adb pair` uses (libadb-android).
 * 2. Over that connection it gives itself WRITE_SECURE_SETTINGS and starts a small helper, ModShellServer, as the
 *    shell user. The helper keeps running after Wireless debugging is switched off again, until the phone restarts.
 * 3. Control Center asks the helper to switch Wi-Fi, mobile data, airplane mode and Bluetooth: a fixed list of commands,
 *    over a loopback socket that only answers with a secret only Tellerium holds.
 * 4. After a restart, once the phone is on Wi-Fi, a job turns Wireless debugging on (with the permission from step 2),
 *    connects with the saved key, starts the helper and turns Wireless debugging off. No taps.
 */
internal object ModShell {
    enum class Step { DEV_OPTIONS, WIRELESS_DEBUGGING, PAIR, START, READY }

    private const val PREFS = "tellerium_shell"
    private const val CHANNEL = "tellerium_setup"
    private const val NOTIFY_ID = 4711
    internal const val ACTION_CODE = "com.mccal.folio.TELLERIUM_PAIR_CODE"
    internal const val EXTRA_CODE = "code"
    private const val JOB_ID = 4712

    /** What the setup sheet shows under its steps: the last thing that happened, or null. */
    val message = MutableStateFlow<String?>(null)
    private val readyState = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = readyState
    @Volatile private var pairingPort = 0
    @Volatile private var pairingHost: String? = null
    /** The port Android is pairing on, once Tellerium has found it (the setup screen can then hide its port box). */
    val foundPort = MutableStateFlow(0)
    private var discovery: NsdManager.DiscoveryListener? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun paired(context: Context) = prefs(context).getBoolean("paired", false)

    /**
     * Whether Control Center toggles things in place at all (this helper, Shizuku or the accessibility tap). Off by default
     * and after Start over; a setup that works turns it on. Off, Control Center opens Android's own panels as Folio does.
     */
    fun inPlace(context: Context) = prefs(context).getBoolean("in_place", false)

    fun setInPlace(context: Context, on: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean("in_place", on).apply()
        components(app, on)
        if (!on) Thread { runCatching { send(app, "stop") }; readyState.value = false }.start()
    }

    fun devOptionsOn(context: Context) = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
    fun wirelessDebuggingOn(context: Context) = Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1
    fun canWriteSecure(context: Context) = context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun step(context: Context): Step = when {
        readyState.value -> Step.READY
        paired(context) -> Step.START
        !devOptionsOn(context) -> Step.DEV_OPTIONS
        !wirelessDebuggingOn(context) -> Step.WIRELESS_DEBUGGING
        else -> Step.PAIR
    }

    // ---- Opening the right Settings screens -------------------------------------------------------------------------

    fun openAboutPhone(context: Context) = start(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))

    fun openWirelessDebugging(context: Context, sideBySide: Boolean = false) = start(context, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        // Most phones scroll to (and highlight) Wireless debugging with this; others just open Developer options.
        .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        // Beside the setup screen in split screen where the phone allows it, so the code and the box are both in view.
        .apply { if (sideBySide) addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) })

    private fun start(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    // ---- Pairing ----------------------------------------------------------------------------------------------------

    /** Looks for the pairing service Android opens while "Pair device with pairing code" is on screen, and posts the code box. */
    fun startPairing(context: Context) {
        val app = context.applicationContext
        stopDiscovery(app)
        message.value = app.getString(R.string.mod_shell_waiting_for_code)
        val nsd = app.getSystemService(NsdManager::class.java) ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            @Suppress("DEPRECATION")
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                runCatching {
                    nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            pairingPort = info.port
                            @Suppress("DEPRECATION")
                            pairingHost = info.host?.hostAddress
                            foundPort.value = info.port
                            postCodeNotification(app)
                        }
                    })
                }
            }
        }
        discovery = listener
        runCatching { nsd.discoverServices("_adb-tls-pairing._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }
        // Even before the service shows up, the box is there to type into.
        postCodeNotification(app)
    }

    private fun stopDiscovery(context: Context) {
        discovery?.let { l -> runCatching { context.getSystemService(NsdManager::class.java)?.stopServiceDiscovery(l) } }
        discovery = null
    }

    private fun postCodeNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.mod_shell_channel), NotificationManager.IMPORTANCE_HIGH))
        val input = android.app.RemoteInput.Builder(EXTRA_CODE).setLabel(context.getString(R.string.mod_shell_code_hint)).build()
        val reply = PendingIntent.getBroadcast(context, 1, Intent(context, ModPairReceiver::class.java).setAction(ACTION_CODE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val action = android.app.Notification.Action.Builder(null, context.getString(R.string.mod_shell_enter_code), reply).addRemoteInput(input).build()
        val open = PendingIntent.getActivity(context, 2, Intent(context, ModShellSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTIFY_ID, android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome).setContentIntent(open)
            .setContentTitle(context.getString(R.string.mod_shell_pair_title))
            .setContentText(context.getString(R.string.mod_shell_pair_text))
            .setStyle(android.app.Notification.BigTextStyle().bigText(context.getString(R.string.mod_shell_pair_text)))
            .addAction(action).setOnlyAlertOnce(true).setAutoCancel(false).build())
    }

    private fun notifyDone(context: Context, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFY_ID, android.app.Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.mod_shell_pair_title)).setContentText(text).setAutoCancel(true)
            .setTimeoutAfter(8_000).build())
    }

    /**
     * Pairs with the code the person typed (and the port, if Tellerium could not find it itself), then connects and starts
     * the helper. Off the main thread. Tries the phone's own loopback first, then the address Android advertised.
     */
    fun pairWith(context: Context, code: String, port: Int? = null) {
        val app = context.applicationContext
        message.value = app.getString(R.string.mod_shell_pairing)
        Thread {
            val p = port?.takeIf { it > 0 } ?: pairingPort
            val ok = p > 0 && listOfNotNull("127.0.0.1", pairingHost).distinct().any { host ->
                runCatching { ModAdb.get(app).pair(host, p, code.trim()) }.getOrDefault(false)
            }
            if (ok) {
                prefs(app).edit().putBoolean("paired", true).apply()
                stopDiscovery(app)
                notifyDone(app, app.getString(R.string.mod_shell_paired))
                startHelper(app)
            } else {
                message.value = app.getString(if (p <= 0) R.string.mod_shell_need_port else R.string.mod_shell_pair_failed)
                postCodeNotification(app)
            }
        }.start()
    }

    // ---- Starting the helper ----------------------------------------------------------------------------------------

    /** What the last start did, step by step, for the setup screen's details (and for a bug report). */
    val log = MutableStateFlow<List<String>>(emptyList())
    private fun note(line: String) { log.value = (log.value + line).takeLast(40) }

    /** Connects over Wireless debugging (turning it on first if Tellerium may), starts the helper, turns it off again. */
    fun startHelper(context: Context): Boolean {
        val app = context.applicationContext
        if (ping(app)) { readyState.value = true; message.value = null; return true }
        if (!paired(app)) return false
        log.value = emptyList()
        message.value = app.getString(R.string.mod_shell_starting)
        note("Android ${android.os.Build.VERSION.SDK_INT}, wireless debugging ${if (wirelessDebuggingOn(app)) "on" else "off"}, secure settings ${canWriteSecure(app)}") // english-only
        val turnedOn = if (!wirelessDebuggingOn(app) && canWriteSecure(app)) {
            runCatching { Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1) }.isSuccess.also { Thread.sleep(2_000) }
        } else false
        val ok = runCatching {
            val adb = ModAdb.get(app)
            if (!connect(app, adb)) return@runCatching false
            note("connected") // english-only
            if (!canWriteSecure(app)) note("grant: " + shellOut(adb, "pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS 2>&1; echo done")) // english-only
            val p = prefs(app)
            // A fresh port and secret on every start: an older helper still holding the last port can't get in the way.
            runCatching { send(app, "stop") }
            val port = 20_000 + java.security.SecureRandom().nextInt(30_000)
            val token = java.util.UUID.randomUUID().toString().replace("-", "")
            p.edit().putInt("port", port).putString("token", token).apply()
            val apk = app.applicationInfo.sourceDir
            val main = ModShellServer::class.java.name
            val logFile = "/data/local/tmp/tellerium_helper.log"
            // Android 14+ kills everything a Wireless debugging shell started when that shell ends (its process group,
            // uid_2000/pid_N). The helper moves up into the shell user's own group first, which outlives the session, the
            // same way Shizuku's starter does; setsid/nohup alone are not enough.
            val escape = "for g in /sys/fs/cgroup/uid_\$(id -u)/cgroup.procs /acct/uid_\$(id -u)/cgroup.procs /dev/cg2_bpf/cgroup.procs; " + // english-only
                "do echo \$P 2>/dev/null > \$g; done" // english-only
            fun launch(prefix: String) = "P=\$\$; $escape; " + // english-only
                "CLASSPATH=$apk $prefix app_process /system/bin $main $port $token ${app.packageName} >$logFile 2>&1 </dev/null & " + // english-only
                "P=\$!; $escape; sleep 1; echo pid=\$P; grep -h . /proc/\$P/cgroup 2>&1 | head -n 2" // english-only
            val launches = listOf(launch("setsid nohup"), launch("nohup")) // english-only
            var up = false
            for ((i, command) in launches.withIndex()) {
                note("way ${i + 1}: " + shellOut(adb, command)) // english-only
                for (t in 0 until 24) { Thread.sleep(250); if (ping(app)) { up = true; break } }
                if (up) { note("helper answered (way ${i + 1})"); break } // english-only
                note("way ${i + 1}: no answer. " + shellOut(adb, // english-only
                    "ps -A -o PID,ARGS 2>/dev/null | grep -i ModShellServer | grep -v grep; echo listen:; (netstat -ltn 2>/dev/null || ss -ltn 2>/dev/null) | grep :$port; echo log:; tail -n 15 $logFile 2>&1")) // english-only
            }
            runCatching { adb.disconnect() }
            up
        }.onFailure { note("error: ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(false) // english-only
        // Leave Wireless debugging as it was before Tellerium touched it; after setup it can go off, the helper keeps running.
        if (ok && (turnedOn || canWriteSecure(app))) runCatching { Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 0) }
        readyState.value = ok
        message.value = if (ok) null else app.getString(R.string.mod_shell_start_failed)
        if (ok) { notifyDone(app, app.getString(R.string.mod_shell_ready)); prefs(app).edit().putBoolean("in_place", true).apply(); components(app, true) }
        return ok
    }

    /** Wireless debugging's own connection: found automatically, else by Tellerium's own search, else the port you typed. */
    private fun connect(app: Context, adb: ModAdb): Boolean {
        if (adb.isConnected) return true
        runCatching { if (adb.connectTls(app, 8_000)) return true }.onFailure { note("auto connect: ${it.javaClass.simpleName}: ${it.message}") } // english-only
        val found = discover(app, "_adb-tls-connect._tcp", 6_000)
        val port = prefs(app).getInt("connect_port", 0).takeIf { it > 0 } ?: found?.second
        if (port == null || port <= 0) { note("no connect port found; type it on the setup screen"); return false } // english-only
        val hosts = listOfNotNull("127.0.0.1", found?.first, wifiAddress(app)).distinct()
        for (host in hosts) {
            runCatching { if (adb.connect(host, port)) { note("connected to $host:$port"); return true } } // english-only
                .onFailure { note("connect $host:$port: ${it.javaClass.simpleName}: ${it.message}") } // english-only
        }
        return false
    }

    /**
     * The Shizuku provider and the boot receiver exist only while toggling in place is on: off (the default), Tellerium
     * starts no extra component when its process starts and is never woken at boot.
     */
    /** At start: the components follow the switch (they are off in the manifest, for the default). */
    fun syncComponents(context: Context) { if (inPlace(context)) components(context.applicationContext, true) }

    private fun components(context: Context, on: Boolean) {
        val pm = context.packageManager
        val state = if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        for (name in listOf("rikka.shizuku.ShizukuProvider", ModBootReceiver::class.java.name)) runCatching {
            pm.setComponentEnabledSetting(ComponentName(context, name), state, android.content.pm.PackageManager.DONT_KILL_APP)
        }
    }

    /** Start over: stop the helper, forget the pairing and its key, and go back to the first step. */
    fun reset(context: Context) {
        val app = context.applicationContext
        Thread {
            runCatching { send(app, "stop") }
            prefs(app).edit().clear().apply()
            components(app, false)
            File(app.filesDir, "tellerium_adb").deleteRecursively()
            runCatching { ModAdb.forget() }
            stopDiscovery(app)
            pairingPort = 0; pairingHost = null; foundPort.value = 0
            readyState.value = false; message.value = null; log.value = emptyList()
            app.getSystemService(NotificationManager::class.java)?.cancel(NOTIFY_ID)
        }.start()
    }

    /** The port from the Wireless debugging screen ("IP address & Port"), for when Tellerium cannot find it. */
    fun setConnectPort(context: Context, port: Int) = prefs(context).edit().putInt("connect_port", port).apply()

    private fun wifiAddress(context: Context): String? = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getLinkProperties(cm.activeNetwork)?.linkAddresses?.map { it.address }?.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }?.hostAddress
    }.getOrNull()

    /** One mDNS search: the first service of [type] on this phone, as host and port. */
    @Suppress("DEPRECATION")
    private fun discover(context: Context, type: String, timeoutMs: Long): Pair<String?, Int>? {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        val latch = java.util.concurrent.CountDownLatch(1)
        var result: Pair<String?, Int>? = null
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { latch.countDown() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                runCatching {
                    nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) { if (result == null) { result = info.host?.hostAddress to info.port; latch.countDown() } }
                    })
                }
            }
        }
        runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        runCatching { nsd.stopServiceDiscovery(listener) }
        return result
    }

    private fun shell(adb: AbsAdbConnectionManager, command: String) { shellOut(adb, command) }

    /** Runs [command] in the ADB shell and returns what it printed (at most a few seconds' worth). */
    private fun shellOut(adb: AbsAdbConnectionManager, command: String): String = runCatching {
        adb.openStream("shell:$command").use { stream ->
            val input = stream.openInputStream()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            val until = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < until) {
                val n = runCatching { input.read(buf) }.getOrDefault(-1)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            out.toString().trim().replace('\n', ' ').take(600)
        }
    }.getOrElse { "(${it.javaClass.simpleName}: ${it.message})" }

    // ---- Talking to the helper --------------------------------------------------------------------------------------

    private fun send(context: Context, command: String): Boolean = runCatching {
        val p = prefs(context)
        val port = p.getInt("port", 0); val token = p.getString("token", null) ?: return false
        if (port <= 0) return false
        java.net.Socket().use { s ->
            s.connect(java.net.InetSocketAddress("127.0.0.1", port), 800)
            s.soTimeout = 6_000
            s.getOutputStream().write("$token $command\n".toByteArray())
            s.getOutputStream().flush()
            s.getInputStream().bufferedReader().readLine() == "OK"
        }
    }.getOrDefault(false)

    fun ping(context: Context) = send(context, ModShellServer.HELLO).also { readyState.value = it }

    /**
     * Control Center's toggle through the helper. Once Quick Toggles is set up it always takes the tap: if the helper is
     * not running (a restart, an update) it is started again first. False only when Quick Toggles was never set up.
     */
    fun toggle(context: Context, radio: ModShizuku.Radio, onDone: (Boolean) -> Unit = {}): Boolean {
        if (!paired(context)) return false
        val app = context.applicationContext
        val command = when (radio) {
            ModShizuku.Radio.WIFI -> "wifi toggle"
            ModShizuku.Radio.MOBILE_DATA -> "data toggle"
            ModShizuku.Radio.AIRPLANE -> "airplane toggle"
            ModShizuku.Radio.BLUETOOTH -> "bt toggle"
        }
        Thread {
            var ok = send(app, command)
            if (!ok && startHelper(app)) ok = send(app, command)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!ok) android.widget.Toast.makeText(app, R.string.mod_shell_toggle_failed, android.widget.Toast.LENGTH_LONG).show()
                ModRadioState.refreshSoon(app)
                onDone(ok)
            }
        }.start()
        return true
    }

    /** Quick Toggles was set up on this phone (the helper may still need starting). */
    fun setUp(context: Context) = paired(context)

    // ---- After a restart --------------------------------------------------------------------------------------------

    /** Runs [ModShellJob] once the phone has Wi-Fi (Wireless debugging needs it). */
    fun scheduleStart(context: Context) {
        if (!paired(context) || !inPlace(context)) return
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        js.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, ModShellJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setOverrideDeadline(30 * 60_000L).build())
    }
}

/** The key Tellerium pairs with, kept in its private files; made once. */
internal class ModAdb private constructor(context: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        setApi(android.os.Build.VERSION.SDK_INT)
        val dir = File(context.filesDir, "tellerium_adb").apply { mkdirs() }
        val keyFile = File(dir, "key.pk8"); val certFile = File(dir, "cert.der")
        if (keyFile.isFile && certFile.isFile) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            cert = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream())
        } else {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = org.bouncycastle.asn1.x500.X500Name("CN=Tellerium")
            val now = System.currentTimeMillis()
            val builder = org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder(name, java.math.BigInteger.valueOf(now), java.util.Date(now - 86_400_000L),
                java.util.Date(now + 30L * 365 * 86_400_000L), name, pair.public)
            val signer = org.bouncycastle.operator.jcajce.JcaContentSignerBuilder("SHA256withRSA").build(pair.private)
            cert = CertificateFactory.getInstance("X.509").generateCertificate(builder.build(signer).encoded.inputStream())
            key = pair.private
            keyFile.writeBytes(key.encoded); certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "Tellerium" // english-only

    companion object {
        @Volatile private var instance: ModAdb? = null
        /** Drops the connection and the loaded key, for Start over. */
        fun forget() { synchronized(this) { runCatching { instance?.close() }; instance = null } }
        fun get(context: Context): ModAdb = instance ?: synchronized(this) {
            instance ?: run {
                // TLS 1.3 for pairing on every Android version: Conscrypt first.
                runCatching { java.security.Security.insertProviderAt(org.conscrypt.Conscrypt.newProvider(), 1) }
                ModAdb(context.applicationContext).also { instance = it }
            }
        }
    }
}

/** The code typed into the pairing notification. */
class ModPairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = android.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ModShell.EXTRA_CODE)?.toString() ?: return
        ModShell.pairWith(context, code)
    }
}

/** After a restart: start the helper again once there is Wi-Fi. */
class ModBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) ModShell.scheduleStart(context)
    }
}

class ModShellJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread { val ok = ModShell.startHelper(this); jobFinished(params, !ok) }.start()
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}

/**
 * The helper, run by app_process as the shell user (it never runs inside Tellerium). It answers on 127.0.0.1 only, to a
 * line that starts with the secret Tellerium gave it, and only runs the commands below.
 */
object ModShellServer {
    /** Bumped when the helper learns new commands, so Tellerium replaces a helper an older version left running. */
    const val HELLO = "hello-3"
    @JvmStatic fun main(args: Array<String>) {
        val port = args[0].toInt(); val token = args[1]; val pkg = args.getOrElse(2) { "" }
        val server = java.net.ServerSocket(port, 8, java.net.InetAddress.getByName("127.0.0.1"))
        while (true) {
            val socket = runCatching { server.accept() }.getOrNull() ?: continue
            Thread {
                socket.use { s ->
                    s.soTimeout = 3_000
                    val line = runCatching { s.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
                    val parts = line.split(' ')
                    val ok = parts.size >= 2 && constantTimeEquals(parts[0], token) && run(parts.drop(1).joinToString(" "), pkg)
                    runCatching { s.getOutputStream().write((if (ok) "OK\n" else "ERR\n").toByteArray()); s.getOutputStream().flush() }
                }
            }.start()
        }
    }

    private fun constantTimeEquals(a: String, b: String) = java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun run(command: String, pkg: String): Boolean {
        val script = when (command) {
            "ping" -> return true
            HELLO -> return true
            // The helper reads the current state itself (an app may not read these settings on Android 12+) and flips it.
            "wifi toggle" -> "if [ \"\$(settings get global wifi_on)\" = \"0\" ]; then cmd wifi set-wifi-enabled enabled || svc wifi enable; else cmd wifi set-wifi-enabled disabled || svc wifi disable; fi" // english-only
            "data toggle" -> "if [ \"\$(settings get global mobile_data)\" = \"1\" ]; then svc data disable; else svc data enable; fi" // english-only
            "airplane toggle" -> "if [ \"\$(settings get global airplane_mode_on)\" = \"1\" ]; then cmd connectivity airplane-mode disable; else cmd connectivity airplane-mode enable; fi" // english-only
            "bt toggle" -> "if [ \"\$(settings get global bluetooth_on)\" = \"0\" ]; then cmd bluetooth_manager enable || svc bluetooth enable; else cmd bluetooth_manager disable || svc bluetooth disable; fi" // english-only
            "stop" -> { Thread { Thread.sleep(200); kotlin.system.exitProcess(0) }.start(); return true }
            "wifi on" -> "cmd wifi set-wifi-enabled enabled || svc wifi enable" // english-only
            "wifi off" -> "cmd wifi set-wifi-enabled disabled || svc wifi disable" // english-only
            "data on" -> "svc data enable" // english-only
            "data off" -> "svc data disable" // english-only
            "airplane on" -> "cmd connectivity airplane-mode enable" // english-only
            "airplane off" -> "cmd connectivity airplane-mode disable" // english-only
            "bt on" -> "cmd bluetooth_manager enable || svc bluetooth enable" // english-only
            "bt off" -> "cmd bluetooth_manager disable || svc bluetooth disable" // english-only
            "grant" -> if (pkg.matches(Regex("[A-Za-z0-9._]+"))) "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS" else return false // english-only
            else -> return false
        }
        return runCatching { Runtime.getRuntime().exec(arrayOf("sh", "-c", script)).waitFor() == 0 }.getOrDefault(false)
    }
}

/**
 * Tellerium: what Control Center's Wi-Fi and mobile data tiles show. Wi-Fi is on when it is switched on (not only when
 * joined), mobile data when data is switched on (not only when there is signal), read through public APIs and refreshed
 * when Control Center opens and just after a tap, so a toggle shows at once.
 */
internal object ModRadioState {
    var wifiOn by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
        private set
    var dataOn by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
        private set

    fun refresh(context: Context) {
        wifiOn = runCatching { context.getSystemService(android.net.wifi.WifiManager::class.java)?.isWifiEnabled }.getOrNull()
        // ACCESS_NETWORK_STATE is a normal permission (always granted); the explicit check is what lint asks for.
        dataOn = if (context.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) null
            else runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java)?.isDataEnabled }.getOrNull()
    }

    fun refreshSoon(context: Context) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        for (delay in longArrayOf(0, 400, 1_200, 3_000)) main.postDelayed({ refresh(context) }, delay)
    }
}
