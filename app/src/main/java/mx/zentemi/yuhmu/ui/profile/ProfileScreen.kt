package mx.zentemi.yuhmu.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.zentemi.yuhmu.data.*
import mx.zentemi.yuhmu.model.SecurityEvent
import mx.zentemi.yuhmu.model.User
import mx.zentemi.yuhmu.ui.auth.LegalConsent
import mx.zentemi.yuhmu.ui.auth.LegalDocument
import mx.zentemi.yuhmu.ui.auth.LegalDocumentDialog
import mx.zentemi.yuhmu.ui.auth.YuhmuTextField
import mx.zentemi.yuhmu.ui.auth.isGoogleSignInConfigured
import mx.zentemi.yuhmu.ui.auth.pickGoogleAccount
import mx.zentemi.yuhmu.ui.components.*
import mx.zentemi.yuhmu.ui.theme.Brand
import mx.zentemi.yuhmu.util.AppLanguage
import mx.zentemi.yuhmu.util.tr
import mx.zentemi.yuhmu.viewmodel.AuthViewModel
import mx.zentemi.yuhmu.viewmodel.YuhmuViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Dialog { NONE, NAME, PASSWORD, RESET, DELETE, LANGUAGE, UNLINK, CREATE_BACKUP, LINK_GOOGLE, LOGOUT }

private val EVENT_NAMES = mapOf(
    "REGISTER" to "Cuenta creada",
    "LOGIN_OK" to "Inicio de sesión",
    "LOGIN_FAIL" to "Intento de acceso fallido",
    "LOCKOUT" to "Cuenta bloqueada temporalmente",
    "LOGOUT" to "Cierre de sesión",
    "PASSWORD_CHANGE" to "Contraseña cambiada",
    "PASSWORD_CHANGE_FAIL" to "Cambio de contraseña fallido",
    "PASSWORD_RESET" to "Contraseña restablecida con código",
    "PROGRESS_RESET" to "Progreso reiniciado",
    "ACCOUNT_DELETE_FAIL" to "Intento de borrar la cuenta fallido",
    "BACKUP_UNLINKED" to "Respaldo desvinculado"
)

@Composable
fun ProfileScreen(user: User, auth: AuthViewModel, vm: YuhmuViewModel, bottomBar: @Composable () -> Unit) {
    val progress by vm.progress.collectAsState()
    val currentLang by vm.language.collectAsState()
    val darkMode by vm.darkMode.collectAsState()
    val syncStatus by vm.syncStatus.collectAsState()
    val authBusy by auth.busy.collectAsState()
    val cloudScope = rememberCoroutineScope()
    val context = LocalContext.current
    val googleAvailable = isGoogleSignInConfigured(context)
    var cloudEmail by remember { mutableStateOf("") }
    var cloudPassword by remember { mutableStateOf("") }
    var cloudMessage by remember { mutableStateOf<String?>(null) }
    var cloudBusy by remember { mutableStateOf(false) }
    var guardianConfirmed by remember { mutableStateOf(false) }
    fun connectGoogle() {
        cloudBusy = true
        cloudMessage = null
        cloudScope.launch {
            try {
                pickGoogleAccount(context) { cloudMessage = it }?.let {
                    cloudMessage = vm.connectGuardianCloudAccount("", "", it)
                }
            } finally {
                cloudBusy = false
            }
        }
    }
    LaunchedEffect(user.id, syncStatus.firebaseUid, syncStatus.pendingCount) {
        if (syncStatus.firebaseUid != null && syncStatus.pendingCount > 0) {
            while (true) {
                delay(5_000)
                vm.refreshSyncStatus()
                if (vm.syncStatus.value.pendingCount == 0) return@LaunchedEffect
            }
        }
    }
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var logoutSaveFailed by remember { mutableStateOf(false) }
    var legalDocument by remember { mutableStateOf<LegalDocument?>(null) }
    var showEvents by remember { mutableStateOf(false) }
    var showAccountOptions by remember { mutableStateOf(false) }
    var skinMessage by remember { mutableStateOf<String?>(null) }
    val events by produceState(initialValue = emptyList<SecurityEvent>(), user.id, showEvents) {
        value = if (showEvents) auth.recentEvents() else emptyList()
    }
    val joined = remember(user.createdAt, currentLang) {
        SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag(currentLang.code)).format(Date(user.createdAt))
    }
    LaunchedEffect(user.id) { vm.refreshSyncStatus() }
    val currentCharacter = remember(progress.selectedAvatar) { mx.zentemi.yuhmu.model.AppCharacter.fromId(progress.selectedAvatar) }

    YuhmuScaffold("nav_profile".tr(), bottomBar = bottomBar, progress = progress) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Mascot(size = 104.dp, mood = Mood.HAPPY, character = currentCharacter)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(user.displayName, Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purpleText,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Icon(Icons.Filled.Edit, contentDescription = "change_name".tr(), tint = Brand.accentText,
                    modifier = Modifier.size(22.dp).clickable { dialog = Dialog.NAME })
            }
            Text(if (user.usesCloudLogin) "Perfil recuperado" else "@${user.username} · $joined",
                fontSize = 13.sp, color = Brand.gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Nivel ${progress.level()} · ${progress.levelTitle()}",
                fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                modifier = Modifier.background(Brand.green, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 4.dp)
            )

            // Personalización de Personaje
            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Personalización de personaje", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brand.orange.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(Icons.Filled.Paid, contentDescription = null, tint = Brand.orange, modifier = Modifier.size(16.dp))
                        Text(progress.coins.toString(), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Brand.orange)
                    }
                }
                Text("Tus skins. Compra nuevos personajes con Monedas:", fontSize = 13.sp, color = Brand.gray)
                mx.zentemi.yuhmu.model.AppCharacter.entries.forEach { ch ->
                    val isSelected = ch == currentCharacter
                    val owned = ch.id in progress.ownedSkins
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isSelected) Brand.lavender.copy(alpha = 0.6f) else Brand.surface)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) Brand.purpleMid else Brand.grayLight,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(2.dp, if (isSelected) Brand.purpleMid else Brand.grayEdge, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = ch.drawableRes),
                                contentDescription = ch.characterName,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                ch.characterName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Brand.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                ch.title,
                                fontSize = 12.sp,
                                color = Brand.gray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        when {
                            isSelected -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Brand.purple)
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        "En uso",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            owned -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Brand.purpleMid.copy(alpha = 0.12f))
                                        .clickable {
                                            vm.setAvatar(ch.id)
                                            auth.updateAvatar(ch.id) { error ->
                                                skinMessage = error ?: "${ch.characterName} está activo."
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        "Usar",
                                        color = Brand.purpleText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            else -> {
                                val canAfford = progress.coins >= ch.price
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(if (canAfford) Brand.orange else Brand.grayLight)
                                        .clickable(enabled = canAfford) {
                                            if (vm.purchaseSkin(ch)) {
                                                vm.setAvatar(ch.id)
                                                auth.updateAvatar(ch.id) { error ->
                                                    skinMessage = error ?: "${ch.characterName} está activo."
                                                }
                                            } else {
                                                skinMessage = "Te faltan Monedas para comprar esta skin."
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Paid,
                                            contentDescription = null,
                                            tint = if (canAfford) Color.White else Brand.gray,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            ch.price.toString(),
                                            color = if (canAfford) Color.White else Brand.gray,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                skinMessage?.let {
                    Text(
                        it,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Brand.accentText,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            // Resumen de progreso visible desde el perfil, como pide la matriz UAT.
            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tu progreso", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${progress.points} XP", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purpleText, maxLines = 1)
                }
                ChunkyProgress(progress.levelProgress(), color = Brand.gold, height = 12.dp)
                Text("${progress.pointsToNextLevel()} XP para el siguiente nivel", fontSize = 12.sp, color = Brand.gray)
                androidx.compose.material3.HorizontalDivider(color = Brand.lavender.copy(alpha = 0.8f))
                ProfileProgressRow("Palabras aprendidas", progress.learnedWordIds.size, vm.content.allWords.size, Brand.purpleMid)
                ProfileProgressRow("Lecciones completadas", progress.completedLessons.size, vm.content.lessons.size, Brand.green)
            }

            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("your_achievements".tr(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink)
                InfoRow("current_streak".tr(), "${progress.currentStreak()} ${"days".tr()}")
                InfoRow("completed_lessons".tr(), "${progress.completedLessons.size}")
                InfoRow("learned_words".tr(), "${progress.learnedWordIds.size}")
                InfoRow("played_games".tr(), "${progress.gamesPlayed}")
            }

            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("app_settings".tr(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .toggleable(value = darkMode, role = Role.Switch, onValueChange = vm::setDarkMode)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.DarkMode, contentDescription = null, tint = Brand.accentText)
                    Text("dark_mode".tr(), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Brand.ink)
                    Switch(checked = darkMode, onCheckedChange = null)
                }
                androidx.compose.material3.HorizontalDivider(color = Brand.lavender)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { dialog = Dialog.LANGUAGE }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = Brand.accentText)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("app_language".tr(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Brand.ink)
                        Text("${currentLang.flag} ${currentLang.displayName}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = Brand.purpleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Brand.gray)
                }
                androidx.compose.material3.HorizontalDivider(color = Brand.lavender.copy(alpha = 0.8f))
                ActionRow(Icons.Filled.Description, LegalDocument.TERMS.title, Brand.accentText) {
                    legalDocument = LegalDocument.TERMS
                }
                ActionRow(Icons.Filled.Shield, LegalDocument.PRIVACY.title, Brand.accentText) {
                    legalDocument = LegalDocument.PRIVACY
                }
                androidx.compose.material3.HorizontalDivider(color = Brand.lavender.copy(alpha = 0.8f))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showAccountOptions = !showAccountOptions }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Opciones de cuenta", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Brand.gray)
                    Icon(if (showAccountOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = Brand.gray)
                }
                if (showAccountOptions) {
                    Text("Estas opciones afectan tu cuenta y no se pueden deshacer.", fontSize = 11.sp, color = Brand.gray)
                    ActionRow(Icons.Filled.DeleteForever, "delete_account".tr(), Brand.red.copy(alpha = 0.8f)) { dialog = Dialog.DELETE }
                }
            }

            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Respaldo y recuperación", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink)
                when {
                    !vm.firebaseConfigured -> Text(
                        "Tu cuenta y progreso siguen guardándose en este dispositivo. Configura Firebase para activar el respaldo entre dispositivos.",
                        fontSize = 13.sp, color = Brand.gray
                    )
                    syncStatus.linkState == "DELETE_PENDING" -> {
                        Text("El borrado de la cuenta vinculada está pendiente. Intenta completarlo desde Opciones de cuenta.", fontSize = 13.sp, color = Brand.orange)
                    }
                    syncStatus.linkState == "CLOUD_DATA_DELETED" -> {
                        Text("El respaldo ya se eliminó. Firebase aún no confirmó la eliminación de la cuenta; vuelve a intentar desde Opciones de cuenta.", fontSize = 13.sp, color = Brand.orange)
                    }
                    syncStatus.linkState == "FIREBASE_DELETED" -> {
                        Text("La cuenta en la nube ya se eliminó. Confirma tu contraseña local en Opciones de cuenta para terminar de borrar los datos de este dispositivo.", fontSize = 13.sp, color = Brand.orange)
                    }
                    syncStatus.firebaseUid != null -> {
                        Text(if (syncStatus.pendingCount == 0) "Respaldo al día" else "${syncStatus.pendingCount} cambios pendientes de respaldo", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.purpleText)
                        syncStatus.lastError?.let { Text("Último error: $it", fontSize = 12.sp, color = Brand.dangerText) }
                        androidx.compose.material3.OutlinedButton(
                            enabled = !cloudBusy,
                            onClick = {
                                cloudBusy = true; cloudMessage = null
                                cloudScope.launch {
                                    cloudMessage = vm.retryProgressSync()
                                    cloudBusy = false
                                }
                            }, modifier = Modifier.fillMaxWidth()
                        ) { Text("Reintentar respaldo") }
                        TextButton(enabled = !cloudBusy, onClick = { dialog = Dialog.UNLINK }) {
                            Text("Desvincular respaldo de este dispositivo")
                        }
                        if (syncStatus.lastError != null) {
                            Text("Si la sesión venció o cambió, vuelve a autenticar la cuenta adulta vinculada.", fontSize = 13.sp, color = Brand.gray)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Checkbox(checked = guardianConfirmed, onCheckedChange = { guardianConfirmed = it })
                                Text("Soy padre, madre, tutor o representante de la institución.", fontSize = 12.sp, color = Brand.gray)
                            }
                            YuhmuTextField(cloudEmail, { cloudEmail = it }, "Correo de la cuenta vinculada", leading = Icons.Filled.Email)
                            YuhmuTextField(cloudPassword, { cloudPassword = it }, "Contraseña de respaldo", password = true, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                            androidx.compose.material3.Button(
                                enabled = guardianConfirmed && !cloudBusy && cloudEmail.isNotBlank() && cloudPassword.isNotBlank(),
                                onClick = {
                                    cloudBusy = true; cloudMessage = null
                                    cloudScope.launch {
                                        cloudMessage = vm.connectGuardianCloudAccount(cloudEmail, cloudPassword)
                                        cloudPassword = ""
                                        cloudBusy = false
                                    }
                                }, modifier = Modifier.fillMaxWidth()
                            ) { Text("Volver a iniciar sesión y sincronizar") }
                            if (googleAvailable) {
                                androidx.compose.material3.OutlinedButton(
                                    enabled = guardianConfirmed && !cloudBusy, onClick = ::connectGoogle,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Volver a iniciar sesión con Google") }
                            }
                        }
                    }
                    else -> {
                        Text("Usa el correo de una persona adulta responsable. El acceso local y las actividades sin conexión seguirán disponibles.", fontSize = 13.sp, color = Brand.gray)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = guardianConfirmed, onCheckedChange = { guardianConfirmed = it })
                            Text("Soy padre, madre, tutor o representante de la institución.", fontSize = 12.sp, color = Brand.gray)
                        }
                        YuhmuTextField(cloudEmail, { cloudEmail = it }, "Correo de padre, tutor o institución", leading = Icons.Filled.Email)
                        YuhmuTextField(cloudPassword, { cloudPassword = it }, "Contraseña de respaldo", password = true, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.Button(
                                enabled = guardianConfirmed && !cloudBusy && cloudEmail.isNotBlank() && cloudPassword.length >= 6,
                                onClick = { dialog = Dialog.CREATE_BACKUP }, modifier = Modifier.weight(1f)
                            ) { Text("Revisar y crear cuenta") }
                            androidx.compose.material3.Button(
                                enabled = guardianConfirmed && !cloudBusy && cloudEmail.isNotBlank() && cloudPassword.isNotBlank(),
                                onClick = {
                                    cloudBusy = true; cloudMessage = null
                                    cloudScope.launch {
                                        cloudMessage = vm.connectGuardianCloudAccount(cloudEmail, cloudPassword)
                                        cloudBusy = false
                                    }
                                }, modifier = Modifier.weight(1f)
                            ) { Text("Vincular y recuperar") }
                        }
                        if (googleAvailable) {
                            androidx.compose.material3.OutlinedButton(
                                enabled = guardianConfirmed && !cloudBusy, onClick = { dialog = Dialog.LINK_GOOGLE },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Vincular respaldo con Google") }
                        }
                        TextButton(
                            enabled = guardianConfirmed && !cloudBusy && cloudEmail.isNotBlank() && cloudPassword.isNotBlank(),
                            onClick = {
                                cloudBusy = true; cloudMessage = null
                                cloudScope.launch {
                                    cloudMessage = vm.resendGuardianVerification(cloudEmail, cloudPassword)
                                    cloudPassword = ""
                                    cloudBusy = false
                                }
                            }
                        ) { Text("Reenviar correo de verificación") }
                        TextButton(
                            enabled = guardianConfirmed && !cloudBusy && cloudEmail.isNotBlank(),
                            onClick = {
                                cloudBusy = true; cloudMessage = null
                                cloudScope.launch {
                                    cloudMessage = vm.sendGuardianPasswordReset(cloudEmail)
                                    cloudBusy = false
                                }
                            }
                        ) { Text("¿Olvidaste la contraseña de respaldo?") }
                    }
                }
                cloudMessage?.let { Text(it, fontSize = 12.sp, color = Brand.accentText) }
            }

            Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("account_security".tr(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink)
                if (!user.usesCloudLogin) {
                    ActionRow(Icons.Filled.Key, "change_password".tr(), Brand.purpleMid) { dialog = Dialog.PASSWORD }
                }
                ActionRow(Icons.Filled.History, if (showEvents) "hide_recent_activity".tr() else "view_recent_activity".tr(), Brand.purpleMid) { showEvents = !showEvents }
                if (showEvents) {
                    if (events.isEmpty()) Text("Sin actividad registrada.", fontSize = 13.sp, color = Brand.gray, modifier = Modifier.padding(start = 40.dp))
                    events.forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(EVENT_NAMES[e.type] ?: e.type, Modifier.weight(1f), fontSize = 13.sp, color = Brand.ink,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag(currentLang.code)).format(Date(e.createdAt)),
                                fontSize = 12.sp, color = Brand.gray, maxLines = 1
                            )
                        }
                    }
                }
                ActionRow(Icons.AutoMirrored.Filled.Logout, "log_out".tr(), Brand.purple, enabled = !cloudBusy && !authBusy) {
                    logoutSaveFailed = false
                    dialog = Dialog.LOGOUT
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    legalDocument?.let { LegalDocumentDialog(it) { legalDocument = null } }
    when (dialog) {
        Dialog.NAME -> EditNameDialog(user.displayName, auth, vm) { dialog = Dialog.NONE }
        Dialog.PASSWORD -> ChangePasswordDialog(auth) { dialog = Dialog.NONE }
        Dialog.LOGOUT -> LogoutConfirmationDialog(
            saving = authBusy,
            saveFailed = logoutSaveFailed,
            hasBackup = syncStatus.firebaseUid != null,
            onDismiss = { dialog = Dialog.NONE },
            onConfirm = {
                logoutSaveFailed = false
                auth.logout(vm::awaitProgressWrites) { logoutSaveFailed = true }
            },
        )
        Dialog.DELETE -> DeleteAccountDialog(auth, vm, user.usesCloudLogin, syncStatus.firebaseUid != null && syncStatus.linkState != "FIREBASE_DELETED",
            syncStatus.linkState == "FIREBASE_DELETED") { dialog = Dialog.NONE }
        Dialog.UNLINK -> syncStatus.firebaseUid?.let { uid ->
            UnlinkBackupDialog(
                needsLocalLogin = user.usesCloudLogin,
                hasPendingChanges = syncStatus.pendingCount > 0,
                onDismiss = { dialog = Dialog.NONE },
                onUnlink = { username, password, done ->
                    auth.unlinkBackup(uid, username, password, vm::awaitProgressWrites) { error ->
                        done(error)
                        if (error == null) {
                            cloudEmail = ""
                            cloudPassword = ""
                            guardianConfirmed = false
                            cloudMessage = "Respaldo desvinculado. Tu progreso sigue en este dispositivo."
                            cloudScope.launch { vm.refreshSyncStatus() }
                        }
                    }
                },
            )
        }
        Dialog.LANGUAGE -> LanguageSelectionDialog(currentLang, onSelect = { vm.setLanguage(it) }) { dialog = Dialog.NONE }
        Dialog.CREATE_BACKUP, Dialog.LINK_GOOGLE -> {
            val useGoogle = dialog == Dialog.LINK_GOOGLE
            var accepted by remember(dialog) { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                title = { Text(if (useGoogle) "Antes de vincular el respaldo" else "Antes de crear la cuenta adulta") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        LegalConsent(accepted, enabled = true, onAcceptanceChanged = { accepted = it })
                    }
                },
                confirmButton = {
                    Button(enabled = accepted && !cloudBusy, onClick = {
                        dialog = Dialog.NONE
                        if (useGoogle) {
                            connectGoogle()
                        } else {
                            cloudBusy = true
                            cloudMessage = null
                            cloudScope.launch {
                                try {
                                    cloudMessage = vm.createGuardianCloudAccount(cloudEmail, cloudPassword)
                                } finally {
                                    cloudBusy = false
                                }
                            }
                        }
                    }) { Text(if (useGoogle) "Continuar con Google" else "Crear cuenta") }
                },
                dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancelar") } }
            )
        }
        Dialog.RESET -> Unit
        Dialog.NONE -> Unit
    }
}

@Composable
internal fun LogoutConfirmationDialog(
    saving: Boolean,
    saveFailed: Boolean,
    hasBackup: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = Brand.surface,
        title = { Text("logout_title".tr(), fontWeight = FontWeight.ExtraBold, color = Brand.purpleText) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("logout_keep_progress".tr(), color = Brand.ink)
                if (hasBackup) Text("logout_pending_backup".tr(), color = Brand.gray)
                if (saving) Text("logout_saving".tr(), color = Brand.purpleText)
                if (saveFailed) Text("logout_save_failed".tr(), color = Brand.dangerText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("cancel".tr()) } },
        confirmButton = { Button(onClick = onConfirm, enabled = !saving) { Text("log_out".tr()) } },
    )
}

@Composable
private fun UnlinkBackupDialog(
    needsLocalLogin: Boolean,
    hasPendingChanges: Boolean,
    onDismiss: () -> Unit,
    onUnlink: (String, String, (String?) -> Unit) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val passwordsDiffer = confirmation.isNotEmpty() && confirmation != password
    if (needsLocalLogin) SecureWindowEffect()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Desvincular respaldo", fontWeight = FontWeight.ExtraBold, color = Brand.purpleText) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Se detendrá la sincronización en este dispositivo. Tu progreso local y el respaldo que ya subiste se conservan.")
                if (hasPendingChanges) Text(
                    "Hay cambios sin respaldar. Si continúas, esos avances quedarán solo en este dispositivo.",
                    color = Brand.orange
                )
                if (needsLocalLogin) {
                    Text("Elige un usuario y una contraseña local para poder volver a entrar a este perfil.")
                    YuhmuTextField(username, { value -> username = value.filter { it.isLetterOrDigit() || it == '_' } }, "Usuario local", maxLength = 20)
                    YuhmuTextField(password, { password = it }, "Contraseña local", password = true)
                    YuhmuTextField(confirmation, { confirmation = it }, "Repite la contraseña", password = true)
                }
                if (passwordsDiffer) Text("Las contraseñas no coinciden.", color = Brand.dangerText)
                error?.let { Text(it, color = Brand.dangerText) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (!needsLocalLogin || (username.isNotBlank() && password.isNotEmpty() && password == confirmation)),
                onClick = {
                    busy = true
                    error = null
                    onUnlink(username, password) {
                        busy = false
                        if (it == null) onDismiss() else error = it
                    }
                }
            ) { Text("Desvincular") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } },
    )
}

@Composable
private fun LanguageSelectionDialog(
    current: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("select_language".tr(), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (lang == current) Brand.lavender else Color.Transparent)
                            .clickable {
                                onSelect(lang)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(lang.flag, fontSize = 22.sp)
                        Text(
                            lang.displayName,
                            fontSize = 16.sp,
                            fontWeight = if (lang == current) FontWeight.Bold else FontWeight.Normal,
                            color = Brand.ink
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("cancel".tr(), color = Brand.purpleText) }
        }
    )
}

@Composable
private fun ProfileProgressRow(label: String, current: Int, total: Int, color: Color) {
    val fraction = if (total <= 0) 0f else (current.toFloat() / total).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Brand.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$current / $total", fontSize = 12.sp, color = Brand.gray, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        ChunkyProgress(fraction, color = color, height = 8.dp)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Brand.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value, fontWeight = FontWeight.ExtraBold, color = Brand.accentText, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, tint: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(text, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (tint == Brand.red) Brand.redDark else Brand.ink,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EditNameDialog(current: String, auth: AuthViewModel, vm: YuhmuViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("change_name".tr(), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                YuhmuTextField(name, { name = it }, "Nombre", maxLength = 20, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                error?.let { Text(it, color = Brand.dangerText, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = { auth.updateDisplayName(name) { err ->
                if (err == null) { vm.setDisplayName(name.trim().replace(Regex("\\s+"), " ")); onDismiss() }
                else error = err
            } }) {
                Text("save".tr(), color = Brand.purpleText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel".tr()) } }
    )
}

@Composable
private fun ChangePasswordDialog(auth: AuthViewModel, onDismiss: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    SecureWindowEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("change_password".tr(), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                YuhmuTextField(old, { old = it }, "Contraseña actual", password = true)
                YuhmuTextField(new, { new = it }, "Nueva contraseña", password = true, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                error?.let { Text(it, color = Brand.dangerText, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = { auth.changePassword(old, new) { err -> if (err == null) onDismiss() else error = err } }) {
                Text("save".tr(), color = Brand.purpleText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel".tr()) } }
    )
}

@Composable
private fun DeleteAccountDialog(auth: AuthViewModel, vm: YuhmuViewModel, usesCloudLogin: Boolean, cloudLinked: Boolean, cloudAlreadyDeleted: Boolean, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var cloudEmail by remember { mutableStateOf("") }
    var cloudPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun delete(google: com.google.firebase.auth.AuthCredential? = null) {
        auth.deleteAccount(password, cloudEmail, cloudPassword, google) { err ->
            busy = false
            if (err != null) { error = err; scope.launch { vm.refreshSyncStatus() } } else onDismiss()
        }
    }
    SecureWindowEffect()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("delete_account".tr(), fontWeight = FontWeight.ExtraBold, color = Brand.dangerText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (cloudLinked) "Se borrarán el perfil, el respaldo y la cuenta vinculada. Confirma el acceso para continuar. La eliminación es definitiva."
                    else if (cloudAlreadyDeleted) "Ya se eliminó el respaldo. Confirma para borrar el perfil de este dispositivo."
                    else "Se borrarán tu cuenta local y todo tu progreso de este dispositivo. No se puede deshacer. Escribe tu contraseña para confirmar.",
                    fontSize = 14.sp
                )
                if (!usesCloudLogin) {
                    YuhmuTextField(password, { password = it }, "Contraseña local", password = true)
                }
                if (cloudLinked) {
                    YuhmuTextField(cloudEmail, { cloudEmail = it }, "Correo de la cuenta adulta vinculada", leading = Icons.Filled.Email)
                    YuhmuTextField(cloudPassword, { cloudPassword = it }, "Contraseña de Firebase", password = true)
                    if (isGoogleSignInConfigured(context)) {
                        TextButton(enabled = !busy && (usesCloudLogin || password.isNotBlank()), onClick = {
                            busy = true
                            scope.launch {
                                val credential = pickGoogleAccount(context) { error = it }
                                if (credential != null) delete(credential) else busy = false
                            }
                        }) { Text("Confirmar eliminación con Google") }
                    }
                }
                error?.let { Text(it, color = Brand.dangerText, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (usesCloudLogin || password.isNotBlank()) &&
                    (!cloudLinked || (cloudEmail.isNotBlank() && cloudPassword.isNotBlank())),
                onClick = { busy = true; delete() }
            ) {
                Text("Eliminar", color = Brand.red, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("cancel".tr()) } }
    )
}
