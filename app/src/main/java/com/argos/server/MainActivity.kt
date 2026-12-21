package com.argos.server

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.provider.Settings
import android.widget.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    private lateinit var info: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val d = resources.displayMetrics.density
        val pad = (24 * d).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        col.addView(TextView(this).apply { text = "ARGOS Server"; textSize = 26f })
        info = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, pad / 2) }
        col.addView(info)
        fun btn(t: String, f: () -> Unit) = col.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        btn("Iniciar servidor") {
            getSharedPreferences("argos_ui", Context.MODE_PRIVATE).edit().putBoolean("autostart", true).apply()
            val s = Intent(this, ServerService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s) else startService(s)
            info.postDelayed({ refresh() }, 800)
        }
        btn("Detener servidor") {
            getSharedPreferences("argos_ui", Context.MODE_PRIVATE).edit().putBoolean("autostart", false).apply()
            stopService(Intent(this, ServerService::class.java))
            info.postDelayed({ refresh() }, 500)
        }
        btn("Vincular teléfono (mostrar QR)") { showPairing(pad) }
        btn("Desactivar optimización de batería") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun localIps(): List<String> =
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filter { !it.isLoopbackAddress && it is Inet4Address }.mapNotNull { it.hostAddress }

    private fun showPairing(pad: Int) {
        val token = Auth(this).newToken()
        val ips = localIps()
        val addr = (ips.firstOrNull { it.startsWith("100.") } ?: ips.firstOrNull() ?: "") + ":${ServerService.PORT}"
        val payload = "argos://pair?a=$addr&c=$token"
        val size = 640
        val m = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
        val px = IntArray(size * size) { if (m.get(it % size, it / size)) Color.BLACK else Color.WHITE }
        val bmp = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        box.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true })
        box.addView(TextView(this).apply { text = "Dirección: $addr"; setTextIsSelectable(true); setPadding(0, pad / 2, 0, 0) })
        AlertDialog.Builder(this).setTitle("Escanea esto con ARGOS Client")
            .setMessage("Cada vez que lo generas se invalida el código anterior.")
            .setView(box).setPositiveButton("Listo", null).show()
    }

    private fun refresh() {
        Thread {
            val store = Store(this)
            val st = StatFs(store.root.path)
            val used = store.usedBytes()
            val ips = localIps().joinToString("\n") { "  $it:${ServerService.PORT}" }
            val txt = "Estado: ${if (ServerService.running) "ACTIVO" else "detenido"}\n" +
                "Vinculado: ${if (Auth(this).hasToken()) "sí" else "no (pulsa Vincular)"}\n" +
                "Usado por ARGOS: ${mb(used)}\nLibre: ${mb(st.availableBytes)} de ${mb(st.totalBytes)}\n" +
                "Carpeta: ${store.root.path}\nDirecciones:\n$ips"
            runOnUiThread { info.text = txt }
        }.start()
    }

    private fun mb(b: Long) = if (b >= 1L shl 30) "%.1f GB".format(b / 1073741824.0) else "%d MB".format(b shr 20)
}
