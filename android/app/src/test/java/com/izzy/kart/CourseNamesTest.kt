package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CourseNamesTest {
    // The names exactly as the game holds them (src/engine/tracks/*.cpp).
    private val raw = listOf(
        "luigi raceway", "moo moo farm", "koopa troopa beach", "kalimari desert",
        "toad's turnpike", "frappe snowland", "choco mountain", "mario raceway",
        "wario stadium", "sherbet land", "royal raceway", "bowser's castle",
        "d.k.'s jungle parkway", "yoshi valley", "banshee boardwalk", "rainbow road",
    )

    @Test fun everyCupCourseHasItsProperName() {
        assertEquals(
            listOf(
                "Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert",
                "Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway",
                "Wario Stadium", "Sherbet Land", "Royal Raceway", "Bowser's Castle",
                "D.K.'s Jungle Parkway", "Yoshi Valley", "Banshee Boardwalk", "Rainbow Road",
            ),
            raw.map(CourseNames::display),
        )
    }

    @Test fun alreadyCasedAndModNamesAreKept() {
        assertEquals("Toad's Turnpike", CourseNames.display("Toad's Turnpike"))
        assertEquals("Harbour", CourseNames.display("Harbour"))
        assertEquals("My Custom Track", CourseNames.display("my custom track"))
    }

    // The 128x78 previews in textures/player_selection of the player's game data.
    @Test fun everyCupCourseHasTheGamesPreviewPicture() {
        val names = raw.map { CourseNames.previewTexture(it) }
        assertEquals(
            listOf(
                "LuigiRaceway", "MooMooFarm", "KoopaTroopaBeach", "KalimariDesert",
                "ToadsTurnpike", "FrappeSnowland", "ChocoMountain", "MarioRaceway",
                "WarioStadium", "SherbetLand", "RoyalRaceway", "BowsersCastle",
                "DksJungleParkway", "YoshiValley", "BansheeBoardwalk", "RainbowRoad",
            ).map { "gTextureCoursePreview$it" },
            names,
        )
        assertNull(CourseNames.previewTexture("Harbour"))
    }
}
