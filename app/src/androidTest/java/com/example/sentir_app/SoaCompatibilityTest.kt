package com.example.sentir_app

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sentir_app.data.*
import com.example.sentir_app.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class SoaCompatibilityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun upgradeReplacesOldEndpointAndDiscardsOnlyItsSession() {
        val name="upgrade-${UUID.randomUUID()}"
        val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        prefs.edit().putString("base","https://sentir-api.vercel.app/api/v1").putString("session","obsolete-token").commit()
        val migrated=SessionStore(context,name)
        assertEquals(SessionStore.DEFAULT_BASE,migrated.baseUrl)
        assertFalse(prefs.contains("session"))
        assertNull(migrated.load())

        val session=Session("access","refresh",User("r","Rescatista","rescatista",Ref("alfa","Alfa")))
        migrated.save(session)
        assertEquals(session,SessionStore(context,name).load())
        migrated.baseUrl="https://mi-servidor.example/api/v1"
        assertNull(migrated.load())
        migrated.save(session)
        val custom=SessionStore(context,name)
        assertEquals("https://mi-servidor.example/api/v1",custom.baseUrl)
        assertEquals(session,custom.load())
        prefs.edit().clear().commit()
    }

    @Test fun unavailableServiceAllowsManualRetryWithSameUuidAndRenewsExpiredToken() {
        val server=ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))
        server.soTimeout=10000
        val received=mutableListOf<Triple<String,String,String>>()
        val responses=listOf(
            503 to """{"codigo":"SERVICIO_NO_DISPONIBLE","mensaje":"Fallo temporal"}""",
            401 to """{"codigo":"TOKEN_VENCIDO","mensaje":"Token vencido"}""",
            200 to """{"tokenAcceso":"access-new","tokenRenovacion":"refresh-new","expiraEn":43200}""",
            200 to """{"estado":"en_curso"}"""
        )
        val worker=Executors.newSingleThreadExecutor()
        val task=worker.submit {
            responses.forEach { (status,body) -> server.accept().use { socket ->
                socket.soTimeout=5000
                val reader=socket.getInputStream().bufferedReader(Charsets.UTF_8)
                val path=reader.readLine().split(' ')[1]
                val headers=mutableMapOf<String,String>()
                while(true) {
                    val line=reader.readLine() ?: break
                    if(line.isEmpty()) break
                    headers[line.substringBefore(':').lowercase()]=line.substringAfter(':').trim()
                }
                val content=CharArray(headers["content-length"]?.toInt() ?: 0)
                var offset=0
                while(offset < content.size) {
                    val read=reader.read(content,offset,content.size-offset)
                    check(read > 0); offset+=read
                }
                received.add(Triple(path,headers["authorization"].orEmpty(),String(content)))
                val bytes=body.toByteArray(Charsets.UTF_8)
                socket.getOutputStream().apply {
                    write("HTTP/1.1 $status Result\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes); flush()
                }
            } }
        }
        val storeName="retry-${UUID.randomUUID()}"
        val store=SessionStore(context,storeName)
        store.baseUrl="http://127.0.0.1:${server.localPort}/api/v1"
        store.save(Session("access-old","refresh-old",User("r","Rescatista","rescatista",null)))
        val api=SentirRepository(store)
        val uuid=UUID.randomUUID().toString()
        val body=JSONObject().put("idCambio",uuid).put("estado","en_curso").put("fechaDispositivo","2026-12-07T12:00:00Z")
        try {
            try { api.call("POST","/solicitudes/fixture/estado",body); fail("Debe devolver el 503 al usuario") }
            catch(error: ApiException) {
                assertTrue(error.serviceUnavailable)
                assertTrue(error.userMessage!!.contains("Intenta de nuevo"))
                assertNotNull(api.session)
            }
            assertEquals("en_curso",api.call("POST","/solicitudes/fixture/estado",body).getString("estado"))
            task.get(10,TimeUnit.SECONDS)
            assertEquals(4,received.size)
            assertEquals("/api/v1/auth/renovar",received[2].first)
            assertEquals("refresh-old",JSONObject(received[2].third).getString("tokenRenovacion"))
            assertEquals(listOf(uuid,uuid,uuid),listOf(0,1,3).map { JSONObject(received[it].third).getString("idCambio") })
            assertEquals(received[0].third,received[3].third)
            assertEquals("Bearer access-new",received[3].second)
            assertEquals("refresh-new",SessionStore(context,storeName).load()!!.refresh)
            api.clearSession()
        } finally { server.close(); worker.shutdownNow(); store.clear() }
    }

    @Test fun soaAccountsAndAndroidScreensUseNewApiWithoutChangingRequests() {
        val password=InstrumentationRegistry.getArguments().getString("demoPassword").orEmpty()
        assumeTrue("Proporciona demoPassword para validar las cuentas de SOA.",password.isNotBlank())
        val store=SessionStore(context,"soa-live-${UUID.randomUUID()}")
        val api=SentirRepository(store)
        for(username in listOf("coordinador","rescatista1","rescatista2","rescatista3")) {
            try {
                val user=api.login(SessionStore.DEFAULT_BASE,username,password)
                assertEquals(if(username == "coordinador") "coordinador" else "rescatista",user.role)
                assertEquals(user.id,api.profile().id)
                val data=api.snapshot()
                data.requests.firstOrNull()?.let { assertEquals(it.id,api.detail(it.id).id) }
            } finally { api.logout() }
        }

        compose.runOnIdle { ViewModelProvider(compose.activity)[SentirViewModel::class.java].logout() }
        waitText("Inicia tu turno")
        compose.onNodeWithTag("login-user").performTextInput("rescatista1")
        compose.onNodeWithTag("login-password").performTextInput(password)
        click("Iniciar sesión")
        waitText("Solicitudes de ayuda")
        compose.waitUntil(60000) { ViewModelProvider(compose.activity)[SentirViewModel::class.java].state.snapshot != null }
        val model=ViewModelProvider(compose.activity)[SentirViewModel::class.java]
        assertEquals(SessionStore.DEFAULT_BASE,model.baseUrl)
        model.state.snapshot!!.requests.firstOrNull()?.let { request ->
            compose.onNodeWithTag("requests-list").performScrollToNode(hasText(request.reference.ifBlank { request.type.name }))
            compose.onNodeWithText(request.reference.ifBlank { request.type.name }).performClick()
            waitText("Personas que necesitan ayuda")
            compose.onNodeWithText("‹ Volver").performClick()
        }
        compose.onNodeWithTag("nav-1").performClick()
        waitText("Mapa de operación")
        val loaded=AtomicBoolean(false)
        compose.waitUntil(30000) {
            instrumentation.runOnMainSync {
                findMap(compose.activity.window.decorView)?.evaluateJavascript("Boolean(window.L && window.renderData && document.querySelector('.leaflet-tile-loaded'))") { loaded.set(it == "true") }
            }
            loaded.get()
        }
        screenshot("soa-mapa")
        compose.onNodeWithTag("nav-2").performClick()
        waitText("Estado de las vías")
        click("Reportar obstáculo")
        waitText("Tipo de obstáculo")
        click("Volver sin enviar")
        compose.onNodeWithTag("nav-3").performClick()
        waitText("Ubicación del equipo")
        click("Cerrar sesión")
        waitText("Inicia tu turno")
    }

    private fun waitText(text: String) { compose.waitUntil(60000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String) {
        waitText(text)
        compose.waitUntil(60000) { compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        val node=compose.onNodeWithText(text)
        runCatching { node.performScrollTo() }
        node.performClick()
    }
    private fun findMap(view: View): WebView? {
        if(view is WebView) return view
        if(view is ViewGroup) for(i in 0 until view.childCount) findMap(view.getChildAt(i))?.let { return it }
        return null
    }
    private fun screenshot(name: String) {
        compose.waitForIdle(); instrumentation.waitForIdleSync(); Thread.sleep(300)
        val file=File(compose.activity.getExternalFilesDir(null),"$name.png")
        instrumentation.uiAutomation.takeScreenshot().let { bitmap -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() }
        instrumentation.uiAutomation.executeShellCommand("cp ${file.absolutePath} /sdcard/Download/$name.png").use {
            java.io.FileInputStream(it.fileDescriptor).use { input -> input.readBytes() }
        }
    }
}
