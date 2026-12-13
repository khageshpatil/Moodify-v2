package com.moodify.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTitlesTest {
    @Test
    fun dropsUploadNoiseAndTheCreditsAfterIt() {
        assertEquals(
            "Heeriye",
            TrackTitles.clean("Heeriye (Official Video) Jasleen Royal ft Arijit Singh| Dulquer Salmaan| Aditya Sharma |Taani Tanvir", "Jasleen Royal"),
        )
    }

    @Test
    fun cutsAtTheFirstPipe() {
        assertEquals("Kesariya", TrackTitles.clean("Kesariya Full Song | Brahmastra | Ranbir Kapoor | Alia Bhatt", "Pritam"))
        assertEquals("Apna Bana Le", TrackTitles.clean("Apna Bana Le | Bhediya | Arijit Singh | Sachin-Jigar", "Arijit Singh"))
    }

    @Test
    fun dropsNoiseBracketsInAnyCase() {
        assertEquals("Raataan Lambiyan", TrackTitles.clean("Raataan Lambiyan (LYRICAL VIDEO)"))
        assertEquals("Dragostea din tei", TrackTitles.clean("Dragostea din tei [Official Video HD]"))
        assertEquals("Boy With Luv", TrackTitles.clean("Boy With Luv (Official MV) [4K]"))
    }

    @Test
    fun keepsRealPartsOfTheName() {
        assertEquals("Chaleya (From \"Jawan\")", TrackTitles.clean("Chaleya (From \"Jawan\")"))
        assertEquals("Heeriye (feat. Arijit Singh)", TrackTitles.clean("Heeriye (feat. Arijit Singh)"))
        assertEquals("Tum Hi Ho (Unplugged)", TrackTitles.clean("Tum Hi Ho (Unplugged)"))
        assertEquals("Kesariya (Remix)", TrackTitles.clean("Kesariya (Remix) (Official Video)"))
        // "hd" inside a word is not noise.
        assertEquals("Shahdi (Live)", TrackTitles.clean("Shahdi (Live)"))
    }

    @Test
    fun dropsTheArtistWhenItLeadsTheTitle() {
        assertEquals("Chaleya", TrackTitles.clean("Arijit Singh - Chaleya (Lyrical)", "Arijit Singh, Shilpa Rao"))
        // A "Song - Movie" title whose first part isn't the artist is left alone.
        assertEquals("Tera Ban Jaunga - Kabir Singh", TrackTitles.clean("Tera Ban Jaunga - Kabir Singh", "Akhil Sachdeva"))
    }

    @Test
    fun dropsTrailingNoiseWithoutBrackets() {
        assertEquals("Raataan Lambiyan", TrackTitles.clean("Raataan Lambiyan Lyrical Video"))
        assertEquals("Tum Hi Ho", TrackTitles.clean("Tum Hi Ho Full Video Song"))
    }

    @Test
    fun neverReturnsBlank() {
        assertEquals("(Official Video)", TrackTitles.clean("(Official Video)"))
        assertEquals("", TrackTitles.clean("   "))
    }

    @Test
    fun leavesCleanTitlesAlone() {
        assertEquals("Snowman", TrackTitles.clean("Snowman", "Sia"))
        assertEquals("Boy With Luv (feat. Halsey)", TrackTitles.clean("Boy With Luv (feat. Halsey)", "BTS"))
    }

    @Test
    fun dropsKpopUploadNoise() {
        assertEquals("WANNABE", TrackTitles.clean("WANNABE (Performance Video)", "ITZY"))
        assertEquals("Butterfly", TrackTitles.clean("Butterfly [MV]"))
        assertEquals("Dynamite", TrackTitles.clean("Dynamite (M/V)"))
        assertEquals("LOVE DIVE", TrackTitles.clean("LOVE DIVE (Dance Practice)"))
        // A real word that merely contains "mv" stays.
        assertEquals("Mvula (Live)", TrackTitles.clean("Mvula (Live)"))
    }

    @Test
    fun storedSongsGetCleanTitles() {
        val stored = Track(id = "x", title = "WANNABE (Performance Video)", artist = "ITZY")
        assertEquals("WANNABE", stored.withCleanTitle().title)
        val clean = Track(id = "y", title = "Snowman", artist = "Sia")
        assertEquals(true, clean.withCleanTitle() === clean)
    }

    @Test
    fun episodeTitlesStayWhole() {
        val episode = Track(id = "e", title = "AI Filmmaking: Fact vs Fiction | Samar K Mukherjee", artist = "The Film Show", album = "Episode")
        assertEquals(true, episode.isSpokenWord)
        assertEquals(episode.title, episode.withCleanTitle().title)
        assertEquals(false, Track(id = "s", title = "Snowman", artist = "Sia").isSpokenWord)
    }
}
