package com.izzy.kart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/**
 * The Grand Prix results as one screen of SpaghettiKartTour's own, in place of
 * the stock split layout: this race's finishing order and the cup standings,
 * side by side in landscape and stacked in portrait, on the menus' backdrop.
 *
 * Every number is the engine's (TourState.standings): who finished where, the
 * points this race gives, and the cup totals as the game counts them up, so
 * the screen counts along with the game's own scoreboard. Nothing is worked
 * out here except the order of the standings list (by points, ties by this
 * race's order). A lost race (5th or worse) gives no points; the screen says
 * what it takes to go on, and the Retry / Quit choice is the game's own.
 *
 * The actions (Next Race, Retry, Quit Cup) are separate views laid over the
 * bottom of this one (TourUi); [actionsHeight] keeps the lists clear of them.
 */
internal class ResultsView(context: Context) : View(context) {
    private val kit = UiKit.get(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var standings: List<TourState.Standing> = emptyList()
    private var place = 0
    private var lost = false
    private var finishing = false
    private var cupRace = 0
    var cup = ""
    var course = ""
    var insets = Rect()
    /** Room kept free at the bottom for the action buttons, in px. */
    var actionsHeight = 0

    fun show(state: TourState) {
        val nextFinishing = state.resultsPhase == TourState.RESULTS_FINISHING
        val next = if (nextFinishing) emptyList() else state.standings()
        val nextLost = state.resultsPhase == TourState.RESULTS_LOST
        if (next != standings || nextFinishing != finishing ||
            nextLost != lost || state.place != place || state.cupRace != cupRace) {
            standings = next
            finishing = nextFinishing
            lost = nextLost
            place = state.place
            cupRace = state.cupRace
            invalidate()
        }
    }

    /** The cup standings' order: most points first; ties keep this race's order. */
    internal fun cupOrder(): List<TourState.Standing> =
        standings.withIndex().sortedWith(compareByDescending<IndexedValue<TourState.Standing>> { it.value.cupPoints }
            .thenBy { it.index }).map { it.value }

    internal val placementTitle: String
        get() = if (place in 1..8) "You finished ${ordinal(place)}" else "Race results"

    override fun onDraw(canvas: Canvas) {
        Brand.menuFallback(canvas, width, height)
        val portrait = height > width
        val m = kit.dp(16f)
        val left = insets.left + m
        val right = width - insets.right - m
        // Portrait: the heading below the Quit Cup chip's row. Landscape: beside
        // the chip, so the lists get the height.
        var top = insets.top + m + if (portrait) kit.dp(58f) else 0f
        val headLeft = if (portrait) left else left + kit.dp(150f)

        // Heading: where the player finished, and the race it was.
        val headSize = kit.dp(if (portrait) 34f else 26f)
        kit.heading(canvas, placementTitle, headLeft, top + headSize, headSize)
        top += headSize + kit.dp(4f)
        val where = listOf(cup, course.takeIf { it.isNotBlank() }?.let { CourseNames.display(it) }, "Race ${cupRace + 1} of 4")
            .filter { !it.isNullOrBlank() }.joinToString("  ·  ")
        kit.label(canvas, where, headLeft, top + kit.dp(16f), kit.dp(if (portrait) 16f else 14f), 0xd9ffffff.toInt())
        top += kit.dp(24f)
        if (finishing) {
            kit.label(canvas, "Preparing standings…", headLeft, top + kit.dp(17f),
                kit.dp(if (portrait) 17f else 15f), Brand.GOLD, kit.textBold)
            return
        }
        if (lost) {
            kit.label(canvas, "Finish 4th or better to go on in the cup. No points this race.", headLeft,
                top + kit.dp(16f), kit.dp(15f), Brand.GOLD, kit.textBold)
            top += kit.dp(24f)
        }
        top += kit.dp(8f)

        val bottom = height - insets.bottom - m - actionsHeight
        if (bottom - top < kit.dp(100f)) return
        val gap = kit.dp(14f)
        if (lost) {
            list(canvas, RectF(left, top, right, bottom), "This race", standings, race = true)
        } else if (portrait) {
            val mid = top + (bottom - top) / 2
            list(canvas, RectF(left, top, right, mid - gap / 2), "This race", standings, race = true)
            list(canvas, RectF(left, mid + gap / 2, right, bottom), "Cup standings", cupOrder(), race = false)
        } else {
            val mid = left + (right - left) / 2
            list(canvas, RectF(left, top, mid - gap / 2, bottom), "This race", standings, race = true)
            list(canvas, RectF(mid + gap / 2, top, right, bottom), "Cup standings", cupOrder(), race = false)
        }
    }

    /** One glass panel: a title, then eight rows, the player's row picked out in gold. */
    private fun list(canvas: Canvas, box: RectF, title: String, rows: List<TourState.Standing>, race: Boolean) {
        kit.panel(canvas, box)
        val pad = kit.dp(12f)
        val titleSize = kit.dp(18f)
        kit.label(canvas, title.uppercase(), box.left + pad + kit.dp(8f), box.top + pad + titleSize * 0.8f, titleSize,
            Color.WHITE, kit.display)
        val rowTop = box.top + pad + titleSize + kit.dp(6f)
        val rowH = ((box.bottom - pad - rowTop) / 8f).coerceAtMost(kit.dp(40f))
        val textSize = (rowH * 0.5f).coerceIn(kit.dp(11f), kit.dp(18f))
        rows.forEachIndexed { i, row ->
            val y = rowTop + i * rowH
            val inset = kit.dp(8f) + (rowH * 0.22f) * (1f - i / 8f) // follows the panel's slant
            if (row.human) {
                paint.color = Brand.GOLD
                canvas.drawRect(box.left + inset, y + rowH * 0.08f, box.right - pad, y + rowH * 0.92f, paint)
            }
            val ink = if (row.human) Brand.NAVY else Color.WHITE
            val base = y + rowH / 2 + textSize * 0.36f
            val rank = i + 1
            kit.label(canvas, "$rank", box.left + inset + kit.dp(8f), base, textSize, ink, kit.display, shadow = !row.human)
            kit.label(canvas, row.driver, box.left + inset + kit.dp(8f) + textSize * 1.6f, base, textSize, ink,
                kit.textBold, shadow = !row.human)
            val points = when {
                race && row.scored && row.racePoints > 0 -> "+${row.racePoints}"
                race -> ""
                else -> "${row.cupPoints}"
            }
            if (points.isNotEmpty()) {
                kit.label(canvas, points, box.right - pad - kit.dp(8f), base, textSize, ink, kit.display,
                    Paint.Align.RIGHT, shadow = !row.human)
            }
        }
    }

    companion object {
        fun ordinal(n: Int) = "$n" + when {
            n % 100 in 11..13 -> "th"
            n % 10 == 1 -> "st"
            n % 10 == 2 -> "nd"
            n % 10 == 3 -> "rd"
            else -> "th"
        }
    }
}
