package br.com.footballstudio.analyzer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.*
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray

class MainActivity : AppCompatActivity() {
    private val requestCapture = 4101
    private val requestNotifications = 4102
    private val prefs by lazy { getSharedPreferences("studio", MODE_PRIVATE) }
    private val results = mutableListOf<String>()
    private lateinit var status: TextView
    private lateinit var history: TextView
    private lateinit var stats: TextView
    private lateinit var trend: TextView
    private var receiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadResults()
        buildScreen()
        createTrendChannel()
        requestNotificationPermissionIfNeeded()
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val detected = intent?.getStringExtra("result") ?: return
                val code = when (detected.uppercase()) {
                    "CASA" -> "C"
                    "EMPATE" -> "E"
                    "VISITANTE" -> "V"
                    else -> return
                }
                status.text = "Leitura identificada: $detected. Confirme para registrar."
                status.setTextColor(0xFFFFD166.toInt())
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Resultado detectado")
                    .setMessage("O leitor identificou $detected. Deseja adicionar ao histórico?")
                    .setNegativeButton("Corrigir depois", null)
                    .setPositiveButton("Confirmar") { _, _ -> addResult(code) }
                    .show()
            }
        }
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter("br.com.footballstudio.analyzer.DETECTED"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 20)
            setBackgroundColor(0xFF090D18.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        content.addView(label("FOOTBALL STUDIO", 25, 0xFFFFFFFF.toInt(), true))
        content.addView(label("ANALISADOR DE TENDÊNCIAS", 12, 0xFF94A3B8.toInt(), true))
        content.addView(space(20))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(0xFF151D2E.toInt())
        }
        panel.addView(label("MONITORAMENTO", 13, 0xFF94A3B8.toInt(), true))
        status = label("Captura desligada. Toque em ‘Ler tela’ para autorizar a leitura.", 14, 0xFFFFFFFF.toInt(), false)
        panel.addView(status)
        panel.addView(button("▶  LER TELA DO JOGO", 0xFF334155.toInt()) { requestScreenCapture() })
        panel.addView(button("ABRIR FOOTBALL STUDIO", 0xFF166534.toInt()) {
            startActivity(Intent(this, WebGameActivity::class.java))
        })
        content.addView(panel)
        content.addView(space(18))
        content.addView(label("REGISTRAR RESULTADO", 16, 0xFFFFFFFF.toInt(), true))
        content.addView(label("Use estes botões para corrigir ou inserir um resultado manualmente.", 12, 0xFF94A3B8.toInt(), false))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(button("CASA", 0xFFB91C1C.toInt()) { addResult("C") }, LinearLayout.LayoutParams(0, 54, 1f))
        row.addView(spaceHorizontal(8))
        row.addView(button("EMPATE", 0xFFB7791F.toInt()) { addResult("E") }, LinearLayout.LayoutParams(0, 54, 1f))
        row.addView(spaceHorizontal(8))
        row.addView(button("VISITANTE", 0xFF1D4ED8.toInt()) { addResult("V") }, LinearLayout.LayoutParams(0, 54, 1f))
        content.addView(row)
        content.addView(space(18))
        content.addView(label("ESTATÍSTICAS", 16, 0xFFFFFFFF.toInt(), true))
        stats = label("", 15, 0xFFE2E8F0.toInt(), false)
        content.addView(stats)
        trend = label("", 14, 0xFFCBD5E1.toInt(), false)
        content.addView(trend)
        content.addView(space(14))
        content.addView(label("ÚLTIMOS RESULTADOS", 16, 0xFFFFFFFF.toInt(), true))
        history = label("", 18, 0xFFFFFFFF.toInt(), true)
        content.addView(history)
        content.addView(space(12))
        content.addView(button("DESFAZER ÚLTIMO", 0xFF334155.toInt()) {
            if (results.isNotEmpty()) { results.removeAt(results.lastIndex); saveAndRefresh() }
        })
        content.addView(button("LIMPAR HISTÓRICO", 0xFF334155.toInt()) {
            results.clear()
            prefs.edit().remove("last_trend_alert").remove("last_trend_alert_at").apply()
            saveAndRefresh()
        })
        content.addView(space(14))
        content.addView(label(
            "Alertas mostram frequências observadas no histórico recente, não previsão da próxima rodada nem recomendação de aposta. Resultados são aleatórios.",
            11, 0xFF94A3B8.toInt(), false
        ))
        setContentView(root)
        refresh()
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
    }

    @Deprecated("Legacy result callback retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == Activity.RESULT_OK && data != null) {
            val service = Intent(this, ScreenReaderService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
            }
            ContextCompat.startForegroundService(this, service)
            status.text = "Leitura de tela autorizada. Confirme cada resultado identificado antes de registrar."
            status.setTextColor(0xFF86EFAC.toInt())
        } else if (requestCode == requestCapture) {
            status.text = "Permissão de captura não concedida."
        }
    }

    private fun addResult(value: String) {
        results.add(value)
        saveAndRefresh()
        notifyCurrentTrend()
    }

    private fun saveAndRefresh() {
        prefs.edit().putString("results", JSONArray(results).toString()).apply()
        refresh()
    }

    private fun loadResults() {
        val arr = JSONArray(prefs.getString("results", "[]"))
        for (i in 0 until arr.length()) results.add(arr.getString(i))
    }

    private fun refresh() {
        val total = results.size.coerceAtLeast(1)
        val c = results.count { it == "C" }
        val e = results.count { it == "E" }
        val v = results.count { it == "V" }
        stats.text = "Rodadas registradas: ${results.size}\n🔴 CASA: $c (${pct(c, total, results.size)}%)\n🟡 EMPATE: $e (${pct(e, total, results.size)}%)\n🔵 VISITANTE: $v (${pct(v, total, results.size)}%)"
        history.text = if (results.isEmpty()) "Ainda não há resultados." else results.takeLast(30).joinToString("  ") {
            when (it) { "C" -> "🔴 C"; "E" -> "🟡 E"; else -> "🔵 V" }
        }
        val streak = results.asReversed().takeWhile { it == results.lastOrNull() }.size
        trend.text = if (results.isEmpty()) "Adicione resultados para visualizar frequências." else
            "Sequência atual: ${streak}x ${results.last()}  •  Últimas 10: ${results.takeLast(10).joinToString("-")}"
    }

    // Descreve a frequência recente; não prevê a próxima rodada.
    private fun notifyCurrentTrend() {
        val sample = results.takeLast(20)
        if (sample.size < 10) return
        val counts = listOf("C", "E", "V").associateWith { code -> sample.count { it == code } }
        val maxCount = counts.values.maxOrNull() ?: return
        val leaders = counts.filterValues { it == maxCount }.keys
        val title: String
        val message: String
        val detail: String
        if (leaders.size != 1) {
            title = "Football Studio • sem cor predominante"
            message = "As cores estão empatadas nas últimas ${sample.size} rodadas."
            detail = message + "\nHistórico sem predominância clara. Isto não prevê a próxima rodada."
        } else {
            val leader = leaders.first()
            val colorName = when (leader) {
                "C" -> "CASA (vermelho)"
                "E" -> "EMPATE (amarelo)"
                else -> "VISITANTE (azul)"
            }
            val percentText = String.format(java.util.Locale.getDefault(), "%.1f", maxCount * 100.0 / sample.size)
            title = "Tendência observada: $colorName"
            message = "$colorName: $maxCount de ${sample.size} rodadas ($percentText%)."
            detail = message + "\nFrequência nas últimas rodadas registradas. Não é previsão nem recomendação de aposta."
        }
        val notification = NotificationCompat.Builder(this, "trend_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .build()
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            getSystemService(NotificationManager::class.java).notify(22, notification)
        }
    }
    private fun createTrendChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("trend_alerts", "Alertas de frequência", NotificationManager.IMPORTANCE_DEFAULT)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), requestNotifications)
        }
    }

    private fun pct(n: Int, denominator: Int, actual: Int) =
        if (actual == 0) "0" else String.format("%.1f", n * 100.0 / denominator)

    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(null, 1)
        setPadding(0, 5, 0, 7)
    }

    private fun button(text: String, color: Int, action: () -> Unit) = Button(this).apply {
        this.text = text
        setTextColor(0xFFFFFFFF.toInt())
        backgroundTintList = android.content.res.ColorStateList.valueOf(color)
        textSize = 12f
        setOnClickListener { action() }
    }

    private fun space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, h) }
    private fun spaceHorizontal(w: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(w, 1) }

    override fun onDestroy() {
        receiver?.let { unregisterReceiver(it) }
        super.onDestroy()
    }
}
