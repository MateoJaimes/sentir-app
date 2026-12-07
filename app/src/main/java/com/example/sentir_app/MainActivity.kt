package com.example.sentir_app

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.sentir_app.domain.Point
import com.example.sentir_app.ui.SentirApp
import com.example.sentir_app.ui.theme.SentirappTheme
import kotlinx.coroutines.launch
import java.time.Instant

class MainActivity : ComponentActivity() {
    private lateinit var model: SentirViewModel
    private lateinit var locations: LocationManager
    private lateinit var connectivity: ConnectivityManager
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { runOnUiThread { model.refresh() } }
        override fun onLost(network: Network) { runOnUiThread { model.networkLost(); model.refresh() } }
    }
    private val listener = LocationListener { acceptLocation(it) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(hasLocation()) startLocation() else model.locationUnavailable("Ubicación desactivada. Puedes consultar solicitudes y escribir las coordenadas de un reporte.")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = ViewModelProvider(this)[SentirViewModel::class.java]
        locations = getSystemService(LocationManager::class.java)
        connectivity = getSystemService(ConnectivityManager::class.java)
        setContent { SentirappTheme { SentirApp(model, ::requestLocation) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.foregroundLoop() } }
    }
    override fun onStart() {
        super.onStart()
        connectivity.registerDefaultNetworkCallback(networkCallback)
        if(connectivity.activeNetwork == null) model.networkLost()
        if(hasLocation()) startLocation()
    }
    override fun onStop() {
        connectivity.unregisterNetworkCallback(networkCallback)
        locations.removeUpdates(listener)
        super.onStop()
    }
    private fun hasLocation() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun requestLocation() {
        if(hasLocation()) startLocation() else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    private fun acceptLocation(location: Location) {
        if((System.currentTimeMillis() - location.time) in 0..120000) {
            model.location(Point(location.latitude, location.longitude), Instant.ofEpochMilli(location.time))
            model.reportLocation()
        }
    }
    @Suppress("MissingPermission")
    private fun startLocation() {
        if(!hasLocation()) return
        try {
            var enabled = false
            for(provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if(locations.isProviderEnabled(provider)) {
                    enabled=true
                    locations.getLastKnownLocation(provider)?.let(::acceptLocation)
                    locations.requestLocationUpdates(provider, 120000L, 0f, listener)
                }
            }
            if(!enabled) model.locationUnavailable("Activa la ubicación del teléfono para compartir la posición de tu equipo.")
        } catch(_: SecurityException) { model.locationUnavailable("No se pudo acceder a la ubicación. Revisa los permisos del teléfono.") }
    }
}
