# Seguridad y privacidad

## Controles presentes

- SQLite usa consultas parametrizadas; contraseñas locales y códigos de recuperación se derivan con PBKDF2; la sesión se cifra con AES-GCM y Android Keystore.
- El inicio local limita intentos fallidos; la cuenta continúa utilizable offline.
- Android desactiva cleartext y backups automáticos. HTTPS es el único transporte permitido.
- Firebase App Check usa proveedor Debug en build debug y Play Integrity en release. El servidor exige App Check y Firebase Auth.
- Firestore Rules permite al cliente acceder solo a `users/{uid}` propio, exige Firebase Auth con correo verificado y restringe rutas, forma externa del documento y recibos inmutables.
- La sincronización Spark usa transacciones Firestore desde Android; no hay Cloud Functions ni validación autoritativa de puntos/monedas.
- Los eventos no incluyen hashes, contraseñas, claves de servicio, ubicación ni datos escolares.

## Riesgos que requieren revisión

- Al estar permitido offline y en el plan Spark, un cliente manipulado puede alterar el progreso antes de sincronizarlo. Firestore Rules protege cuentas ajenas y estructura externa; no comprueba que la actividad educativa se haya contestado de forma legítima. No se afirma anti-cheat completo.
- Las cuentas actuales son locales. La vinculación aún no está desplegada; sus credenciales nunca deben copiarse a Firestore.
- Las nuevas reglas aún no se han desplegado ni probado en Emulator Suite. App Check no es requisito del flujo Firestore directo.
- La eliminación remota/local borra las colecciones que administra la app y después elimina Firebase Authentication; debe probarse con interrupciones de red y cierre forzado.
- Zentemi se dirige a menores. El correo de Firebase debe ser de un padre/tutor/institución; la app no pedirá correo o fecha de nacimiento al niño. El equipo responsable debe validar aviso de privacidad, consentimiento y derechos ARCO con asesoría jurídica.

## Amenazas consideradas

| Amenaza | Medida presente | Límite o comprobación pendiente |
|---|---|---|
| Fuerza bruta a cuenta local | Hash PBKDF2, bloqueo temporal y eventos locales | Firebase Auth debe configurarse y probarse; no hay medición de abuso real |
| Robo de contraseña local | No se exporta el hash; sesión cifrada con Android Keystore | No protege un dispositivo rooteado o comprometido |
| Suplantación / lectura entre usuarios | Rules compara UID autenticado con la ruta | A/B debe probarse en emulador antes de publicar |
| Repetición de solicitud | Recibo `progressEvents/{eventId}` transaccional e idempotente | Falta prueba ejecutada con reintento y concurrencia |
| Manipulación de puntos en cliente | Auth, rutas privadas y recibos idempotentes por evento | El cliente offline controla resultados; no existe validación autoritativa de cada respuesta/juego en el plan Spark |
| Abuso de sincronización | Auth verificado, transacciones y recibos por ID | No hay límites/rate limits de Functions en Spark; falta prueba de carga |
| Interceptación | Firebase usa HTTPS; tráfico cleartext Android deshabilitado | Falta validar configuración y tráfico en build firmado |
| Filtración de datos infantiles | Campos mínimos; no se sube identidad local ni escuela/ubicación | Aviso, consentimiento y retención requieren revisión responsable/legal |
| Eliminación parcial | Reautenticación, eliminación de documentos del UID y estados locales | El flujo Auth + Firestore + SQLite está integrado, pero no probado con fallos de proceso/red |

El respaldo remoto se diseña para recuperar el avance propio, no como ranking competitivo. Los puntos locales no se consideran inviolables ante un cliente alterado.

## Referencias de trabajo

- [OWASP MASVS / MASTG](https://mas.owasp.org/): almacenamiento, autenticación, red y resiliencia.
- [OWASP API Security Top 10 2023](https://api-security.owasp.org/editions/2023/en/0x11-t10/): autorización por objeto, autenticación, propiedades y consumo de recursos.
- [NIST Cybersecurity Framework 2.0](https://www.nist.gov/cyberframework): gobernar, identificar, proteger, detectar, responder y recuperar.
- [Ley Federal de Protección de Datos Personales en Posesión de los Particulares, DOF 20-03-2025](https://www.dof.gob.mx/nota_detalle.php?codigo=5752569&fecha=20/03/2025). El decreto expidió el texto vigente y abrogó la ley publicada en 2010. Esta documentación técnica no sustituye una revisión jurídica del aviso, consentimiento, conservación ni ejercicio de derechos.
