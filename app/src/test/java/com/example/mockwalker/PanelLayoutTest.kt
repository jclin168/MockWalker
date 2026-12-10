package com.example.mockwalker

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.example.mockwalker.databinding.ActivityMainBinding
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The bottom panel and the search bar must leave at least half the screen to the map in Route mode,
 * the tallest mode. Measured on the real layout, not an estimate.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelLayoutTest {

    @Test
    @Config(qualifiers = "w443dp-h986dp-390dpi") // the user's Pixel 10 Pro XL: 1080x2404, density 390
    fun usersPhoneKeepsHalfTheScreenForTheMap() = assertMapAtLeastHalf()

    @Test
    @Config(qualifiers = "w412dp-h915dp-420dpi") // a common mid-size phone, e.g. Pixel 7/8
    fun midSizePhoneKeepsHalfTheScreenForTheMap() = assertMapAtLeastHalf()

    private fun assertMapAtLeastHalf() {
        val ctx = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_MockWalker)
        val b = ActivityMainBinding.inflate(LayoutInflater.from(ctx))
        // Route mode while a walk runs: route controls shown, two-line status
        b.circleGroup.visibility = View.GONE
        b.landmarkGroup.visibility = View.GONE
        b.routeGroup.visibility = View.VISIBLE
        b.tvCenter.text = "Route: 12 waypoints"
        b.btnStart.text = "Stop"
        b.tvSpeed.text = "15.0 km/h ±5 (now 13.2)"
        b.tvStatus.text = "Walking the red route, 1234 m\nLength 1234 m, one pass 4 min 56 s"

        val res = ctx.resources
        val dm = res.displayMetrics
        // the window loses the status and navigation bars
        val windowH = dm.heightPixels - (24 + 48) * dm.density
        b.root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(windowH.toInt(), View.MeasureSpec.EXACTLY)
        )
        val panel = b.panel.measuredHeight + verticalMargins(b.panel)
        val search = b.searchCard.measuredHeight + verticalMargins(b.searchCard)
        val used = (panel + search) / windowH
        println(
            String.format(
                java.util.Locale.US,
                "panel %d px, search %d px, %.0f%% of %d px window",
                panel,
                search,
                used * 100,
                windowH.toInt()
            )
        )
        assertTrue("panel + search bar take ${(used * 100).toInt()}% of the screen", used <= 0.5)
    }

    private fun verticalMargins(v: View): Int =
        (v.layoutParams as ViewGroup.MarginLayoutParams).let { it.topMargin + it.bottomMargin }
}
