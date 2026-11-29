# Zentemi Android

Aplicación educativa offline-first para aprender Yhụmụ. El cliente Android usa Kotlin, Jetpack Compose y SQLite; la integración Firebase es opcional y se activa al añadir la configuración del proyecto.

## Abrir y ejecutar

1. Abre esta carpeta en Android Studio.
2. Sincroniza Gradle.
3. Ejecuta la configuración `app` en un dispositivo o emulador Android 26 o posterior.

La app conserva el acceso local y el contenido educativo sin conexión. Para respaldo entre dispositivos, sigue [docs/FIREBASE_SETUP.md](docs/FIREBASE_SETUP.md). No añadas llaves de servicio al cliente Android.

## Estado de la integración

- SQLite sigue siendo la base local. La v5 añadió tablas de respaldo, la v6 persistió pronunciaciones y la v7 conserva la zona horaria del perfil; las migraciones son aditivas.
- La cola offline y WorkManager guardan en Firestore el formato `users/{uid}/data/progress` del proyecto Zentemi. El cliente usa Firebase Authentication y Firestore Rules; no requiere Cloud Functions ni plan Blaze.
- La descarga y combinación de progreso está implementada en cliente, pero necesita configurarse y validarse con un proyecto y dos dispositivos antes de considerarse recuperación comprobada.
- La eliminación de una cuenta vinculada borra sus documentos Firestore propios y después Firebase Authentication y SQLite; falta probar fallos parciales en emulador.
- La configuración del proyecto Firebase `zentemi-7e1dc` se toma del ZIP y queda ignorada por Git. Las reglas Firestore se deben desplegar para activar el acceso con mínimo privilegio.
- Esta variante gratuita no tiene validación autoritativa de recompensas: un cliente modificado puede alterar su JSON de progreso. Rules protegen la separación de cuentas y la forma externa del documento, no verifican respuestas de lecciones.
- Después de adaptar el cliente a Firestore directo, `:app:testDebugUnitTest` pasó (12 pruebas) y `:app:assembleDebug` generó el APK. Las reglas aún no se han publicado ni probado en Emulator Suite porque no hay npm ni Firebase CLI.

## Documentación

- [Arquitectura](docs/ARQUITECTURA.md)
- [Configuración Firebase](docs/FIREBASE_SETUP.md)
- [Modelo de datos](docs/MODELO_DE_DATOS.md)
- [Sincronización](docs/SINCRONIZACION.md)
- [Seguridad y privacidad](docs/SEGURIDAD.md)
- [Pruebas y evidencia](docs/PRUEBAS.md)
- [Actividad académica Etapa 3](docs/ETAPA_3_DESARROLLO.md)
