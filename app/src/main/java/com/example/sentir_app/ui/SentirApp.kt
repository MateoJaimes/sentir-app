package com.example.sentir_app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sentir_app.AppState
import com.example.sentir_app.SentirViewModel
import com.example.sentir_app.domain.*
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val Navy = Color(0xFF142B43)
private val Critical = Color(0xFFB32630)
private val Teal = Color(0xFF006A66)
private fun number(n: Double) = String.format(Locale.US, "%.1f", n)
private fun coords(p: Point) = String.format(Locale.US, "%.5f, %.5f", p.lat, p.lon)
private fun clock(t: Instant) = DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.forLanguageTag("es-CO")).withZone(ZoneId.systemDefault()).format(t)
private fun elapsed(t: Instant?, now: Instant): String {
    if(t == null) return "Sin actualizar"
    val minutes = Duration.between(t, now).toMinutes().coerceAtLeast(0)
    return if(minutes == 0L) "Hace un momento" else "Hace $minutes min"
}
private fun origin(state: AppState, now: Instant): Point? =
    state.location?.takeIf { Duration.between(state.locationAt ?: Instant.EPOCH, now).seconds < 120 }
        ?: state.snapshot?.teams?.find { it.ref.id == state.user?.team?.id && Duration.between(it.reported, now).seconds < 600 }?.point

@Composable
fun SentirApp(model: SentirViewModel, requestLocation: () -> Unit) {
    val state = model.state
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while(true) { delay(15000); now=Instant.now() } }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) { state.notice?.let { snack.showSnackbar(it); model.dismissNotice() } }
    LaunchedEffect(state.user?.id) { tab=0; reporting=false }
    BackHandler(enabled=state.selected != null || reporting) { if(reporting) reporting=false else model.closeDetail() }
    Scaffold(
        snackbarHost={ SnackbarHost(snack) },
        bottomBar={ if(state.user != null && !state.needsLogin && state.user.field && state.selected == null && !reporting) {
            NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
                listOf("Solicitudes", "Mapa", "Vías", "Mi equipo").forEachIndexed { index, title ->
                    NavigationBarItem(selected=tab == index, onClick={ tab=index }, modifier=Modifier.testTag("nav-$index"),
                        icon={ AppIcon(index, Modifier.size(24.dp)) }, label={ Text(title) })
                }
            }
        } }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if(state.user == null || state.needsLogin) {
                Login(state, model.baseUrl) { url, user, pass -> model.login(url,user,pass) }
            } else Column(Modifier.fillMaxSize()) {
                Header(state, if(reporting || state.selected != null) "Volver" else null,
                    { if(reporting) reporting=false else model.closeDetail() }, { model.refresh() }, now)
                if(state.busy || state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(!state.connected) ConnectionBanner(state.lastUpdated, now, state.serviceUnavailable, { model.refresh() })
                when {
                    !state.user.field -> AdminProfile(state, model.baseUrl, { model.logout() })
                    reporting -> ReportForm(state, requestLocation, { reporting=false }, { type, point, note ->
                        model.report(type,point,note) { reporting=false; tab=2 }
                    })
                    state.selected != null -> RequestDetail(state, now, { target, team, note -> model.change(state.selected,target,team,note) },
                        { model.closeDetail(); tab=1 }, requestLocation)
                    tab == 0 -> Requests(state, now, { model.select(it) }, requestLocation)
                    tab == 1 -> MapScreen(state, now, { model.select(it) }, requestLocation, { reporting=true })
                    tab == 2 -> Obstacles(state, { reporting=true }, { model.clearObstacle(it) })
                    else -> TeamScreen(state, now, model.baseUrl, requestLocation, { model.logout() })
                }
            }
        }
    }
    state.error?.let { message -> AlertDialog(onDismissRequest=model::dismissError,
        title={ Text("No se completó la operación") }, text={ Text(message) },
        confirmButton={ TextButton(onClick=model::dismissError) { Text("Entendido") } }) }
}

@Composable
private fun Login(state: AppState, initialUrl: String, submit: (String,String,String) -> Unit) {
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        Column(Modifier.fillMaxWidth().background(Navy).padding(horizontal=28.dp, vertical=36.dp)) {
            BrandMark(Modifier.size(48.dp))
            Spacer(Modifier.height(24.dp))
            Text("SENTIR", color=Color.White, fontSize=38.sp, fontWeight=FontWeight.Black, letterSpacing=3.sp)
            Text("Cada decisión cuenta.", color=Color(0xFF83DAD3), fontSize=23.sp, modifier=Modifier.padding(top=12.dp))
            Text("Coordinación de equipos de emergencia", color=Color(0xFFD0DEEA), modifier=Modifier.padding(top=8.dp))
        }
        Column(Modifier.fillMaxWidth().widthIn(max=520.dp).padding(24.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text(if(state.needsLogin) "Vuelve a iniciar sesión" else "Inicia tu turno", style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.Bold)
            Text("Accede con la cuenta de tu equipo.", color=MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(user, { user=it }, label={ Text("Usuario") }, singleLine=true, modifier=Modifier.fillMaxWidth().testTag("login-user"),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Text), enabled=!state.busy)
            OutlinedTextField(password, { password=it }, label={ Text("Contraseña") }, singleLine=true,
                visualTransformation=if(visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon={ TextButton(onClick={ visible=!visible }) { Text(if(visible) "Ocultar" else "Ver") } },
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), modifier=Modifier.fillMaxWidth().testTag("login-password"), enabled=!state.busy)
            Button(onClick={ submit(url,user,password); password="" }, enabled=!state.busy && user.isNotBlank() && password.isNotBlank(),
                modifier=Modifier.fillMaxWidth().heightIn(min=52.dp), shape=RoundedCornerShape(12.dp)) {
                if(state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth=2.dp) else Text("Iniciar sesión")
            }
            TextButton(onClick={ settings=!settings }) { Text(if(settings) "Ocultar servidor" else "Configurar servidor") }
            if(settings) {
                OutlinedTextField(url, { url=it }, label={ Text("Dirección de la API") }, supportingText={ Text("HTTPS para el servidor publicado. Emulador local: http://10.0.2.2:8000") },
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri), singleLine=true, modifier=Modifier.fillMaxWidth())
            }
            Text("La app requiere conexión a internet. Comparte tu ubicación solo durante el turno con la app abierta.",
                style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Header(state: AppState, back: String?, goBack: () -> Unit, refresh: () -> Unit, now: Instant) {
    Surface(color=Navy, contentColor=Color.White) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=12.dp), verticalAlignment=Alignment.CenterVertically) {
            if(back != null) TextButton(onClick=goBack, colors=ButtonDefaults.textButtonColors(contentColor=Color.White)) { Text("‹ Volver") }
            else BrandMark(Modifier.size(32.dp))
            Column(Modifier.weight(1f).padding(start=12.dp)) {
                Text("SENTIR", fontWeight=FontWeight.ExtraBold, letterSpacing=2.sp, fontSize=20.sp)
                Text(state.user?.team?.name ?: state.user?.name.orEmpty(), style=MaterialTheme.typography.bodySmall, color=Color(0xFFC8D9E7))
            }
            TextButton(onClick=refresh, enabled=!state.refreshing && !state.busy, colors=ButtonDefaults.textButtonColors(contentColor=Color(0xFF83DAD3))) {
                Text("Actualizar")
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp, vertical=8.dp), horizontalArrangement=Arrangement.SpaceBetween) {
        Text(if(state.connected) "● Conectado" else if(state.serviceUnavailable) "● Servicio no disponible" else "● Sin conexión", color=if(state.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style=MaterialTheme.typography.labelMedium)
        Text(elapsed(state.lastUpdated, now), style=MaterialTheme.typography.labelMedium, color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConnectionBanner(updated: Instant?, now: Instant, serviceUnavailable: Boolean, retry: () -> Unit) {
    Surface(color=MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment=Alignment.CenterVertically) {
            Text("${if(serviceUnavailable) "Un servicio no está disponible temporalmente. Intenta de nuevo en unos segundos." else "Sin conexión con el servidor."} ${if(updated != null) "Última actualización: ${elapsed(updated,now).lowercase()}. " else ""}Los cambios están deshabilitados.",
                modifier=Modifier.weight(1f), style=MaterialTheme.typography.bodySmall)
            TextButton(onClick=retry) { Text("Reintentar") }
        }
    }
}

@Composable
private fun Requests(state: AppState, now: Instant, select: (Request) -> Unit, locate: () -> Unit) {
    var mine by rememberSaveable { mutableStateOf(false) }
    val snapshot=state.snapshot
    val location=origin(state, now)
    val requests=snapshot?.requests.orEmpty().filter { !mine || (state.user?.team != null && it.team?.id == state.user.team.id) }
        .sortedWith(compareByDescending<Request> { priority(it,snapshot?.weights ?: Weights(),location,now).total }.thenBy { it.created }.thenBy { it.id })
    LazyColumn(Modifier.fillMaxSize().testTag("requests-list"), contentPadding=PaddingValues(20.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {
            Text("Solicitudes de ayuda", style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.Bold)
            Text("Prioridad para tu equipo", color=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(selected=!mine, onClick={ mine=false }, label={ Text("Todas (${snapshot?.requests?.size ?: 0})") })
                FilterChip(selected=mine, onClick={ mine=true }, label={ Text("Mi equipo") })
            }
            if(location == null) TextButton(onClick=locate, contentPadding=PaddingValues(0.dp)) { Text("Activar ubicación para calcular cercanía") }
        }
        if(requests.isEmpty()) item { EmptyState(if(snapshot == null && state.refreshing) "Cargando solicitudes…" else if(snapshot == null) "Conecta con el servidor" else if(mine) "Tu equipo no tiene solicitudes asignadas" else "No hay solicitudes activas",
            if(snapshot == null && state.refreshing) "Consultando la información del equipo." else if(snapshot == null) "Pulsa Actualizar para cargar las solicitudes." else "La lista se actualiza cada 30 segundos.") }
        items(requests, key={ it.id }) { request ->
            RequestCard(request, priority(request,snapshot!!.weights,location,now), now) { select(request) }
        }
        item { Text("El puntaje ayuda a decidir; el equipo toma la decisión final.", style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun RequestCard(request: Request, priority: Priority, now: Instant, click: () -> Unit) {
    Card(onClick=click, colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface), shape=RoundedCornerShape(16.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(urgencyColor(request.urgency)))
            Column(Modifier.weight(1f).padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                    Badge(stateName(request.urgency), urgencyColor(request.urgency))
                    Text("${priority.total.roundToInt()} / 100", fontSize=19.sp, fontWeight=FontWeight.Bold)
                }
                Text(request.type.name, style=MaterialTheme.typography.titleLarge, fontWeight=FontWeight.Bold)
                Text(request.reference.ifBlank { coords(request.point) }, maxLines=2, overflow=TextOverflow.Ellipsis)
                Text("${request.people} personas   •   ${priority.km?.let { "${number(it)} km" } ?: "Sin distancia"}   •   ${elapsed(request.created,now)}",
                    style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color=MaterialTheme.colorScheme.surfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                    Text(stateName(request.state), color=MaterialTheme.colorScheme.primary, fontWeight=FontWeight.SemiBold)
                    Text(request.team?.name ?: "Sin equipo", style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun RequestDetail(state: AppState, now: Instant, change: (String,Ref?,String) -> Unit, showMap: () -> Unit, locate: () -> Unit) {
    val request=state.selected ?: return
    val weights=state.snapshot?.weights ?: Weights()
    val p=priority(request,weights,origin(state,now),now)
    var target by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Badge(stateName(request.urgency),urgencyColor(request.urgency)); Badge(stateName(request.state),Teal) }
        Text(request.type.name, style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.Bold)
        Text(request.reference.ifBlank { "Ubicación de la solicitud" }, style=MaterialTheme.typography.titleMedium)
        if(request.description.isNotBlank()) Text(request.description)
        Surface(shape=RoundedCornerShape(16.dp), color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(18.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Fact("Personas que necesitan ayuda", "${request.people}")
                Fact("Niños", "${request.children}"); Fact("Adultos mayores", "${request.elders}")
                Fact("Movilidad reducida", if(request.reducedMobility) "Sí" else "No")
                Fact("Equipo asignado", request.team?.name ?: "Sin asignar")
                Fact("Recibida", clock(request.created)); Fact("Coordenadas",coords(request.point))
            }
        }
        OutlinedButton(onClick=showMap, modifier=Modifier.fillMaxWidth()) { Text("Ver solicitudes en el mapa") }
        Text("Por qué tiene ${p.total.roundToInt()} puntos", style=MaterialTheme.typography.titleLarge, fontWeight=FontWeight.Bold)
        ScoreRow("Urgencia",p.urgency,weights.urgency)
        ScoreRow("Vulnerabilidad",p.vulnerability,weights.vulnerability)
        ScoreRow("Tiempo de espera",p.wait,weights.wait)
        ScoreRow("Cercanía",p.proximity,weights.proximity)
        Text("La espera alcanza el máximo a las 2 horas. La cercanía disminuye de 100 a 0 entre 0 y 10 km; sin ubicación aporta 0 puntos.",
            style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(p.km == null) TextButton(onClick=locate) { Text("Activar ubicación") }
        val transitions=allowedTransitions(state.user!!,request)
        transitions.forEach { next ->
            val label=when(next) { "asignada" -> "Asignar equipo"; "en_curso" -> "Iniciar atención"; "atendida" -> "Marcar como atendida"; else -> "Cancelar solicitud" }
            if(next == "cancelada") OutlinedButton(onClick={ target=next }, enabled=state.connected && !state.busy, modifier=Modifier.fillMaxWidth()) { Text(label,color=MaterialTheme.colorScheme.error) }
            else Button(onClick={ target=next }, enabled=state.connected && !state.busy, modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text(label) }
        }
        if(transitions.isEmpty()) Text(if(request.state in listOf("atendida","cancelada")) "Esta solicitud está cerrada." else "Solo el equipo asignado puede iniciar y completar la atención. El coordinador asigna las solicitudes.", style=MaterialTheme.typography.bodySmall)
    }
    target?.let { next ->
        ChangeDialog(next, state, { target=null }, { team,note -> target=null; change(next,team,note) })
    }
}

@Composable
private fun ChangeDialog(target: String, state: AppState, dismiss: () -> Unit, confirm: (Ref?,String) -> Unit) {
    var team by remember { mutableStateOf<Ref?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val teams=(state.snapshot?.teams?.map { it.ref }.orEmpty() + listOfNotNull(state.user?.team)).distinctBy { it.id }
    AlertDialog(onDismissRequest=dismiss, title={ Text(if(target == "asignada") "Asignar un equipo" else "${stateName(target)}: confirmar cambio") },
        text={ Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(target == "asignada") {
                Text("Elige un equipo activo o tu propio equipo.")
                teams.forEach { option -> Row(Modifier.fillMaxWidth().clickable { team=option }, verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=team?.id == option.id,onClick={ team=option }); Text(option.name)
                } }
                if(teams.isEmpty()) Text("No hay equipos disponibles. Actualiza la lista.")
            } else Text("El cambio se envía al servidor y no permite retroceder.")
            if(target == "cancelada") OutlinedTextField(note,{ if(it.length <= 1000) note=it },label={ Text("Motivo (opcional)") },modifier=Modifier.fillMaxWidth())
        } }, dismissButton={ TextButton(onClick=dismiss) { Text("Volver") } },
        confirmButton={ Button(onClick={ confirm(team,note) },enabled=target != "asignada" || team != null) { Text("Confirmar") } })
}

@Composable
private fun Obstacles(state: AppState, report: () -> Unit, clear: (Obstacle) -> Unit) {
    var showCleared by rememberSaveable { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<Obstacle?>(null) }
    val obstacles=state.snapshot?.obstacles.orEmpty().filter { showCleared || it.state == "vigente" }.sortedByDescending { it.reported }
    LazyColumn(Modifier.fillMaxSize().testTag("obstacles-list"), contentPadding=PaddingValues(20.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {
            Text("Estado de las vías", style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.Bold)
            Text("Reportes de los equipos en terreno",color=MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick=report,enabled=state.connected && !state.busy, modifier=Modifier.fillMaxWidth().padding(top=16.dp)) { Text("Reportar obstáculo") }
            Row(verticalAlignment=Alignment.CenterVertically) { Switch(checked=showCleared,onCheckedChange={ showCleared=it }); Text("Incluir despejados",modifier=Modifier.padding(start=12.dp)) }
        }
        if(obstacles.isEmpty()) item { EmptyState("No hay obstáculos ${if(showCleared) "reportados" else "vigentes"}","Los reportes nuevos aparecerán aquí y en el mapa.") }
        items(obstacles,key={ it.id }) { o -> Card(modifier=Modifier.testTag("obstacle-${o.id}"),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Badge(stateName(o.state),if(o.state == "vigente") Color(0xFF9B4E00) else Teal)
                Text(o.type.name,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                if(o.note.isNotBlank()) Text(o.note)
                Text("Confirmado por ${o.confirmations} equipos",fontWeight=FontWeight.SemiBold)
                Text("${coords(o.point)}\n${clock(o.reported)}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(state.user?.coordinator == true && o.state == "vigente") OutlinedButton(onClick={ confirmation=o },enabled=state.connected && !state.busy) { Text("Marcar despejado") }
            }
        } }
    }
    confirmation?.let { o -> AlertDialog(onDismissRequest={ confirmation=null },title={ Text("¿La vía está despejada?") },text={ Text("Confirma que el obstáculo ${o.type.name.lowercase()} ya no bloquea el paso.") },
        dismissButton={ TextButton(onClick={ confirmation=null }) { Text("Volver") } },confirmButton={ Button(onClick={ confirmation=null; clear(o) }) { Text("Marcar despejado") } }) }
}

@Composable
private fun ReportForm(state: AppState, locate: () -> Unit, cancel: () -> Unit, submit: (Ref,Point,String) -> Unit) {
    var typeId by rememberSaveable { mutableStateOf<String?>(null) }
    var lat by rememberSaveable { mutableStateOf("") }; var lon by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }; var validation by remember { mutableStateOf<String?>(null) }
    val types=state.snapshot?.obstacleTypes.orEmpty()
    val latitude=lat.replace(',','.').toDoubleOrNull(); val longitude=lon.replace(',','.').toDoubleOrNull()
    val valid=latitude != null && latitude.isFinite() && latitude in -90.0..90.0 && longitude != null && longitude.isFinite() && longitude in -180.0..180.0
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text("Reportar obstáculo",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
        Text("Indica qué bloquea el paso y dónde está.")
        Text("Tipo de obstáculo",fontWeight=FontWeight.SemiBold)
        types.forEach { type -> Row(Modifier.fillMaxWidth().clickable { typeId=type.id },verticalAlignment=Alignment.CenterVertically) {
            RadioButton(typeId == type.id,onClick={ typeId=type.id }); Text(type.name)
        } }
        if(types.isEmpty()) Text("Actualiza la conexión para cargar los tipos de obstáculo.")
        OutlinedButton(onClick={
            val point=state.location?.takeIf { Duration.between(state.locationAt ?: Instant.EPOCH, Instant.now()).seconds < 120 }
            if(point != null) { lat=point.lat.toString(); lon=point.lon.toString() } else locate()
        },modifier=Modifier.fillMaxWidth()) { Text("Usar mi ubicación actual") }
        Text("También puedes escribir las coordenadas del punto exacto.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(lat,{ lat=it },label={ Text("Latitud (-90 a 90)") },singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Text),modifier=Modifier.fillMaxWidth().testTag("report-lat"),isError=lat.isNotBlank() && (latitude == null || latitude !in -90.0..90.0))
        OutlinedTextField(lon,{ lon=it },label={ Text("Longitud (-180 a 180)") },singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Text),modifier=Modifier.fillMaxWidth().testTag("report-lon"),isError=lon.isNotBlank() && (longitude == null || longitude !in -180.0..180.0))
        OutlinedTextField(note,{ if(it.length <= 1000) note=it },label={ Text("Nota (opcional)") },minLines=3,modifier=Modifier.fillMaxWidth().testTag("report-note"),supportingText={ Text("${note.length}/1000") })
        validation?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Button(onClick={
            val type=types.find { it.id == typeId }
            if(type == null || !valid) validation="Elige un tipo y escribe coordenadas válidas."
            else submit(type,Point(latitude!!,longitude!!),note)
        },enabled=state.connected && !state.busy,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text(if(state.busy) "Enviando…" else "Enviar reporte") }
        TextButton(onClick=cancel,enabled=!state.busy) { Text("Volver sin enviar") }
    }
}

@Composable
private fun MapScreen(state: AppState, now: Instant, select: (Request) -> Unit, locate: () -> Unit, report: () -> Unit) {
    var requests by rememberSaveable { mutableStateOf(true) }; var teams by rememberSaveable { mutableStateOf(true) }; var obstacles by rememberSaveable { mutableStateOf(true) }
    var nearby by rememberSaveable { mutableStateOf(false) }
    val point=origin(state,now)
    val activeTeams=state.snapshot?.teams.orEmpty().filter { Duration.between(it.reported,now).seconds < 600 && (!nearby || (point != null && distanceKm(point,it.point) <= 10)) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal=20.dp,vertical=8.dp)) {
            Text("Mapa de operación",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(requests,{ requests=!requests },label={ Text("Personas") })
                FilterChip(teams,{ teams=!teams },label={ Text("Equipos") })
                FilterChip(obstacles,{ obstacles=!obstacles },label={ Text("Vías") })
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(nearby,{ nearby=it },enabled=point != null)
                Text("Equipos a menos de 10 km",style=MaterialTheme.typography.bodySmall)
            }
        }
        OperationMap(state.snapshot?.requests.orEmpty().takeIf { requests }.orEmpty(), activeTeams.takeIf { teams }.orEmpty(),
            state.snapshot?.obstacles.orEmpty().takeIf { obstacles }.orEmpty(), point, Modifier.weight(1f).fillMaxWidth(), select)
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick=locate) { Text("Mi ubicación") }
            Button(onClick=report,enabled=state.connected && !state.busy) { Text("Reportar vía") }
        }
    }
}

@Composable
private fun TeamScreen(state: AppState, now: Instant, base: String, locate: () -> Unit, logout: () -> Unit) {
    val user=state.user ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Text("Mi equipo",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
        Text(user.team?.name ?: "Sin equipo asignado",style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
        Fact("Usuario",user.name); Fact("Rol",stateName(user.role))
        HorizontalDivider(); Text("Ubicación del equipo",style=MaterialTheme.typography.titleLarge)
        Text(state.location?.let { coords(it) } ?: "Sin ubicación del dispositivo")
        Text(elapsed(state.locationAt,now),style=MaterialTheme.typography.bodySmall)
        Button(onClick=locate) { Text("Activar o actualizar ubicación") }
        Text("Se comparte cada 2 minutos con la app abierta y al cambiar el estado de una solicitud. No se comparte en segundo plano.",style=MaterialTheme.typography.bodySmall)
        HorizontalDivider(); Text("Equipos activos",style=MaterialTheme.typography.titleLarge)
        val teams=state.snapshot?.teams.orEmpty().filter { Duration.between(it.reported,now).seconds < 600 }
        if(teams.isEmpty()) Text("No hay equipos con ubicación reciente.")
        teams.forEach { team -> Fact(team.ref.name,origin(state,now)?.let { "${number(distanceKm(it,team.point))} km" } ?: coords(team.point)) }
        HorizontalDivider(); Text("Servidor",fontWeight=FontWeight.Bold); Text(base,style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick=logout,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) { Text("Cerrar sesión") }
    }
}
@Composable
private fun AdminProfile(state: AppState, base: String, logout: () -> Unit) {
    Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
        Text("Cuenta de administración",style=MaterialTheme.typography.headlineMedium)
        Text("${state.user?.name}\nLa operación de campo requiere un usuario rescatista o coordinador. La carga de solicitudes y los catálogos se administran desde la API.")
        Text("Documentación: ${base.removeSuffix("/api/v1")}/docs")
        Button(onClick=logout,enabled=!state.busy) { Text("Cambiar de cuenta") }
    }
}
@Composable private fun EmptyState(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(vertical=32.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Text(description,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,modifier=Modifier.weight(1f),color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,modifier=Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
    }
}
@Composable private fun ScoreRow(label: String, points: Double, max: Int) {
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Fact(label,"${number(points)} / $max")
        LinearProgressIndicator(progress={ if(max > 0) (points/max).toFloat().coerceIn(0f,1f) else 0f },modifier=Modifier.fillMaxWidth())
    }
}
@Composable private fun Badge(text: String, color: Color) {
    Surface(color=color,contentColor=Color.White,shape=RoundedCornerShape(6.dp)) {
        Text(text,modifier=Modifier.padding(horizontal=9.dp,vertical=4.dp),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold)
    }
}
private fun urgencyColor(urgency: String) = when(urgency) {
    "critica" -> Critical; "alta" -> Color(0xFF9B4E00); "media" -> Color(0xFF325F89); else -> Teal
}
