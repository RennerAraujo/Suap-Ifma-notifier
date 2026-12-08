package com.renneraraujo.suapnotifier

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var matriculaInput: EditText
    private lateinit var statusText: TextView

    private val loginLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            onLoggedIn()
        }
        updateStatus()
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* segue mesmo se negar; só não aparece notificação */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        matriculaInput = findViewById(R.id.input_matricula)
        statusText = findViewById(R.id.text_status)

        Notifications.ensureChannel(this)
        requestNotificationPermissionIfNeeded()

        Storage.loadMatricula(this)?.let { matriculaInput.setText(it) }

        findViewById<Button>(R.id.btn_salvar_matricula).setOnClickListener { saveMatricula() }
        findViewById<Button>(R.id.btn_login).setOnClickListener { startLogin() }
        findViewById<Button>(R.id.btn_verificar).setOnClickListener { checkNow() }
        findViewById<Button>(R.id.btn_testar).setOnClickListener { testNotification() }
        findViewById<Button>(R.id.btn_bateria).setOnClickListener { openBatterySettings() }

        updateStatus()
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
        updateStatus()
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
        // Primeira verificação logo após o login, para salvar a linha de base.
        Scheduler.checkNow(this)
    }

    private fun checkNow() {
        if (!Storage.hasSession(this)) {
            Toast.makeText(this, "Entre no SUAP primeiro.", Toast.LENGTH_SHORT).show()
            return
        }
        Scheduler.checkNow(this)
        Toast.makeText(this, "Verificando agora...", Toast.LENGTH_SHORT).show()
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

    private fun updateStatus() {
        val temMatricula = Storage.loadMatricula(this) != null
        val temSessao = Storage.hasSession(this)
        statusText.text = when {
            temMatricula && temSessao ->
                "Ativo: verificando seu boletim a cada 15 minutos.\nMatrícula: ${Storage.loadMatricula(this)}"
            temMatricula ->
                "Falta entrar no SUAP. Toque em \"Entrar no SUAP\"."
            else ->
                "Comece salvando sua matrícula."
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
        // Leva o usuário a isentar o app da otimização de bateria (mais confiabilidade em segundo plano).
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
