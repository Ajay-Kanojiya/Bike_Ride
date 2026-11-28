package com.bikeride.core.maps

import androidx.compose.runtime.compositionLocalOf
import com.bikeride.core.model.MapLayer

/** The rider's chosen base map; provided once at the app root so every map follows it. */
val LocalMapLayer = compositionLocalOf { MapLayer.STANDARD }
