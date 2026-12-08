package com.renneraraujo.suapnotifier.model

/** Uma avaliação dentro de uma etapa (A1, A2, Prova...). Porte de model.py:Assessment. */
data class Assessment(
    val etapa: String,
    val sigla: String,
    val tipo: String,
    val descricao: String?,
    val data: String?,
    val peso: String?,
    val nota: String?,
) {
    val key: String get() = "$etapa|$sigla"
}

/** Uma disciplina do boletim. Porte de model.py:Subject. */
data class Subject(
    val diario: String,
    val name: String,
    val situacao: String?,
    val faltas: Int?,
    val frequencia: String?,
    val averages: Map<String, String?>,
    val detailUrl: String? = null,
    val assessments: Map<String, Assessment> = emptyMap(),
)

/** O boletim inteiro, indexado pelo número do diário. Porte de model.py:Snapshot. */
data class Snapshot(val subjects: Map<String, Subject>)

/** Uma mudança detectada entre duas verificações. Porte de model.py:Change. */
data class Change(
    val kind: String, // "nota" | "media" | "situacao" | "faltas"
    val subject: String,
    val label: String,
    val before: String?,
    val after: String?,
) {
    fun describe(): String =
        if (before == null) "$subject · $label: $after"
        else "$subject · $label: $before → $after"
}

/** Compara dois boletins e devolve as mudanças. Porte de model.py:diff. */
fun diff(old: Snapshot, new: Snapshot): List<Change> {
    val changes = mutableListOf<Change>()
    for ((diario, subject) in new.subjects) {
        changes += diffSubject(old.subjects[diario], subject)
    }
    return changes
}

private fun diffSubject(old: Subject?, new: Subject): List<Change> {
    val changes = mutableListOf<Change>()
    val name = new.name

    val oldAssessments = old?.assessments ?: emptyMap()
    for ((key, assessment) in new.assessments) {
        val beforeNota = oldAssessments[key]?.nota
        if (assessment.nota != null && assessment.nota != beforeNota) {
            val label = "${assessment.sigla} (${assessment.etapa})"
            changes += Change("nota", name, label, beforeNota, assessment.nota)
        }
    }

    val oldAverages = old?.averages ?: emptyMap()
    for ((label, value) in new.averages) {
        val before = oldAverages[label]
        if (value != null && value != before) {
            changes += Change("media", name, label, before, value)
        }
    }

    if (old == null) return changes

    if (!new.situacao.isNullOrEmpty() && new.situacao != old.situacao) {
        changes += Change("situacao", name, "Situação", old.situacao, new.situacao)
    }

    if (new.faltas != null && old.faltas != null && new.faltas > old.faltas) {
        changes += Change("faltas", name, "Faltas", old.faltas.toString(), new.faltas.toString())
    }

    return changes
}
