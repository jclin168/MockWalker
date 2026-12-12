package com.example.mockwalker

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.example.mockwalker.databinding.ActivityMainBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Measured on the real layout, not estimated: in Route mode (the tallest) the bottom panel and the
 * search bar leave at least half the screen to the map, and starting a walk moves nothing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelLayoutTest {

    @Test
    @Config(qualifiers = "w443dp-h986dp-390dpi") // the user's Pixel 10 Pro XL: 1080x2404, density 390
    fun usersPhoneKeepsHalfTheScreenForTheMap() = assertMapAtLeastHalf(routePanel(walking = true))

    @Test
    @Config(qualifiers = "w412dp-h915dp-420dpi") // a common mid-size phone, e.g. Pixel 7/8
    fun midSizePhoneKeepsHalfTheScreenForTheMap() = assertMapAtLeastHalf(routePanel(walking = true))

    @Test
    @Config(qualifiers = "w443dp-h986dp-390dpi")
    fun placingCircleTourCentersAlsoKeepsHalfTheScreenForTheMap() =
        assertMapAtLeastHalf(routePanel(walking = true, placingTour = true))

    /** Start → Stop, a longer header, the live speed and a second status line must not shift any control. */
    @Test
    @Config(qualifiers = "w443dp-h986dp-390dpi")
    fun startingAWalkMovesNothingOnThePanel() {
        val idle = positions(routePanel(walking = false))
        val walking = positions(routePanel(walking = true))
        idle.keys.forEach { assertEquals("$it moved", idle[it], walking[it]) }
    }

    @Test
    @Config(qualifiers = "w443dp-h986dp-390dpi")
    fun startAndCollapseAreFingerSized() {
        val b = routePanel(walking = false)
        val minPx = 48 * b.root.resources.displayMetrics.density - 1
        listOf(b.btnStart, b.btnCollapse).forEach {
            assertTrue("${it.text} is ${it.height} x ${it.width} px", it.height >= minPx && it.width >= minPx)
        }
        assertTrue("Start is the wider target", b.btnStart.width > b.btnCollapse.width)
    }

    private fun routePanel(walking: Boolean, placingTour: Boolean = false): ActivityMainBinding {
        val ctx = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_MockWalker)
        val b = ActivityMainBinding.inflate(LayoutInflater.from(ctx))
        b.circleGroup.visibility = View.GONE
        b.landmarkGroup.visibility = View.GONE
        b.routeGroup.visibility = View.VISIBLE
        if (placingTour) {
            // the Circle tour bar replaces the end modes and both edit rows
            listOf(b.endGroup, b.routeRowEdit, b.routeRowTransform).forEach { it.visibility = View.GONE }
            b.tourBar.visibility = View.VISIBLE
        }
        if (walking) {
            b.tvCenter.text = "\"Morning loop around the park\": 128 waypoints"
            b.btnStart.text = "Stop"
            b.tvSpeed.text = "15.0 km/h ±5 (now 13.2)"
            b.tvStatus.text = "Walking the red route, 1234 m\nLength 1234 m, one pass 4 min 56 s"
        } else {
            b.tvCenter.text = "Route: 3 waypoints"
            b.btnStart.text = "Start"
            b.tvSpeed.text = "15.0 km/h"
            b.tvStatus.text = "Length 320 m, one pass 1 min 17 s"
        }
        val dm = ctx.resources.displayMetrics
        b.root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(windowHeight(b).toInt(), View.MeasureSpec.EXACTLY)
        )
        b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
        return b
    }

    /** The window loses the status and navigation bars. */
    private fun windowHeight(b: ActivityMainBinding): Float {
        val dm = b.root.resources.displayMetrics
        return dm.heightPixels - (24 + 48) * dm.density
    }

    private fun assertMapAtLeastHalf(b: ActivityMainBinding) {
        val windowH = windowHeight(b)
        val panel = b.panel.measuredHeight + verticalMargins(b.panel)
        val search = b.searchCard.measuredHeight + verticalMargins(b.searchCard)
        val used = (panel + search) / windowH
        println(
            String.format(
                java.util.Locale.US,
                "panel %d px, search %d px, %.0f%% of window",
                panel,
                search,
                used * 100
            )
        )
        assertTrue("panel + search bar take ${(used * 100).toInt()}% of the screen", used <= 0.5)
    }

    /** Screen box of every control a finger aims at. */
    private fun positions(b: ActivityMainBinding): Map<String, List<Int>> = mapOf(
        "panel" to b.panel,
        "Start" to b.btnStart,
        "collapse" to b.btnCollapse,
        "modes" to b.modeGroup,
        "end modes" to b.endGroup,
        "Undo row" to b.routeRowEdit,
        "Shapes row" to b.routeRowTransform,
        "speed slider" to b.sliderSpeed,
        "random switch" to b.switchRandomSpeed,
        "drift switch" to b.switchGpsDrift,
        "status" to b.tvStatus
    ).mapValues { (_, v) -> box(v) }

    private fun box(v: View): List<Int> {
        var x = 0
        var y = 0
        var cur: View? = v
        while (cur != null) {
            x += cur.left
            y += cur.top
            cur = cur.parent as? View
        }
        return listOf(x, y, v.width, v.height)
    }

    private fun verticalMargins(v: View): Int =
        (v.layoutParams as ViewGroup.MarginLayoutParams).let { it.topMargin + it.bottomMargin }
}
