package cn.hkwl1.schoolassistant.share

import cn.hkwl1.schoolassistant.BuildConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 课表云分享（可选方案二）。协议极简，服务端见仓库 server/ 目录：
 *   POST /campus/api/timetable        body=课表 JSON     -> {"code":"xxxxxxxx","url":"..."}
 *   GET  /campus/api/timetable/{code}                     -> 课表 JSON
 *   GET  /campus/{code}                                   -> 浏览器预览页
 *
 * 服务地址来自 BuildConfig.SHARE_BASE，编译时可用 -PshareBase=… 覆盖。
 */
object ShareApi {

    val BASE: String = BuildConfig.SHARE_BASE.trimEnd('/')

    private const val TIMEOUT_MS = 12_000

    /** 路径里不该被当成编号的保留段 */
    private val RESERVED = setOf("campus", "api", "timetable", "school")
    private val CODE_RE = Regex("[A-Za-z0-9]{6,12}")

    data class Share(val code: String, val url: String)

    fun urlOf(code: String): String = "$BASE/$code"

    /** 从完整链接或裸编号里取出编号，非法返回 null */
    fun normalize(input: String): String? {
        val t = input.trim().trimEnd('/')
        if (t.isEmpty()) return null
        val last = t.substringAfterLast('/')
        if (last.lowercase() in RESERVED) return null
        return if (CODE_RE.matches(last)) last else null
    }

    fun upload(json: String): Result<Share> = runCatching {
        val conn = (URL("$BASE/api/timetable").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        val body = readBody(conn)
        if (conn.responseCode !in 200..299) {
            throw RuntimeException("服务端返回 ${conn.responseCode}")
        }
        val obj = Gson().fromJson(body, JsonObject::class.java)
        val code = obj.get("code")?.asString ?: throw RuntimeException("服务端没有返回编号")
        Share(code, urlOf(code))
    }

    fun fetch(code: String): Result<String> = runCatching {
        val conn = (URL("$BASE/api/timetable/$code").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
        }
        val body = readBody(conn)
        if (conn.responseCode !in 200..299) {
            throw RuntimeException(
                when (conn.responseCode) {
                    404 -> "编号不存在，可能已过期"
                    else -> "服务端返回 ${conn.responseCode}"
                }
            )
        }
        body
    }

    private fun readBody(conn: HttpURLConnection): String {
        val stream: InputStream = try {
            conn.inputStream
        } catch (e: Exception) {
            conn.errorStream ?: return ""
        }
        return stream.use {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (true) {
                val n = it.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray().toString(Charsets.UTF_8)
        }
    }
}
