# Arquitectura de Zentemi

## Estado verificado

- Android: Kotlin 2.0.21, Jetpack Compose, AGP 8.7.2, Gradle Wrapper 8.9, `compileSdk 35`, Java 17 y `minSdk 26`.
- Identificador: `mx.zentemi.yuhmu`.
- SQLite continúa como base local. El esquema evoluciona mediante `SQLiteOpenHelper`; la versión del código es 7.
- El contenido permanece empaquetado: 491 palabras y 283 audios M4A.
- Authentication, Firestore Rules y WorkManager están incorporados como capa remota opcional. La configuración local apunta a `zentemi-7e1dc`. Sin `app/google-services.json`, la app puede seguir arrancando en modo local.

## Flujo esperado

```mermaid
flowchart LR
  UI[Jetpack Compose] --> VM[ViewModels]
  VM --> SQL[SQLite local]
  SQL --> OUT[Outbox transaccional]
  OUT --> WM[WorkManager: red disponible]
  WM --> AUTH[Firebase Auth verificado]
  AUTH --> FS[(Firestore Rules por UID)]
  FS --> SQL
```

El cliente sincroniza transacciones y recibos idempotentes directamente en Firestore bajo el UID autenticado. Rules exige email verificado, limita rutas y campos, y niega acceso a otras cuentas. El plan Spark no permite validación autoritativa del contenido serializado ni de recompensas: un cliente manipulado puede falsificar su progreso.

## Límite de disponibilidad

La base local y el contenido no dependen de Firebase. El respaldo remoto requiere que el administrador configure el proyecto Firebase y que el tutor vincule una cuenta. La recuperación entre dispositivos no debe anunciarse como disponible hasta completar y probar la descarga remota.
