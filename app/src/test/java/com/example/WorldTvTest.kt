package com.example

import com.example.data.remote.TvChannels
import com.example.data.remote.WorldTv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldTvTest {
    private val base = TvChannels.parse(
        """
#EXTINF:-1 tvg-id="ATNBangla.bd@SD",ATN Bangla (576p)
https://example.com/atn.m3u8
#EXTINF:-1,Zee Movies (576p)
https://example.com/zee.m3u8
""".trimIndent()
    )
    private val list = """
#EXTM3U
#EXTINF:-1 tvg-id="ATNBangla.bd@HD" group-title="General",ATN Bangla HD
https://example.com/atnhd.m3u8
#EXTINF:-1 tvg-id="ZeeMovies.in@SD" group-title="Movies",Zee Movies
https://example.com/zee2.m3u8
#EXTINF:-1 tvg-id="Goal.us@SD" group-title="Sports",Goal TV (1080p)
https://example.com/goal.m3u8
#EXTINF:-1 tvg-id="Toon.us@SD" group-title="Animation;Kids",Toon Time (720p)
https://example.com/toon.m3u8
#EXTINF:-1 tvg-id="Locked.us@SD" group-title="Sports",Locked (720p) [Geo-blocked]
https://example.com/locked.m3u8
#EXTINF:-1 tvg-id="Agent.us@SD" group-title="Sports",Needs Header (720p)
#EXTVLCOPT:http-referrer=https://example.org/
https://example.com/agent.m3u8
#EXTINF:-1 tvg-id="MusicBoxSexy.cz@SD" group-title="Music",Music Box Sexy
https://example.com/s.m3u8
""".trimIndent()

    @Test fun onlyNewOpenChannelsAreAdded() {
        val out = WorldTv.pick(listOf(list, list), base)
        assertEquals(listOf("Goal TV", "Toon Time"), out.map { it.name })
        assertTrue("Sports" in out[0].tags && "International" in out[0].tags)
        assertEquals("Kids", out[1].group)
    }

    /** The real playlists, when a folder with them is given. */
    @Test fun realLists() {
        val dir = System.getenv("TV_LISTS")?.let { java.io.File(it) } ?: return
        val main = listOf("bd", "in", "pk", "id").joinToString("\n") { java.io.File(dir.parentFile, "iptv_$it.m3u").readText() } + "\n" +
            java.io.File("../core/src/main/assets").listFiles()!!.filter { it.name.endsWith(".m3u") }.joinToString("\n") { it.readText() }
        val own = TvChannels.parse(main)
        val t = System.currentTimeMillis()
        val out = WorldTv.pick(dir.listFiles()!!.sortedBy { it.name }.map { it.readText() }, own)
        println("REAL own=${own.size} new=${out.size} ms=${System.currentTimeMillis() - t} " + out.groupingBy { it.group }.eachCount())
        assertEquals(out.size, out.map { it.id }.toSet().size)
        assertTrue(out.size > 1000)
    }
}
