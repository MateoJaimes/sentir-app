package com.example.sentir_app.data

import com.example.sentir_app.domain.*
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

class ApiException(val status: Int, val code: String, message: String) : IOException(message) {
    val serviceUnavailable get() = status == 503 || code == "SERVICIO_NO_DISPONIBLE"
    val userMessage get() = if(serviceUnavailable) "Un servicio no está disponible temporalmente. Intenta de nuevo en unos segundos." else message
}

/** Todas las llamadas se ejecutan desde Dispatchers.IO; acceso y renovación se serializan. */
class SentirRepository(private val store: SessionStore) {
    var session: Session? = store.load()
        private set
    var baseUrl: String
        get() = store.baseUrl
        set(value) {
            val target = normalizeBaseUrl(value)
            if(target != store.baseUrl) { clearSession(); store.baseUrl = target }
        }

    private fun raw(method: String, path: String, body: JSONObject?, token: String?): JSONObject {
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 12000; connection.readTimeout = 15000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            body?.let {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { stream -> stream.write(it.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val content = (if(status in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val result = runCatching { JSONObject(content) }.getOrDefault(JSONObject())
            if(status !in 200..299) {
                val fields = result.optJSONObject("detalle")?.optJSONArray("campos")
                val detail = fields?.let { a -> (0 until a.length()).joinToString("\n") { a.getJSONObject(it).optString("mensaje") } }.orEmpty()
                throw ApiException(status, result.optString("codigo", "HTTP_$status"),
                    result.optString("mensaje", "El servidor respondió $status. Revisa la dirección de la API.") + if(detail.isNotBlank()) "\n$detail" else "")
            }
            if(content.isNotBlank() && result.length() == 0) throw IOException("La respuesta no es JSON. Revisa la dirección de la API.")
            return result
        } finally { connection.disconnect() }
    }

    @Synchronized
    fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        val active = session ?: throw ApiException(401,"TOKEN_INVALIDO","Inicia sesión para continuar.")
        try { return raw(method, path, body, active.access) }
        catch(e: ApiException) {
            if(e.status != 401) throw e
            val tokens = try { raw("POST", "/auth/renovar", JSONObject().put("tokenRenovacion", active.refresh), null) }
                catch(expired: ApiException) { if(expired.status == 401) clearSession(); throw expired }
            session = active.copy(access=tokens.getString("tokenAcceso"), refresh=tokens.getString("tokenRenovacion"))
            store.save(session!!)
            return raw(method, path, body, session!!.access)
        }
    }

    @Synchronized
    fun login(url: String, username: String, password: String): User {
        baseUrl = url
        val result = raw("POST", "/auth/login", JSONObject().put("usuario", username.trim()).put("contrasena", password), null)
        session = Json.session(result); store.save(session!!)
        return session!!.user
    }
    fun profile(): User {
        val user = Json.user(call("GET", "/auth/perfil"))
        session = session!!.copy(user=user); store.save(session!!)
        return user
    }
    fun snapshot(): Snapshot {
        val requests = call("GET", "/solicitudes")
        val teams = call("GET", "/equipos/activos")
        val obstacles = call("GET", "/obstaculos")
        val types = call("GET", "/catalogos/tipos-obstaculo")
        val w = requests.getJSONObject("pesos")
        return Snapshot(Json.list(requests.getJSONArray("solicitudes"), Json::request),
            Json.list(teams.getJSONArray("equipos"), Json::team), Json.list(obstacles.getJSONArray("obstaculos"), Json::obstacle),
            Json.list(types.getJSONArray("valores"), Json::ref),
            Weights(w.getInt("urgencia"), w.getInt("vulnerabilidad"), w.getInt("tiempoEspera"), w.getInt("cercania")),
            Instant.parse(requests.getString("generadoEn")))
    }
    fun detail(id: String) = Json.request(call("GET", "/solicitudes/$id"))
    fun change(id: String, body: JSONObject) = Json.request(call("POST", "/solicitudes/$id/estado", body))
    fun report(body: JSONObject) = Json.obstacle(call("POST", "/obstaculos", body))
    fun clearObstacle(id: String) = Json.obstacle(call("POST", "/obstaculos/$id/despejar", JSONObject().put("fechaDispositivo", Instant.now().toString())))
    fun location(point: Point) { call("PUT", "/equipos/mi-equipo/ubicacion", JSONObject().put("ubicacion", Json.point(point)).put("fechaDispositivo", Instant.now().toString())) }
    @Synchronized fun logout() {
        try { session?.let { call("POST", "/auth/cerrar-sesion", JSONObject().put("tokenRenovacion", it.refresh)) } }
        finally { clearSession() }
    }
    @Synchronized fun clearSession() { store.clear(); session = null }
}
