package com.izzy.kart

/**
 * One place for how a course is named on screen. The game keeps its course
 * names in lower case ("toad's turnpike", "d.k.'s jungle parkway"); every
 * menu, caption and banner shows them through [display]. The raw name stays
 * the key for anything stored (SceneStore), so captured scenery keeps working.
 */
internal object CourseNames {
    private val known = mapOf(
        "luigi raceway" to "Luigi Raceway",
        "moo moo farm" to "Moo Moo Farm",
        "koopa troopa beach" to "Koopa Troopa Beach",
        "kalimari desert" to "Kalimari Desert",
        "toad's turnpike" to "Toad's Turnpike",
        "frappe snowland" to "Frappe Snowland",
        "choco mountain" to "Choco Mountain",
        "mario raceway" to "Mario Raceway",
        "wario stadium" to "Wario Stadium",
        "sherbet land" to "Sherbet Land",
        "royal raceway" to "Royal Raceway",
        "bowser's castle" to "Bowser's Castle",
        "d.k.'s jungle parkway" to "D.K.'s Jungle Parkway",
        "yoshi valley" to "Yoshi Valley",
        "banshee boardwalk" to "Banshee Boardwalk",
        "rainbow road" to "Rainbow Road",
        // Battle courses.
        "big donut" to "Big Donut",
        "block fort" to "Block Fort",
        "double deck" to "Double Deck",
        "skyscraper" to "Skyscraper",
    )

    /** The sixteen cup courses, as the game names them, in cup order. */
    val cupCourses = listOf(
        "luigi raceway", "moo moo farm", "koopa troopa beach", "kalimari desert",
        "toad's turnpike", "frappe snowland", "choco mountain", "mario raceway",
        "wario stadium", "sherbet land", "royal raceway", "bowser's castle",
        "d.k.'s jungle parkway", "yoshi valley", "banshee boardwalk", "rainbow road",
    )

    /**
     * The course's name as shown. Unknown names (mod courses) get each word's
     * first letter, and a letter after a full stop, in capitals; nothing is
     * lowered, so a name that is already cased stays as it is.
     */
    fun display(raw: String): String {
        known[raw.trim().lowercase()]?.let { return it }
        val out = StringBuilder(raw.length)
        var upper = true
        for (c in raw) {
            out.append(if (upper) c.uppercaseChar() else c)
            upper = c == ' ' || c == '.' || c == '-'
        }
        return out.toString()
    }

    /**
     * The game's own course preview picture for this course (128x78, read from
     * the player's game data like the rest of the menu art), or null for a
     * course the game has none for.
     */
    fun previewTexture(raw: String): String? {
        val key = raw.trim().lowercase()
        if (key !in known) return null
        val words = key.split(' ').joinToString("") { word ->
            word.filter { it.isLetter() }.replaceFirstChar { it.uppercaseChar() }
        }
        return "gTextureCoursePreview$words"
    }
}
