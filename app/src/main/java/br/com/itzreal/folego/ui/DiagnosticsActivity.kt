package br.com.itzreal.folego.ui

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.provider.DocumentsContract
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import br.com.itzreal.folego.R
import br.com.itzreal.folego.core.CpuCounters
import br.com.itzreal.folego.core.CpuSampler
import br.com.itzreal.folego.core.DeviceAdvice
import br.com.itzreal.folego.core.advise
import br.com.itzreal.folego.core.DeviceTelemetry
import br.com.itzreal.folego.core.NetworkObservation
import br.com.itzreal.folego.core.NetworkSample
import br.com.itzreal.folego.core.ThermalForecast
import br.com.itzreal.folego.core.OptimizerEngine
import br.com.itzreal.folego.core.ShizukuBridge
import br.com.itzreal.folego.core.StorageTrend
import br.com.itzreal.folego.data.OptimizationStore
import br.com.itzreal.folego.data.TempSample
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Consultas explícitas e somente leitura. Histórico privado no dispositivo. */
class DiagnosticsActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var output: TextView
    private lateinit var database: ReadingStore
    private lateinit var scroll: ScrollView
    private lateinit var chart: HistoryChartView
    private lateinit var chartLabel: TextView
    private lateinit var chartButton: MaterialButton
    private var lastCpu: CpuCounters? = null
    private var lastBytes: Long? = null
    private var lastNanos: Long? = null
    private val chooseFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runTask { scanFolder(uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = ReadingStore(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(32))
        }
        content.addView(TextView(this).apply { text = "Diagnóstico"; textSize = 28f; setTextColor(getColor(R.color.text_primary)) })
        content.addView(TextView(this).apply {
            text = "Medições no aparelho, quando você solicitar. Os resultados dependem do Android e dos sensores disponíveis."
            textSize = 14f; setPadding(0, dp(6), 0, dp(14)); setTextColor(getColor(R.color.text_secondary))
        })
        fun addAction(label: String, primary: Boolean = false, action: () -> Unit) {
            val style = if (primary) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.materialButtonOutlinedStyle
            content.addView(MaterialButton(this, null, style).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        addAction("Medir agora e salvar no histórico", primary = true) { runTask { measureAndSave() } }
        output = TextView(this).apply {
            text = "Escolha uma análise para começar."
            textSize = 15f; setTextColor(getColor(R.color.text_primary))
            setPadding(dp(16), dp(16), dp(16), dp(16)); setBackgroundResource(R.drawable.bg_card)
            setTextIsSelectable(true)
        }
        content.addView(output, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(16) })
        chartLabel = TextView(this).apply {
            visibility = View.GONE; textSize = 14f; setTextColor(getColor(R.color.text_secondary))
        }
        chart = HistoryChartView(this).apply {
            visibility = View.GONE
            setBackgroundResource(R.drawable.bg_card)
            onSelection = { chartLabel.text = it }
        }
        chartButton = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            visibility = View.GONE
            text = "Alterar gráfico • Temperatura"
            setOnClickListener { chart.mode = (chart.mode + 1) % 4; text = "Alterar gráfico • ${chart.modeName}"; chartLabel.text = "Toque em um ponto do gráfico." }
        }
        content.addView(chartLabel)
        content.addView(chart, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)))
        content.addView(chartButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(TextView(this).apply { text = "Explorar o aparelho"; textSize = 18f; setTextColor(getColor(R.color.text_primary)); setPadding(0, dp(4), 0, dp(6)) })
        addAction("Histórico de medições") { showHistory() }
        addAction("Apagar histórico de medições") {
            MaterialAlertDialogBuilder(this).setTitle("Apagar medições?")
                .setMessage("As medições salvas nesta tela serão removidas. O histórico de otimizações será preservado.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Apagar") { _, _ -> runTask { database.clear(); "Histórico de medições apagado." } }.show()
        }
        addAction("Consumo de bateria por aplicativo") { runTask { batteryByApp() } }
        addAction("Processos do Termux") { runTask { termuxProcesses() } }
        addAction("Aplicativos e temperatura avançada") { runTask { advanced() } }
        addAction("Rede e processador") { runTask { networkAndCpu() } }
        addAction("Observar conexão por 8 segundos") { runTask { observeNetwork() } }
        addAction("Consumo de rede por aplicativo") { runTask { networkByApp() } }
        addAction("Analisar uma pasta") { chooseFolder.launch(null) }
        addAction("Voltar") { finish() }
        scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        setContentView(scroll)
        if (intent.getBooleanExtra("show_history", false)) showHistory()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun showHistory() {
        output.text = "Carregando histórico…"
        worker.execute {
            val result = runCatching { database.history() to database.points() }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    val pair = result.getOrNull()
                    output.text = pair?.first ?: "Não foi possível ler o histórico."
                    chart.readings = pair?.second.orEmpty()
                    chart.visibility = if (chart.readings.isNotEmpty()) View.VISIBLE else View.GONE
                    chartLabel.visibility = chart.visibility
                    chartButton.visibility = chart.visibility
                    chartLabel.text = "Toque em um ponto do gráfico."
                    scroll.post { scroll.smoothScrollTo(0, output.top) }
                }
            }
        }
    }

    private fun runTask(action: () -> String) {
        chart.visibility = View.GONE
        chartLabel.visibility = View.GONE
        chartButton.visibility = View.GONE
        output.text = "Analisando…"
        worker.execute {
            val result = runCatching(action).getOrElse { "Não foi possível concluir a análise. ${it.localizedMessage.orEmpty()}" }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    output.text = result
                    scroll.post { scroll.smoothScrollTo(0, output.top) }
                }
            }
        }
    }

    private fun measureAndSave(): String {
        val snapshot = DeviceTelemetry.captureSnapshot(this)
        val previous = database.compare(snapshot)
        val storageTrend = database.storageTrend(snapshot)
        database.save(snapshot)
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val charge = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 && it != Long.MIN_VALUE }
        val cycle = if (Build.VERSION.SDK_INT >= 34) {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else null
        val settings = OptimizationStore(this)
        settings.appendTempSample(TempSample(snapshot.timestampMs, snapshot.batteryTempC))
        val threshold = settings.getThermalAlertThresholdC()
        val forecast = if (snapshot.batteryTempC > 0f) {
            ThermalForecast.minutesToThreshold(settings.getTempSamples(), threshold, snapshot.timestampMs)
        } else null
        val advice = advise(snapshot.batteryTempC, threshold, snapshot.isLowMemory, snapshot.psiSomeAvg10)
        val recommendation = when (advice) {
            DeviceAdvice.HOT -> "Temperatura acima do limite configurado. Reduza tarefas pesadas e acompanhe a leitura."
            DeviceAdvice.WARM -> "Temperatura próxima do limite configurado. Observe a tendência durante tarefas pesadas."
            DeviceAdvice.MEMORY -> "O Android sinaliza pouca memória. Salve o trabalho e confira os aplicativos em uso."
            DeviceAdvice.PRESSURE -> "Há espera por memória. Confira a RAM e os processos antes de restringir qualquer aplicativo."
            DeviceAdvice.UNKNOWN -> "Sem temperatura válida. Confira os demais indicadores."
            DeviceAdvice.NORMAL -> "Nenhum alerta térmico ou de memória detectado pelos indicadores disponíveis."
        }
        val temp = if (snapshot.batteryTempC > 0) DeviceTelemetry.formatTemp(snapshot.batteryTempC) else "Indisponível"
        val current = snapshot.currentMa?.let { "$it mA (sinal depende do aparelho)" } ?: "Indisponível"
        val psi = snapshot.psiSomeAvg10?.let { String.format(Locale("pt", "BR"), "%.1f%% nos últimos 10 s", it) } ?: "Indisponível"
        return buildString {
            appendLine("MEDIÇÃO ATUAL")
            appendLine("Bateria: ${snapshot.batteryLevel.takeIf { it >= 0 }?.let { "$it%" } ?: "Indisponível"} • ${snapshot.chargeSource}")
            appendLine("Temperatura da bateria: $temp")
            if (forecast != null) appendLine("Mantida a tendência recente, o limite de ${threshold.toInt()} °C poderia ser alcançado em cerca de $forecast min. É uma extrapolação, não uma previsão garantida.")
            else appendLine("Estimativa térmica: indisponível sem aquecimento recente suficiente ou se o limite já foi atingido.")
            appendLine("Estado informado pelo Android: ${snapshot.batteryHealth}")
            appendLine("Corrente: $current")
            val power = snapshot.currentMa?.takeIf { snapshot.batteryVoltageV > 0 }?.let { kotlin.math.abs(it.toLong()) * snapshot.batteryVoltageV / 1000 }
            appendLine("Potência instantânea estimada: ${power?.let { String.format(Locale("pt", "BR"), "%.2f W", it) } ?: "Indisponível"}")
            appendLine("Carga estimada restante: ${charge?.let { "${it / 1000} mAh" } ?: "Indisponível"}")
            appendLine("Ciclos informados: ${cycle?.toString() ?: "Indisponível"}")
            appendLine("Capacidade original: indisponível quando o fabricante não fornece dados confiáveis.")
            appendLine("\nMEMÓRIA E ESPAÇO")
            appendLine("RAM livre: ${DeviceTelemetry.formatBytesCompact(snapshot.ramAvailableBytes)} de ${DeviceTelemetry.formatBytesCompact(snapshot.ramTotalBytes)}")
            appendLine("Swap em uso: ${if (snapshot.swapTotalMb > 0) "${snapshot.swapUsedMb} de ${snapshot.swapTotalMb} MB" else "Indisponível ou não configurado"}")
            appendLine("Espera por memória: $psi")
            appendLine("Armazenamento livre: ${DeviceTelemetry.formatBytesCompact(snapshot.storageFreeBytes)}")
            appendLine(storageTrend)
            if (snapshot.isLowMemory) appendLine("O Android sinalizou pouca memória. Salve seu trabalho e confira os aplicativos em uso.")
            appendLine("\nORIENTAÇÃO")
            appendLine(recommendation)
            appendLine("\nCOMPARAÇÃO")
            appendLine(previous ?: "Esta é a primeira medição salva. Faça outra mais tarde para comparar.")
            appendLine("As leituras mostram condições de momentos diferentes e não provam que uma ação causou mudanças.")
        }
    }

    private fun batteryByApp(): String {
        val service = ShizukuBridge.getService(this)
            ?: return "Conecte o Shizuku nas configurações para consultar estimativas por aplicativo."
        val raw = runCatching { service.batteryUseSummary }.getOrDefault("")
        if (raw.isBlank()) return "O Android não forneceu uma estimativa de consumo por aplicativo neste formato."
        return buildString {
            appendLine("BATERIA POR APLICATIVO")
            raw.lineSequence().take(15).forEach { line ->
                val parts = line.split('|')
                val uid = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
                val amount = parts.getOrNull(1) ?: return@forEach
                val packages = packageManager.getPackagesForUid(uid).orEmpty()
                val label = packages.firstOrNull()?.let { pkg ->
                    runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                } ?: "UID $uid"
                appendLine("• $label${if (packages.size > 1) " e apps com UID compartilhado" else ""}: $amount mAh estimados")
            }
            appendLine("Estimativa do Android desde o último reinício das estatísticas de carga. O fabricante pode limitar ou omitir dados.")
        }
    }

    private fun termuxProcesses(): String {
        val service = ShizukuBridge.getService(this)
            ?: return "Conecte o Shizuku nas configurações para consultar processos do Termux."
        return "PROCESSOS DO TERMUX\n" + runCatching { service.termuxProcessSummary }.getOrDefault("Leitura indisponível.") +
            "\nA amostra depende do Android e do perfil acessível ao Shizuku. CPU e RAM são instantâneos."
    }

    private fun advanced(): String {
        if (ShizukuBridge.getService(this) == null) return "Conecte o Shizuku nas configurações do Fôlego para consultar dados avançados."
        val engine = OptimizerEngine(this, OptimizationStore(this))
        val processes = engine.fetchProcessMetrics()
        val thermal = engine.fetchThermalDiagnostics()
        return buildString {
            appendLine("APLICATIVOS OBSERVADOS")
            if (processes.isEmpty()) appendLine("Nenhuma leitura de processos disponível neste momento.")
            processes.take(10).forEach {
                appendLine("• ${it.label}: ${it.cpuPercent}% de CPU • ${String.format(Locale("pt", "BR"), "%.0f", it.rssMb)} MB${if (it.isProtected) " • protegido" else ""}")
            }
            appendLine("Amostra instantânea, sujeita às permissões e ao formato de saída do aparelho. A lista não inclui todos os processos do Linux ou aplicativos protegidos.")
            appendLine("\nSENSORES TÉRMICOS")
            if (thermal == null || thermal.zones.isEmpty()) appendLine("Zonas térmicas indisponíveis.")
            else thermal.zones.take(8).forEach { appendLine("• ${it.type} (${it.name}): ${DeviceTelemetry.formatTemp(it.tempC)}") }
            appendLine("Confira a aba Saúde para outras leituras disponíveis.")
        }
    }

    private fun networkAndCpu(): String {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val kind = when {
            caps == null -> "Sem conexão ativa detectada"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Rede móvel"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Outra conexão"
        }
        val total = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()
        val now = android.os.SystemClock.elapsedRealtimeNanos()
        val oldBytes = lastBytes
        val oldNanos = lastNanos
        val speed = if (total >= 0 && oldBytes != null && oldNanos != null && total >= oldBytes && now > oldNanos) {
            val bytes = (total - oldBytes).toDouble() / ((now - oldNanos) / 1e9)
            "${DeviceTelemetry.formatBytesCompact(bytes.toLong())}/s desde a última consulta"
        } else "Consulte novamente após algum tempo para calcular a média."
        if (total >= 0) { lastBytes = total; lastNanos = now }
        val cpuNow = runCatching { File("/proc/stat").bufferedReader().use { CpuSampler.parse(it.readLine().orEmpty()) } }.getOrNull()
        val cpuUsage = cpuNow?.let { current -> lastCpu?.let { CpuSampler.usage(it, current) } }
        if (cpuNow != null) lastCpu = cpuNow
        val frequencies = (0..31).mapNotNull { i ->
            val khz = runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq").readText().trim().toLong() }.getOrNull()
            khz?.let { "Núcleo $i: ${it / 1000} MHz" }
        }
        return buildString {
            appendLine("REDE")
            appendLine(kind)
            appendLine(if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) "Internet validada pelo Android" else "Internet não validada pelo Android")
            appendLine("Tráfego total: $speed")
            appendLine("Consumo por aplicativo depende de acesso de uso e das informações fornecidas pelo Android.")
            appendLine("\nPROCESSADOR")
            appendLine(cpuUsage?.let { String.format(Locale("pt", "BR"), "Uso médio entre consultas: %.1f%%", it) } ?: "Para calcular o uso médio, consulte novamente após alguns segundos.")
            appendLine(if (frequencies.isEmpty()) "Frequências indisponíveis neste aparelho." else frequencies.joinToString("\n"))
            appendLine("A frequência varia com a carga e não identifica sozinha a causa de lentidão.")
        }
    }

    private fun observeNetwork(): String {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val observations = mutableListOf<NetworkSample>()
        repeat(5) { index ->
            val network = manager.activeNetwork
            val caps = network?.let { manager.getNetworkCapabilities(it) }
            observations.add(NetworkSample(network?.toString(), caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true))
            if (index < 4) Thread.sleep(2_000)
        }
        return "OBSERVAÇÃO DA CONEXÃO • 8 SEGUNDOS\n" + NetworkObservation.describe(observations)
    }

    @Suppress("DEPRECATION")
    private fun networkByApp(): String {
        if (!DeviceTelemetry.hasUsageStatsPermission(this)) {
            return "Autorize o acesso de uso em Ajustes do Fôlego para consultar o consumo de rede por aplicativo."
        }
        val manager = getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val now = System.currentTimeMillis()
        val totals = mutableMapOf<Int, Long>()
        val unavailable = mutableListOf<String>()
        listOf(ConnectivityManager.TYPE_WIFI to "Wi-Fi", ConnectivityManager.TYPE_MOBILE to "rede móvel").forEach { (type, label) ->
            val ok = runCatching {
                val stats = manager.querySummary(type, null, now - 24L * 60 * 60 * 1000, now)
                if (stats == null) false else {
                    stats.use {
                        val bucket = NetworkStats.Bucket()
                        while (it.hasNextBucket()) {
                            it.getNextBucket(bucket)
                            if (bucket.uid >= 0) totals[bucket.uid] = (totals[bucket.uid] ?: 0L) + bucket.rxBytes + bucket.txBytes
                        }
                    }
                    true
                }
            }.getOrDefault(false)
            if (!ok) unavailable.add(label)
        }
        if (totals.isEmpty()) return "Nenhum consumo de aplicativos disponível para as últimas 24 horas. Confira o acesso de uso e as limitações do aparelho."
        return buildString {
            appendLine("REDE POR APLICATIVO • ÚLTIMAS 24 HORAS")
            totals.entries.sortedByDescending { it.value }.take(15).forEach { (uid, bytes) ->
                val packages = packageManager.getPackagesForUid(uid).orEmpty()
                val label = packages.firstOrNull()?.let { pkg ->
                    runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                } ?: "UID $uid"
                appendLine("• $label${if (packages.size > 1) " e apps com UID compartilhado" else ""}: ${DeviceTelemetry.formatBytesCompact(bytes)}")
            }
            if (unavailable.isNotEmpty()) appendLine("Dados indisponíveis: ${unavailable.joinToString()}.")
            appendLine("Dados fornecidos pelo Android para o perfil atual. As estatísticas podem ter atraso.")
        }
    }

    private fun scanFolder(tree: Uri): String {
        data class Item(val name: String, val size: Long, val uri: Uri)
        val items = mutableListOf<Item>()
        val pending = ArrayDeque<String>()
        pending.add(DocumentsContract.getTreeDocumentId(tree))
        var truncated = false
        val visited = mutableSetOf<String>()
        while (pending.isNotEmpty() && items.size < 1000 && visited.size < 200) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && items.size < 1000) {
                    val childId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: "Sem nome"
                    if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (pending.size < 200) pending.add(childId) else truncated = true
                    } else items.add(Item(name, if (cursor.isNull(3)) -1 else cursor.getLong(3), DocumentsContract.buildDocumentUriUsingTree(tree, childId)))
                }
            }
        }
        if (pending.isNotEmpty() || items.size >= 1000) truncated = true
        val candidates = items.filter { it.size in 1..(20L * 1024 * 1024) }.groupBy { it.size }.values.filter { it.size > 1 }.flatten().take(100)
        val hashes = mutableMapOf<String, MutableList<String>>()
        var failures = 0
        var bytesBudget = 200L * 1024 * 1024
        var checked = 0
        candidates.forEach { item ->
            if (item.size > bytesBudget) return@forEach
            bytesBudget -= item.size
            checked++
            val hash = runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                contentResolver.openInputStream(item.uri)?.use { stream ->
                    val buffer = ByteArray(65536)
                    var readTotal = 0L
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        readTotal += n
                        if (readTotal > item.size) error("O tamanho do arquivo mudou durante a leitura")
                        digest.update(buffer, 0, n)
                    }
                    check(readTotal == item.size) { "Leitura incompleta" }
                    digest.digest().joinToString("") { "%02x".format(it) }
                } ?: error("Arquivo inacessível")
            }.getOrNull()
            if (hash == null) failures++ else hashes.getOrPut("${item.size}:$hash") { mutableListOf() }.add(item.name)
        }
        return buildString {
            appendLine("PASTA SELECIONADA")
            appendLine("${items.size} arquivos listados${if (truncated) " (limite atingido)" else ""}.")
            appendLine("\nMAIORES ARQUIVOS")
            items.filter { it.size >= 0 }.sortedByDescending { it.size }.take(10).forEach { appendLine("• ${it.name} — ${DeviceTelemetry.formatBytesCompact(it.size)}") }
            appendLine("\nPOSSÍVEIS DUPLICADOS")
            val duplicates = hashes.values.filter { it.size > 1 }
            if (duplicates.isEmpty()) appendLine("Nenhum encontrado entre os arquivos verificados.")
            duplicates.take(10).forEach { appendLine("• ${it.joinToString(" / ")}") }
            appendLine("Conferidos ${checked - failures} candidatos de até 20 MB, com limite de 100 arquivos e 200 MB no total. ${if (failures > 0) "$failures não puderam ser lidos." else ""}")
            appendLine("Nenhum arquivo foi alterado ou apagado.")
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}

private class ReadingStore(context: Context) : SQLiteOpenHelper(context, "folego_readings.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) { db.execSQL("CREATE TABLE readings (time INTEGER NOT NULL, temp REAL, battery INTEGER, ram INTEGER, storage INTEGER, charging INTEGER)") }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE readings ADD COLUMN charging INTEGER")
    }
    fun save(s: br.com.itzreal.folego.data.DeviceSnapshot) {
        writableDatabase.insertOrThrow("readings", null, ContentValues().apply {
            put("time", s.timestampMs); if (s.batteryTempC > 0) put("temp", s.batteryTempC) else putNull("temp")
            if (s.batteryLevel >= 0) put("battery", s.batteryLevel) else putNull("battery")
            put("ram", s.ramAvailableBytes); put("storage", s.storageFreeBytes)
            if (s.chargeSource == "Indisponível") putNull("charging") else put("charging", if (s.isCharging) 1 else 0)
        })
    }
    fun compare(s: br.com.itzreal.folego.data.DeviceSnapshot): String? = readableDatabase.rawQuery("SELECT time,temp,battery,ram,storage,charging FROM readings ORDER BY time DESC LIMIT 1", null).use { c ->
        if (!c.moveToFirst()) null else buildString {
            appendLine("Medição anterior: ${format(c)}")
            if (!c.isNull(1) && s.batteryTempC > 0) {
                appendLine(String.format(Locale("pt", "BR"), "Variação de temperatura: %+.1f °C", s.batteryTempC - c.getFloat(1)))
            }
            val ramDelta = (s.ramAvailableBytes - c.getLong(3)) / (1024 * 1024)
            appendLine("Variação de RAM livre: ${if (ramDelta > 0) "+" else ""}$ramDelta MB")
            val hours = (s.timestampMs - c.getLong(0)) / 3_600_000.0
            if (hours >= 0.25 && !c.isNull(2) && s.batteryLevel >= 0 && !c.isNull(5) && c.getInt(5) == 0 && !s.isCharging && s.batteryLevel <= c.getInt(2)) {
                val rate = (c.getInt(2) - s.batteryLevel) / hours
                appendLine(String.format(Locale("pt", "BR"), "Queda média entre essas leituras: %.1f ponto percentual por hora. O uso e a carga podem ter variado no intervalo.", rate))
            } else appendLine("A variação de bateria exige duas medições com pelo menos 15 minutos, ambas sem carregamento.")
        }
    }
    fun storageTrend(s: br.com.itzreal.folego.data.DeviceSnapshot): String = readableDatabase.rawQuery("SELECT time, storage FROM readings ORDER BY time DESC LIMIT 29", null).use { c ->
        var oldestTime = 0L
        var oldestBytes = 0L
        var count = 1
        while (c.moveToNext()) { oldestTime = c.getLong(0); oldestBytes = c.getLong(1); count++ }
        val days = StorageTrend.daysRemaining(oldestTime, oldestBytes, s.timestampMs, s.storageFreeBytes, count)
        if (days == null) "Tendência de espaço indisponível. A estimativa exige três medições em pelo menos 24 horas e redução de espaço."
        else if (days > 365) "Tendência de espaço: mais de um ano no ritmo observado, sujeito a mudanças."
        else String.format(Locale("pt", "BR"), "No ritmo observado, o espaço livre duraria cerca de %.0f dias. Arquivos futuros e exclusões mudam essa projeção.", days)
    }
    fun clear() { writableDatabase.delete("readings", null, null) }
    fun points(): List<ReadingPoint> = readableDatabase.rawQuery("SELECT time,temp,battery,ram,storage FROM readings ORDER BY time DESC LIMIT 30", null).use { c ->
        val points = mutableListOf<ReadingPoint>()
        while (c.moveToNext()) points.add(ReadingPoint(c.getLong(0), if (c.isNull(1)) null else c.getFloat(1), if (c.isNull(2)) null else c.getInt(2), c.getLong(3), c.getLong(4)))
        points.reversed()
    }
    fun history(): String = readableDatabase.rawQuery("SELECT time,temp,battery,ram,storage FROM readings ORDER BY time DESC LIMIT 3", null).use { c ->
        val rows = mutableListOf<String>()
        while (c.moveToNext()) rows.add(format(c))
        if (rows.isEmpty()) "Nenhuma medição salva ainda." else "MEDIÇÕES MAIS RECENTES\n\n" + rows.joinToString("\n\n")
    }
    private fun format(c: android.database.Cursor): String {
        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(c.getLong(0)))
        val temp = if (c.isNull(1)) "temperatura indisponível" else DeviceTelemetry.formatTemp(c.getFloat(1))
        val battery = if (c.isNull(2)) "indisponível" else "${c.getInt(2)}%"
        return "$date • $temp • bateria $battery\nRAM livre ${DeviceTelemetry.formatBytesCompact(c.getLong(3))} • espaço livre ${DeviceTelemetry.formatBytesCompact(c.getLong(4))}"
    }
}
