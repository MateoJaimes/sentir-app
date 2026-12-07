# SENTIR para Android

Aplicación Kotlin y Jetpack Compose para equipos de emergencia. Usa la API REST real de SENTIR; no contiene un servidor simulado ni datos de solicitudes incrustados.

## Ejecutar

1. Abrir esta carpeta en Android Studio y sincronizar Gradle. El proyecto usa el SDK 37 y JDK 25 configurados en el proyecto original.
2. Ejecutar `app` en un emulador o teléfono con Android 10 o posterior.
3. Iniciar sesión con una cuenta de demostración de SOA. La API predeterminada es **https://sentir-soa-swart.vercel.app/api/v1**.

Usuarios de prueba proporcionados por SOA: `rescatista1` (Alfa), `rescatista2` (Bravo), `rescatista3` (Charlie) y `coordinador` (Puesto de Mando). La contraseña está en `ACCESO-DEMO.local.txt`, excluido del repositorio; no se incluye en el APK. No se necesita una cuenta de administrador para usar la app.

La versión 1.1 (código 2) se instala sobre la versión anterior. Si conserva la dirección del servidor anterior, la cambia automáticamente a SOA y borra los tokens de esa sesión; pide iniciar sesión con las credenciales nuevas. Las direcciones personalizadas de desarrollo se conservan. Si se cambia manualmente de servidor, se descarta la sesión de ese servidor antes de autenticar.

El APK de demostración se genera en `app/build/outputs/apk/debug/app-debug.apk`. Es un APK firmado para pruebas, instalable directamente. La copia de entrega está en `output/SENTIR.apk`.

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug
```

La dirección se puede cambiar en **Configurar servidor** antes de iniciar sesión. Acepta la URL raíz o la base `/api/v1`. Para una API local desde el emulador usar `http://10.0.2.2:8000`; en un teléfono físico usar una API HTTPS accesible. HTTP solo se permite para localhost y el host de desarrollo del emulador.

## Funcionalidades

- Inicio de sesión, recuperación de sesión cifrada, renovación automática de tokens y cierre de sesión con revocación.
- Solicitudes activas ordenadas por prioridad, filtro de equipo y detalle completo con explicación de cada factor.
- Coordinador: asignación a equipos activos o al propio equipo. Equipo asignado: iniciar atención y marcar atendida. Cancelación según los permisos de la API, con motivo opcional y confirmación antes de enviar.
- Mapa interactivo de solicitudes, equipos activos y obstáculos. Los pines permiten abrir una solicitud; las capas se pueden mostrar u ocultar. Filtro de equipos a menos de 10 km.
- Reportes de obstáculos con catálogo real, coordenadas manuales o GPS y nota. Confirmaciones y despeje por coordinador.
- Consultas cada 30 segundos en primer plano; actualización manual y al recuperar conectividad. Aviso ante solicitudes críticas nuevas.
- Ubicación del equipo cada 2 minutos con la app abierta y al cambiar de estado. La denegación de GPS permite seguir consultando y reportar coordenadas manualmente.
- Indicador de conexión, última actualización y bloqueo de escrituras cuando la API no está disponible. Errores del servidor y conflictos se muestran al usuario; un conflicto vuelve a consultar el estado actual.
- Ante `503 SERVICIO_NO_DISPONIBLE`, indica que el servicio está temporalmente fuera de servicio y ofrece **Reintentar**. No repite escrituras automáticamente; conserva el UUID para un reintento manual. Los límites de conexión y lectura de 12 y 15 segundos permiten el arranque inicial de los servicios (normalmente 1–2 segundos).

## Prioridad

Los pesos y los componentes de urgencia y vulnerabilidad vienen de la API. La app suma:

`total = urgencia × 0.40 + vulnerabilidad × 0.25 + espera × 0.20 + cercanía × 0.15`

La fórmula realmente usa los pesos recibidos, no constantes incrustadas en la interfaz. Escalas de móvil:

- Espera: `minutos / 120 × 100`, limitada a 0–100. Alcanza el máximo a las dos horas; una fecha futura aporta cero espera.
- Cercanía: `(1 - distanciaKm / 10) × 100`, limitada a 0–100. Distancia geodésica Haversine. Usa una posición del dispositivo de menos de dos minutos o la última posición activa del propio equipo. Sin posición aporta cero; la pantalla lo informa.
- Desempate: la solicitud más antigua y después su identificador.

El puntaje es un apoyo; el equipo decide la atención.

## Organización y navegación

```text
MainActivity → SentirApp (Compose) → SentirViewModel → SentirRepository → API HTTPS
                                           │               │
                                  estado en memoria   SessionStore
                                                      Android Keystore

Login → Solicitudes ↔ Detalle y cambio de estado
      → Mapa → Detalle / Reportar obstáculo
      → Vías → Reportar / Despejar (coordinador)
      → Mi equipo → Ubicación / Cerrar sesión
```

`domain/` contiene modelos, prioridad, distancias y permisos sin dependencias Android. `data/` implementa JSON, HTTP y sesión. `ui/` contiene pantallas Compose y el mapa. La Activity gestiona el ciclo de vida, conectividad y permisos de ubicación. `SentirViewModel` conserva el estado al rotar, serializa operaciones y ejecuta la red fuera del hilo principal. El cliente usa `HttpURLConnection` de Android y `org.json`.

Leaflet 1.9.4 se distribuye localmente en `assets/leaflet/`, con su licencia BSD. El mapa consume mosaicos HTTPS de OpenStreetMap y muestra su atribución. No requiere una clave de Google Maps. La integración usa [AndroidView](https://developer.android.com/reference/kotlin/androidx/compose/ui/viewinterop/AndroidView.composable) y las [capas de Leaflet](https://leafletjs.com/examples-v1/quick-start/). No calcula rutas.

## Endpoints consumidos

Todos bajo `/api/v1`, con JSON y `Authorization: Bearer <token>` excepto login y renovación.

| Método | Ruta | Uso |
|---|---|---|
| POST | `/auth/login` | Usuario, contraseña; obtiene sesión y equipo |
| POST | `/auth/renovar` | Rotación de tokens y reintento de la llamada original |
| GET | `/auth/perfil` | Verificación de usuario y permisos actuales |
| POST | `/auth/cerrar-sesion` | Revocación del token de renovación |
| GET | `/solicitudes` | Solicitudes activas, pesos y componentes |
| GET | `/solicitudes/{id}` | Detalle y recuperación después de un conflicto |
| POST | `/solicitudes/{id}/estado` | Cambio con `idCambio`, estado, fecha y equipo o nota si aplica |
| GET | `/equipos/activos` | Equipos con ubicación reportada en los últimos 10 minutos |
| PUT | `/equipos/mi-equipo/ubicacion` | Posición y fecha del dispositivo |
| GET | `/catalogos/tipos-obstaculo` | Tipos disponibles para un reporte |
| GET / POST | `/obstaculos` | Consultar o registrar reportes con `idReporte` |
| POST | `/obstaculos/{id}/despejar` | Despejar una vía como coordinador |

Las pruebas históricas `LiveApiFlowTest` usan `POST /solicitudes` como administrador en un servidor de fixtures explícito. Se omiten salvo que se proporcione `fixtureApiBase`; no se ejecutan contra SOA por defecto. Esa carga no forma parte de la interfaz de campo.

## Datos y seguridad

La sesión se cifra con AES-GCM y una clave de Android Keystore. La contraseña solo existe en el formulario y no se guarda. La copia de seguridad de la app está deshabilitada y se excluye el almacenamiento de sesión de las transferencias entre dispositivos. Al cerrar sesión se borra la sesión local y el estado en memoria, incluso si no se pudo contactar al servidor.

Las solicitudes, los equipos, los obstáculos y los cambios se mantienen únicamente en memoria. Esta versión sigue la ficha final: requiere internet. No implementa almacenamiento de emergencias, cola sin conexión, fotos, mapas descargados, rutas ni notificaciones push. Los identificadores de cambios y reportes permiten repetir manualmente una operación tras una respuesta de red incierta, sin duplicarla, mientras siga abierta la sesión.

## API de SOA

Base única: **https://sentir-soa-swart.vercel.app/api/v1**. Se conserva el contrato JSON v1. La app consume las rutas públicas; los servicios internos los coordina SOA.

Swagger por servicio:

- [Autenticación](https://sentir-soa-swart.vercel.app/docs/autenticacion)
- [Solicitudes](https://sentir-soa-swart.vercel.app/docs/solicitudes)
- [Equipos](https://sentir-soa-swart.vercel.app/docs/equipos)
- [Vías y obstáculos](https://sentir-soa-swart.vercel.app/docs/vias)
- [Catálogos](https://sentir-soa-swart.vercel.app/docs/catalogos)

Login devuelve un token de acceso de 12 horas y uno de renovación de 7 días. El cliente envía `Authorization: Bearer <tokenAcceso>` y renueva/reintenta al recibir un 401. Si la renovación es rechazada, pide iniciar sesión. `idCambio` e `idReporte` siguen siendo UUID generados por la app.

La carpeta vecina `../sentir-api/sentir-api` conserva la implementación anterior para desarrollo; la app 1.1 utiliza SOA por defecto.

## Verificación

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

Las ocho pruebas locales comprueban prioridad, distancias, permisos, URL y migración del servidor predeterminado. `SoaCompatibilityTest` comprueba en Android la migración de preferencias y tokens, un 503 seguido de renovación 401 conservando el cuerpo y UUID, y el acceso con los cuatro usuarios de SOA junto con las pantallas de consulta, mapa y formulario de reporte sin enviar cambios. La contraseña para la prueba en línea se pasa mediante `-Pandroid.testInstrumentationRunnerArguments.demoPassword=...`; sin ella se omite únicamente la prueba en línea. Las pruebas de migración y 503 usan datos locales y un servidor HTTP de prueba.

Las dos pruebas históricas de escritura requieren un backend de fixtures con administrador: proporcionar `-Pandroid.testInstrumentationRunnerArguments.fixtureApiBase=...` y su `demoPassword`. No usar ese modo contra cuentas operativas.

Las 52 pruebas de la implementación anterior del servidor se ejecutan con `python -m pytest -q` desde su carpeta y SQLite de pruebas. No verifican el despliegue de SOA. No definir `TEST_DATABASE_URL` contra una base desplegada: esas pruebas recrean sus tablas.
