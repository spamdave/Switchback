package app.switchback.map

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MapLayerTest {
    @Test fun styleHasEveryLayerWithOnlyTheChosenOneVisible() {
        val style = JSONObject(MapLayer.styleJson("#EEF1E6", MapLayer.Satellite))
        assertEquals(8, style.getInt("version"))
        val sources = style.getJSONObject("sources")
        assertEquals(4, sources.length())
        assertEquals(17, sources.getJSONObject("src-topo").getInt("maxzoom"))
        assertEquals(3, sources.getJSONObject("src-topo").getJSONArray("tiles").length())

        val layers = style.getJSONArray("layers")
        assertEquals("background", layers.getJSONObject(0).getString("id"))
        val visible = (1 until layers.length()).map { layers.getJSONObject(it) }
            .filter { it.getJSONObject("layout").getString("visibility") == "visible" }
            .map { it.getString("id") }
        assertEquals(listOf("layer-satellite"), visible)
        val chart = sources.getJSONObject("src-chart").getJSONArray("tiles").getString(0)
        assertEquals(true, chart.contains("{bbox-epsg-3857}"))
    }

    @Test fun unknownKeyFallsBackToTopo() {
        assertEquals(MapLayer.Topo, MapLayer.from("nope"))
        assertEquals(MapLayer.Street, MapLayer.from("street"))
        assertEquals(MapLayer.Chart, MapLayer.from("chart"))
    }
}
