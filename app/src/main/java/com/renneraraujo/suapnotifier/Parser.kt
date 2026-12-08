package com.renneraraujo.suapnotifier

import com.renneraraujo.suapnotifier.model.Assessment
import com.renneraraujo.suapnotifier.model.Subject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.text.Normalizer

/** Lançada quando a tabela do boletim existe mas mudou de formato. Porte de parse.py:LayoutChanged. */
class LayoutChangedException(message: String) : Exception(message)

/**
 * Extrai o boletim e o detalhamento das notas do HTML do SUAP.
 * Porte fiel de src/suap_notifier/parse.py (BeautifulSoup -> Jsoup).
 */
object Parser {

    private val EMPTY_VALUES = setOf("", "-", "--")
    private val SMALL_WORDS = setOf("a", "as", "o", "os", "e", "de", "da", "das", "do", "dos", "em", "para", "com")
    private val ROMAN_NUMERALS = setOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII")
    private val FALTAS_LABELS = listOf("T. FALTAS", "TOTAL DE FALTAS")
    private val FIXED_AVERAGES = mapOf(
        "MD" to "MD",
        "MEDIA" to "MD",
        "NAF" to "NAF",
        "NAF/N" to "NAF",
        "MFD/CONCEITO" to "MFD",
    )
    private val ETAPA_AVERAGE = Regex("(?:N|ETAPA )(\\d)/(?:N|NOTA)")
    private val COURSE_CODE = Regex("[A-Z]+\\.\\d+")
    private val CLASS_CODE = Regex("\\([A-Z0-9]+\\)")

    /** Devolve null quando não há tabela de boletim (ex.: página de manutenção). */
    fun parseBoletim(html: String): List<Subject>? {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table#tabela_boletim")
            ?: doc.selectFirst("table[summary=\"Boletim do Aluno\"]")
            ?: findBoletimTable(doc)
            ?: return null

        val labels = columnLabels(table).map { normalize(it) }
        if (!labels.contains("DISCIPLINA")) {
            throw LayoutChangedException("coluna DISCIPLINA não encontrada em $labels")
        }

        val subjects = mutableListOf<Subject>()
        for (row in table.select("tbody > tr")) {
            val cells = row.children().toList().filter { it.tagName() == "td" }
            if (cells.size != labels.size) continue
            val columns = labels.zip(cells).toMap()
            subjects += subjectFromRow(columns)
        }
        return subjects
    }

    /** Devolve null quando a página não tem a seção "Detalhamento das Notas". */
    fun parseDetail(html: String): Map<String, Assessment>? {
        val doc = Jsoup.parse(html)
        doc.select("h3").firstOrNull { it.text().contains("Detalhamento das Notas") } ?: return null

        val all = doc.allElements
        val assessments = LinkedHashMap<String, Assessment>()
        for (heading in doc.select("h4")) {
            val startIndex = all.indexOf(heading)
            val table = all.drop(startIndex + 1).firstOrNull { it.tagName() == "table" }
            if (table == null || !table.text().contains("Nota Obtida")) continue

            val etapa = text(heading).split(" - ")[0]
            for (row in table.select("tbody > tr")) {
                val values = row.children().toList().filter { it.tagName() == "td" }.map { value(it) }
                if (values.size != 6 || values[0] == null) continue
                val assessment = Assessment(
                    etapa = etapa,
                    sigla = values[0]!!,
                    tipo = values[1] ?: "",
                    descricao = values[2],
                    data = values[3],
                    peso = values[4],
                    nota = values[5],
                )
                assessments[assessment.key] = assessment
            }
        }
        return assessments
    }

    /** Resumo da estrutura da página do boletim, para diagnóstico de layout. */
    fun diagnose(html: String): String {
        val doc = Jsoup.parse(html)
        val tables = doc.select("table")
        val sb = StringBuilder()
        sb.append("Tabelas encontradas: ${tables.size}\n")
        tables.forEachIndexed { i, t ->
            val id = t.id().ifBlank { "(sem id)" }
            val cls = t.className().ifBlank { "(sem classe)" }
            val headers = t.select("thead th").joinToString(" | ") { it.text() }
            val firstRow = t.selectFirst("tr")?.select("th, td")?.joinToString(" | ") { it.text() }.orEmpty()
            val cols = (if (headers.isNotBlank()) headers else firstRow).take(300)
            sb.append("\n[$i] id=$id | classe=$cls\n  colunas: $cols\n")
        }
        sb.append("\n'Detalhamento das Notas' presente: ${doc.text().contains("Detalhamento das Notas")}")
        return sb.toString()
    }

    /** Procura uma tabela que pareça o boletim quando o id padrão (tabela_boletim) não existe. */
    private fun findBoletimTable(doc: org.jsoup.nodes.Document): Element? {
        for (table in doc.select("table")) {
            val labels = try {
                columnLabels(table).map { normalize(it) }
            } catch (e: Exception) {
                continue
            }
            if (labels.contains("DISCIPLINA") && (labels.contains("DIARIO") || labels.contains("SITUACAO"))) {
                return table
            }
        }
        return null
    }

    private fun columnLabels(table: Element): List<String> {
        val headerRows = table.select("thead > tr")
        if (headerRows.isEmpty()) return emptyList()
        val subLabels = if (headerRows.size > 1) {
            headerRows[1].select("th").map { text(it) }.iterator()
        } else {
            emptyList<String>().iterator()
        }
        val labels = mutableListOf<String>()
        for (th in headerRows[0].select("th")) {
            val textValue = text(th)
            val span = th.attr("colspan").toIntOrNull() ?: 1
            if (span == 1) {
                labels += textValue
                continue
            }
            for (i in 0 until span) {
                val sub = if (subLabels.hasNext()) subLabels.next() else i.toString()
                labels += "$textValue/$sub"
            }
        }
        return labels
    }

    private fun subjectFromRow(columns: Map<String, Element>): Subject {
        val options = columns["OPCOES"]
        val detailLink = options?.select("a")?.firstOrNull { it.text().trim() == "Detalhar" }

        val faltasLabel = FALTAS_LABELS.firstOrNull { columns.containsKey(it) }
        val faltas = value(columns[faltasLabel])
        val faltasCount = faltas?.let { Regex("^\\d+").find(it)?.value }

        val name = subjectName(text(columns.getValue("DISCIPLINA")))
        return Subject(
            diario = columns["DIARIO"]?.let { text(it) }?.ifBlank { null } ?: name,
            name = name,
            situacao = value(columns["SITUACAO"]),
            faltas = faltasCount?.toIntOrNull(),
            frequencia = columns.keys.firstOrNull { it.contains("FREQ") }?.let { value(columns[it]) },
            averages = averages(columns),
            detailUrl = detailLink?.attr("href")?.ifBlank { null },
        )
    }

    private fun averages(columns: Map<String, Element>): Map<String, String?> {
        val result = LinkedHashMap<String, String?>()
        for ((label, cell) in columns) {
            val etapaIfma = Regex("^ETAPA (\\d)").find(label)
            when {
                // IFMA: "ETAPA 1 E1/NOTA N" -> N1 (ignora as colunas de falta "/FALTA F")
                etapaIfma != null && label.contains("/NOTA") ->
                    result["N${etapaIfma.groupValues[1]}"] = value(cell)
                label.contains("MFD") -> result["MFD"] = value(cell)
                label.contains("NAF") && label.contains("/NOTA") -> result["NAF"] = value(cell)
                label.contains("MEDIA DA DISCIPLINA") || label.endsWith(" MD") -> result["MD"] = value(cell)
                // Compatibilidade com o layout antigo (IFSP)
                ETAPA_AVERAGE.matchEntire(label) != null ->
                    result["N${ETAPA_AVERAGE.matchEntire(label)!!.groupValues[1]}"] = value(cell)
                FIXED_AVERAGES.containsKey(label) -> result[FIXED_AVERAGES.getValue(label)] = value(cell)
            }
        }
        return result
    }

    private fun subjectName(disciplina: String): String {
        val noClass = CLASS_CODE.replace(disciplina, "")
        val parts = noClass.split(Regex("\\s+-\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() && !COURSE_CODE.matches(it) }
        val raw = parts.joinToString(" - ")
        return raw.lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .mapIndexed { index, word -> titleWord(word, index) }
            .joinToString(" ")
    }

    private fun titleWord(word: String, position: Int): String {
        if (word.uppercase() in ROMAN_NUMERALS) return word.uppercase()
        if (position > 0 && word in SMALL_WORDS) return word
        return word.replaceFirstChar { it.uppercase() }
    }

    private fun value(cell: Element?): String? {
        if (cell == null) return null
        val t = text(cell)
        return if (t in EMPTY_VALUES) null else t
    }

    private fun text(tag: Element): String =
        tag.text().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun normalize(label: String): String {
        val stripped = Normalizer.normalize(label, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
        return stripped.uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
