package br.com.itzreal.folego.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.core.OptimizerEngine
import br.com.itzreal.folego.core.ProtectedApps
import br.com.itzreal.folego.core.ShizukuBridge
import br.com.itzreal.folego.data.AppEntry
import br.com.itzreal.folego.data.OptimizationReport
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.TempSample
import br.com.itzreal.folego.data.TurboStatus
import br.com.itzreal.folego.service.ThermalMonitorService
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var store: OptimizationStore
    private lateinit var engine: OptimizerEngine

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var tabHome: View
    private lateinit var tabApps: View
    private lateinit var tabHealth: View
    private lateinit var tabSettings: View
    private lateinit var bottomNav: BottomNavigationView

    // Home views
    private lateinit var txtChargeBadge: TextView
    private lateinit var cardTurboBanner: LinearLayout
    private lateinit var viewTurboDot: View
    private lateinit var txtTurboTitle: TextView
    private lateinit var txtTurboSubtitle: TextView
    private lateinit var txtTurboAction: TextView
    private lateinit var gaugeThermal: ThermalGaugeView
    private lateinit var txtRamValue: TextView
    private lateinit var txtRamSub: TextView
    private lateinit var txtStorageValue: TextView
    private lateinit var txtAnimScaleValue: TextView
    private lateinit var btnMainBoost: MaterialButton
    private lateinit var txtBoostProgress: TextView
    private lateinit var txtQuickFluencySub: TextView
    private lateinit var txtHomeProtectedSummary: TextView

    // Apps views
    private lateinit var txtAppsSubtitle: TextView
    private lateinit var appsAdapter: AppsAdapter
    private var allApps: List<AppEntry> = emptyList()
    private var currentFilter: AppFilter = AppFilter.ALL

    // Health views
    private lateinit var chartTemp: TempChartView
    private lateinit var txtHealthDetails: TextView
    private lateinit var txtHistoryEmpty: TextView
    private lateinit var historyAdapter: HistoryAdapter

    // Settings views
    private lateinit var txtSettingsShizukuStatus: TextView
    private lateinit var btnShizukuAction: MaterialButton
    private lateinit var btnPermUsage: MaterialButton
    private lateinit var btnPermBrightness: MaterialButton
    private lateinit var btnPermNotif: MaterialButton
    private lateinit var btnPermBattery: MaterialButton
    private lateinit var switchMonitor: SwitchMaterial
    private lateinit var txtPrefAnim: TextView
    private lateinit var txtPrefAlert: TextView

    private var isBusy = false
    private var updatingSwitch = false

    private val shizukuListener: () -> Unit = {
        mainHandler.post {
            refreshTurboUi()
            refreshPermissionButtons()
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Toast.makeText(this, "Notificações liberadas.", Toast.LENGTH_SHORT).show()
        }
        refreshPermissionButtons()
    }

    private val telemetryTicker = object : Runnable {
        override fun run() {
            refreshTelemetry()
            mainHandler.postDelayed(this, 2500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = OptimizationStore(this)
        engine = OptimizerEngine(this, store)
        ShizukuBridge.init(this)
        ProtectedApps.getOrInitProtected(this, store)

        bindViews()
        setupListeners()
        refreshTurboUi()
        refreshTelemetry()
        refreshPreferencesUi()
        refreshPermissionButtons()
        refreshHistoryAndChart()
        loadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.addListener(shizukuListener)
        refreshTurboUi()
        refreshTelemetry()
        refreshPermissionButtons()
        refreshHistoryAndChart()
        mainHandler.post(telemetryTicker)
    }

    override fun onPause() {
        mainHandler.removeCallbacks(telemetryTicker)
        ShizukuBridge.removeListener(shizukuListener)
        super.onPause()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun bindViews() {
        tabHome = findViewById(R.id.tabHome)
        tabApps = findViewById(R.id.tabApps)
        tabHealth = findViewById(R.id.tabHealth)
        tabSettings = findViewById(R.id.tabSettings)
        bottomNav = findViewById(R.id.bottomNav)

        txtChargeBadge = findViewById(R.id.txtChargeBadge)
        cardTurboBanner = findViewById(R.id.cardTurboBanner)
        viewTurboDot = findViewById(R.id.viewTurboDot)
        txtTurboTitle = findViewById(R.id.txtTurboTitle)
        txtTurboSubtitle = findViewById(R.id.txtTurboSubtitle)
        txtTurboAction = findViewById(R.id.txtTurboAction)
        gaugeThermal = findViewById(R.id.gaugeThermal)
        txtRamValue = findViewById(R.id.txtRamValue)
        txtRamSub = findViewById(R.id.txtRamSub)
        txtStorageValue = findViewById(R.id.txtStorageValue)
        txtAnimScaleValue = findViewById(R.id.txtAnimScaleValue)
        btnMainBoost = findViewById(R.id.btnMainBoost)
        txtBoostProgress = findViewById(R.id.txtBoostProgress)
        txtQuickFluencySub = findViewById(R.id.txtQuickFluencySub)
        txtHomeProtectedSummary = findViewById(R.id.txtHomeProtectedSummary)

        txtAppsSubtitle = findViewById(R.id.txtAppsSubtitle)
        val rvApps = findViewById<RecyclerView>(R.id.rvApps)
        rvApps.layoutManager = LinearLayoutManager(this)
        appsAdapter = AppsAdapter(
            onToggleProtect = { toggleAppProtection(it) },
            onStopApp = { stopSingleApp(it) }
        )
        rvApps.adapter = appsAdapter

        chartTemp = findViewById(R.id.chartTemp)
        txtHealthDetails = findViewById(R.id.txtHealthDetails)
        txtHistoryEmpty = findViewById(R.id.txtHistoryEmpty)
        val rvHistory = findViewById<RecyclerView>(R.id.rvHistory)
        rvHistory.layoutManager = LinearLayoutManager(this)
        historyAdapter = HistoryAdapter()
        rvHistory.adapter = historyAdapter

        txtSettingsShizukuStatus = findViewById(R.id.txtSettingsShizukuStatus)
        btnShizukuAction = findViewById(R.id.btnShizukuAction)
        btnPermUsage = findViewById(R.id.btnPermUsage)
        btnPermBrightness = findViewById(R.id.btnPermBrightness)
        btnPermNotif = findViewById(R.id.btnPermNotif)
        btnPermBattery = findViewById(R.id.btnPermBattery)
        switchMonitor = findViewById(R.id.switchMonitor)
        txtPrefAnim = findViewById(R.id.txtPrefAnim)
        txtPrefAlert = findViewById(R.id.txtPrefAlert)
    }

    private fun setupListeners() {
        bottomNav.setOnItemSelectedListener { item ->
            tabHome.visibility = if (item.itemId == R.id.nav_home) View.VISIBLE else View.GONE
            tabApps.visibility = if (item.itemId == R.id.nav_apps) View.VISIBLE else View.GONE
            tabHealth.visibility = if (item.itemId == R.id.nav_health) View.VISIBLE else View.GONE
            tabSettings.visibility = if (item.itemId == R.id.nav_settings) View.VISIBLE else View.GONE

            when (item.itemId) {
                R.id.nav_apps -> loadAppsAsync()
                R.id.nav_health -> refreshHistoryAndChart()
                R.id.nav_settings -> {
                    refreshTurboUi()
                    refreshPermissionButtons()
                }
            }
            true
        }

        cardTurboBanner.setOnClickListener { handleShizukuAction() }
        findViewById<View>(R.id.cardHomeSummary).setOnClickListener {
            bottomNav.selectedItemId = R.id.nav_apps
        }

        btnMainBoost.setOnClickListener { runAction("full") }
        findViewById<View>(R.id.btnQuickCool).setOnClickListener { runAction("cool") }
        findViewById<View>(R.id.btnQuickCache).setOnClickListener { runAction("cache") }
        findViewById<View>(R.id.btnQuickDexopt).setOnClickListener { confirmAndRunDexopt() }
        findViewById<View>(R.id.btnQuickFluency).setOnClickListener { cycleFluency() }

        findViewById<View>(R.id.btnFilterAll).setOnClickListener {
            currentFilter = AppFilter.ALL
            applyAppsFilter()
        }
        findViewById<View>(R.id.btnFilterProtected).setOnClickListener {
            currentFilter = AppFilter.PROTECTED
            applyAppsFilter()
        }
        findViewById<View>(R.id.btnFilterRunning).setOnClickListener {
            currentFilter = AppFilter.RUNNING
            applyAppsFilter()
        }

        findViewById<View>(R.id.btnClearHistory).setOnClickListener {
            store.clearHistory()
            refreshHistoryAndChart()
            Toast.makeText(this, "Histórico limpo.", Toast.LENGTH_SHORT).show()
        }

        btnShizukuAction.setOnClickListener { handleShizukuAction() }
        findViewById<View>(R.id.btnShizukuGuide).setOnClickListener { showTurboGuideDialog() }

        btnPermUsage.setOnClickListener {
            openIntentSafe(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        btnPermBrightness.setOnClickListener {
            openIntentSafe(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
        btnPermNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openIntentSafe(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }
        }
        btnPermBattery.setOnClickListener {
            openIntentSafe(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        }

        switchMonitor.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                ThermalMonitorService.start(this)
                Toast.makeText(this, "Monitoramento térmico iniciado.", Toast.LENGTH_SHORT).show()
            } else {
                ThermalMonitorService.stop(this)
                Toast.makeText(this, "Monitoramento térmico pausado.", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<View>(R.id.btnAnim0).setOnClickListener { setPreferredScaleAndApply(0.0f) }
        findViewById<View>(R.id.btnAnim05).setOnClickListener { setPreferredScaleAndApply(0.5f) }
        findViewById<View>(R.id.btnAnim1).setOnClickListener { setPreferredScaleAndApply(1.0f) }

        findViewById<View>(R.id.btnAlert39).setOnClickListener { setAlertThreshold(39.0f) }
        findViewById<View>(R.id.btnAlert41).setOnClickListener { setAlertThreshold(41.0f) }
        findViewById<View>(R.id.btnAlert43).setOnClickListener { setAlertThreshold(43.0f) }
    }

    private fun refreshTelemetry() {
        val snap = DeviceTelemetry.captureSnapshot(this)
        store.appendTempSample(TempSample(snap.timestampMs, snap.batteryTempC))

        gaugeThermal.setTemperature(snap.batteryTempC)
        txtChargeBadge.text = if (snap.isCharging) "⚡ ${snap.batteryLevel}%" else "${snap.batteryLevel}%"
        txtRamValue.text = "${snap.ramUsedPercent}%"
        txtRamSub.text = "${DeviceTelemetry.formatBytesCompact(snap.ramAvailableBytes)} livres"
        txtStorageValue.text = DeviceTelemetry.formatBytesCompact(snap.storageFreeBytes)

        val currentAnim = DeviceTelemetry.readCurrentAnimationScale(this)
        val formattedAnim = OptimizerEngine.formatScale(currentAnim)
        txtAnimScaleValue.text = formattedAnim
        txtQuickFluencySub.text = "Atual: $formattedAnim • toque para alternar"

        val protectedCount = ProtectedApps.getOrInitProtected(this, store).size
        txtHomeProtectedSummary.text = "$protectedCount app(s) na lista de proteção"

        val currentText = snap.currentMa?.let { "${it} mA" } ?: "Não informado pelo aparelho"
        txtHealthDetails.text = buildString {
            appendLine("Temperatura da bateria: ${DeviceTelemetry.formatTemp(snap.batteryTempC)} (${DeviceTelemetry.thermalLabel(snap.batteryTempC)})")
            appendLine("Nível e origem: ${snap.batteryLevel}% • ${snap.chargeSource}")
            appendLine("Saúde reportada: ${snap.batteryHealth} • ${snap.batteryTech}")
            appendLine("Tensão: ${String.format(Locale("pt", "BR"), "%.2f V", snap.batteryVoltageV)}")
            appendLine("Corrente instantânea: $currentText")
            appendLine("Memória RAM: ${DeviceTelemetry.formatBytesCompact(snap.ramUsedBytes)} / ${DeviceTelemetry.formatBytesCompact(snap.ramTotalBytes)}")
            append("Armazenamento: ${DeviceTelemetry.formatBytesCompact(snap.storageFreeBytes)} livres (${100 - snap.storageUsedPercent}%)")
        }

        if (tabHealth.visibility == View.VISIBLE) {
            chartTemp.setSamples(store.getTempSamples())
        }
    }

    private fun refreshTurboUi() {
        val status = ShizukuBridge.getStatus(this)
        when (status) {
            TurboStatus.READY -> {
                setDotColor(R.color.accent_cool)
                txtTurboTitle.text = "Modo Turbo ativo"
                txtTurboSubtitle.text = "Cache global, apps em 2º plano, fluidez e ART liberados."
                txtTurboAction.text = "OK"
                txtSettingsShizukuStatus.text = "Status: conectado e pronto para otimização real em 1 clique."
                btnShizukuAction.text = "Reconectar"
            }
            TurboStatus.CONNECTING -> {
                setDotColor(R.color.accent_warm)
                txtTurboTitle.text = "Conectando ao Shizuku..."
                txtTurboSubtitle.text = "Quase pronto — preparando serviço seguro."
                txtTurboAction.text = "Aguarde"
                txtSettingsShizukuStatus.text = "Status: conectando ao serviço Shizuku..."
                btnShizukuAction.text = "Aguardar"
            }
            TurboStatus.PERMISSION_NEEDED -> {
                setDotColor(R.color.accent_warm)
                txtTurboTitle.text = "Liberar permissão do Shizuku"
                txtTurboSubtitle.text = "O Shizuku já está rodando. Toque para autorizar o Fôlego."
                txtTurboAction.text = "Permitir"
                txtSettingsShizukuStatus.text = "Status: Shizuku ativo, falta apenas autorizar o Fôlego."
                btnShizukuAction.text = "Autorizar"
            }
            TurboStatus.NOT_RUNNING -> {
                setDotColor(R.color.accent_warm)
                txtTurboTitle.text = "Iniciar Shizuku"
                txtTurboSubtitle.text = "Abra o Shizuku e toque em Iniciar (Depuração sem fio)."
                txtTurboAction.text = "Abrir"
                txtSettingsShizukuStatus.text = "Status: Shizuku instalado, mas ainda parado."
                btnShizukuAction.text = "Abrir Shizuku"
            }
            TurboStatus.NOT_INSTALLED -> {
                setDotColor(R.color.accent_hot)
                txtTurboTitle.text = "Ative o Modo Turbo (sem root)"
                txtTurboSubtitle.text = "Instale o Shizuku gratuito para liberar automação total em 1 clique."
                txtTurboAction.text = "Guia"
                txtSettingsShizukuStatus.text = "Status: Shizuku não instalado. Use o passo a passo para ativar."
                btnShizukuAction.text = "Instalar Shizuku"
            }
        }
    }

    private fun setDotColor(colorRes: Int) {
        viewTurboDot.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, colorRes))
    }

    private fun handleShizukuAction() {
        when (ShizukuBridge.getStatus(this)) {
            TurboStatus.READY -> {
                Toast.makeText(this, "Modo Turbo ativo e pronto.", Toast.LENGTH_SHORT).show()
            }
            TurboStatus.CONNECTING -> {
                ShizukuBridge.ensureServiceBound(this)
            }
            TurboStatus.PERMISSION_NEEDED -> {
                ShizukuBridge.requestPermission(this)
            }
            TurboStatus.NOT_RUNNING -> {
                val launch = packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
                if (launch != null) {
                    openIntentSafe(launch)
                } else {
                    showTurboGuideDialog()
                }
            }
            TurboStatus.NOT_INSTALLED -> {
                showTurboGuideDialog()
            }
        }
    }

    private fun showTurboGuideDialog() {
        val message = """
            O Modo Turbo usa a Depuração sem fio oficial do Android 11+ (sem root e sem computador).

            1. Instale o app gratuito Shizuku na Play Store.
            2. Em Ajustes do celular → Sobre o telefone, toque 7 vezes em 'Número da versão' para liberar Opções do desenvolvedor.
            3. Em Opções do desenvolvedor, ative 'Depuração sem fio' (precisa estar no Wi-Fi só para iniciar).
            4. Abra o Shizuku → Pareamento → digite o código mostrado na tela → Iniciar.
            5. Volte ao Fôlego e toque em 'Autorizar'.

            Depois disso você destrava limpeza global de cache, pausa real de apps em segundo plano, fluidez 0.5x/0x e compilador ART em 1 clique.
        """.trimIndent()

        MaterialAlertDialogBuilder(this)
            .setTitle("Como ativar o Modo Turbo")
            .setMessage(message)
            .setPositiveButton("Abrir Play Store") { _, _ ->
                openIntentSafe(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=${ShizukuBridge.SHIZUKU_PACKAGE}")
                    )
                )
            }
            .setNeutralButton("Opções do aparelho") { _, _ ->
                openIntentSafe(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun runAction(type: String) {
        if (isBusy) return
        isBusy = true
        btnMainBoost.isEnabled = false
        btnMainBoost.text = "OTIMIZANDO..."
        txtBoostProgress.text = "Preparando ciclo de otimização..."

        executor.execute {
            val report = when (type) {
                "cache" -> engine.runCacheOnly()
                "cool" -> engine.runThermalRelief()
                "dexopt" -> engine.runDexoptOptimization()
                else -> engine.runFullBoost { step ->
                    mainHandler.post { txtBoostProgress.text = step }
                }
            }
            mainHandler.post {
                isBusy = false
                btnMainBoost.isEnabled = true
                btnMainBoost.text = "DAR FÔLEGO AGORA"
                txtBoostProgress.text = "Concluído: ${DeviceTelemetry.formatTemp(report.tempAfterC)}"
                refreshTelemetry()
                refreshHistoryAndChart()
                loadAppsAsync()
                showReportDialog(report)
            }
        }
    }

    private fun confirmAndRunDexopt() {
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            Toast.makeText(
                this,
                "Ative o Modo Turbo (Shizuku) para rodar a otimização ART.",
                Toast.LENGTH_LONG
            ).show()
            showTurboGuideDialog()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Otimizar aplicativos (ART)")
            .setMessage("Isso pede ao próprio compilador nativo do Android para otimizar o código dos apps instalados. Pode levar de 1 a 3 minutos e deixa a abertura dos apps mais ágil.")
            .setPositiveButton("Executar agora") { _, _ -> runAction("dexopt") }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun cycleFluency() {
        val current = DeviceTelemetry.readCurrentAnimationScale(this)
        val next = when {
            current > 0.75f -> 0.5f
            current > 0.15f -> 0.0f
            else -> 1.0f
        }
        setPreferredScaleAndApply(next)
    }

    private fun setPreferredScaleAndApply(scale: Float) {
        store.setPreferredAnimationScale(scale)
        refreshPreferencesUi()
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            Toast.makeText(
                this,
                "Salvo (${OptimizerEngine.formatScale(scale)}). Conecte o Modo Turbo para aplicar automaticamente.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        executor.execute {
            val ok = engine.applyAnimationScale(scale)
            mainHandler.post {
                if (ok) {
                    Toast.makeText(
                        this,
                        "Animações ajustadas para ${OptimizerEngine.formatScale(scale)}.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(this, "Não foi possível alterar as animações agora.", Toast.LENGTH_SHORT).show()
                }
                refreshTelemetry()
            }
        }
    }

    private fun setAlertThreshold(tempC: Float) {
        store.setThermalAlertThresholdC(tempC)
        refreshPreferencesUi()
        Toast.makeText(this, "Alerta térmico definido em ${tempC.toInt()} °C.", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPreferencesUi() {
        val prefAnim = store.getPreferredAnimationScale()
        val threshold = store.getThermalAlertThresholdC()
        txtPrefAnim.text = "Fluidez preferida no botão principal: ${OptimizerEngine.formatScale(prefAnim)}"
        txtPrefAlert.text = "Alertar ao passar de: ${threshold.toInt()} °C"
        updatingSwitch = true
        switchMonitor.isChecked = store.isMonitorEnabled()
        updatingSwitch = false
    }

    private fun refreshPermissionButtons() {
        val hasUsage = DeviceTelemetry.hasUsageStatsPermission(this)
        val hasWrite = Settings.System.canWrite(this)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        val pm = getSystemService(PowerManager::class.java)
        val hasBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true

        btnPermUsage.text = if (hasUsage) "Acesso de uso: LIBERADO" else "Acesso de uso (apps recentes)"
        btnPermBrightness.text = if (hasWrite) "Controle de brilho: LIBERADO" else "Alterar configurações (brilho)"
        btnPermNotif.text = if (hasNotif) "Notificações: LIBERADO" else "Notificações de alerta térmico"
        btnPermBattery.text = if (hasBattery) "Bateria sem restrição: LIBERADO" else "Liberar Fôlego de restrição de bateria"
    }

    private fun showReportDialog(report: OptimizationReport) {
        val body = buildString {
            appendLine(if (report.usedTurbo) "Modo Turbo aplicado." else "Executado no modo padrão.")
            appendLine()
            report.steps.forEach { appendLine("• $it") }
            if (report.freedRamMb > 0L) appendLine("• Memória livre variou: +${report.freedRamMb} MB")
            if (report.freedStorageMb > 0L) appendLine("• Armazenamento livre variou: +${report.freedStorageMb} MB")
            appendLine("• Temperatura: ${DeviceTelemetry.formatTemp(report.tempBeforeC)} → ${DeviceTelemetry.formatTemp(report.tempAfterC)}")
            if (report.stoppedApps.isNotEmpty()) {
                appendLine()
                append("Pausados: ${report.stoppedApps.take(10).joinToString(", ")}")
                if (report.stoppedApps.size > 10) append(" (+${report.stoppedApps.size - 10})")
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(report.title)
            .setMessage(body)
            .setPositiveButton("Entendi", null)
            .show()
    }

    private fun loadAppsAsync() {
        executor.execute {
            val protectedSet = ProtectedApps.getOrInitProtected(this, store)
            val runningSet = engine.getRunningUserPackages()
            val list = DeviceTelemetry.getInstalledUserApps(this, protectedSet, runningSet)
            mainHandler.post {
                allApps = list
                val runningCount = list.count { it.isRunning }
                val protectedCount = list.count { it.isProtected }
                txtAppsSubtitle.text = "${list.size} app(s) • $protectedCount protegido(s)" +
                    if (runningCount > 0) " • $runningCount ativo(s)" else ""
                applyAppsFilter()
            }
        }
    }

    private fun applyAppsFilter() {
        val filtered = when (currentFilter) {
            AppFilter.ALL -> allApps
            AppFilter.PROTECTED -> allApps.filter { it.isProtected }
            AppFilter.RUNNING -> allApps.filter { it.isRunning }
        }
        appsAdapter.submitList(filtered)
    }

    private fun toggleAppProtection(entry: AppEntry) {
        val protectedSet = ProtectedApps.getOrInitProtected(this, store)
        val nowProtected = if (entry.packageName in protectedSet) {
            protectedSet.remove(entry.packageName)
            false
        } else {
            protectedSet.add(entry.packageName)
            true
        }
        store.setProtectedPackages(protectedSet)
        allApps = allApps.map {
            if (it.packageName == entry.packageName) it.copy(isProtected = nowProtected) else it
        }
        applyAppsFilter()
        refreshTelemetry()
    }

    private fun stopSingleApp(entry: AppEntry) {
        if (ShizukuBridge.getStatus(this) == TurboStatus.READY) {
            executor.execute {
                val ok = engine.forceStopSingleApp(entry.packageName)
                mainHandler.post {
                    Toast.makeText(
                        this,
                        if (ok) "${entry.label} encerrado." else "Não foi possível encerrar ${entry.label}.",
                        Toast.LENGTH_SHORT
                    ).show()
                    loadAppsAsync()
                }
            }
        } else {
            openIntentSafe(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${entry.packageName}"))
            )
            Toast.makeText(
                this,
                "Toque em 'Forçar parada' (ou ative o Modo Turbo para parar em 1 clique).",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshHistoryAndChart() {
        chartTemp.setSamples(store.getTempSamples())
        val records = store.getRecords()
        txtHistoryEmpty.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        historyAdapter.submitList(records)
    }

    private fun openIntentSafe(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "Não foi possível abrir essa tela neste aparelho.", Toast.LENGTH_SHORT).show()
        }
    }

    private enum class AppFilter { ALL, PROTECTED, RUNNING }
}
