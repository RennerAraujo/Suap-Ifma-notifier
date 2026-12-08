package com.renneraraujo.suapnotifier.model

import org.json.JSONObject

/** Serialização simples do Snapshot para guardar em disco (EncryptedSharedPreferences). */
object SnapshotJson {

    fun toJson(snapshot: Snapshot): String {
        val root = JSONObject()
        for ((diario, subject) in snapshot.subjects) {
            root.put(diario, subjectToJson(subject))
        }
        return root.toString()
    }

    fun fromJson(text: String): Snapshot {
        val root = JSONObject(text)
        val subjects = LinkedHashMap<String, Subject>()
        for (diario in root.keys()) {
            subjects[diario] = subjectFromJson(root.getJSONObject(diario))
        }
        return Snapshot(subjects)
    }

    private fun subjectToJson(s: Subject): JSONObject {
        val averages = JSONObject()
        for ((k, v) in s.averages) averages.put(k, v ?: JSONObject.NULL)

        val assessments = JSONObject()
        for ((k, a) in s.assessments) {
            assessments.put(
                k,
                JSONObject()
                    .put("etapa", a.etapa)
                    .put("sigla", a.sigla)
                    .put("tipo", a.tipo)
                    .put("descricao", a.descricao ?: JSONObject.NULL)
                    .put("data", a.data ?: JSONObject.NULL)
                    .put("peso", a.peso ?: JSONObject.NULL)
                    .put("nota", a.nota ?: JSONObject.NULL),
            )
        }

        return JSONObject()
            .put("diario", s.diario)
            .put("name", s.name)
            .put("situacao", s.situacao ?: JSONObject.NULL)
            .put("faltas", s.faltas ?: JSONObject.NULL)
            .put("frequencia", s.frequencia ?: JSONObject.NULL)
            .put("detailUrl", s.detailUrl ?: JSONObject.NULL)
            .put("averages", averages)
            .put("assessments", assessments)
    }

    private fun subjectFromJson(o: JSONObject): Subject {
        val averages = LinkedHashMap<String, String?>()
        val avgObj = o.getJSONObject("averages")
        for (k in avgObj.keys()) averages[k] = avgObj.optStringOrNull(k)

        val assessments = LinkedHashMap<String, Assessment>()
        val assObj = o.getJSONObject("assessments")
        for (k in assObj.keys()) {
            val a = assObj.getJSONObject(k)
            assessments[k] = Assessment(
                etapa = a.getString("etapa"),
                sigla = a.getString("sigla"),
                tipo = a.optString("tipo", ""),
                descricao = a.optStringOrNull("descricao"),
                data = a.optStringOrNull("data"),
                peso = a.optStringOrNull("peso"),
                nota = a.optStringOrNull("nota"),
            )
        }

        return Subject(
            diario = o.getString("diario"),
            name = o.getString("name"),
            situacao = o.optStringOrNull("situacao"),
            faltas = if (o.isNull("faltas")) null else o.getInt("faltas"),
            frequencia = o.optStringOrNull("frequencia"),
            averages = averages,
            detailUrl = o.optStringOrNull("detailUrl"),
            assessments = assessments,
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key, null)
}
