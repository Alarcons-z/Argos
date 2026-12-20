package com.argos.server

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import fi.iki.elonen.NanoHTTPD.Response.Status
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Calendar

class Store(ctx: Context) {
    val root: File
    private val tmp: File
    private val thumbs: File

    init {
        val prefs = ctx.getSharedPreferences("argos_store", Context.MODE_PRIVATE)
        var path = prefs.getString("root", null)
        if (path == null) {
            // Se prefiere la tarjeta SD si existe; la ruta se fija para no cambiar de sitio luego.
            val base = ctx.getExternalFilesDirs(null).filterNotNull().lastOrNull() ?: ctx.filesDir
            path = File(base, "ARGOS").absolutePath
            prefs.edit().putString("root", path).apply()
        }
        root = File(path).also { it.mkdirs() }
        tmp = File(root, ".tmp").also { it.mkdirs() }
        thumbs = File(root, ".thumbs").also { it.mkdirs() }
        tmp.listFiles()?.forEach { it.delete() }
    }

    companion object {
        val VIDEO = setOf("mp4", "mov", "mkv", "3gp", "webm", "avi")
        val EXT = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "dng") + VIDEO
        fun mime(f: File): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
    }

    fun id(f: File): String =
        Base64.encodeToString(f.relativeTo(root).path.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    fun resolve(id: String): File? = try {
        val rel = String(Base64.decode(id, Base64.URL_SAFE))
        val f = File(root, rel).canonicalFile
        if (rel.startsWith(".") || !f.path.startsWith(root.canonicalPath + File.separator) || !f.isFile) null else f
    } catch (e: Exception) { null }

    fun all(): List<File> =
        root.walkTopDown().onEnter { !it.name.startsWith(".") }
            .filter { it.isFile && it.extension.lowercase() in EXT }
            .sortedByDescending { it.lastModified() }.toList()

    fun usedBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sanitize(name: String): String {
        val n = name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^\\w.\\- ()]"), "_").trimStart('.').takeLast(120)
        return n.ifBlank { "archivo" }
    }

    /** Guarda el archivo original sin tocarlo; solo lo da por recibido si el SHA-256 coincide. */
    fun save(name: String, dateMs: Long, len: Long, input: InputStream, sha: String): Pair<Status, JSONObject> {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in EXT) return Status.UNSUPPORTED_MEDIA_TYPE to JSONObject().put("error", "formato_no_admitido")
        val part = File(tmp, "${System.nanoTime()}.part")
        val md = MessageDigest.getInstance("SHA-256")
        var got = 0L
        try {
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (got < len) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), len - got).toInt())
                    if (n < 0) break
                    md.update(buf, 0, n); out.write(buf, 0, n); got += n
                }
                out.fd.sync()
            }
        } catch (e: IOException) { part.delete(); throw e }
        if (got != len) { part.delete(); return Status.BAD_REQUEST to JSONObject().put("error", "incompleto") }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (hex != sha) { part.delete(); return Status.CONFLICT to JSONObject().put("error", "hash_distinto") }

        val cal = Calendar.getInstance().apply { timeInMillis = dateMs }
        val dir = File(root, "%04d/%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)).also { it.mkdirs() }
        var target = File(dir, name)
        if (target.exists()) {
            if (sha256(target) == hex) {
                part.delete()
                return Status.OK to JSONObject().put("id", id(target)).put("duplicado", true).put("sha256", hex)
            }
            val base = name.substringBeforeLast('.'); var i = 1
            while (target.exists()) target = File(dir, "$base ($i).$ext").also { i++ }
        }
        if (!part.renameTo(target)) { part.copyTo(target); part.delete() }
        target.setLastModified(dateMs)
        try { thumb(target) } catch (_: Exception) {}
        return Status.CREATED to JSONObject().put("id", id(target)).put("size", got).put("sha256", hex)
    }

    fun delete(f: File) {
        File(thumbs, thumbKey(f) + ".jpg").delete(); f.delete()
        f.parentFile?.takeIf { it != root && it.list()?.isEmpty() == true }?.delete()
    }

    private fun thumbKey(f: File) =
        MessageDigest.getInstance("SHA-1").digest(f.relativeTo(root).path.toByteArray()).joinToString("") { "%02x".format(it) }

    fun thumb(f: File): File {
        val out = File(thumbs, thumbKey(f) + ".jpg")
        if (out.exists()) return out
        val bmp = (if (f.extension.lowercase() in VIDEO) videoFrame(f) else photo(f)) ?: throw IOException("sin_miniatura")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
        return out
    }

    private fun videoFrame(f: File): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val b = r.getFrameAtTime(1_000_000) ?: r.getFrameAtTime(0) ?: return null
            return scale(b)
        } finally { r.release() }
    }

    private fun photo(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 480) s *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val deg = try {
            when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) { 0f }
        val r = if (deg != 0f) Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true) else b
        return scale(r)
    }

    private fun scale(b: Bitmap): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= 480) return b
        val k = 480f / m
        return Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true)
    }
}
