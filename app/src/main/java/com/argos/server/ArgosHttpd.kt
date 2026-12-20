package com.argos.server

import android.os.StatFs
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream

class ArgosHttpd(private val store: Store, private val auth: Auth, port: Int) : NanoHTTPD(port) {

    private fun json(st: Response.IStatus, o: JSONObject) = newFixedLengthResponse(st, "application/json", o.toString())
    private fun err(st: Response.IStatus, m: String) = json(st, JSONObject().put("error", m))

    override fun serve(s: IHTTPSession): Response = try {
        if (!auth.check(s.headers["authorization"])) err(Response.Status.UNAUTHORIZED, "no_autorizado")
        else {
            val p = s.uri
            when {
                s.method == Method.GET && p == "/api/status" -> status()
                s.method == Method.GET && p == "/api/files" -> list(s)
                s.method == Method.PUT && p == "/api/upload" -> upload(s)
                s.method == Method.GET && p.startsWith("/api/thumb/") -> thumb(p.removePrefix("/api/thumb/"))
                s.method == Method.GET && p.startsWith("/api/file/") -> file(s, p.removePrefix("/api/file/"))
                s.method == Method.DELETE && p.startsWith("/api/file/") -> delete(p.removePrefix("/api/file/"))
                else -> err(Response.Status.NOT_FOUND, "no_existe")
            }
        }
    } catch (e: Exception) { err(Response.Status.INTERNAL_ERROR, e.message ?: "error") }

    private fun status(): Response {
        val st = StatFs(store.root.path)
        return json(Response.Status.OK, JSONObject().put("server", "ARGOS").put("version", "0.1")
            .put("usedBytes", store.usedBytes()).put("freeBytes", st.availableBytes).put("totalBytes", st.totalBytes))
    }

    private fun list(s: IHTTPSession): Response {
        val offset = s.parms["offset"]?.toIntOrNull() ?: 0
        val limit = (s.parms["limit"]?.toIntOrNull() ?: 200).coerceIn(1, 1000)
        val files = store.all()
        val arr = JSONArray()
        files.drop(offset).take(limit).forEach {
            arr.put(JSONObject().put("id", store.id(it)).put("name", it.name).put("size", it.length())
                .put("date", it.lastModified()).put("type", if (it.extension.lowercase() in Store.VIDEO) "video" else "photo"))
        }
        return json(Response.Status.OK, JSONObject().put("total", files.size).put("items", arr))
    }

    private fun upload(s: IHTTPSession): Response {
        val name = store.sanitize(s.parms["name"] ?: return err(Response.Status.BAD_REQUEST, "falta_name"))
        val sha = s.parms["sha256"]?.lowercase() ?: return err(Response.Status.BAD_REQUEST, "falta_sha256")
        val len = s.headers["content-length"]?.toLongOrNull() ?: return err(Response.Status.BAD_REQUEST, "falta_longitud")
        val date = s.parms["date"]?.toLongOrNull() ?: System.currentTimeMillis()
        val (st, body) = store.save(name, date, len, s.inputStream, sha)
        return json(st, body)
    }

    private fun thumb(id: String): Response {
        val f = store.resolve(id) ?: return err(Response.Status.NOT_FOUND, "no_existe")
        val t = store.thumb(f)
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", FileInputStream(t), t.length())
            .also { it.addHeader("Cache-Control", "private, max-age=31536000") }
    }

    private fun file(s: IHTTPSession, id: String): Response {
        val f = store.resolve(id) ?: return err(Response.Status.NOT_FOUND, "no_existe")
        val total = f.length(); val mime = Store.mime(f)
        val range = s.headers["range"]
        val r = if (range != null && range.startsWith("bytes=")) {
            val parts = range.removePrefix("bytes=").split("-")
            val a = parts[0]; val b = parts.getOrElse(1) { "" }
            val start = if (a.isEmpty()) total - (b.toLongOrNull() ?: 0L) else a.toLongOrNull() ?: 0L
            val end = if (a.isEmpty() || b.isEmpty()) total - 1 else minOf(b.toLongOrNull() ?: (total - 1), total - 1)
            if (start < 0 || start >= total || start > end) return err(Response.Status.RANGE_NOT_SATISFIABLE, "rango")
            val fis = FileInputStream(f).also { it.channel.position(start) }
            newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, fis, end - start + 1)
                .also { it.addHeader("Content-Range", "bytes $start-$end/$total") }
        } else newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(f), total)
        r.addHeader("Accept-Ranges", "bytes")
        return r
    }

    private fun delete(id: String): Response {
        val f = store.resolve(id) ?: return err(Response.Status.NOT_FOUND, "no_existe")
        store.delete(f)
        return json(Response.Status.OK, JSONObject().put("eliminado", true))
    }
}
