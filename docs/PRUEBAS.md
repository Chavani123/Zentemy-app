# Pruebas y evidencia

## Ejecutado en este entorno

| Comprobación | Resultado | Evidencia |
|---|---|---|
| Auditoría de paquete, versiones Gradle/Kotlin, manifest, esquema SQLite, autenticación y recursos | Completada por inspección del código | `docs/ARQUITECTURA.md`; se verificó paquete `mx.zentemi.yuhmu`, SQLite previo v4, 491 palabras y 283 audios locales |
| Compilación Android debug | Correcta | `:app:compileDebugKotlin`, Gradle 8.9 y JDK 21 local |
| Pruebas unitarias de progreso/restauración | 7 ejecutadas, 0 fallos; incluye intentos, zona local, rachas y aplicación del delta Firestore | `app/build/test-results/testDebugUnitTest/TEST-mx.zentemi.yuhmu.data.ProgressSyncEventTest.xml` |
| Guardado, cola local y recuperación | 3 ejecutadas, 0 fallos. Verifica el guardado en SQLite, la cola de respaldo y que restaurar dos veces el mismo UID reutiliza el perfil sin subir otra vez los datos descargados. | `app/build/test-results/testDebugUnitTest/TEST-mx.zentemi.yuhmu.data.ProgressRepositoryPersistenceTest.xml` (Robolectric) |
| Migraciones SQLite v4/v5/v6→v7 | 3 ejecutadas, 0 fallos; fixtures conservan contadores y verifican la inferencia limitada de pronunciaciones y la zona del dispositivo | `app/build/test-results/testDebugUnitTest/TEST-mx.zentemi.yuhmu.data.db.YuhmuDatabaseMigrationTest.xml` (Robolectric) |
| Ensamblado APK debug | Correcto | `:app:assembleDebug`; artefacto `app/build/outputs/apk/debug/app-debug.apk` |
| Ensamblado APK de distribución | Correcto, sin firma de distribución | `:app:assembleRelease`; artefacto `app/build/outputs/apk/release/app-release-unsigned.apk` |
| Pruebas de integración de Firebase | Pendientes | No hay npm ni Firebase CLI en este entorno |
| Sintaxis del test Firestore | Correcta | `node --check firebase-tests/rules.test.mjs` |
| Pruebas de reglas Firestore | 4 casos preparados, pendientes de Emulator Suite | `firebase-tests/rules.test.mjs` |
| Emulator Suite / despliegue de reglas | No ejecutados | Firebase CLI no está instalado; `google-services.json` sí apunta al proyecto `zentemi-7e1dc` |
| Migración sobre base de datos real de un dispositivo | No ejecutada | No hay dispositivo Android disponible (`adb` no instalado); cobertura Robolectric usa fixtures v4/v5/v6 pequeños |

## Ejecutar localmente

```powershell
$env:JAVA_HOME='C:\Users\violi\.jdks\jbr-21.0.11'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

En Android Studio ejecuta `:app:testDebugUnitTest` y `:app:assembleDebug`. Para las reglas, instala Firebase CLI y sus dependencias con `npm install --prefix firebase-tests`; ejecuta `firebase emulators:exec --only firestore --project demo-zentemi "npm --prefix firebase-tests test"`.

## Cobertura pendiente antes de producción

- Migración con fixture amplio de usuario con skins, rachas, insignias e historias; los fixtures actuales verifican puntos, monedas, lección, palabra, actualización v5 y la inferencia limitada del contador de pronunciaciones. La prueba de repositorio verifica historias e intentos repetidos.
- Registro/verificación, inicio, cierre y recuperación Firebase; expiración, credenciales incorrectas y cambios de red.
- Cola offline, reintentos, cierre de proceso, acuse idempotente y duplicación de eventos.
- Restauración en dispositivo B y conflicto con avance local y remoto divergente.
- Reglas contra usuario A/B y solicitudes no autenticadas.
- App Check debug y Play Integrity release.
- Eliminación coordinada de cuenta Auth, datos remotos y datos locales, incluyendo cierre forzado entre cada etapa.

No se atribuye éxito a las pruebas aún no ejecutadas.
