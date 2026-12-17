package com.alexis.btfar

import org.json.JSONException
import org.json.JSONObject

/** [banded]: concentric bands around the phone, a chosen number of them. The others have one part per zone. */
enum class GaugeShape(val label: String, val banded: Boolean = false) {
    RINGS("Cercles", banded = true),
    /** Like a parking sensor: arcs further and further away, the one where the device is lights up. */
    ARCS("Arcs", banded = true),
    DIAL("Cadran"),
    LINE("Ligne"),
}
enum class GaugeTexture(val label: String) { SOLID("Plein"), DASHES("Tirets"), DOTS("Points") }
enum class GaugeFill(val label: String) { HERE("Ici seulement"), PROGRESS("Jusqu'au repère") }
enum class GaugePalette(val label: String) { THEME("Téléphone"), TRAFFIC("Feu tricolore"), SINGLE("Une seule") }
enum class GaugeMarker(val label: String) { NONE("Aucun"), DEVICE("Appareil"), DOT("Point"), BAR("Trait") }

/** How one [GaugeShape] is drawn. Each shape keeps its own style. Lengths are in dp. */
data class GaugeStyle(
    val thickness: Int,
    val gap: Int,
    /** Percentage of the available width. */
    val size: Int = 100,
    /** How many rings or arcs. */
    val bands: Int = 3,
    /** Opening of the arcs and of the dial, in degrees. */
    val sweep: Int = 180,
    val texture: GaugeTexture = GaugeTexture.SOLID,
    val rounded: Boolean = true,
    val fill: GaugeFill = GaugeFill.HERE,
    /** Zones as wide as their range of signal, rather than all equal. */
    val toScale: Boolean = false,
    val palette: GaugePalette = GaugePalette.THEME,
    /** Opacity of the other zones, in percent. */
    val idle: Int = 22,
    val marker: GaugeMarker = GaugeMarker.DEVICE,
    val markerSize: Int = 44,
    /** On the rings, the marker also turns as it goes away, which makes its moves easier to see. */
    val spiral: Boolean = false,
    val legend: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("thickness", thickness).put("gap", gap).put("size", size).put("bands", bands).put("sweep", sweep)
        .put("texture", texture.name).put("rounded", rounded).put("fill", fill.name).put("toScale", toScale)
        .put("palette", palette.name).put("idle", idle)
        .put("marker", marker.name).put("markerSize", markerSize).put("spiral", spiral).put("legend", legend)

    companion object {
        val THICKNESS = 2..48
        val GAP = 0..32
        val SIZE = 50..100
        val BANDS = 3..9
        val SWEEP = 120..300
        val IDLE = 5..100
        val MARKER_SIZE = 16..72

        fun default(shape: GaugeShape) = when (shape) {
            GaugeShape.RINGS -> GaugeStyle(thickness = 26, gap = 6, size = 90)
            GaugeShape.ARCS -> GaugeStyle(thickness = 14, gap = 10, bands = 5, marker = GaugeMarker.NONE)
            GaugeShape.DIAL -> GaugeStyle(thickness = 28, gap = 6)
            GaugeShape.LINE -> GaugeStyle(thickness = 24, gap = 4)
        }

        /** Missing or unknown values fall back to the default, out of range ones are brought back. */
        fun fromJson(shape: GaugeShape, o: JSONObject): GaugeStyle {
            val d = default(shape)
            return GaugeStyle(
                thickness = o.optInt("thickness", d.thickness).coerceIn(THICKNESS),
                gap = o.optInt("gap", d.gap).coerceIn(GAP),
                size = o.optInt("size", d.size).coerceIn(SIZE),
                bands = o.optInt("bands", d.bands).coerceIn(BANDS),
                sweep = o.optInt("sweep", d.sweep).coerceIn(SWEEP),
                texture = o.enum("texture", d.texture),
                rounded = o.optBoolean("rounded", d.rounded),
                fill = o.enum("fill", d.fill),
                toScale = o.optBoolean("toScale", d.toScale),
                palette = o.enum("palette", d.palette),
                idle = o.optInt("idle", d.idle).coerceIn(IDLE),
                marker = o.enum("marker", d.marker),
                markerSize = o.optInt("markerSize", d.markerSize).coerceIn(MARKER_SIZE),
                spiral = o.optBoolean("spiral", d.spiral),
                legend = o.optBoolean("legend", d.legend),
            )
        }

        private inline fun <reified T : Enum<T>> JSONObject.enum(key: String, default: T): T =
            enumValues<T>().firstOrNull { it.name == optString(key) } ?: default

        fun mapToJson(styles: Map<GaugeShape, GaugeStyle>): String =
            JSONObject().apply { styles.forEach { (shape, style) -> put(shape.name, style.toJson()) } }.toString()

        fun mapFromJson(text: String?): Map<GaugeShape, GaugeStyle> {
            val all = try { JSONObject(text.orEmpty()) } catch (_: JSONException) { JSONObject() }
            return GaugeShape.entries.associateWith { fromJson(it, all.optJSONObject(it.name) ?: JSONObject()) }
        }
    }
}
