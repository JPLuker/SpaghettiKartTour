package com.izzy.kart

/**
 * Lines up the Android pause control with the game's own LAP and TIME so the
 * three share one compact top row.
 *
 * The race HUD lives in N64 coordinates (320x240). On a portrait screen the
 * tagged top group is fitted to the width (one unit = width/320 px) and its
 * y = 0 sits on the safe top line. In landscape one unit is height/240 px and
 * the HUD's left-half pieces are anchored to the screen's left edge
 * (render_texture_rectangle_wide). LAP's label starts at x = 67. The timer's
 * digits span [rowY, rowY + 16] and LAP's count is centred on its y, so the
 * game puts LAP at rowY + 8: one centre line, one baseline, level with the
 * middle of the pause control.
 */
internal data class HudRow(
    /** Pause control's left/top in px, and its size. */
    val pauseLeft: Int,
    val pauseTop: Int,
    val pauseSize: Int,
    /** Where y = 0 of the top HUD group sits, in px from the top (portrait only). */
    val safeTop: Int,
    /** Timer y in N64 units. */
    val rowY: Float,
) {
    companion object {
        const val LAP_LEFT = 67f
        const val TEXT_HEIGHT = 16f

        fun layout(width: Int, height: Int, insetLeft: Int, insetTop: Int, margin: Int, size: Int): HudRow {
            val portrait = height > width
            val top = insetTop + margin
            val unit = if (portrait) width / 320f else height / 240f
            // Just left of LAP, but never under a cutout or off the safe area.
            val left = maxOf(insetLeft + margin, ((LAP_LEFT - 5f) * unit - size).toInt())
            // Portrait: the group's y = 0 is the pause control's top edge.
            // Landscape: y = 0 is the top of the screen.
            val center = if (portrait) size / 2f else top + size / 2f
            val rowY = center / unit - TEXT_HEIGHT / 2f
            return HudRow(left, top, size, top, rowY.coerceAtLeast(2f))
        }
    }
}
