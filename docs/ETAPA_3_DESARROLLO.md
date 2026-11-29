# Etapa 3 — Desarrollo y evidencia académica

## Componentes implementados en código

- **Cliente:** Android Kotlin, Jetpack Compose, SQLite local, cola transaccional de eventos, WorkManager y Firebase Authentication.
- **Backend sin costo de Functions:** Cloud Firestore y Security Rules validan UID, email verificado, rutas, campos y recibos idempotentes. No hay un servidor con Admin SDK en la variante Spark.
- **Interconectividad:** FirebaseSyncClient lee/escribe el documento de progreso y los recibos en transacciones.
- **Infraestructura:** proyecto Firebase del ZIP fijado en `.firebaserc`; reglas y emuladores Firestore configurados.
- **Pruebas:** 12 pruebas Android y ensamblado debug pasan. Las pruebas de reglas/emulador están escritas, pero pendientes de Firebase CLI.

## Estado de criterios de rúbrica

No se asignan porcentajes de cumplimiento sin evidencia ejecutada. La evidencia acredita el cliente, la compilación y pruebas locales, pero no el despliegue de Rules ni recuperación entre dispositivos. El plan Spark tampoco aporta validación autoritativa de recompensas.

| Criterio | Evidencia actual | Pendiente |
|---|---|---|
| Componentes (10) | Kotlin/SQLite, Worker y reglas Firestore | Desplegar Rules y probar emulador |
| Interconectividad (50) | Auth, Firestore transaccional y worker implementados | Desplegar Rules; probar offline/reintentos y dos dispositivos |
| Documentación (10) | README y documentos técnicos de esta carpeta | Completar tras resultados de pruebas y configuración real |
| Ataques (15) | Riesgos y superficies descritos en `SEGURIDAD.md` | Revisión de amenazas con equipo responsable |
| Protección (15) | Auth, reglas privadas e idempotencia | Pruebas negativas y revisión legal; no hay anti-cheat autoritativo en Spark |

## Minutas

No se encontraron minutas que acrediten reuniones. Usa los formatos en `docs/minutas/`; no se debe registrar una reunión como realizada hasta que el equipo la lleve a cabo.

## Referencias

- OWASP MASVS/MASTG: https://mas.owasp.org/MASVS/
- OWASP API Security Top 10 2023: https://api-security.owasp.org/editions/2023/en/0x11-t10/
- NIST Cybersecurity Framework 2.0: https://www.nist.gov/cyberframework
- LFPDPPP (texto oficial): https://www.diputados.gob.mx/LeyesBiblio/pdf/LFPDPPP.pdf
