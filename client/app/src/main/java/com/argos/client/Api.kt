package com.argos.client

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class Item(val id: String, val name: String, val size: Long, val date: Long, val video: Boolean)
data class Status(val used: Long, val free: Long, val total: Long)

object Api {
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { ch ->
                ch.proceed(ch.request().newBuilder().header("Authorization", "Bearer ${Cfg.token}").build())
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    fun thumbUrl(id: String) = "${Cfg.base}/api/thumb/$id"
    fun fileUrl(id: String) = "${Cfg.base}/api/file/$id"

    private fun get(path: String): JSONObject {
        http.newCall(Request.Builder().url(Cfg.base + path).build()).execute().use { r ->
            if (r.code == 401) throw IOException("Código incorrecto")
            if (!r.isSuccessful) throw IOException("Error ${r.code}")
            return JSONObject(r.body!!.string())
        }
    }

    suspend fun status(): Status = withContext(Dispatchers.IO) {
        val j = get("/api/status")
        Status(j.getLong("usedBytes"), j.getLong("freeBytes"), j.getLong("totalBytes"))
    }

    suspend fun list(): List<Item> = withContext(Dispatchers.IO) {
        val out = ArrayList<Item>()
        var off = 0
        while (true) {
            val j = get("/api/files?offset=$off&limit=1000")
            val a = j.getJSONArray("items")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Item(o.getString("id"), o.getString("name"), o.getLong("size"), o.getLong("date"), o.getString("type") == "video"))
            }
            off += a.length()
            if (a.length() == 0 || off >= j.getInt("total")) break
        }
        out
    }

    suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(fileUrl(id)).delete().build()).execute().use { it.isSuccessful }
    }

    /** Devuelve "" si todo fue bien, o el mensaje de error. El original no se modifica ni se borra. */
    suspend fun upload(ctx: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        var name = "archivo"
        var date = System.currentTimeMillis()
        cr.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 }
                    ?.let { if (!c.isNull(it)) date = c.getLong(it) }
            }
        }
        val md = MessageDigest.getInstance("SHA-256")
        var total = 0L
        (cr.openInputStream(uri) ?: return@withContext "No se pudo leer el archivo").use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n); total += n
            }
        }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        val body = object : RequestBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = total
            override fun writeTo(sink: BufferedSink) {
                cr.openInputStream(uri)!!.use { sink.writeAll(it.source()) }
            }
        }
        val url = "${Cfg.base}/api/upload".toHttpUrl().newBuilder()
            .addQueryParameter("name", name).addQueryParameter("sha256", sha)
            .addQueryParameter("date", date.toString()).build()
        http.newCall(Request.Builder().url(url).put(body).build()).execute().use { r ->
            when {
                r.isSuccessful -> ""
                r.code == 409 -> "Se corrompió en el envío, reintenta"
                else -> "Error ${r.code}"
            }
        }
    }

    /** Descarga una copia a la galería del teléfono (Imágenes/ARGOS o Películas/ARGOS). */
    suspend fun download(ctx: Context, item: Item): Boolean = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(fileUrl(item.id)).build()).execute().use { r ->
            if (!r.isSuccessful) return@withContext false
            val cr = ctx.contentResolver
            val mime = r.header("Content-Type") ?: if (item.video) "video/mp4" else "image/jpeg"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH,
                    (if (item.video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/ARGOS")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val coll = if (item.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val out = cr.insert(coll, values) ?: return@withContext false
            cr.openOutputStream(out)!!.use { o -> r.body!!.byteStream().copyTo(o) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            cr.update(out, values, null, null)
            true
        }
    }
}
