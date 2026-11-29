# Firebase gratuito para Zentemi

## Proyecto y app Android

- Firebase project elegido: `zentemi-7e1dc`, tomado del ZIP entregado por el equipo.
- La app Android ya está registrada con `mx.zentemi.yuhmu`; su `google-services.json` está en `app/` y Git lo ignora.
- Firestore está creado. Una cuenta en Authentication puede existir antes de que haya un respaldo en Firestore.
- No se necesita cambiar al plan Blaze ni desplegar Cloud Functions. La sincronización usa Firebase Authentication, Firestore, Security Rules, SQLite y WorkManager.

## Preparación en Firebase Console

1. En **Authentication > Sign-in method**, habilita **Correo electrónico/contraseña**.
2. En **Firestore Database > Rules**, publica el contenido de `firestore.rules` desde la consola o despliega solo reglas con Firebase CLI.
3. Mantén el proyecto en Spark. No ejecutes un despliegue de Functions; `firebase.json` no las incluye como objetivo.
4. En Android Studio sincroniza Gradle y ejecuta `app` en un dispositivo/emulador con Internet.
5. En el celular que tiene el progreso, abre **Perfil → Respaldo y recuperación**. Vincula una cuenta adulta con correo verificado o usa **Vincular respaldo con Google**. Espera a que la app indique **Respaldo al día**.
6. En el celular nuevo, elige **Ya tengo una cuenta → Entrar con correo o recuperar progreso**. Usa el acceso vinculado. Si Firebase confirma el respaldo, Zentemi lo guarda en SQLite y abre el perfil directamente.

La sincronización guarda el progreso como JSON en `users/{uid}/data/progress`, compatible con el formato previo del proyecto. Las reglas restringen lectura y escritura al UID verificado, y los recibos de eventos evitan aplicar dos veces el mismo ID.

## Habilitar Google

1. Ejecuta `.\gradlew.bat :app:signingReport` desde la carpeta del proyecto, con el SDK y JDK de Android Studio configurados. Copia el SHA-1 de la variante que vas a instalar. La variante de distribución puede tener una firma diferente.
2. En el mismo proyecto Firebase, abre **Configuración del proyecto → General → Tus apps → mx.zentemi.yuhmu** y agrega el SHA-1.
3. Activa **Google** en **Authentication → Sign-in method**. Si la consola pide un correo de asistencia del proyecto, selecciona el correspondiente al equipo.
4. Descarga el `google-services.json` actualizado de esa misma app Android, reemplaza el de `app/` y vuelve a compilar. El botón se muestra cuando el archivo genera el cliente OAuth web.

El respaldo pertenece al UID de Firebase. Usa la misma cuenta de Google en ambos teléfonos. Si Firebase indica que el correo y Google pertenecen a IDs distintos, usa el método original para recuperar ese respaldo. La app no combina respaldos de IDs diferentes.

## Si no llega el correo

- Confirma que el correo aparezca completo y correcto en **Authentication → Users** del mismo proyecto.
- Revisa el remitente y el enlace de la plantilla **Authentication → Templates → Verificación de correo electrónico**. Si el equipo cambió el dominio de envío o el manejador del enlace, confirma que estén configurados en ese proyecto.
- Desde la app, solicita **Reenviar verificación**. Si Firebase acepta la solicitud, revisa Spam, Promociones y los filtros del buzón. El SDK puede confirmar que Firebase aceptó la solicitud, pero no puede confirmar la entrega al buzón.
- Si el correo es institucional, busca por el remitente exacto que aparece en la plantilla y revisa la cuarentena del proveedor. Una cuenta personal de prueba permite comprobar si el problema se reproduce fuera de ese dominio. No desvincules el respaldo de la cuenta original para hacer esa prueba.
- El aviso de Dynamic Links en **Authentication → Usuarios** no es un error de envío. Zentemi usa correo y contraseña y abre la verificación en el navegador mediante el enlace de la plantilla. Si la plantilla apunta a un dominio antiguo de Dynamic Links, revisa la URL de acción con el equipo del proyecto.

Referencias de Firebase sobre [verificación de correo](https://firebase.google.com/docs/auth/android/manage-users), [acceso con Google](https://firebase.google.com/docs/auth/android/google-signin) y [cuentas vinculadas](https://firebase.google.com/docs/auth/android/account-linking).

## Desplegar reglas desde una computadora

Se necesita Node.js/npm y Firebase CLI. En PowerShell:

```powershell
npm install -g firebase-tools
firebase login
firebase projects:list
firebase deploy --only firestore:rules
```

`.firebaserc` fija el proyecto predeterminado a `zentemi-7e1dc`; antes del despliegue confirma que `firebase projects:list` lo muestra en la cuenta autenticada. No compartas contraseñas ni tokens de inicio de sesión. El comando publica solo las reglas de Firestore, no Functions.

## Límites del modo gratuito

Firestore Rules protege el aislamiento entre usuarios y limita rutas/campos, pero el progreso se serializa como JSON. Sin Cloud Functions, las reglas no pueden comprobar que cada respuesta o recompensa sea legítima; un cliente modificado podría falsificar sus puntos. Las reglas tampoco reemplazan una validación de producto/privacidad para el público infantil.

Para probar Rules localmente se necesita Firebase CLI y Node.js/npm. Instala dependencias con `npm install --prefix firebase-tests` y corre `firebase emulators:exec --only firestore --project demo-zentemi "npm --prefix firebase-tests test"`. Las pruebas del emulador y la sincronización entre dispositivos todavía no se han ejecutado.

La eliminación de cuenta borra el documento de progreso, los recibos y marcadores diarios del UID autenticado y luego elimina Firebase Authentication. Este flujo está implementado, pero requiere validación manual de fallos parciales.
