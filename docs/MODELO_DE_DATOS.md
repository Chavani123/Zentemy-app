# Modelo de datos

## SQLite (local, por usuario)

| Tabla | Uso |
| --- | --- |
| `users` | Cuenta local, hashes de contraseña y recuperación; nunca se suben hashes. |
| `sessions` | Sesión local; almacena SHA-256 del token aleatorio. |
| `user_progress` | Puntos, monedas, rachas, actividad diaria, juegos, pronunciaciones y contadores. |
| `lesson_progress`, `lesson_attempts`, `skipped_lessons`, `skipped_sections` | Resultados, conteo de intentos y desbloqueos de lecciones. |
| `learned_words`, `completed_stories`, `badges` | Progreso educativo. `completed_stories` se agregó en v5; la v4 no tenía una tabla que guardara los IDs de historias terminadas. |
| `owned_skins`, `completed_game_sections` | Skins y juegos terminados. |
| `account_links` | Relación entre ID local y Firebase UID. No contiene credenciales. |
| `pending_sync_events` | Outbox idempotente, payload JSON, intentos y error reciente. |
| `sync_metadata` | Última sincronización correcta y error visible. |
| `security_events` | Bitácora local acotada. No registra contraseñas. |

La migración v4→v5 crea las tablas de historias y sincronización con `CREATE TABLE IF NOT EXISTS`; conserva filas anteriores. La v5→v6 agrega `spoken_words`; como el contador no existía en SQLite, recupera el mínimo conocido de 10 o 50 a partir de las insignias `speak_10` y `speak_50`. La v6→v7 agrega `time_zone_id` y la inicializa con la zona del dispositivo durante la actualización. Las migraciones no eliminan ni migran contraseñas locales.

## Firestore (plan gratuito, con Firestore Rules)

- `users/{uid}/data/progress`: documento JSON compatible con el formato del proyecto Firebase del equipo; incluye `schema` y `updatedAt`.
- `users/{uid}/syncEvents/{eventId}`: recibo inmutable de idempotencia con el tipo y fecha del evento.
- `users/{uid}/dailyCompletions/{yyyy-MM-dd}`: marcador transaccional para contar una vez el reto diario entre dispositivos.

El JSON conserva nombre mostrado, avatar, puntos, monedas, rachas, zona horaria, actividad diaria, juegos, lecciones, intentos, palabras aprendidas, historias, insignias, skins y secciones completadas. El UID lo proporciona Firebase Authentication y Rules limita el acceso a los documentos bajo ese UID.

Como no se usa Cloud Functions, Firestore Rules no puede validar que las respuestas educativas generen legítimamente los puntos declarados dentro del JSON. El plan gratuito cubre la sincronización y separación entre cuentas, pero no una autoridad anti-trampas del servidor.
