package com.example.sentir_app

import com.example.sentir_app.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PriorityAndPermissionsTest {
    private val now=Instant.parse("2026-12-06T15:00:00Z")
    private val alfa=Ref("alfa","Alfa")
    private fun request(state: String = "asignada", team: Ref? = alfa) = Request("1",Ref("t","Inundación"),"",Point(8.2,-73.3),"",5,2,1,true,"critica",now.minusSeconds(7200),state,team,100,100)
    @Test fun maximumPriorityIs100() { assertEquals(100.0, priority(request(),Weights(),request().point,now).total,0.001) }
    @Test fun noLocationDoesNotInventProximity() { val p=priority(request(),Weights(),null,now); assertEquals(85.0,p.total,0.001); assertNull(p.km) }
    @Test fun waitClampsFutureClockAndOldRequests() {
        assertEquals(0.0,priority(request().copy(created=now.plusSeconds(3600)),Weights(),null,now).wait,0.001)
        assertEquals(20.0,priority(request().copy(created=now.minusSeconds(999999)),Weights(),null,now).wait,0.001)
    }
    @Test fun haversineHandlesKnownDistanceAndAntipodes() {
        assertEquals(111.195,distanceKm(Point(0.0,0.0),Point(0.0,1.0)),0.01)
        assertTrue(distanceKm(Point(0.0,0.0),Point(0.0,180.0)).isFinite())
    }
    @Test fun rescuerCanOnlyProgressOwnTeam() {
        val rescuer=User("r","Rescatista","rescatista",alfa)
        assertEquals(listOf("en_curso","cancelada"),allowedTransitions(rescuer,request()))
        assertTrue(allowedTransitions(rescuer,request(team=Ref("b","Bravo"))).isEmpty())
        assertTrue(allowedTransitions(rescuer,request("sin_asignar",null)).isEmpty())
        assertEquals(listOf("atendida","cancelada"),allowedTransitions(rescuer,request("en_curso")))
        assertTrue(allowedTransitions(rescuer,request("atendida")).isEmpty())
    }
    @Test fun coordinatorAssignsAndCancelsButCannotProgressOtherTeam() {
        val coordinator=User("c","Coordinador","coordinador",Ref("m","Mando"))
        assertEquals(listOf("asignada"),allowedTransitions(coordinator,request("sin_asignar",null)))
        assertEquals(listOf("cancelada"),allowedTransitions(coordinator,request()))
        assertTrue(allowedTransitions(User("a","Admin","administrador",null),request()).isEmpty())
    }
    @Test fun baseUrlNormalizesAndRejectsUnsafeUrls() {
        assertEquals("https://sentir.vercel.app/api/v1",normalizeBaseUrl(" https://sentir.vercel.app/ "))
        assertEquals("http://10.0.2.2:8000/api/v1",normalizeBaseUrl("http://10.0.2.2:8000/api/v1"))
        for(url in listOf("http://example.com","https://user:pass@example.com","https://example.com/docs","file:///x","https://example.com?token=x")) {
            assertThrows(IllegalArgumentException::class.java) { normalizeBaseUrl(url) }
        }
    }
    @Test fun oldDefaultMigratesWhileCustomServersArePreserved() {
        assertTrue(ApiEndpoint.needsMigration(null))
        assertTrue(ApiEndpoint.needsMigration("https://sentir-api.vercel.app/api/v1"))
        assertTrue(ApiEndpoint.needsMigration("https://sentir-api-campus-agro.vercel.app/api/v1/"))
        assertFalse(ApiEndpoint.needsMigration(ApiEndpoint.DEFAULT_BASE))
        assertFalse(ApiEndpoint.needsMigration("https://otra-api.example/api/v1"))
        assertFalse(ApiEndpoint.needsMigration("http://10.0.2.2:8000/api/v1"))
        assertFalse(ApiEndpoint.needsMigration("https://sentir-api.vercel.app.example/api/v1"))
    }
}
