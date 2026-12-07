package com.example.sentir_app

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sentir_app.data.*
import com.example.sentir_app.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Explicit integration test: uses only uniquely labelled demo fixtures on the configured API. */
@RunWith(AndroidJUnit4::class)
class LiveApiFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val password get() = InstrumentationRegistry.getArguments().getString("demoPassword").orEmpty()
    private val fixtureApiBase get() = InstrumentationRegistry.getArguments().getString("fixtureApiBase").orEmpty()
    private fun requireFixtureServer() {
        assumeTrue("Estas pruebas crean solicitudes como admin y requieren un servidor de fixtures explícito.", fixtureApiBase.isNotBlank() && password.isNotBlank())
    }
    private fun configureFixtureServer() {
        click("Configurar servidor")
        compose.onNodeWithText("Dirección de la API").performTextReplacement(fixtureApiBase)
    }
    private fun waitText(value: String) { compose.waitUntil(45000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(value: String) {
        waitText(value)
        compose.waitUntil(45000) { compose.onAllNodes(hasText(value) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        // Feedback snackbars temporarily cover the bottom of a scrolled detail screen.
        compose.waitUntil(15000) { ViewModelProvider(compose.activity)[SentirViewModel::class.java].state.notice == null }
        compose.waitForIdle()
        val node=compose.onNodeWithText(value)
        runCatching { node.performScrollTo() }
        node.assertIsEnabled()
        node.performClick()
    }
    private fun screenshot(name: String) {
        compose.waitForIdle()
        instrumentation.waitForIdleSync()
        Thread.sleep(300) // Let WebView's render thread present the committed visual frame.
        val dir=File(compose.activity.getExternalFilesDir(null),"evidence").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap -> File(dir,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() }
        instrumentation.uiAutomation.executeShellCommand("mkdir -p /sdcard/Download/SENTIR").close()
        instrumentation.uiAutomation.executeShellCommand("cp ${File(dir,"$name.png").absolutePath} /sdcard/Download/SENTIR/$name.png").use {
            java.io.FileInputStream(it.fileDescriptor).use { input -> input.readBytes() }
        }
    }
    private fun webView(view: View): WebView? {
        if(view is WebView) return view
        if(view is ViewGroup) for(i in 0 until view.childCount) webView(view.getChildAt(i))?.let { return it }
        return null
    }
    @Test fun rescuerFlowWithRealApiAndMap() {
        requireFixtureServer()
        val context=instrumentation.targetContext
        val api=SentirRepository(SessionStore(context,"sentir_test_session"))
        val label="Verificación Android ${UUID.randomUUID().toString().take(8)}"
        try {
            val rescuer=api.login(fixtureApiBase,"rescatista1",password)
            val initial=api.snapshot()
            api.login(fixtureApiBase,"admin",password)
            val types=api.call("GET","/catalogos/tipos-emergencia").getJSONArray("valores")
            val fixture=Json.request(api.call("POST","/solicitudes",JSONObject()
                .put("tipoEmergencia",types.getJSONObject(0).getString("id"))
                .put("descripcion","Prueba de integración móvil; no corresponde a una emergencia real.")
                .put("ubicacion",Json.point(Point(8.238,-73.357)).put("referencia",label))
                .put("numeroPersonas",2).put("ninos",0).put("adultosMayores",1)
                .put("movilidadReducida",false).put("urgencia","alta").put("equipoId",rescuer.team!!.id)))
            compose.runOnIdle { ViewModelProvider(compose.activity)[SentirViewModel::class.java].logout() }
            waitText("Inicia tu turno")
            configureFixtureServer()
            compose.onNodeWithTag("login-user").performTextInput("rescatista1")
            compose.onNodeWithTag("login-password").performTextInput(password)
            click("Iniciar sesión")
            waitText("Solicitudes de ayuda")
            compose.waitUntil(45000) { compose.activity.let { ViewModelProvider(it)[SentirViewModel::class.java].state.snapshot?.requests?.any { r -> r.id == fixture.id } == true } }
            screenshot("solicitudes")
            compose.onNodeWithTag("requests-list").performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
            waitText("Personas que necesitan ayuda")
            screenshot("detalle")
            click("Iniciar atención"); click("Confirmar")
            waitText("Marcar como atendida")
            click("Marcar como atendida"); click("Confirmar")
            waitText("Esta solicitud está cerrada.")
            compose.onNodeWithText("‹ Volver").performClick()
            compose.onNodeWithText("Mapa").performClick()
            val mapReady=AtomicReference(false)
            compose.waitUntil(30000) {
                instrumentation.runOnMainSync { webView(compose.activity.window.decorView)?.evaluateJavascript("Boolean(window.L && window.renderData && document.querySelector('.leaflet-tile-loaded'))") { mapReady.set(it == "true") } }
                mapReady.get()
            }
            screenshot("mapa")
            click("Reportar vía")
            waitText("Tipo de obstáculo")
            compose.onNodeWithText(initial.obstacleTypes.first().name).performClick()
            compose.onNodeWithTag("report-lat").performScrollTo().performTextInput("8.271")
            compose.onNodeWithTag("report-lon").performScrollTo().performTextInput("-73.389")
            compose.onNodeWithTag("report-note").performScrollTo().performTextInput(label)
            click("Enviar reporte")
            waitText("Estado de las vías")
            screenshot("vias")
            api.login(fixtureApiBase,"coordinador",password)
            val obstacle=api.snapshot().obstacles.first { it.note == label }
            assertEquals("vigente",obstacle.state)
            assertEquals("despejado",api.clearObstacle(obstacle.id).state)
            assertEquals("atendida",api.detail(fixture.id).state)
            // A corrupted access token must rotate the refresh token and recover the profile.
            val store=SessionStore(context,"sentir_test_session")
            val session=store.load()!!
            store.save(session.copy(access="expired-access-token"))
            val recovered=SentirRepository(store)
            assertEquals("coordinador",recovered.profile().role)
            assertNotEquals(session.refresh,recovered.session!!.refresh)
            recovered.logout()
        } catch(error: Throwable) { screenshot("fallo"); throw error }
        finally { api.logout() }
    }

    @Test fun coordinatorAssignsCancelsAndClears() {
        requireFixtureServer()
        val api=SentirRepository(SessionStore(instrumentation.targetContext,"sentir_coordinator_test"))
        val label="Verificación Android ${UUID.randomUUID().toString().take(8)}"
        try {
            api.login(fixtureApiBase,"admin",password)
            val type=api.call("GET","/catalogos/tipos-emergencia").getJSONArray("valores").getJSONObject(0).getString("id")
            val fixture=Json.request(api.call("POST","/solicitudes",JSONObject().put("tipoEmergencia",type)
                .put("descripcion","Prueba de integración móvil; no corresponde a una emergencia real.")
                .put("ubicacion",Json.point(Point(8.239,-73.359)).put("referencia",label))
                .put("numeroPersonas",1).put("ninos",0).put("adultosMayores",0).put("movilidadReducida",false).put("urgencia","media")))
            api.login(fixtureApiBase,"coordinador",password)
            val obstacleType=api.snapshot().obstacleTypes.first()
            val obstacle=api.report(JSONObject().put("idReporte",UUID.randomUUID().toString()).put("tipo",obstacleType.id)
                .put("ubicacion",Json.point(Point(8.281,-73.399))).put("nota",label))
            compose.runOnIdle { ViewModelProvider(compose.activity)[SentirViewModel::class.java].logout() }
            waitText("Inicia tu turno")
            configureFixtureServer()
            compose.onNodeWithTag("login-user").performTextInput("coordinador")
            compose.onNodeWithTag("login-password").performTextInput(password)
            click("Iniciar sesión")
            waitText("Solicitudes de ayuda")
            compose.waitUntil(45000) { ViewModelProvider(compose.activity)[SentirViewModel::class.java].state.snapshot?.requests?.any { it.id == fixture.id } == true }
            compose.onNodeWithTag("requests-list").performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
            click("Asignar equipo")
            waitText("Elige un equipo activo o tu propio equipo.")
            compose.onAllNodesWithText("Puesto de Mando").onLast().performClick()
            click("Confirmar")
            click("Cancelar solicitud")
            click("Confirmar")
            waitText("Esta solicitud está cerrada.")
            assertEquals("cancelada",api.detail(fixture.id).state)
            compose.onNodeWithText("‹ Volver").performClick()
            compose.onNodeWithText("Vías").performClick()
            waitText("Estado de las vías")
            compose.onNodeWithTag("obstacles-list").performScrollToNode(hasTestTag("obstacle-${obstacle.id}"))
            compose.onNode(hasText("Marcar despejado") and hasAnyAncestor(hasTestTag("obstacle-${obstacle.id}"))).performClick()
            compose.onAllNodesWithText("Marcar despejado").onLast().performClick()
            compose.waitUntil(45000) { ViewModelProvider(compose.activity)[SentirViewModel::class.java].state.snapshot?.obstacles?.find { it.id == obstacle.id }?.state == "despejado" }
            screenshot("coordinador-vias")
        } catch(error: Throwable) { screenshot("fallo-coordinador"); throw error }
        finally { api.logout() }
    }
}
