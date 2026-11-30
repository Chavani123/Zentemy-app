package mx.zentemi.yuhmu.ui.auth

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.zentemi.yuhmu.R
import mx.zentemi.yuhmu.ui.theme.Brand

internal enum class LegalDocument(val title: String, @RawRes val resource: Int) {
    TERMS("Términos y condiciones", R.raw.zentemi_terms),
    PRIVACY("Aviso de privacidad", R.raw.zentemi_privacy_notice)
}

@Composable
internal fun LegalConsent(accepted: Boolean, enabled: Boolean, onAcceptanceChanged: (Boolean) -> Unit) {
    var document by remember { mutableStateOf<LegalDocument?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Si eres menor de edad, revisa estos documentos con tu madre, padre o tutor.", color = Brand.ink)
        LegalDocument.entries.forEach { entry ->
            OutlinedButton(
                onClick = { document = entry },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) { Text(entry.title, color = Brand.purpleText) }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(accepted, enabled = enabled, role = Role.Checkbox, onValueChange = onAcceptanceChanged)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Checkbox(checked = accepted, enabled = enabled, onCheckedChange = null)
            Text("Acepto los Términos y condiciones y el Aviso de privacidad", color = Brand.ink)
        }
    }
    document?.let { LegalDocumentDialog(it) { document = null } }
}

@Composable
internal fun LegalDocumentDialog(document: LegalDocument, onClose: () -> Unit) {
    val resources = LocalContext.current.resources
    val paragraphs = remember(resources, document) {
        resources.openRawResource(document.resource).bufferedReader(Charsets.UTF_8).use { reader ->
            reader.readText().trim().split(Regex("\\r?\\n[ \\t]*\\r?\\n"))
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Brand.surface,
        title = { Text(document.title, color = Brand.purpleText) },
        text = {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(paragraphs) { paragraph ->
                    val heading = paragraph.startsWith("#") || paragraph.startsWith("**") && paragraph.endsWith("**")
                    Text(
                        paragraph.trimStart('#', ' ').replace("**", "").replace(Regex("(?m)^- "), "• "),
                        color = Brand.ink,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar", color = Brand.purpleText) } }
    )
}
