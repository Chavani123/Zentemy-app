# Sincronización SQLite–Firebase

## Implementado en el cliente

1. SQLite guarda el progreso de inmediato.
2. Cuando la cuenta local tiene una relación Firebase, `ProgressRepository.save` calcula un delta y lo inserta en `pending_sync_events` dentro de la misma transacción que persiste el progreso.
3. `ProgressSyncWorker` requiere red conectada, procesa lotes de hasta 10, usa trabajo único por usuario y reintento exponencial.
4. Solo se eliminan eventos locales después de que Firestore confirme la transacción. Ante error se retienen payload e ID, aumenta el intento y se guarda un mensaje acotado.
5. Cada evento actualiza `users/{uid}/data/progress` y crea `users/{uid}/syncEvents/{eventId}` dentro de una transacción; el mismo ID no se vuelve a aplicar.
6. Un fallo de autenticación o validación se muestra en Perfil sin repetir el evento indefinidamente; desde ahí se puede reintentar o volver a iniciar sesión con la cuenta adulta vinculada. Los errores transitorios conservan el backoff exponencial.

## Reglas de combinación diseñadas

- Palabras, historias, insignias, skins y secciones completadas: unión idempotente.
- Intentos de lección: unión de IDs intentados y máximo de `lessonAttemptCounts` por lección, para conservar el número al restaurar en otro dispositivo.
- `dailyCount` es acumulado de por vida; se combina con máximo durante restauraciones. `dailyCompletions/{día}` y transacciones impiden contar más de una vez por usuario/día aunque dos dispositivos sin conexión envíen eventos distintos.
- Lecciones: máximo de estrellas por ID; completar una lección quita su ID de omitidas.
- Puntos/monedas/contadores: delta aplicado dentro de una transacción, una vez por recibo; no reemplazo por snapshot.
- Avatar y nombre: valor del último evento aceptado (requiere agregar una política de orden de perfil antes de producción).
- Racha actual: se asocia al día de actividad más reciente; eventos atrasados no la reducen ni la inflan. Mejor racha: máximo de los valores locales/remotos.
- La zona horaria IANA se guarda en SQLite y se sincroniza como parte del perfil de progreso. Las fechas diarias se calculan usando esa zona fija del perfil, no el ajuste momentáneo del dispositivo; al restaurar progreso remoto en un dispositivo vacío, se adopta la zona remota.
- Vinculación/restauración en Perfil descarga el estado remoto, une conjuntos y toma máximos de contadores antes de guardar un único snapshot combinado con ID idempotente. No suma de nuevo el delta de los mismos puntos que ya estaban en el snapshot. Si dos dispositivos acumularon puntos distintos sin haber sincronizado, el máximo evita perder progreso pero no puede decidir si esos puntos son aditivos; el conflicto exige una política de producto antes de producción.
- Reinicio local conserva la relación de cuenta y agrega un evento `progress_reset` después de los pendientes previos, con marca temporal ordenada. El servidor aplica el reinicio como evento idempotente.

## Pendiente de cierre

El flujo cliente está implementado para Firestore en Spark, pero no se ha probado contra Firebase ni entre dispositivos. Falta desplegar `firestore.rules` y ejecutar Emulator Suite, una prueba offline/online y una restauración física en otro dispositivo. Las Rules no validan autoritativamente los puntos que declara un cliente modificado.
