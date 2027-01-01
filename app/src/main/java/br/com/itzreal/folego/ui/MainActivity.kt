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
import android.view.Gravity
import android.view.View
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import br.com.itzreal.folego.core.ArtOptimizer
import br.com.itzreal.folego.data.AppProfile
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
import br.com.itzreal.folego.core.SystemDiagnostics
import br.com.itzreal.folego.core.ThermalEngine
import br.com.itzreal.folego.data.AppEntry
import br.com.itzreal.folego.data.OptimizationReport
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.ProcessMetric
import br.com.itzreal.folego.data.TempSample
import br.com.itzreal.folego.data.ThermalActionLevel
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
    private lateinit var txtSwapValue: TextView
    private lateinit var txtSwapSub: TextView
    private lateinit var txtSlopeValue: TextView
    private lateinit var txtThermalLevelValue: TextView
    private lateinit var btnMainBoost: MaterialButton
    private lateinit var txtBoostProgress: TextView
    private lateinit var cardRollbackBanner: LinearLayout
    private lateinit var txtRollbackInfo: TextView
    private lateinit var txtVillainsEmpty: TextView
    private lateinit var layoutVillainsList: LinearLayout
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
    private lateinit var txtAdvancedDiagnostics: TextView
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
    private lateinit var switchAutoThermal: SwitchMaterial
    private lateinit var txtPrefAnim: TextView
    private lateinit var txtPrefAlert: TextView

    private val insight by lazy { HomeInsight(this) }
    private val profiles = mapOf(
        R.id.btnProfileDaily to AppProfile.DAILY, R.id.btnProfileGame to AppProfile.GAME,
        R.id.btnProfileCool to AppProfile.COOL_CHARGE, R.id.btnProfileRescue to AppProfile.RESCUE
    )
    private val gameRates = mapOf(
        R.id.btnGameHzAuto to 0f, R.id.btnGameHz60 to 60f,
        R.id.btnGameHz90 to 90f, R.id.btnGameHz120 to 120f
    )
    private val filters = mapOf(
        R.id.btnFilterAll to AppFilter.ALL, R.id.btnFilterProtected to AppFilter.PROTECTED,
        R.id.btnFilterRunning to AppFilter.RUNNING, R.id.btnFilterContained to AppFilter.CONTAINED,
        R.id.btnFilterFavorites to AppFilter.FAVORITES
    )
    @Volatile private var loadGeneration = 0
    private var isBusy = false
    private var updatingSwitch = false
    private var lastVillainRefreshMs = 0L

    private val shizukuListener: () -> Unit = {
        mainHandler.post {
            refreshTurboUi()
            refreshPermissionButtons()
            if (ShizukuBridge.getStatus(this) == TurboStatus.READY) {
                refreshVillainsAsync()
            }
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
            val now = System.currentTimeMillis()
            if (tabHome.visibility == View.VISIBLE &&
                ShizukuBridge.getStatus(this@MainActivity) == TurboStatus.READY &&
                now - lastVillainRefreshMs > 8_000L
            ) {
                refreshVillainsAsync()
            }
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
        refreshVillainsAsync()
        loadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.addListener(shizukuListener)
        refreshTurboUi()
        refreshTelemetry()
        refreshPermissionButtons()
        refreshHistoryAndChart()
        refreshRollbackBanner()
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
        txtSwapValue = findViewById(R.id.txtSwapValue)
        txtSwapSub = findViewById(R.id.txtSwapSub)
        txtSlopeValue = findViewById(R.id.txtSlopeValue)
        txtThermalLevelValue = findViewById(R.id.txtThermalLevelValue)
        btnMainBoost = findViewById(R.id.btnMainBoost)
        txtBoostProgress = findViewById(R.id.txtBoostProgress)
        cardRollbackBanner = findViewById(R.id.cardRollbackBanner)
        txtRollbackInfo = findViewById(R.id.txtRollbackInfo)
        txtVillainsEmpty = findViewById(R.id.txtVillainsEmpty)
        layoutVillainsList = findViewById(R.id.layoutVillainsList)
        txtQuickFluencySub = findViewById(R.id.txtQuickFluencySub)
        txtHomeProtectedSummary = findViewById(R.id.txtHomeProtectedSummary)

        txtAppsSubtitle = findViewById(R.id.txtAppsSubtitle)
        val rvApps = findViewById<RecyclerView>(R.id.rvApps)
        rvApps.layoutManager = LinearLayoutManager(this)
        appsAdapter = AppsAdapter(
            onToggleFavorite = { toggleFavorite(it) },
            onToggleProtect = { toggleAppProtection(it) },
            onToggleContain = { toggleAppContainment(it) },
            onStopApp = { app ->
                confirmImpact("Encerrar ${app.label}?", "Você pode perder alterações não salvas e deixar de receber notificações até abrir o app novamente.") {
                    stopSingleApp(app)
                }
            }
        )
        rvApps.adapter = appsAdapter

        chartTemp = findViewById(R.id.chartTemp)
        txtHealthDetails = findViewById(R.id.txtHealthDetails)
        txtAdvancedDiagnostics = findViewById(R.id.txtAdvancedDiagnostics)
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
        switchAutoThermal = findViewById(R.id.switchAutoThermal)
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
                R.id.nav_home -> refreshVillainsAsync()
                R.id.nav_apps -> loadAppsAsync()
                R.id.nav_health -> {
                    refreshHistoryAndChart()
                    refreshAdvancedDiagnosticsAsync()
                }
                R.id.nav_settings -> {
                    refreshTurboUi()
                    refreshPermissionButtons()
                }
            }
            true
        }

        findViewById<View>(R.id.btnDetailedDiagnosis).setOnClickListener {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }

        findViewById<View>(R.id.btnHistoryDetails).setOnClickListener {
            startActivity(Intent(this, DiagnosticsActivity::class.java).putExtra("show_history", true))
        }
        cardTurboBanner.setOnClickListener { handleShizukuAction() }
        findViewById<View>(R.id.cardHomeSummary).setOnClickListener {
            bottomNav.selectedItemId = R.id.nav_apps
        }

        btnMainBoost.setOnClickListener {
            confirmImpact("Dar fôlego agora?", "A otimização pode encerrar apps com alto consumo, limitar atividades em segundo plano, limpar cache e ajustar animações. Salve seu trabalho antes de continuar.") { runAction("full") }
        }
        profiles.forEach { (id, profile) ->
            findViewById<View>(id).setOnClickListener {
                if (isBusy) return@setOnClickListener
                if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
                    showTurboGuideDialog()
                } else if (profile == AppProfile.RESCUE) {
                    confirmImpact("Resgatar memória?", "Até 10 apps com alto consumo podem ser encerrados. Salve seu trabalho antes de continuar. O perfil atual será mantido.") {
                        runAction("profile", profile)
                    }
                } else if (profile == AppProfile.COOL_CHARGE) {
                    confirmImpact("Ativar Frio / Carga?", "Pode reduzir o brilho, limitar a taxa da tela, ativar economia de energia e restringir alguns aplicativos em segundo plano. Os ajustes são salvos para restauração.") {
                        runAction("profile", profile)
                    }
                } else runAction("profile", profile)
            }
        }
        gameRates.forEach { (id, rate) ->
            findViewById<View>(id).setOnClickListener {
                store.setPreferredGameRefreshRate(rate)
                refreshPreferencesUi()
                Toast.makeText(this, "Preferência salva para a próxima ativação de Foco.", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<View>(R.id.btnQuickCool).setOnClickListener { runAction("cool") }
        findViewById<View>(R.id.btnQuickCache).setOnClickListener { runAction("cache") }
        findViewById<View>(R.id.btnQuickDexopt).setOnClickListener { confirmAndRunDexopt() }
        findViewById<View>(R.id.btnQuickFluency).setOnClickListener { cycleFluency() }
        findViewById<View>(R.id.btnRefreshVillains).setOnClickListener { refreshVillainsAsync() }
        findViewById<View>(R.id.btnQuickRestoreAll).setOnClickListener { confirmAndRestoreAll() }
        findViewById<View>(R.id.btnRestoreAll).setOnClickListener { confirmAndRestoreAll() }

        filters.forEach { (id, filter) ->
            findViewById<View>(id).setOnClickListener {
                currentFilter = filter
                applyAppsFilter()
            }
        }
        findViewById<EditText>(R.id.appSearch).doAfterTextChanged { applyAppsFilter() }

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

        switchAutoThermal.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            store.setAutoThermalEnabled(isChecked)
            Toast.makeText(
                this,
                if (isChecked) "Alívio térmico automático ativado." else "Alívio térmico automático pausado.",
                Toast.LENGTH_SHORT
            ).show()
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
        val slope = SystemDiagnostics.computeTempSlopeCPerMin(store.getTempSamples())

        insight.render(snap)
        refreshProfileUi()
        gaugeThermal.setTemperature(snap.batteryTempC)
        txtChargeBadge.text = if (snap.batteryLevel < 0) "--" else if (snap.isCharging) "⚡ ${snap.batteryLevel}%" else "${snap.batteryLevel}%"
        txtRamValue.text = "${snap.ramUsedPercent}%"
        txtRamSub.text = "${DeviceTelemetry.formatBytesCompact(snap.ramAvailableBytes)} livres"
        txtStorageValue.text = DeviceTelemetry.formatBytesCompact(snap.storageFreeBytes)

        if (snap.swapTotalMb > 0L) {
            txtSwapValue.text = "${snap.swapUsedPercent}%"
            txtSwapSub.text = "Swap ${DeviceTelemetry.formatMb(snap.swapUsedMb)}"
            val colorRes = when {
                snap.swapUsedPercent >= 75 -> R.color.accent_hot
                snap.swapUsedPercent >= 50 -> R.color.accent_warm
                else -> R.color.text_primary
            }
            txtSwapValue.setTextColor(ContextCompat.getColor(this, colorRes))
        } else {
            txtSwapValue.text = "--"
            txtSwapSub.text = "Swap / ZRAM"
        }

        txtSlopeValue.text = if (slope == null) "—" else SystemDiagnostics.formatSlope(slope)
        txtSlopeValue.contentDescription = "Tendência térmica: ${SystemDiagnostics.formatSlope(slope)}"
        txtSlopeValue.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    (slope ?: 0f) >= 1.0f -> R.color.accent_hot
                    (slope ?: 0f) >= 0.4f -> R.color.accent_warm
                    else -> R.color.text_primary
                }
            )
        )

        val level = ThermalEngine.levelFromCode(store.getActiveThermalLevel())
        txtThermalLevelValue.text = level.label.substringBefore(" •")
        txtThermalLevelValue.setTextColor(
            ContextCompat.getColor(
                this,
                when (level) {
                    ThermalActionLevel.LEVEL_3_EMERGENCY -> R.color.accent_hot
                    ThermalActionLevel.LEVEL_2_REDUCE,
                    ThermalActionLevel.LEVEL_1_CONTENTION -> R.color.accent_warm
                    ThermalActionLevel.COOL -> R.color.accent_cool
                }
            )
        )

        val currentAnim = DeviceTelemetry.readCurrentAnimationScale(this)
        val formattedAnim = OptimizerEngine.formatScale(currentAnim)
        txtAnimScaleValue.text = formattedAnim
        txtQuickFluencySub.text = "Atual: $formattedAnim • toque para alternar"

        val protectedCount = ProtectedApps.getOrInitProtected(this, store).size
        txtHomeProtectedSummary.text = "$protectedCount app(s) na lista de proteção"

        val currentText = snap.currentMa?.let { "${it} mA" } ?: "Não informado pelo aparelho"
        val swapLine = if (snap.swapTotalMb > 0L) {
            "Swap/ZRAM: ${DeviceTelemetry.formatMb(snap.swapUsedMb)} / ${DeviceTelemetry.formatMb(snap.swapTotalMb)} (${snap.swapUsedPercent}%)"
        } else {
            "Swap/ZRAM: não reportado"
        }
        val psiLine = snap.psiSomeAvg10?.let {
            String.format(Locale("pt", "BR"), "\nPressão de memória (PSI avg10): %.2f%%", it)
        } ?: ""

        txtHealthDetails.text = buildString {
            val temp = snap.batteryTempC.takeIf { it > 0f }?.let { "${DeviceTelemetry.formatTemp(it)} (${DeviceTelemetry.thermalLabel(it)})" } ?: "Indisponível"
            appendLine("Temperatura da bateria: $temp")
            appendLine("Tendência térmica: ${SystemDiagnostics.formatSlope(slope)}")
            appendLine("Nível e origem: ${snap.batteryLevel.takeIf { it >= 0 }?.let { "$it%" } ?: "Indisponível"} • ${snap.chargeSource}")
            appendLine("Saúde reportada: ${snap.batteryHealth} • ${snap.batteryTech}")
            val voltage = snap.batteryVoltageV.takeIf { it > 0f }?.let { String.format(Locale("pt", "BR"), "%.2f V", it) } ?: "Indisponível"
            appendLine("Tensão: $voltage")
            appendLine("Corrente instantânea: $currentText")
            appendLine("Memória RAM: ${DeviceTelemetry.formatBytesCompact(snap.ramUsedBytes)} / ${DeviceTelemetry.formatBytesCompact(snap.ramTotalBytes)}")
            appendLine(swapLine)
            append("Armazenamento: ${DeviceTelemetry.formatBytesCompact(snap.storageFreeBytes)} livres (${100 - snap.storageUsedPercent}%)$psiLine")
        }

        refreshRollbackBanner()

        if (tabHealth.visibility == View.VISIBLE) {
            chartTemp.setSamples(store.getTempSamples())
        }
    }

    private fun refreshRollbackBanner() {
        val containedCount = store.getContainmentStates().size
        val hasThermalRollback = store.getThermalRollback() != null
        val hasProfile = store.getProfileRollback() != null
        if (containedCount == 0 && !hasThermalRollback && !hasProfile) {
            cardRollbackBanner.visibility = View.GONE
            return
        }
        val parts = mutableListOf<String>()
        if (containedCount > 0) parts.add("$containedCount app(s) contido(s)")
        if (hasProfile) parts.add("ajustes de perfil salvos")
        if (hasThermalRollback) parts.add("alívio térmico ativo")
        txtRollbackInfo.text = parts.joinToString(" • ")
        cardRollbackBanner.visibility = View.VISIBLE
    }

    private fun refreshVillainsAsync() {
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            txtVillainsEmpty.visibility = View.VISIBLE
            txtVillainsEmpty.text = "Conecte o Modo Turbo (Shizuku) para medir CPU% e RAM real de cada app."
            layoutVillainsList.removeAllViews()
            return
        }
        if (isBusy) return
        lastVillainRefreshMs = System.currentTimeMillis()
        executor.execute {
            val metrics = engine.fetchProcessMetrics()
                .filter { !it.isProtected }
                .take(4)
            mainHandler.post { renderVillains(metrics) }
        }
    }

    private fun renderVillains(metrics: List<ProcessMetric>) {
        layoutVillainsList.removeAllViews()
        if (metrics.isEmpty()) {
            txtVillainsEmpty.visibility = View.VISIBLE
            txtVillainsEmpty.text = "Nenhum app pesado fora da proteção detectado agora."
            return
        }
        txtVillainsEmpty.visibility = View.GONE
        val density = resources.displayMetrics.density
        metrics.forEach { metric ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(this).apply {
                text = metric.label
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                textSize = 13f
                maxLines = 1
            }
            val sub = TextView(this).apply {
                text = String.format(
                    Locale("pt", "BR"),
                    "CPU %.1f%% • %.0f MB RAM%s",
                    metric.cpuPercent,
                    metric.rssMb,
                    if (metric.isContained) " • Contido" else ""
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (metric.isContained) R.color.accent_warm else R.color.text_secondary
                    )
                )
                textSize = 11f
            }
            textCol.addView(title)
            textCol.addView(sub)

            val btn = MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = if (metric.isContained) "Restaurar" else "Conter"
                textSize = 11f
                minWidth = 0
                insetTop = 0
                insetBottom = 0
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (32 * density).toInt()
                )
                setOnClickListener {
                    if (isBusy) return@setOnClickListener
                    executor.execute {
                        val ok = if (metric.isContained) {
                            engine.restoreSingleApp(metric.packageName)
                        } else {
                            engine.containSingleApp(metric.packageName, suspendAlso = false)
                        }
                        mainHandler.post {
                            Toast.makeText(
                                this@MainActivity,
                                when {
                                    ok && metric.isContained -> "${metric.label} restaurado."
                                    ok -> "${metric.label} contido em 2º plano."
                                    else -> "Falha ao alterar ${metric.label}."
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                            refreshRollbackBanner()
                            refreshVillainsAsync()
                            loadAppsAsync()
                        }
                    }
                }
            }

            row.addView(textCol)
            row.addView(btn)
            layoutVillainsList.addView(row)
        }
    }

    private fun refreshAdvancedDiagnosticsAsync() {
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            txtAdvancedDiagnostics.text = "Ative o Modo Turbo (Shizuku) para ler zonas térmicas, throttling e wakelocks ativos."
            return
        }
        executor.execute {
            val diag = engine.fetchThermalDiagnostics()
            mainHandler.post {
                if (diag == null) {
                    txtAdvancedDiagnostics.text = "Não foi possível ler os diagnósticos avançados agora."
                    return@post
                }
                txtAdvancedDiagnostics.text = buildString {
                    appendLine("Throttling térmico: ${diag.throttlingLabel}${if (diag.throttlingLevel >= 0) " (nível ${diag.throttlingLevel})" else ""}")
                    if (diag.zones.isNotEmpty()) {
                        appendLine()
                        appendLine("Zonas térmicas mais quentes:")
                        diag.zones.forEach { z ->
                            appendLine("• ${z.type} (${z.name}): ${DeviceTelemetry.formatTemp(z.tempC)}")
                        }
                    }
                    appendLine()
                    appendLine("Wakelocks ativos reportados: ${diag.activeWakelocksCount.takeIf { it >= 0 }?.toString() ?: "Indisponível"}")
                    if (diag.wakelockHighlights.isNotEmpty()) {
                        diag.wakelockHighlights.forEach { wl -> appendLine("• $wl") }
                    }
                }.trim()
            }
        }
    }

    private fun refreshTurboUi() {
        val status = ShizukuBridge.getStatus(this)
        when (status) {
            TurboStatus.READY -> {
                setDotColor(R.color.accent_cool)
                txtTurboTitle.text = "Modo Turbo ativo"
                txtTurboSubtitle.text = "Raio-X real, contenção persistente, térmico 3 níveis e ART liberados."
                txtTurboAction.text = "OK"
                txtSettingsShizukuStatus.text = "Status: conectado e pronto para otimização inteligente."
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
                txtTurboSubtitle.text = "Instale o Shizuku para acessar leituras e ajustes avançados."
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
            TurboStatus.READY -> Toast.makeText(this, "Modo Turbo ativo e pronto.", Toast.LENGTH_SHORT).show()
            TurboStatus.CONNECTING -> ShizukuBridge.ensureServiceBound(this)
            TurboStatus.PERMISSION_NEEDED -> ShizukuBridge.requestPermission(this)
            TurboStatus.NOT_RUNNING -> {
                val launch = packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
                if (launch != null) openIntentSafe(launch) else showTurboGuideDialog()
            }
            TurboStatus.NOT_INSTALLED -> showTurboGuideDialog()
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

            Depois disso você destrava Raio-X real de CPU/RAM, contenção persistente, alívio térmico automático e compilador ART em 1 clique.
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

    private fun highlight(id: Int, selected: Boolean) {
        findViewById<MaterialButton>(id).apply {
            isSelected = selected
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(
                this@MainActivity, if (selected) R.color.accent_cool else R.color.bg_surface))
            setTextColor(ContextCompat.getColor(this@MainActivity,
                if (selected) R.color.text_on_accent else R.color.text_primary))
        }
    }

    private fun refreshProfileUi() {
        val active = store.getActiveProfile()
        val pending = active == AppProfile.DAILY && store.getProfileRollback() != null
        findViewById<TextView>(R.id.txtActiveProfileLabel).text =
            if (pending) "Restauração pendente" else "Ativo • ${active.label}"
        findViewById<MaterialButton>(R.id.btnProfileDaily).text =
            if (active == AppProfile.DAILY && !pending) "Dia a Dia" else "Voltar ao Dia a Dia"
        profiles.forEach { (id, profile) ->
            highlight(id, profile == active && !pending)
            findViewById<View>(id).isEnabled = !isBusy
        }
    }

    private fun confirmImpact(title: String, detail: String, execute: () -> Unit) {
        if (isBusy) return
        MaterialAlertDialogBuilder(this).setTitle(title).setMessage(detail)
            .setPositiveButton("Continuar") { _, _ -> if (!isBusy) execute() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun runAction(type: String, profile: AppProfile? = null) {
        if (isBusy) return
        isBusy = true
        refreshProfileUi()
        btnMainBoost.isEnabled = false
        val originalLabel = btnMainBoost.text
        btnMainBoost.text = "EM ANDAMENTO…"
        txtBoostProgress.text = "Preparando…"
        val progress: (String) -> Unit = { step ->
            mainHandler.post { if (!isDestroyed && isBusy) txtBoostProgress.text = step }
        }
        executor.execute {
            val result = runCatching {
                when (type) {
                    "profile" -> engine.profiles.activateProfile(requireNotNull(profile), progress)
                    "cache" -> engine.runCacheOnly()
                    "cool" -> engine.runThermalRelief()
                    "dexopt" -> engine.runDexoptOptimization(progress)
                    else -> engine.runFullBoost(progress)
                }
            }
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                isBusy = false
                btnMainBoost.isEnabled = true
                btnMainBoost.text = originalLabel
                txtBoostProgress.text = result.getOrNull()?.title ?: "Operação interrompida. Confira os ajustes salvos."
                refreshTelemetry()
                refreshHistoryAndChart()
                refreshVillainsAsync()
                loadAppsAsync()
                result.getOrNull()?.let { showReportDialog(it) }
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
            .setMessage("O Android vai compilar os apps pendentes, priorizando os favoritos. Isso pode aquecer o aparelho e consumir bateria. Acompanhe o progresso no Início.")
            .setPositiveButton("Executar agora") { _, _ -> runAction("dexopt") }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmAndRestoreAll() {
        if (isBusy) return
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            Toast.makeText(this, "Conecte o Modo Turbo (Shizuku) para restaurar os ajustes.", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Restaurar tudo?")
            .setMessage("Isso devolve todos os apps contidos ao comportamento normal e restaura brilho, energia e taxa de atualização salvos antes do alívio térmico.")
            .setPositiveButton("Restaurar") { _, _ ->
                if (isBusy) return@setPositiveButton
                isBusy = true
                btnMainBoost.isEnabled = false
                refreshProfileUi()
                executor.execute {
                    val (restoredApps, restoredThermal) = runCatching { engine.restoreAllAppsAndThermal() }.getOrDefault(0 to false)
                    val pending = store.getThermalRollback() != null || store.getProfileRollback() != null ||
                        store.getContainmentStates().isNotEmpty()
                    mainHandler.post {
                        if (isDestroyed || isFinishing) return@post
                        isBusy = false
                        btnMainBoost.isEnabled = true
                        val msg = buildString {
                            append("$restoredApps app(s) restaurado(s)")
                            if (pending) append(" • restauração pendente. Reconecte o Shizuku e tente novamente.")
                            else if (restoredThermal) append(" • ajustes restaurados")
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        refreshTelemetry()
                        refreshVillainsAsync()
                        loadAppsAsync()
                    }
                }
            }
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
                Toast.makeText(
                    this,
                    if (ok) "Animações ajustadas para ${OptimizerEngine.formatScale(scale)}."
                    else "Não foi possível alterar as animações agora.",
                    Toast.LENGTH_SHORT
                ).show()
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
        val hz = store.getPreferredGameRefreshRate()
        gameRates.forEach { (id, rate) -> highlight(id, rate == hz) }
        val rateLabel = if (hz == 0f) "Automática" else "${hz.toInt()} Hz"
        findViewById<TextView>(R.id.txtPrefGameHz).text = "Foco • $rateLabel"
        val prefAnim = store.getPreferredAnimationScale()
        val threshold = store.getThermalAlertThresholdC()
        txtPrefAnim.text = "Fluidez preferida no botão principal: ${OptimizerEngine.formatScale(prefAnim)}"
        txtPrefAlert.text = "Alertar ao passar de: ${threshold.toInt()} °C"
        updatingSwitch = true
        switchMonitor.isChecked = store.isMonitorEnabled()
        switchAutoThermal.isChecked = store.isAutoThermalEnabled()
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
            appendLine(if (report.usedTurbo) "Shizuku conectado" else "Sem conexão com o Shizuku")
            appendLine()
            report.steps.forEach { appendLine("• $it") }
            if (report.freedRamMb > 0L) appendLine("• Memória livre variou: +${report.freedRamMb} MB")
            if (report.freedStorageMb > 0L) appendLine("• Armazenamento livre variou: +${report.freedStorageMb} MB")
            appendLine("• Temperatura: ${DeviceTelemetry.formatTemp(report.tempBeforeC)} → ${DeviceTelemetry.formatTemp(report.tempAfterC)}")
            if (report.containedApps.isNotEmpty()) {
                appendLine()
                appendLine("Contidos: ${report.containedApps.joinToString(", ")}")
            }
            if (report.stoppedApps.isNotEmpty()) {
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
        val generation = ++loadGeneration
        executor.execute {
            if (generation != loadGeneration) return@execute
            val favorites = store.getFavoritePackages()
            val pending = engine.art.getPendingPackageSet()
            val protectedSet = ProtectedApps.getOrInitProtected(this, store)
            val runningSet = engine.getRunningUserPackages()
            val metricsMap = engine.fetchProcessMetrics().associateBy { it.packageName }
            val containedSet = engine.containment.getContainedPackageNames()
            val suspendedSet = engine.fetchSuspendedPackages()
            val list = DeviceTelemetry.getInstalledUserApps(
                context = this,
                protectedSet = protectedSet,
                runningSet = runningSet,
                metricsMap = metricsMap,
                containedSet = containedSet,
                suspendedSet = suspendedSet,
                favoritesSet = favorites,
                pendingArtSet = pending
            )
            mainHandler.post {
                if (isDestroyed || generation != loadGeneration) return@post
                findViewById<TextView>(R.id.txtArtPendingSummary).text =
                    "${pending.size} pendentes de compilação • ${favorites.size}/${ArtOptimizer.MAX_FAVORITES} favoritos"
                allApps = list
                val runningCount = list.count { it.isRunning }
                val protectedCount = list.count { it.isProtected }
                val containedCount = list.count { it.isContained || it.isSuspended }
                txtAppsSubtitle.text = "${list.size} app(s) • $protectedCount protegido(s)" +
                    (if (runningCount > 0) " • $runningCount ativo(s)" else "") +
                    if (containedCount > 0) " • $containedCount contido(s)" else ""
                applyAppsFilter()
            }
        }
    }

    private fun applyAppsFilter() {
        val query = findViewById<EditText>(R.id.appSearch).text.toString().trim()
        filters.forEach { (id, filter) -> highlight(id, currentFilter == filter) }
        val filtered = when (currentFilter) {
            AppFilter.FAVORITES -> allApps.filter { it.isFavorite }
            AppFilter.ALL -> allApps
            AppFilter.PROTECTED -> allApps.filter { it.isProtected }
            AppFilter.RUNNING -> allApps.filter { it.isRunning }
            AppFilter.CONTAINED -> allApps.filter { it.isContained }
        }.filter { query.isEmpty() || it.label.contains(query, true) || it.packageName.contains(query, true) }
        findViewById<TextView>(R.id.appsEmpty).apply {
            visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            text = when {
                query.isNotEmpty() -> "Nenhum resultado neste filtro."
                currentFilter == AppFilter.FAVORITES -> "Marque uma estrela em Todos para adicionar favoritos."
                else -> "Nenhum aplicativo neste filtro."
            }
        }
        appsAdapter.submitList(filtered)
    }

    private fun toggleFavorite(entry: AppEntry) {
        if (isBusy) return
        val favorites = store.getFavoritePackages().toMutableSet()
        if (!favorites.remove(entry.packageName)) {
            if (favorites.size >= ArtOptimizer.MAX_FAVORITES) {
                Toast.makeText(this, "Remova um favorito antes de adicionar outro.", Toast.LENGTH_SHORT).show()
                return
            }
            favorites.add(entry.packageName)
        }
        store.setFavoritePackages(favorites)
        allApps = allApps.map { it.copy(isFavorite = it.packageName in favorites) }
        applyAppsFilter()
        loadAppsAsync()
    }

    private fun toggleAppProtection(entry: AppEntry) {
        if (isBusy) return
        if (entry.packageName in ProtectedApps.WORK_ESSENTIALS || ProtectedApps.isHardBlocked(entry.packageName)) {
            Toast.makeText(this, "Este aplicativo essencial permanece protegido.", Toast.LENGTH_SHORT).show()
            return
        }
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

    private fun toggleAppContainment(entry: AppEntry) {
        if (ShizukuBridge.getStatus(this) != TurboStatus.READY) {
            Toast.makeText(
                this,
                "Ative o Modo Turbo (Shizuku) para conter ou restaurar apps em segundo plano.",
                Toast.LENGTH_LONG
            ).show()
            showTurboGuideDialog()
            return
        }
        if (isBusy || (entry.isSuspended && !entry.isContained)) return
        val restoring = entry.isContained
        executor.execute {
            val ok = if (restoring) {
                engine.restoreSingleApp(entry.packageName)
            } else {
                engine.containSingleApp(entry.packageName, suspendAlso = false)
            }
            mainHandler.post {
                Toast.makeText(
                    this,
                    when {
                        ok && restoring -> "${entry.label} restaurado ao normal."
                        ok -> "${entry.label} contido em 2º plano (reversível)."
                        else -> "Não foi possível alterar ${entry.label}."
                    },
                    Toast.LENGTH_SHORT
                ).show()
                refreshRollbackBanner()
                refreshVillainsAsync()
                loadAppsAsync()
            }
        }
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
                    refreshVillainsAsync()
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

    private enum class AppFilter { ALL, PROTECTED, RUNNING, CONTAINED, FAVORITES }
}
