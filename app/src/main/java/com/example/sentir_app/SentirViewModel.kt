package com.example.sentir_app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sentir_app.data.*
import com.example.sentir_app.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class AppState(
    val user: User? = null, val busy: Boolean = false, val refreshing: Boolean = false,
    val connected: Boolean = false, val snapshot: Snapshot? = null, val selected: Request? = null,
    val location: Point? = null, val locationAt: Instant? = null, val error: String? = null,
    val notice: String? = null, val lastUpdated: Instant? = null, val needsLogin: Boolean = false,
    val serviceUnavailable: Boolean = false
)

class SentirViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = SentirRepository(SessionStore(app))
    private val operations = Mutex()
    var state by mutableStateOf(AppState(user=repository.session?.user))
        private set
    val baseUrl get() = repository.baseUrl
    private var lastLocationSent = Instant.EPOCH
    private val pendingChanges = mutableMapOf<String, JSONObject>()
    private var pendingReport: Pair<String, JSONObject>? = null
    fun dismissError() { state = state.copy(error=null) }
    fun dismissNotice() { state = state.copy(notice=null) }
    fun location(point: Point, at: Instant) { state = state.copy(location=point, locationAt=at) }
    fun locationUnavailable(message: String) { state = state.copy(notice=message) }
    fun networkLost() { state = state.copy(connected=false) }
    fun login(url: String, username: String, password: String) = viewModelScope.launch {
        if(state.busy) return@launch
        if(username.isBlank() || password.isBlank()) { state = state.copy(error="Escribe el usuario y la contraseña."); return@launch }
        state = state.copy(busy=true, error=null)
        try {
            val user = withContext(Dispatchers.IO) { repository.login(url, username, password) }
            pendingChanges.clear(); pendingReport = null
            state = AppState(user=user, connected=true)
            refresh()
        } catch(e: Exception) { handle(e) }
        finally { state = state.copy(busy=false) }
    }
    // The Activity runs this only while STARTED: polling stops in the background.
    suspend fun foregroundLoop() {
        while(currentCoroutineContext().isActive) {
            if(state.user != null && !state.needsLogin) { refreshNow(); sendLocationIfDue() }
            delay(30_000)
        }
    }
    fun refresh() = viewModelScope.launch { refreshNow() }
    private suspend fun refreshNow() {
        if(state.user == null || state.needsLogin || !operations.tryLock()) return
        state = state.copy(refreshing=true)
        try {
            val user = withContext(Dispatchers.IO) { repository.profile() }
            val snapshot = if(user.field) withContext(Dispatchers.IO) { repository.snapshot() } else null
            val selected=state.selected?.let { previous ->
                snapshot?.requests?.find { it.id == previous.id }
                    ?: withContext(Dispatchers.IO) { repository.detail(previous.id) }
            }
            val critical = snapshot?.requests?.firstOrNull { it.urgency == "critica" && state.snapshot != null && state.snapshot!!.requests.none { old -> old.id == it.id } }
            state = state.copy(user=user, snapshot=snapshot, connected=true, serviceUnavailable=false, lastUpdated=Instant.now(),
                notice=critical?.let { "Nueva solicitud crítica: ${it.reference.ifBlank { it.type.name }}" } ?: state.notice,
                selected=selected)
        } catch(e: Exception) { handle(e, quiet=true) }
        finally { state = state.copy(refreshing=false); operations.unlock() }
    }
    private suspend fun sendLocationIfDue(force: Boolean = false) {
        val point = state.location ?: return
        if(state.user?.field != true || state.user?.team == null || !state.connected) return
        if(Duration.between(state.locationAt ?: Instant.EPOCH, Instant.now()).seconds > 120) return
        if(!force && Duration.between(lastLocationSent, Instant.now()).seconds < 120) return
        try { withContext(Dispatchers.IO) { repository.location(point) }; lastLocationSent=Instant.now() }
        catch(e: Exception) { handle(e, quiet=true) }
    }
    fun reportLocation() = viewModelScope.launch { sendLocationIfDue() }
    fun select(request: Request) {
        state = state.copy(selected=request)
        viewModelScope.launch { operations.withLock {
            try { val current = withContext(Dispatchers.IO) { repository.detail(request.id) }
                if(state.selected?.id == request.id) state = state.copy(selected=current, connected=true, serviceUnavailable=false)
            } catch(e: Exception) { handle(e) }
        } }
    }
    fun closeDetail() { state = state.copy(selected=null) }
    fun change(request: Request, target: String, team: Ref?, note: String) = viewModelScope.launch {
        if(state.busy || !state.connected) return@launch
        val user = state.user ?: return@launch
        if(target !in allowedTransitions(user, request)) return@launch
        val key = "${request.id}:$target:${team?.id}:${note.trim()}"
        // A manual retry after network failure retains the original idempotency key.
        val body = pendingChanges.getOrPut(key) {
            JSONObject().put("idCambio", UUID.randomUUID().toString()).put("estado", target)
                .put("fechaDispositivo", Instant.now().toString()).apply {
                    if(target == "asignada") put("equipoId", team?.id)
                    if(note.isNotBlank()) put("nota", note.trim())
                }
        }
        state = state.copy(busy=true, error=null)
        operations.withLock {
            try {
                val updated = withContext(Dispatchers.IO) { repository.change(request.id, body) }
                pendingChanges.remove(key)
                state = state.copy(selected=updated, notice="Solicitud ${stateName(updated.state).lowercase()}.")
                sendLocationIfDue(true)
            } catch(e: Exception) {
                if(e is ApiException && e.status in listOf(403,404,409,422)) {
                    pendingChanges.remove(key)
                    try { val current = withContext(Dispatchers.IO) { repository.detail(request.id) }; state = state.copy(selected=current) } catch(_: IOException) { }
                }
                handle(e)
            }
        }
        state = state.copy(busy=false); refreshNow()
    }
    fun report(type: Ref, point: Point, note: String, onSuccess: () -> Unit) = viewModelScope.launch {
        if(state.busy || !state.connected) return@launch
        val key = "${type.id}:${point.lat}:${point.lon}:${note.trim()}"
        val body = pendingReport?.takeIf { it.first == key }?.second ?: JSONObject()
            .put("idReporte", UUID.randomUUID().toString()).put("tipo", type.id)
            .put("ubicacion", Json.point(point)).put("nota", note.trim()).put("fechaDispositivo", Instant.now().toString())
        pendingReport=key to body
        state = state.copy(busy=true, error=null)
        operations.withLock {
            try {
                val obstacle = withContext(Dispatchers.IO) { repository.report(body) }
                pendingReport=null
                state = state.copy(notice="Reporte registrado. Confirmado por ${obstacle.confirmations} equipos.")
                onSuccess()
            } catch(e: Exception) {
                if(e is ApiException && e.status in 400..499) pendingReport=null
                handle(e)
            }
        }
        state = state.copy(busy=false); refreshNow()
    }
    fun clearObstacle(obstacle: Obstacle) = viewModelScope.launch {
        if(state.busy || !state.connected || state.user?.coordinator != true) return@launch
        state = state.copy(busy=true)
        operations.withLock {
            try { withContext(Dispatchers.IO) { repository.clearObstacle(obstacle.id) }; state = state.copy(notice="Obstáculo marcado como despejado.") }
            catch(e: Exception) { handle(e) }
        }
        state = state.copy(busy=false); refreshNow()
    }
    fun logout() = viewModelScope.launch {
        if(state.busy) return@launch
        state = state.copy(busy=true)
        var revoked = true
        operations.withLock { try { withContext(Dispatchers.IO) { repository.logout() } } catch(_: IOException) { revoked=false } }
        pendingChanges.clear(); pendingReport=null; lastLocationSent=Instant.EPOCH
        state = AppState(notice=if(revoked) null else "Sesión borrada del teléfono. Sin conexión no se pudo revocar el acceso en el servidor.")
    }
    private fun handle(error: Exception, quiet: Boolean = false) {
        if(error is CancellationException) throw error
        val auth = error is ApiException && error.status == 401
        val network = error is IOException && error !is ApiException
        val unavailable = error is ApiException && error.serviceUnavailable
        val message = when {
            auth -> "Tu sesión venció. Inicia sesión de nuevo."
            unavailable -> (error as ApiException).userMessage!!
            network -> "No se pudo conectar con la API. Revisa internet y la dirección del servidor."
            else -> error.message ?: "No se pudo completar la operación."
        }
        state = state.copy(connected=if(network || auth || unavailable || (error is ApiException && error.status >= 500)) false else state.connected,
            serviceUnavailable=unavailable,
            needsLogin=auth || state.needsLogin, error=if(quiet && !auth) state.error else message)
    }
}
