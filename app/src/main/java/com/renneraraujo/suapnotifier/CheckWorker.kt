package com.renneraraujo.suapnotifier

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.renneraraujo.suapnotifier.model.diff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Verifica o boletim em segundo plano e notifica mudanças.
 * Porte da lógica de app.py:run/_check para o WorkManager.
 */
class CheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val matricula = Storage.loadMatricula(ctx) ?: return@withContext Result.success()
        val cookies = Storage.loadCookies(ctx)
        if (cookies == null) {
            Storage.saveLastCheck(ctx, "Sem sessão — entre no SUAP")
            Notifications.showInfo(ctx, "SUAP: faça login", "Abra o app e entre no SUAP para começar a monitorar.")
            return@withContext Result.success()
        }

        val client = SuapClient(cookies, Storage.loadUserAgent(ctx))
        try {
            val snapshot = client.fetchSnapshot(matricula)
            // Guarda os cookies reassinados mesmo em caso de sucesso.
            Storage.saveSession(ctx, client.currentCookies(), Storage.loadUserAgent(ctx))

            val previous = Storage.loadSnapshot(ctx)
            if (previous == null) {
                // Primeira verificação: salva a linha de base sem notificar.
                Storage.saveSnapshot(ctx, snapshot)
                Storage.saveLastCheck(ctx, "Boletim lido: ${snapshot.subjects.size} disciplina(s)")
                return@withContext Result.success()
            }

            val changes = diff(previous, snapshot)
            if (changes.isNotEmpty()) {
                val title = if (changes.size == 1) {
                    "SUAP: 1 atualização no boletim"
                } else {
                    "SUAP: ${changes.size} atualizações no boletim"
                }
                val descriptions = changes.map { it.describe() }
                Notifications.showChanges(ctx, title, descriptions, SuapClient.boletimUrl(matricula))
                Storage.appendChanges(ctx, descriptions)
                Storage.saveLastCheck(ctx, "${changes.size} mudança(s) detectada(s)")
            } else {
                Storage.saveLastCheck(ctx, "Sem mudanças (${snapshot.subjects.size} disciplina(s))")
            }
            Storage.saveSnapshot(ctx, snapshot)
            Result.success()
        } catch (e: SessionExpiredException) {
            // No celular o relogin automático exigiria resolver o reCAPTCHA; pedimos login manual.
            Storage.clearSession(ctx)
            Storage.saveLastCheck(ctx, "Sessão expirou — entre no SUAP de novo")
            Notifications.showInfo(
                ctx,
                "SUAP: sessão expirou",
                "Abra o app e toque em \"Entrar no SUAP\" para continuar recebendo avisos.",
            )
            Result.success()
        } catch (e: SuapUnavailableException) {
            // Falha transitória (SUAP fora do ar, rede): tenta de novo mais tarde.
            Storage.saveLastCheck(ctx, "SUAP indisponível — tentando de novo")
            Result.retry()
        } catch (e: LayoutChangedException) {
            Storage.saveLastCheck(ctx, "SUAP mudou o layout do boletim")
            Notifications.showInfo(
                ctx,
                "SUAP mudou a página do boletim",
                "O app precisa ser atualizado para ler o novo formato.",
            )
            Result.success()
        }
    }
}
