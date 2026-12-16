package dev.bags156.launcher

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import dev.bags156.launcher.data.IconRendering
import dev.bags156.launcher.data.IconShape
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Checks icon pixels on the emulator's real Android renderer. */
class IconRenderingCheckActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val passed = JSONArray()
        val result = try {
            val raw = AdaptiveIconDrawable(ColorDrawable(Color.RED), InsetDrawable(ColorDrawable(Color.BLUE), 0.25f))
            val oldBounds = Rect(raw.foreground.bounds)
            val round = IconRendering.render(raw, 100, IconShape.CIRCLE)
            val rounded = IconRendering.render(raw, 100, IconShape.ROUNDED_SQUARE)
            check(Color.alpha(round.getPixel(0, 0)) == 0 && Color.alpha(rounded.getPixel(0, 0)) == 0)
            check(Color.alpha(round.getPixel(10, 10)) == 0 && rounded.getPixel(10, 10) == Color.RED)
            passed.put("circle and rounded square have distinct masks")
            check(round.getPixel(50, 50) == Color.BLUE && round.getPixel(50, 5) == Color.RED)
            check(rounded.getPixel(50, 50) == Color.BLUE && raw.foreground.bounds == oldBounds)
            passed.put("adaptive layers keep their viewport and drawable bounds")
            check((0 until 100).any { x -> (0 until 100).any { y -> Color.alpha(round.getPixel(x, y)) in 1..254 } })
            passed.put("mask edges are antialiased")
            for (shape in IconShape.entries) {
                val legacy = IconRendering.render(ColorDrawable(Color.GREEN), 100, shape)
                check(legacy.getPixel(0, 0) == Color.GREEN && legacy.getPixel(99, 99) == Color.GREEN)
            }
            passed.put("legacy icons keep their artwork")
            val fallback = IconRendering.themed(raw, 100, Color.YELLOW, IconShape.ROUNDED_SQUARE)
            check(Color.alpha(fallback.getPixel(0, 0)) == 0 && Color.alpha(fallback.getPixel(10, 10)) == 255)
            passed.put("themed fallback uses the requested mask")
            if (Build.VERSION.SDK_INT >= 33) {
                val mono = InsetDrawable(ColorDrawable(Color.WHITE), 0.25f)
                val themed = AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.BLUE), mono)
                val bitmap = IconRendering.themed(themed, 100, Color.YELLOW, IconShape.CIRCLE)
                check(bitmap.getPixel(50, 50) == Color.YELLOW && Color.alpha(bitmap.getPixel(0, 0)) == 0)
                check(mono.colorFilter == null)
                passed.put("monochrome layers are shaped and tinted")
            }
            save("icon-probe-round.png", round)
            save("icon-probe-rounded-square.png", rounded)
            JSONObject().put("passed", true).put("checks", passed)
        } catch (e: Exception) {
            JSONObject().put("passed", false).put("checks", passed).put("error", e.toString())
        }
        File(filesDir, "icon-shape-checks.json").writeText(result.toString(2))
        finish()
    }

    private fun save(name: String, bitmap: Bitmap) {
        File(filesDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
