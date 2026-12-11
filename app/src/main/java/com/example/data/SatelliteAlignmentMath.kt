package com.example.data

import android.hardware.GeomagneticField
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class DishLookAngles(
    val trueAzimuthDeg: Double,
    val magneticAzimuthDeg: Double,
    val elevationDeg: Double,
    val lnbSkewDeg: Double,
    val magneticDeclinationDeg: Double
)

object SatelliteAlignmentMath {
    private const val EARTH_RADIUS_KM = 6371.0
    private const val GEO_ORBIT_RADIUS_KM = 42164.0

    /**
     * Computes True Azimuth, Magnetic Azimuth, Elevation, and LNB Skew
     * for a geostationary satellite at [satLonDeg] from observer [userLatDeg], [userLonDeg].
     */
    fun calculateLookAngles(
        userLatDeg: Double,
        userLonDeg: Double,
        satLonDeg: Double,
        altitudeMeters: Float = 50f
    ): DishLookAngles {
        val latRad = Math.toRadians(userLatDeg)
        val deltaLonRad = Math.toRadians(satLonDeg - userLonDeg)

        // True Azimuth from North (0..360)
        val azRad = atan2(
            sin(deltaLonRad),
            -cos(latRad) * 0.0 + sin(latRad) * cos(deltaLonRad)
        )
        // Standard geostationary azimuth formula:
        // Az = 180 + atan2(tan(deltaLon), sin(lat)) when lat > 0 (Northern Hemisphere)
        val rawAzRad = atan2(sin(deltaLonRad), cos(latRad) * 0.0 - sin(latRad) * cos(deltaLonRad))
        // Let's use exact vector formula:
        // East = sin(deltaLon), North = -sin(lat)*cos(deltaLon)
        val east = sin(deltaLonRad)
        val north = -sin(latRad) * cos(deltaLonRad)
        var trueAz = Math.toDegrees(atan2(east, north))
        if (trueAz < 0.0) trueAz += 360.0

        // Elevation angle
        val cosPsi = cos(latRad) * cos(deltaLonRad)
        val ratio = EARTH_RADIUS_KM / GEO_ORBIT_RADIUS_KM
        val num = cosPsi - ratio
        val den = sqrt((1.0 - cosPsi * cosPsi).coerceAtLeast(1e-9))
        val elevationDeg = Math.toDegrees(atan2(num, den))

        // LNB Skew (clockwise looking into dish when negative, counter-clockwise when positive)
        val skewDeg = Math.toDegrees(atan2(sin(deltaLonRad), sin(latRad).let { if (kotlin.math.abs(it) < 1e-4) 1e-4 else it }))

        // Magnetic declination using Android GeomagneticField
        val geoField = GeomagneticField(
            userLatDeg.toFloat(),
            userLonDeg.toFloat(),
            altitudeMeters,
            System.currentTimeMillis()
        )
        val declination = geoField.declination.toDouble()
        var magAz = (trueAz - declination) % 360.0
        if (magAz < 0.0) magAz += 360.0

        return DishLookAngles(
            trueAzimuthDeg = trueAz,
            magneticAzimuthDeg = magAz,
            elevationDeg = elevationDeg,
            lnbSkewDeg = -skewDeg,
            magneticDeclinationDeg = declination
        )
    }

    fun shortestAngleDiffDeg(targetDeg: Double, currentDeg: Double): Double {
        var diff = (targetDeg - currentDeg) % 360.0
        if (diff > 180.0) diff -= 360.0
        if (diff < -180.0) diff += 360.0
        return diff
    }
}
