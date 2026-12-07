package com.example.sentir_app.domain

import java.net.URI
import java.time.Duration
import java.time.Instant
import kotlin.math.*

data class Point(val lat: Double, val lon: Double)
data class Ref(val id: String, val name: String)
data class User(val id: String, val name: String, val role: String, val team: Ref?) {
    val coordinator get() = role == "coordinador"
    val field get() = role != "administrador"
}
data class Session(val access: String, val refresh: String, val user: User)
data class Weights(val urgency: Int = 40, val vulnerability: Int = 25, val wait: Int = 20, val proximity: Int = 15)
data class Request(
    val id: String, val type: Ref, val description: String, val point: Point, val reference: String,
    val people: Int, val children: Int, val elders: Int, val reducedMobility: Boolean,
    val urgency: String, val created: Instant, val state: String, val team: Ref?,
    val urgencyScore: Int, val vulnerabilityScore: Int
)
data class Team(val ref: Ref, val point: Point, val reported: Instant)
data class Obstacle(val id: String, val type: Ref, val point: Point, val note: String,
    val reported: Instant, val state: String, val confirmations: Int)
data class Snapshot(val requests: List<Request>, val teams: List<Team>, val obstacles: List<Obstacle>,
    val obstacleTypes: List<Ref>, val weights: Weights, val generated: Instant)
data class Priority(val urgency: Double, val vulnerability: Double, val wait: Double,
    val proximity: Double, val km: Double?) {
    val total get() = (urgency + vulnerability + wait + proximity).coerceIn(0.0, 100.0)
}

fun distanceKm(a: Point, b: Point): Double {
    val lat = Math.toRadians(b.lat - a.lat)
    val lon = Math.toRadians(b.lon - a.lon)
    val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(lon / 2).pow(2)
    return 6371.0088 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

// Móvil define estas escalas: espera de 0 a 120 min; cercanía de 10 km a 0 km.
fun priority(request: Request, weights: Weights, origin: Point?, now: Instant): Priority {
    val minutes = Duration.between(request.created, now).seconds / 60.0
    val km = origin?.let { distanceKm(it, request.point) }
    return Priority(request.urgencyScore * weights.urgency / 100.0,
        request.vulnerabilityScore * weights.vulnerability / 100.0,
        (minutes / 120.0).coerceIn(0.0, 1.0) * weights.wait,
        (km?.let { 1 - it / 10.0 } ?: 0.0).coerceIn(0.0, 1.0) * weights.proximity, km)
}

fun allowedTransitions(user: User, request: Request): List<String> {
    if (!user.field) return emptyList()
    val own = user.team != null && user.team.id == request.team?.id
    return buildList {
        if (request.state == "sin_asignar" && user.coordinator) add("asignada")
        if (own && request.state == "asignada") add("en_curso")
        if (own && request.state == "en_curso") add("atendida")
        if ((own || user.coordinator) && request.state in listOf("asignada", "en_curso")) add("cancelada")
    }
}

fun normalizeBaseUrl(value: String): String {
    val trimmed = value.trim().trimEnd('/')
    val uri = runCatching { URI(trimmed) }.getOrNull()
    require(uri != null && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null) {
        "Escribe una dirección válida, por ejemplo https://sentir.vercel.app"
    }
    require(uri.scheme == "https" || (uri.scheme == "http" && uri.host in listOf("10.0.2.2", "localhost", "127.0.0.1"))) {
        "Usa HTTPS. HTTP solo está disponible para la API local."
    }
    require(uri.path.isNullOrEmpty() || uri.path == "/api/v1") { "Usa la dirección del servidor o su base /api/v1." }
    return if (uri.path == "/api/v1") trimmed else "$trimmed/api/v1"
}

fun stateName(value: String) = when (value) {
    "sin_asignar" -> "Sin asignar"; "asignada" -> "Asignada"; "en_curso" -> "En curso"
    "atendida" -> "Atendida"; "cancelada" -> "Cancelada"; "critica" -> "Crítica"
    "alta" -> "Alta"; "media" -> "Media"; "baja" -> "Baja"
    "vigente" -> "Vigente"; "despejado" -> "Despejado"
    "rescatista" -> "Rescatista"; "coordinador" -> "Coordinador"; else -> "Administrador"
}
