package com.zovyra.tv

import com.zovyra.tv.data.Abyss
import com.zovyra.tv.data.DramaCafeProvider
import com.zovyra.tv.data.Http
import com.zovyra.tv.data.Unwrap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The abyss protocol, end to end on live data: embed page -> ciphertext ->
 * decrypted rendition list -> range fetch of the file -> decrypt the first
 * 64 KiB -> ftyp. This is the one chain that proves the fetch layer from here.
 */
class DramaLiveTest {

    private val provider = DramaCafeProvider()

    init { LiveTls.install() }

    @Test
    fun abyssChainYieldsRealVideoBytes() = runBlocking {
        val rows = provider.search("love")
        println("dramacafe search rows=${rows.size} first=${rows.firstOrNull()?.title}")
        assertTrue("search returned nothing", rows.isNotEmpty())

        val notes = mutableListOf<String>()
        for (row in rows.distinctBy { it.title }.take(4)) {
            val work = provider.detail(row)
            val streams = try { provider.streams(work) } catch (t: Throwable) {
                notes += "${work.title}: ${t.message}"; continue
            }
            notes += "${work.title}: ${streams.size} streams ${streams.take(3).map { it.quality }}"
            val playUrl = work.pageUrl.replace("/watch/", "/play/")
            val playHtml = runCatching { Http.get(playUrl, referer = work.pageUrl) }.getOrNull().orEmpty()
            val frames = Regex("""<iframe[^>]+src="([^"]+)"""").findAll(playHtml).map { it.groupValues[1] }.toList()
            notes += "  frames=$frames"
            frames.firstOrNull { it.contains("abyss") }?.let {
                notes += "  trace=" + Abyss.trace(it, playUrl)
            }
            for (s in streams.filter { it.unwrap is Unwrap.AesCtr }.take(2)) {
                val bytes = try {
                    Http.head(s.url, s.referer, s.origin, 65536)
                } catch (t: Throwable) {
                    notes += "  fetch ${t.message}"; continue
                }
                val unwrap = s.unwrap as Unwrap.AesCtr
                val head = if (bytes.size >= unwrap.encryptedHeadBytes) {
                    val clear = Abyss.aesCtr(bytes.copyOf(unwrap.encryptedHeadBytes), unwrap.key, unwrap.iv)
                    clear + bytes.copyOfRange(unwrap.encryptedHeadBytes, bytes.size)
                } else {
                    Abyss.aesCtr(bytes, unwrap.key, unwrap.iv)
                }
                val probe = head.toString(Charsets.ISO_8859_1)
                val ok = probe.contains("ftyp")
                notes += "  ${if (ok) "PLAY" else "no ftyp"} ${s.quality} ${s.url.takeLast(40)}"
                if (ok) {
                    println("abyss OK ${work.title} ${s.quality} ${s.url}")
                    return@runBlocking
                }
            }
        }
        throw AssertionError("abyss: nothing played\n" + notes.joinToString("\n"))
    }
}
