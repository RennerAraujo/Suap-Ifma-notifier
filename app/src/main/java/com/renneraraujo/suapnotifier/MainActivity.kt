package com.renneraraujo.suapnotifier

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var matriculaInput: EditText
    private lateinit var statusText: TextView
    private lateinit var estadoChip: Chip
    private lateinit var verificarButton: Button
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
        boletimContainer = findViewById(R.id.container_boletim)
        boletimEmpty = findViewById(R.id.empty_boletim)
        mudancasContainer = findViewById(R.id.container_mudancas)
        mudancasEmpty = findViewById(R.id.empty_mudancas)

        Notifications.ensureChannel(this)
        requestNotificationPermissionIfNeeded()

        Storage.loadMatricula(this)?.let { matriculaInput.setText(it) }

        findViewById<Button>(R.id.btn_salvar_matricula).setOnClickListener { saveMatricula() }
        findViewById<Button>(R.id.btn_login).setOnClickListener { startLogin() }
        verificarButton.setOnClickListener { checkNow() }
        findViewById<Button>(R.id.btn_testar).setOnClickListener { testNotification() }
        findViewById<Button>(R.id.btn_bateria).setOnClickListener { openBatterySettings() }
    }

    override fun onResume() {
        super.onResume()
        if (!checking) renderState()
    }

    private fun saveMatricula() {
        val matricula = matriculaInput.text.toString().trim()
        if (matricula.isEmpty()) {
            Toast.makeText(this, "Digite sua matrícula.", Toast.LENGTH_SHORT).show()
            return
        }
        Storage.saveMatricula(this, matricula)
        Toast.makeText(this, "Matrícula salva.", Toast.LENGTH_SHORT).show()
        maybeSchedule()
        renderState()
    }

    private fun startLogin() {
        if (Storage.loadMatricula(this) == null) {
            Toast.makeText(this, "Salve a matrícula antes de entrar.", Toast.LENGTH_SHORT).show()
            return
        }
        loginLauncher.launch(Intent(this, LoginActivity::class.java))
    }

    private fun onLoggedIn() {
        Toast.makeText(this, "Login concluído. Monitoramento ativado.", Toast.LENGTH_SHORT).show()
        maybeSchedule()
        runCheck() // primeira verificação para salvar a linha de base
    }

    private fun checkNow() {
        if (!Storage.hasSession(this)) {
            Toast.makeText(this, "Entre no SUAP primeiro.", Toast.LENGTH_SHORT).show()
            return
        }
        runCheck()
    }

    /** Roda a verificação na hora (direto), mostrando progresso na tela. */
    private fun runCheck() {
        if (checking) return
        checking = true
        verificarButton.isEnabled = false
        verificarButton.text = "Verificando..."
        statusText.text = "Verificando seu boletim agora..."
        lifecycleScope.launch {
            Checker.check(applicationContext)
            checking = false
            verificarButton.isEnabled = true
            verificarButton.text = getString(R.string.btn_verificar)
            renderState()
        }
    }

    private fun testNotification() {
        Notifications.showChanges(
            this,
            "SUAP Notifier",
            listOf("Notificação de teste. Toque para abrir o boletim."),
            Storage.loadMatricula(this)?.let { SuapClient.boletimUrl(it) },
        )
    }

    private fun maybeSchedule() {
        if (Storage.loadMatricula(this) != null && Storage.hasSession(this)) {
            Scheduler.schedulePeriodic(this)
        }
    }

    private fun renderState() {
        val temMatricula = Storage.loadMatricula(this) != null
        val temSessao = Storage.hasSession(this)

        estadoChip.text = if (temMatricula && temSessao) "Ativo" else "Inativo"

        val lastStatus = Storage.loadLastStatus(this)
        val lastMillis = Storage.loadLastCheckMillis(this)
        statusText.text = when {
            lastStatus != null && lastMillis > 0 ->
                "$lastStatus\nÚltima verificação: ${timeFormat.format(Date(lastMillis))}"
            temMatricula && temSessao -> "Monitorando a cada 15 minutos. Toque em \"Verificar agora\" para checar já."
            temMatricula -> "Falta entrar no SUAP. Toque em \"Entrar no SUAP\"."
            else -> "Comece salvando sua matrícula."
        }

        renderBoletim()
        renderChanges()
    }

    private fun renderBoletim() {
        boletimContainer.removeAllViews()
        val snapshot = Storage.loadSnapshot(this)
        val subjects = snapshot?.subjects?.values?.toList().orEmpty()
        boletimEmpty.visibility = if (subjects.isEmpty()) TextView.VISIBLE else TextView.GONE

        val inflater = LayoutInflater.from(this)
        for (subject in subjects) {
            val row = inflater.inflate(R.layout.item_subject, boletimContainer, false)
            row.findViewById<TextView>(R.id.subject_name).text = subject.name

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
                metaView.visibility = TextView.GONE
            } else {
                metaView.visibility = TextView.VISIBLE
                metaView.text = meta.joinToString(" · ")
            }

            boletimContainer.addView(row)
        }
    }

    private fun renderChanges() {
        mudancasContainer.removeAllViews()
        val log = Storage.loadChangeLog(this)
        mudancasEmpty.visibility = if (log.isEmpty()) TextView.VISIBLE else TextView.GONE

        val inflater = LayoutInflater.from(this)
        for ((time, text) in log) {
            val row = inflater.inflate(R.layout.item_change, mudancasContainer, false)
            row.findViewById<TextView>(R.id.change_text).text = text
            row.findViewById<TextView>(R.id.change_time).text =
                if (time > 0) timeFormat.format(Date(time)) else ""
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
