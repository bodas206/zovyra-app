package com.zovyra.tv.data

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The abyss player protocol, as measured.
 *
 * A page embeds `player.abyssplayer.com/<token>`; that page carries a base64
 * `datas` constant whose JSON holds a ciphertext `media` field. The key is the
 * ASCII of md5hex("<user_id>:<slug>:<md5_id>"), which is 32 bytes, so AES-256
 * in CTR mode with the first 16 bytes of that same key as the counter. The
 * media's first 64 KiB are encrypted again, keyed by the file's last path
 * segment; everything past that is plain.
 *
 * The ciphertext inside `media` is JSON-escaped, so it is reversed byte by byte
 * rather than decoded as text: one wrong escape corrupts a few bytes and leaves
 * the rest readable, which looks like a broken source instead of a bug here.
 */
object Abyss {

    data class Rendition(
        val label: String,
        val size: Long,
        val path: String,
        val host: String,
        val partSize: Long
    ) {
        val fileUrl: String get() = host.trimEnd('/') + "/" + path.trimStart('/')
        val lastSegment: String get() = path.trimEnd('/').substringAfterLast('/')
    }

    /** Reads one embed page into the renditions it offers, best first. */
    fun renditions(embedUrl: String, referer: String): List<Rendition> {
        val html = Http.get(embedUrl, referer = referer)
        val b64 = Regex("""datas\s*=\s*["']([A-Za-z0-9+/=\s]+)["']""")
            .find(html)?.groupValues?.get(1)?.replace(Regex("""\s"""), "")
            ?: return emptyList()
        val decoded = Base64.decode(b64)
        val header = decoded.toString(Charsets.ISO_8859_1)
        val slug = field(header, "slug") ?: return emptyList()
        val md5Id = field(header, "md5_id") ?: return emptyList()
        val userId = field(header, "user_id") ?: return emptyList()

        val cipher = mediaBytes(decoded) ?: return emptyList()
        val key = md5Hex("$userId:$slug:$md5Id").toByteArray(Charsets.US_ASCII)
        val plain = aesCtr(cipher, key, key.copyOfRange(0, 16)).toString(Charsets.UTF_8)
        return parseRenditions(plain)
    }

    /** Diagnostics for the live test: what each stage produced, in one string. */
    fun trace(embedUrl: String, referer: String): String {
        val sb = StringBuilder()
        return try {
            val html = Http.get(embedUrl, referer = referer)
            sb.append("html=${html.length} ")
            val b64 = Regex("""datas\s*=\s*["']([A-Za-z0-9+/=\s]+)["']""")
                .find(html)?.groupValues?.get(1)?.replace(Regex("""\s"""), "")
            sb.append("b64=${b64?.length ?: -1} ")
            if (b64 == null) return sb.toString()
            val decoded = Base64.decode(b64)
            sb.append("raw=${decoded.size} ")
            val header = decoded.toString(Charsets.ISO_8859_1)
            val slug = field(header, "slug"); val md5Id = field(header, "md5_id"); val userId = field(header, "user_id")
            sb.append("slug=$slug md5=$md5Id user=$userId ")
            val cipher = mediaBytes(decoded)
            sb.append("cipher=${cipher?.size ?: -1} ")
            if (slug == null || md5Id == null || userId == null || cipher == null) return sb.toString()
            val key = md5Hex("$userId:$slug:$md5Id").toByteArray(Charsets.US_ASCII)
            val plain = aesCtr(cipher, key, key.copyOfRange(0, 16)).toString(Charsets.UTF_8)
            sb.append("plain=${plain.length} head=${plain.take(60)} ")
            val sAt = plain.indexOf("\"sources\"")
            val op = if (sAt >= 0) plain.indexOf('[', sAt) else -1
            val cl = if (op >= 0) plain.indexOf(']', op) else -1
            sb.append("sAt=$sAt op=$op cl=$cl ")
            if (op >= 0 && cl > op) {
                val body = plain.substring(op + 1, cl)
                sb.append("body=${body.length} objs=${Regex("""\{[^{}]*\}""").findAll(body).count()} ")
                sb.append("bodyHead=${body.take(120)} ")
            }
            sb.append("rends=${parseRenditions(plain).map { it.label + ":" + it.partSize }}")
            sb.toString()
        } catch (t: Throwable) {
            sb.append("threw ${t::class.java.simpleName}: ${t.message}").toString()
        }
    }

    /** The player page a stream must point back at, and the origin it demands. */
    fun playerReferer(embedUrl: String): String = embedUrl.trimEnd('/') + "/"

    fun originOf(embedUrl: String): String {
        val scheme = embedUrl.substringBefore("://")
        val host = embedUrl.substringAfter("://").substringBefore('/')
        return "$scheme://$host"
    }

    /** The key that unlocks a file's first 64 KiB, derived from its last path segment. */
    fun headKey(lastSegment: String): ByteArray =
        md5Hex(lastSegment).toByteArray(Charsets.US_ASCII)

    fun candidate(rendition: Rendition, embedUrl: String, source: String): StreamCandidate {
        val key = headKey(rendition.lastSegment)
        return StreamCandidate(
            url = rendition.fileUrl,
            source = source,
            quality = rendition.label,
            referer = playerReferer(embedUrl),
            origin = originOf(embedUrl),
            unwrap = Unwrap.AesCtr(key = key, iv = key.copyOfRange(0, 16), encryptedHeadBytes = 65536)
        )
    }

    fun aesCtr(cipherText: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(cipherText)
    }

    fun md5Hex(value: String): String =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun field(json: String, name: String): String? =
        Regex(""""$name"\s*:\s*"?([^",}]+)"?""").find(json)?.groupValues?.get(1)?.trim()

    /** The escaped ciphertext between `"media":"` and its closing quote. */
    private fun mediaBytes(raw: ByteArray): ByteArray? {
        val marker = """"media"""".toByteArray(Charsets.US_ASCII)
        val start = indexOf(raw, marker) ?: return null
        var i = start + marker.size
        while (i < raw.size && (raw[i] == ':'.code.toByte() || raw[i] == ' '.code.toByte())) i++
        if (i >= raw.size || raw[i] != '"'.code.toByte()) return null
        i++
        val out = java.io.ByteArrayOutputStream(raw.size / 2)
        while (i < raw.size) {
            val b = raw[i]
            if (b == '"'.code.toByte()) break
            if (b != '\\'.code.toByte()) {
                out.write(b.toInt())
                i++
                continue
            }
            val next = raw[i + 1].toInt().toChar()
            when (next) {
                'n' -> { out.write(0x0A); i += 2 }
                't' -> { out.write(0x09); i += 2 }
                'b' -> { out.write(0x08); i += 2 }
                'f' -> { out.write(0x0C); i += 2 }
                'r' -> { out.write(0x0D); i += 2 }
                '/' -> { out.write(0x2F); i += 2 }
                '"' -> { out.write(0x22); i += 2 }
                '\\' -> { out.write(0x5C); i += 2 }
                'u' -> {
                    val hex = String(raw, i + 2, 4, Charsets.US_ASCII)
                    out.write(hex.toInt(16) and 0xFF)
                    i += 6
                }
                else -> { out.write(b.toInt()); i++ }
            }
        }
        return out.toByteArray()
    }

    private fun parseRenditions(plain: String): List<Rendition> {
        val sourcesAt = plain.indexOf("\"sources\"")
        if (sourcesAt < 0) return emptyList()
        val open = plain.indexOf('[', sourcesAt)
        val close = plain.indexOf(']', open)
        if (open < 0 || close < 0) return emptyList()
        val body = plain.substring(open + 1, close)
        val objects = Regex("""\{[^{}]*\}""").findAll(body).map { it.value }.toList()
        val found = objects.mapNotNull { obj ->
            fun s(name: String) = Regex(""""$name"\s*:\s*"([^"]*)"""").find(obj)?.groupValues?.get(1)
            fun n(name: String) = Regex(""""$name"\s*:\s*(-?\d+)""").find(obj)?.groupValues?.get(1)?.toLongOrNull()
            val host = s("url") ?: return@mapNotNull null
            val path = s("path") ?: return@mapNotNull null
            if (host.isBlank() || path.isBlank()) return@mapNotNull null
            val partSize = n("partSize") ?: 0L
            Rendition(
                label = s("label").orEmpty().ifBlank { "auto" },
                size = n("size") ?: 0L,
                path = path,
                host = host,
                partSize = partSize
            )
        }
        // One-file renditions first, then the better labels: a chunked rendition
        // needs a path this player does not implement yet.
        return found.sortedWith(
            compareBy<Rendition> { if (it.partSize == 0L) 0 else 1 }.thenByDescending { heightOf(it.label) }
        )
    }

    fun heightOf(label: String): Int =
        Regex("""(\d{3,4})""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int? {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return null
    }

    /** Minimal base64 so the same code runs on the JVM and on the phone. */
    private object Base64 {
        private const val ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        fun decode(value: String): ByteArray {
            val out = java.io.ByteArrayOutputStream(value.length * 3 / 4)
            var buffer = 0
            var bits = 0
            for (c in value) {
                if (c == '=') break
                val v = ALPHABET.indexOf(c)
                if (v < 0) continue
                buffer = (buffer shl 6) or v
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out.write((buffer shr bits) and 0xFF)
                }
            }
            return out.toByteArray()
        }
    }
}
