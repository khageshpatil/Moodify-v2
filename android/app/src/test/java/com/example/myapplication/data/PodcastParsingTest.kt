package com.moodify.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** YouTube Music's Podcasts page cards (IMPROVEMENT_PLAN 3.5 R5), in the shape it sends them. */
class PodcastParsingTest {
    private fun parseOne(json: String): CatalogItem = CatalogRendererParser
        .parse(JSONObject(json), "home", "Podcasts", CatalogLocale("en", "IN"))
        .sections.single().items.single()

    @Test
    fun episodeCardIsPlayableWithTheShowAsArtist() {
        val item = parseOne(
            """
            {"items":[{"musicMultiRowListItemRenderer":{
              "title":{"runs":[{"text":"AI Filmmaking: Fact vs Fiction | Samar K Mukherjee",
                "navigationEndpoint":{"browseEndpoint":{"browseId":"MPEDcEKMlHNzAHk",
                  "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_NON_MUSIC_AUDIO_TRACK_PAGE"}}}}}]},
              "secondTitle":{"runs":[{"text":"The Film Show",
                "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLabc",
                  "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"}}}}}]},
              "subtitle":{"runs":[{"text":"442K views"},{"text":" • "},{"text":"6d ago"}]},
              "onTap":{"watchEndpoint":{"videoId":"cEKMlHNzAHk",
                "watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_PODCAST_EPISODE"}}}},
              "playbackProgress":{"musicPlaybackProgressRenderer":{"durationText":{"runs":[{"text":" • "},{"text":"1 hr 3 min"}]}}},
              "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://example.test/ep.jpg"}]}}}
            }}]}
            """.trimIndent(),
        )

        assertEquals("episode", item.type)
        assertNotNull(item.track)
        val track = item.track!!
        assertEquals("cEKMlHNzAHk", track.id)
        // Kept whole: the pipe is part of the episode's name, not upload noise.
        assertEquals("AI Filmmaking: Fact vs Fiction | Samar K Mukherjee", track.title)
        assertEquals("The Film Show", track.artist)
        assertEquals("Episode", track.album)
        assertEquals(63 * 60, track.durationSeconds)
    }

    @Test
    fun showCardIsAPodcast() {
        val item = parseOne(
            """
            {"items":[{"musicTwoRowItemRenderer":{
              "title":{"runs":[{"text":"The Film Show"}]},
              "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLabc",
                "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"}}}},
              "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://example.test/show.jpg"}]}}}
            }}]}
            """.trimIndent(),
        )

        assertEquals("podcast", item.type)
        assertEquals(null, item.track)
    }

    @Test
    fun spokenDurations() {
        assertEquals(206, parseSpokenDuration(" • 3 min 26 sec"))
        assertEquals(3900, parseSpokenDuration("1 hr 5 min"))
        assertEquals(7200, parseSpokenDuration("2 hours"))
        assertEquals(0, parseSpokenDuration("Played"))
        assertEquals(0, parseSpokenDuration(null))
    }
}
