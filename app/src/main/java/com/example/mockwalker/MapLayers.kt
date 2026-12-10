package com.example.mockwalker

import android.content.Context
import android.graphics.Color
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay

/** The map's base tiles: OpenStreetMap, or Esri imagery with optional label layers on top. */
class MapLayers(private val map: MapView, context: Context) {
    private val context = context.applicationContext

    private val labelOverlays = mutableListOf<TilesOverlay>() // hybrid only

    private fun esriSource(name: String, service: String) =
        object : OnlineTileSourceBase(
            name,
            0,
            19,
            256,
            "",
            arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/$service/MapServer/tile/"),
            "Tiles © Esri"
        ) {
            override fun getTileURLString(index: Long): String =
                baseUrl + MapTileIndex.getZoom(index) + "/" + MapTileIndex.getY(index) + "/" + MapTileIndex.getX(index)
        }

    private val satelliteSource by lazy { esriSource("EsriWorldImagery", "World_Imagery") }
    private val labelSource by lazy { esriSource("EsriPlaces", "Reference/World_Boundaries_and_Places") }
    private val roadSource by lazy { esriSource("EsriTransport", "Reference/World_Transportation") }

    private fun labelTiles(src: OnlineTileSourceBase) =
        TilesOverlay(MapTileProviderBasic(context, src), context).apply {
            loadingBackgroundColor = Color.TRANSPARENT
            loadingLineColor = Color.TRANSPARENT
        }

    /** OpenStreetMap or Esri imagery, with Esri road and place labels on top for hybrid. */
    fun apply(type: MapType) {
        map.setTileSource(if (type.satellite) satelliteSource else TileSourceFactory.MAPNIK)
        labelOverlays.forEach {
            map.overlays.remove(it)
            it.onDetach(map)
        }
        labelOverlays.clear()
        if (type.labels) {
            // roads under place names, right above the base tiles and below everything drawn
            labelOverlays += labelTiles(roadSource)
            labelOverlays += labelTiles(labelSource)
            map.overlays.addAll(0, labelOverlays)
        }
        map.invalidate()
    }
}
