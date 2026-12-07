package com.example.sentir_app.data

import com.example.sentir_app.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

object Json {
    fun ref(j: JSONObject) = Ref(j.getString("id"), j.getString("nombre"))
    fun point(j: JSONObject) = Point(j.getDouble("latitud"), j.getDouble("longitud"))
    fun point(p: Point) = JSONObject().put("latitud", p.lat).put("longitud", p.lon)
    fun user(j: JSONObject) = User(j.getString("id"), j.getString("nombre"), j.getString("rol"), j.optJSONObject("equipo")?.let(::ref))
    fun session(j: JSONObject) = Session(j.getString("tokenAcceso"), j.getString("tokenRenovacion"), user(j.getJSONObject("usuario")))
    fun session(s: Session): JSONObject = JSONObject().put("tokenAcceso", s.access).put("tokenRenovacion", s.refresh)
        .put("usuario", JSONObject().put("id", s.user.id).put("nombre", s.user.name).put("rol", s.user.role)
            .put("equipo", s.user.team?.let { JSONObject().put("id", it.id).put("nombre", it.name) } ?: JSONObject.NULL))
    fun text(j: JSONObject, key: String) = if (j.isNull(key)) "" else j.optString(key, "")
    fun request(j: JSONObject): Request {
        val urgency = j.getString("urgencia")
        val children = j.getInt("ninos"); val elders = j.getInt("adultosMayores"); val mobility = j.getBoolean("movilidadReducida")
        val scores = j.optJSONObject("puntaje")
        return Request(j.getString("id"), ref(j.getJSONObject("tipoEmergencia")), text(j, "descripcion"),
            point(j.getJSONObject("ubicacion")), text(j.getJSONObject("ubicacion"), "referencia"),
            j.getInt("numeroPersonas"), children, elders, mobility, urgency, Instant.parse(j.getString("creadaEn")),
            j.getString("estado"), j.optJSONObject("equipoAsignado")?.let(::ref),
            scores?.getInt("urgencia") ?: when(urgency) { "critica" -> 100; "alta" -> 75; "media" -> 50; else -> 25 },
            scores?.getInt("vulnerabilidad") ?: ((if(children > 0) 40 else 0) + (if(elders > 0) 40 else 0) + (if(mobility) 20 else 0)))
    }
    fun team(j: JSONObject) = Team(ref(j), point(j.getJSONObject("ubicacion")), Instant.parse(j.getString("reportadoEn")))
    fun obstacle(j: JSONObject) = Obstacle(j.getString("id"), ref(j.getJSONObject("tipo")), point(j.getJSONObject("ubicacion")),
        text(j,"nota"), Instant.parse(j.getString("reportadoEn")), j.getString("estado"), j.getInt("confirmaciones"))
    fun <T> list(array: JSONArray, convert: (JSONObject) -> T): List<T> = (0 until array.length()).map { convert(array.getJSONObject(it)) }
}
