package com.renneraraujo.suapnotifier

import android.content.Context
import com.renneraraujo.suapnotifier.model.diff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lógica de verificação do boletim, compartilhada entre a verificação manual
 * (direta, na hora, pela tela) e a automática (WorkManager, em segundo plano).
 */
object Checker {

    enum class Outcome { OK, TRANSIENT, NEEDS_LOGIN, NOT_CONFIGURED }

    suspend fun check(context: Context): Outcome = withContext(Dispatchers.IO) {
        val matricula = Storage.loadMatricula(context) ?: return@withContext Outcome.NOT_CONFIGURED
        val cookies = Storage.loadCookies(context)
        if (cookies == null) {
            Storage.saveLastCheck(context, "Sem sessão — entre no SUAP")
            Notifications.showInfo(context, "SUAP: faça login", "Abra o app e entre no SUAP para começar a monitorar.")
            return@withContext Outcome.NEEDS_LOGIN
        }

        val userAgent = Storage.loadUserAgent(context)
        val client = SuapClient(cookies, userAgent)
        try {
            val snapshot = client.fetchSnapshot(matricula)
            Storage.saveSession(context, client.currentCookies(), userAgent)

            val previous = Storage.loadSnapshot(context)
            if (previous == null) {
                Storage.saveSnapshot(context, snapshot)
                Storage.saveLastCheck(context, "Boletim lido: ${snapshot.subjects.size} disciplina(s)")
                return@withContext Outcome.OK
            }

            val changes = diff(previous, snapshot)
            if (changes.isNotEmpty()) {
                val title = if (changes.size == 1) {
                    "SUAP: 1 atualização no boletim"
                } else {
                    "SUAP: ${changes.size} atualizações no boletim"
                }
                val descriptions = changes.map { it.describe() }
                Notifications.showChanges(context, title, descriptions, SuapClient.boletimUrl(matricula))
                Storage.appendChanges(context, descriptions)
                Storage.saveLastChanged(context, changes.map { it.subject }.toSet())
                Storage.saveLastCheck(context, "${changes.size} mudança(s) detectada(s)")
            } else {
                Storage.saveLastChanged(context, emptySet())
                Storage.saveLastCheck(context, "Sem mudanças (${snapshot.subjects.size} disciplina(s))")
            }
            Storage.saveSnapshot(context, snapshot)
            Outcome.OK
        } catch (e: SessionExpiredException) {
            Storage.clearSession(context)
            Storage.saveLastCheck(context, "Sessão expirou — entre no SUAP de novo")
            Notifications.showInfo(
                context,
                "SUAP: sessão expirou",
                "Abra o app e toque em \"Entrar no SUAP\" para continuar recebendo avisos.",
            )
            Outcome.NEEDS_LOGIN
        } catch (e: SuapUnavailableException) {
            Storage.saveLastCheck(context, "Não consegui ler o boletim: ${e.message}")
            Outcome.TRANSIENT
        } catch (e: LayoutChangedException) {
            Storage.saveLastCheck(context, "SUAP mudou o layout do boletim")
            Notifications.showInfo(
                context,
                "SUAP mudou a página do boletim",
                "O app precisa ser atualizado para ler o novo formato.",
            )
            Outcome.OK
        }
    }
}
