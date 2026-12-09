package com.renneraraujo.suapnotifier

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var matriculaInput: EditText
    private lateinit var statusText: TextView
    private lateinit var estadoChip: Chip
    private lateinit var verificarButton: Button
    private lateinit var abrirButton: Button
    private lateinit var progress: LinearProgressIndicator
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var cardPassos: MaterialCardView
    private lateinit var cardBoletim: MaterialCardView
    private lateinit var cardMudancas: MaterialCardView
    private lateinit var passo1: TextView
    private lateinit var passo2: TextView
    private lateinit var boletimContainer: LinearLayout
    private lateinit var boletimEmpty: TextView
    private lateinit var mudancasContainer: LinearLayout
    private lateinit var mudancasEmpty: TextView

    private var checking = false

    private val timeFormat = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))

    private val loginLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) onLoggedIn() else renderState()
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* segue mesmo se negar */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        matriculaInput = findViewById(R.id.input_matricula)
        statusText = findViewById(R.id.text_status)
        estadoChip = findViewById(R.id.chip_estado)
        verificarButton = findViewById(R.id.btn_verificar)
        abrirButton = findViewById(R.id.btn_abrir_boletim)
        progress = findViewById(R.id.progress)
        swipe = findViewById(R.id.swipe)
        cardPassos = findViewById(R.id.card_passos)
        cardBoletim = findViewById(R.id.card_boletim)
        cardMudancas = findViewById(R.id.card_mudancas)
        passo1 = findViewById(R.id.passo_1)
        passo2 = findViewById(R.id.passo_2)
        boletimContainer = findViewById(R.id.container_boletim)
        boletimEmpty = findViewById(R.id.empty_boletim)
        mudancasContainer = findViewById(R.id.container_mudancas)
        mudancasEmpty = findViewById(R.id.empty_mudancas)

        Notifications.ensureChannel(this)
        requestNotificationPermissionIfNeeded()

        Storage.loadMatricula(this)?.let { matriculaInput.setText(it) }

        swipe.setColorSchemeColors(ContextCompat.getColor(this, R.color.acc))
        swipe.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.card2))
        swipe.setOnRefreshListener { runCheck() }

        findViewById<Button>(R.id.btn_salvar_matricula).setOnClickListener { saveMatricula() }
        findViewById<Button>(R.id.btn_login).setOnClickListener { startLogin() }
        verificarButton.setOnClickListener { runCheck() }
        abrirButton.setOnClickListener { openBoletim() }
        findViewById<Button>(R.id.btn_testar).setOnClickListener { testNotification() }
        findViewById<Button>(R.id.btn_bateria).setOnClickListener { openBatterySettings() }
        findViewById<Button>(R.id.btn_limpar).setOnClickListener { clearHistory() }
        findViewById<Button>(R.id.btn_diag).setOnClickListener { runDiagnose() }

        // Garante que a verificação periódica esteja agendada sempre que o app abre
        // (ex.: após atualizar o APK sem refazer login).
        maybeSchedule()
    }

    override fun onResume() {
        super.onResume()
        if (!checking) renderState()
    }

    private fun snackbar(message: String) {
        Snackbar.make(swipe, message, Snackbar.LENGTH_SHORT).show()
    }

    private fun saveMatricula() {
        val matricula = matriculaInput.text.toString().trim()
        if (matricula.isEmpty()) {
            snackbar("Digite sua matrícula.")
            return
        }
        Storage.saveMatricula(this, matricula)
        snackbar("Matrícula salva.")
        maybeSchedule()
        renderState()
    }

    private fun startLogin() {
        if (Storage.loadMatricula(this) == null) {
            snackbar("Salve a matrícula antes de entrar.")
            return
        }
        loginLauncher.launch(Intent(this, LoginActivity::class.java))
    }

    private fun onLoggedIn() {
        snackbar("Login concluído. Monitoramento ativado.")
        maybeSchedule()
        runCheck()
    }

    private fun openBoletim() {
        val matricula = Storage.loadMatricula(this)
        if (matricula == null) {
            snackbar("Salve sua matrícula primeiro.")
            return
        }
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SuapClient.boletimUrl(matricula))))
    }

    private fun clearHistory() {
        Storage.clearChangeLog(this)
        renderState()
        snackbar("Histórico limpo.")
    }

    /** Roda a verificação na hora, mostrando progresso na tela. */
    private fun runCheck() {
        if (checking) {
            swipe.isRefreshing = false
            return
        }
        if (!Storage.hasSession(this)) {
            swipe.isRefreshing = false
            snackbar("Entre no SUAP primeiro.")
            return
        }
        checking = true
        progress.visibility = View.VISIBLE
        verificarButton.isEnabled = false
        statusText.text = "Verificando seu boletim agora..."
        lifecycleScope.launch {
            val outcome = Checker.check(applicationContext)
            checking = false
            progress.visibility = View.GONE
            swipe.isRefreshing = false
            verificarButton.isEnabled = true
            renderState()
            when (outcome) {
                Checker.Outcome.NEEDS_LOGIN -> snackbar("Sessão expirou. Toque em \"Entrar no SUAP\".")
                Checker.Outcome.TRANSIENT -> snackbar("SUAP indisponível agora. Tente de novo em instantes.")
                else -> {}
            }
        }
    }

    private fun runDiagnose() {
        if (!Storage.hasSession(this)) {
            snackbar("Entre no SUAP primeiro.")
            return
        }
        snackbar("Coletando diagnóstico do boletim...")
        lifecycleScope.launch {
            val text = Diagnostics.boletimLayout(applicationContext)
            androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                .setTitle("Diagnóstico do layout")
                .setMessage(text)
                .setPositiveButton("Copiar") { _, _ ->
                    val clipboard = getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("diagnostico-suap", text))
                    snackbar("Copiado. Cole aqui para o desenvolvedor.")
                }
                .setNegativeButton("Fechar", null)
                .show()
        }
    }

    private fun testNotification() {
        Notifications.showChanges(
            this,
            "SUAP Notifier",
            listOf("Notificação de teste. Toque para abrir o boletim."),
            Storage.loadMatricula(this)?.let { SuapClient.boletimUrl(it) },
        )
        snackbar("Notificação de teste enviada.")
    }

    private fun maybeSchedule() {
        if (Storage.loadMatricula(this) != null && Storage.hasSession(this)) {
            Scheduler.schedulePeriodic(this)
        }
    }

    private fun renderState() {
        val temMatricula = Storage.loadMatricula(this) != null
        val temSessao = Storage.hasSession(this)
        val active = temMatricula && temSessao

        // Chip de estado, colorido conforme a situação
        val (label, bg, fg) = when {
            active -> Triple("Ativo", R.color.green_container, R.color.green_on_container)
            temMatricula -> Triple("Falta login", R.color.amber_container, R.color.amber_on_container)
            else -> Triple("Inativo", R.color.neutral_container, R.color.neutral_on_container)
        }
        estadoChip.text = label
        estadoChip.chipBackgroundColor = ColorStateList.valueOf(ContextCompat.getColor(this, bg))
        estadoChip.setTextColor(ContextCompat.getColor(this, fg))
        estadoChip.chipIconTint = ColorStateList.valueOf(ContextCompat.getColor(this, fg))

        // Texto de status
        val lastStatus = Storage.loadLastStatus(this)
        val lastMillis = Storage.loadLastCheckMillis(this)
        statusText.text = when {
            lastStatus != null && lastMillis > 0 ->
                "$lastStatus\nÚltima verificação: ${relativeTime(lastMillis)}"
            active -> "Tudo pronto. Puxe a tela para baixo ou toque em \"Verificar agora\"."
            temMatricula -> "Falta entrar no SUAP para começar a monitorar."
            else -> "Vamos configurar: comece salvando sua matrícula abaixo."
        }

        // Passos guiados (só quando não está ativo)
        cardPassos.visibility = if (active) View.GONE else View.VISIBLE
        passo1.text = if (temMatricula) "✓  Matrícula salva" else "①  Salve sua matrícula"
        passo2.text = if (temSessao) "✓  Conectado ao SUAP" else "②  Entre no SUAP"

        // Boletim e histórico só aparecem quando está ativo
        cardBoletim.visibility = if (active) View.VISIBLE else View.GONE
        cardMudancas.visibility = if (active) View.VISIBLE else View.GONE
        abrirButton.visibility = if (temMatricula) View.VISIBLE else View.GONE

        renderBoletim()
        renderChanges()
    }

    private fun relativeTime(millis: Long): String {
        if (millis <= 0) return ""
        val diff = System.currentTimeMillis() - millis
        return when {
            diff < 60_000 -> "agora mesmo"
            diff < 3_600_000 -> "há ${diff / 60_000} min"
            diff < 86_400_000 -> "há ${diff / 3_600_000} h"
            else -> timeFormat.format(Date(millis))
        }
    }

    private fun renderBoletim() {
        boletimContainer.removeAllViews()
        val snapshot = Storage.loadSnapshot(this)
        val subjects = snapshot?.subjects?.values?.toList().orEmpty()
        val changed = Storage.loadLastChanged(this)
        boletimEmpty.visibility = if (subjects.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)
        for (subject in subjects) {
            val row = inflater.inflate(R.layout.item_subject, boletimContainer, false)
            row.findViewById<TextView>(R.id.subject_name).text = subject.name
            row.findViewById<TextView>(R.id.badge_novo).visibility =
                if (subject.name in changed) View.VISIBLE else View.GONE
            row.setOnClickListener { openBoletim() }

            val notas = subject.assessments.values
                .filter { it.nota != null }
                .joinToString(" · ") { "${it.sigla} ${it.nota}" }
            val medias = subject.averages.entries
                .filter { it.value != null }
                .joinToString(" · ") { "${it.key} ${it.value}" }
            val gradesText = buildString {
                if (notas.isNotEmpty()) append("Notas: ").append(notas)
                if (medias.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append("Médias: ").append(medias)
                }
                if (isEmpty()) append("Sem notas lançadas ainda")
            }
            row.findViewById<TextView>(R.id.subject_grades).text = gradesText

            val meta = mutableListOf<String>()
            subject.situacao?.let { meta += it }
            subject.faltas?.let { meta += "Faltas: $it" }
            subject.frequencia?.let { meta += "Freq: $it" }
            val metaView = row.findViewById<TextView>(R.id.subject_meta)
            if (meta.isEmpty()) {
                metaView.visibility = View.GONE
            } else {
                metaView.visibility = View.VISIBLE
                metaView.text = meta.joinToString(" · ")
            }

            boletimContainer.addView(row)
        }
    }

    private fun renderChanges() {
        mudancasContainer.removeAllViews()
        val log = Storage.loadChangeLog(this)
        mudancasEmpty.visibility = if (log.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)
        for ((time, text) in log) {
            val row = inflater.inflate(R.layout.item_change, mudancasContainer, false)
            row.findViewById<TextView>(R.id.change_text).text = text
            row.findViewById<TextView>(R.id.change_time).text =
                if (time > 0) relativeTime(time) else ""
            mudancasContainer.addView(row)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName"),
                ),
            )
        }
    }
}
