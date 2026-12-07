package app.switchback.map

import org.json.JSONArray
import org.json.JSONObject

/** The prototype's three tile sources (`TILES`). */
enum class MapLayer(
    val key: String,
    val label: String,
    val tiles: List<String>,
    val maxZoom: Int,
    val attribution: String,
) {
    Topo(
        "topo", "Topo",
        listOf("a", "b", "c").map { "https://$it.tile.opentopomap.org/{z}/{x}/{y}.png" },
        17, "© OpenStreetMap contributors, SRTM, style © OpenTopoMap (CC-BY-SA)",
    ),
    Satellite(
        "satellite", "Satellite",
        listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"),
        19, "Imagery © Esri, Maxar, Earthstar Geographics",
    ),
    Street(
        "street", "Street",
        listOf("https://tile.openstreetmap.org/{z}/{x}/{y}.png"),
        19, "© OpenStreetMap contributors",
    ),

    /**
     * NOAA electronic navigational charts (US waters), drawn by NOAA's chart display service for each
     * map tile's bounding box. Depths, channels, buoys and hazards for paddling the bay.
     */
    Chart(
        "chart", "Chart",
        listOf(
            "https://gis.charttools.noaa.gov/arcgis/rest/services/MCS/NOAAChartDisplay/MapServer/exts/MaritimeChartService/MapServer/export" +
                "?bbox={bbox-epsg-3857}&bboxSR=3857&imageSR=3857&size=256,256&format=png&transparent=false&f=image",
        ),
        18, "Chart: NOAA Office of Coast Survey. Not for navigation.",
    );

    val layerId get() = "layer-$key"

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Topo

        /**
         * One style holding all three raster sources, so switching layers only flips visibility.
         * Sources stop at each provider's max zoom and MapLibre over-zooms past it.
         */
        fun styleJson(background: String, visible: MapLayer): String {
            val sources = JSONObject()
            val layers = JSONArray().put(
                JSONObject().put("id", "background").put("type", "background")
                    .put("paint", JSONObject().put("background-color", background)),
            )
            for (l in entries) {
                sources.put(
                    "src-${l.key}",
                    JSONObject().put("type", "raster").put("tileSize", 256).put("maxzoom", l.maxZoom)
                        .put("tiles", JSONArray(l.tiles)).put("attribution", l.attribution),
                )
                layers.put(
                    JSONObject().put("id", l.layerId).put("type", "raster").put("source", "src-${l.key}")
                        .put("layout", JSONObject().put("visibility", if (l == visible) "visible" else "none")),
                )
            }
            return JSONObject().put("version", 8).put("sources", sources).put("layers", layers).toString()
        }
    }
}
