package com.argos.client

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

fun normalize(a: String): String {
    var s = a.trim().trimEnd('/')
    if (!s.startsWith("http")) s = "http://$s"
    if (!Regex(":\\d+$").containsMatchIn(s)) s += ":8443"
    return s
}

@Composable
fun PairScreen(done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var addr by remember { mutableStateOf(Cfg.base.removePrefix("http://")) }
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun connect(a: String, c: String) {
        busy = true; msg = ""
        scope.launch {
            Cfg.base = normalize(a); Cfg.token = c.trim()
            val r = runCatching { Api.status() }
            if (r.isSuccess) done() else {
                Cfg.token = ""
                msg = "No se pudo conectar: ${r.exceptionOrNull()?.message ?: "sin respuesta"}"
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("ARGOS", fontSize = 38.sp, fontWeight = FontWeight.Bold)
        Text("Tu nube privada", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(36.dp))
        Button(
            onClick = {
                GmsBarcodeScanning.getClient(ctx).startScan()
                    .addOnSuccessListener { b ->
                        val u = Uri.parse(b.rawValue ?: "")
                        val a = u.getQueryParameter("a"); val c = u.getQueryParameter("c")
                        if (a != null && c != null) { addr = a; code = c; connect(a, c) } else msg = "Ese QR no es de ARGOS"
                    }
                    .addOnFailureListener { msg = "No se pudo abrir el escáner" }
            },
            enabled = !busy, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(54.dp)
        ) { Text(if (busy) "Conectando…" else "Escanear QR del servidor") }
        Spacer(Modifier.height(28.dp))
        Text("o introduce los datos a mano", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(addr, { addr = it }, singleLine = true, shape = RoundedCornerShape(14.dp),
            label = { Text("Dirección (ej. 100.64.1.2:8443)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(code, { code = it }, singleLine = true, shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            label = { Text("Código de vinculación") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = { connect(addr, code) }, enabled = !busy && addr.isNotBlank() && code.isNotBlank()) { Text("Conectar") }
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
    }
}
