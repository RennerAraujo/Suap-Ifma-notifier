package com.renneraraujo.suapnotifier

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Diagnóstico de layout: lê a página do boletim e resume a estrutura encontrada. */
object Diagnostics {

    suspend fun boletimLayout(context: Context): String = withContext(Dispatchers.IO) {
        val matricula = Storage.loadMatricula(context) ?: return@withContext "Sem matrícula salva."
        val cookies = Storage.loadCookies(context) ?: return@withContext "Sem sessão. Entre no SUAP primeiro."
        val ua = Storage.loadUserAgent(context)
        val client = SuapClient(cookies, ua)
        try {
            val html = client.rawBoletim(matricula)
            Storage.saveSession(context, client.currentCookies(), ua)
            "Matrícula: $matricula\n" + Parser.diagnose(html)
        } catch (e: SessionExpiredException) {
            "Caiu na tela de login (sessão expirada). Entre no SUAP de novo."
        } catch (e: Exception) {
            "Falha ao buscar o boletim: ${e.message}"
        }
    }
}
