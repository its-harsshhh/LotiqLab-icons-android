package com.lotiqlab.icons

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The evaluator against the golden samples every LotiqLab player must match
 * (written by the reference player, src/engine/icons/lqi.ts).
 */
class GoldenTest {
    private val golden = JSONObject(javaClass.classLoader!!.getResource("golden.json")!!.readText())

    private fun near(a: DoubleArray, b: JSONArray, what: String) {
        assertEquals("$what count", b.length(), a.size)
        for (i in a.indices) assertTrue("$what[$i]: ${a[i]} ≠ ${b.getDouble(i)}", abs(a[i] - b.getDouble(i)) < 1e-3)
    }

    private fun check(got: DrawLayer, want: JSONObject, at: String) {
        assertEquals("$at layer", want.getInt("index"), got.index)
        near(got.matrix, want.getJSONArray("matrix"), "$at matrix")
        val paths = want.getJSONArray("paths")
        assertEquals("$at paths", paths.length(), got.paths.size)
        got.paths.forEachIndexed { i, p ->
            near(p.v, paths.getJSONObject(i).getJSONArray("v"), "$at path")
            assertEquals(paths.getJSONObject(i).getBoolean("c"), p.closed)
        }
        val paints = want.getJSONArray("paints")
        assertEquals("$at paints", paints.length(), got.paints.size)
        got.paints.forEachIndexed { i, p ->
            val q = paints.getJSONObject(i)
            assertEquals(q.getString("k") == "s", p.stroke)
            assertTrue("$at opacity", abs(p.opacity - q.getDouble("opacity")) < 1e-3)
            if (q.has("width")) assertTrue("$at width", abs(p.width!! - q.getDouble("width")) < 1e-3)
        }
        val trim = want.optJSONObject("trim")
        assertEquals("$at trim", trim == null, got.trim == null)
        if (trim != null) near(doubleArrayOf(got.trim!!.from, got.trim.to), JSONArray(listOf(trim.getDouble("from"), trim.getDouble("to"))), "$at trim")
        val masks = want.getJSONArray("masks")
        assertEquals("$at masks", masks.length(), got.masks.size)
        got.masks.forEachIndexed { i, m -> near(m.v, masks.getJSONObject(i).getJSONArray("v"), "$at mask") }
        val matte = want.optJSONObject("matte")
        assertEquals("$at matte", matte == null, got.matte == null)
        if (matte != null) check(got.matte!!, matte, "$at matte")
    }

    @Test
    fun matchesTheGoldenSamples() {
        val icons = golden.getJSONObject("icons")
        val docs = icons.keys().asSequence().associateWith { LqiDocument.parse(icons.getJSONObject(it).toString()) }
        val samples = golden.getJSONArray("samples")
        assertTrue(samples.length() > 100)
        for (i in 0 until samples.length()) {
            val s = samples.getJSONObject(i)
            val doc = docs.getValue(s.getString("slug"))
            val m = if (s.getString("motion") == "strong") doc.strong else doc.light
            val anim = if (s.getString("which") == "back") m.back!! else m.play
            val look = s.getJSONObject("look")
            val style = when (look.optString("style")) { "solid" -> LotiqLabIconStyle.Solid; "duotone" -> LotiqLabIconStyle.Duotone; else -> LotiqLabIconStyle.Outline }
            val got = evaluate(anim, s.getDouble("frame"), LookValues(style, look.optDouble("weight", 2.0)))
            val draw = s.getJSONArray("draw")
            val at = "${s.getString("slug")}/${s.getString("motion")}/${s.getString("which")}@${s.getDouble("frame")}"
            assertEquals("$at layers", draw.length(), got.size)
            got.forEachIndexed { j, d -> check(d, draw.getJSONObject(j), at) }
        }
    }

    @Test
    fun easesLikeCss() {
        assertTrue(abs(ease(doubleArrayOf(0.42, 0.0, 0.58, 1.0), 0.5) - 0.5) < 1e-9)
    }

    @Test
    fun mapsLooks() {
        assertEquals(1.0, LookValues(LotiqLabIconStyle.Outline, 1.5).opacity["outline.light"])
        assertEquals(2.7, LookValues(LotiqLabIconStyle.Outline, 2.7).width, 0.0)
        assertEquals(0.18, LookValues(LotiqLabIconStyle.Duotone, 2.0).opacity["tint"])
    }
}
