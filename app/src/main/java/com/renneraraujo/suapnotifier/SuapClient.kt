package com.renneraraujo.suapnotifier

import com.renneraraujo.suapnotifier.model.Snapshot
import com.renneraraujo.suapnotifier.model.Subject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A sessão do SUAP expirou: é preciso logar de novo (reCAPTCHA). Porte de client.py:SessionExpired. */
class SessionExpiredException : Exception()

/** O SUAP está indisponível ou respondeu algo inesperado. Porte de client.py:SuapUnavailable. */
class SuapUnavailableException(message: String) : Exception(message)

/**
 * Lê o boletim por requisições HTTP diretas usando os cookies capturados no login.
 * Porte de src/suap_notifier/client.py. O login em si é feito pela WebView (LoginActivity).
 */
class SuapClient(
    cookies: Map<String, String>,
    private val userAgent: String = DEFAULT_USER_AGENT,
) {
    companion object {
        const val DOMAIN = "suap.ifma.edu.br"
        const val BASE_URL = "https://$DOMAIN"
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Mobile Safari/537.36"

        fun boletimUrl(matricula: String): String =
            "$BASE_URL/edu/aluno/${matricula.uppercase()}/?tab=boletim"
    }

    // O SUAP reassina o cookie `_did` a cada resposta, então guardamos sempre a versão mais recente.
    private val cookies = LinkedHashMap(cookies)

    fun currentCookies(): Map<String, String> = LinkedHashMap(cookies)

    /** HTML cru da página do boletim (para diagnóstico de layout). */
    fun rawBoletim(matricula: String): String = fetchBoletimHtml(matricula.uppercase())

    fun fetchSnapshot(matricula: String): Snapshot {
        val m = matricula.uppercase()
        val subjects = Parser.parseBoletim(fetchBoletimHtml(m))
            ?: throw SuapUnavailableException("boletim não veio na página (sessão expirada ou layout diferente)")

        val result = LinkedHashMap<String, Subject>()
        for (subject in subjects) {
            val detailUrl = subject.detailUrl
            if (detailUrl.isNullOrBlank()) {
                result[subject.diario] = subject
                continue
            }
            // O detalhamento é opcional: se o layout não bater ou a página falhar,
            // mantemos o nível do boletim (notas de etapa, médias, situação, faltas).
            val assessments = try {
                Parser.parseDetail(getDetail(detailUrl))
            } catch (e: SuapUnavailableException) {
                null
            }
            result[subject.diario] = if (assessments != null) subject.copy(assessments = assessments) else subject
        }
        return Snapshot(result)
    }

    private fun fetchBoletimHtml(m: String): String {
        // Caminho principal (fragmento do boletim). Se não trouxer a tabela, tenta a página completa.
        val primary = try {
            get("/edu/aluno/$m/boletins/")
        } catch (e: SuapUnavailableException) {
            null
        }
        if (primary != null && primary.contains("tabela_boletim")) return primary
        return get("/edu/aluno/$m/?tab=boletim")
    }

    private fun getDetail(path: String): String {
        return try {
            get(path)
        } catch (e: SessionExpiredException) {
            // O boletim acabou de ser servido com esta sessão; um 403 aqui é sobre a página, não o login.
            throw SuapUnavailableException("página de detalhe recusada com sessão válida: $path")
        }
    }

    private fun get(path: String): String {
        var current = if (path.startsWith("http")) path else BASE_URL + path
        var hops = 0
        while (true) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 30_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Cookie", cookieHeader())
            try {
                val code = conn.responseCode
                storeSetCookies(conn)
                when {
                    // Segue o redirecionamento; só é "sessão expirada" se o destino for o login.
                    code in 300..399 -> {
                        val location = conn.getHeaderField("Location")
                            ?: throw SuapUnavailableException("redirecionamento sem destino")
                        val next = resolve(current, location)
                        if (next.contains("/accounts/login")) throw SessionExpiredException()
                        if (++hops > 5) throw SuapUnavailableException("redirecionamentos demais")
                        current = next
                    }
                    code == 401 || code == 403 -> throw SessionExpiredException()
                    code !in 200..299 -> throw SuapUnavailableException("GET $path -> $code")
                    else -> {
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        // Página de login servida com 200 (sem redirecionar) também é sessão expirada.
                        if (body.contains("id_username") && body.contains("accounts/login")) {
                            throw SessionExpiredException()
                        }
                        return body
                    }
                }
            } catch (e: IOException) {
                throw SuapUnavailableException(e.message ?: "erro de rede em $path")
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun resolve(base: String, location: String): String =
        try {
            java.net.URL(java.net.URL(base), location).toString()
        } catch (e: Exception) {
            location
        }

    private fun cookieHeader(): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun storeSetCookies(conn: HttpURLConnection) {
        val headers = conn.headerFields ?: return
        val setCookies = headers.entries.firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }?.value
            ?: return
        for (raw in setCookies) {
            val first = raw.substringBefore(";").trim()
            val name = first.substringBefore("=", "").trim()
            val value = first.substringAfter("=", "").trim()
            if (name.isNotEmpty()) cookies[name] = value
        }
    }
}
