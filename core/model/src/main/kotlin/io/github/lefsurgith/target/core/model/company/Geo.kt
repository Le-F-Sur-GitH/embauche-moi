package io.github.lefsurgith.target.core.model.company

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Great-circle distance in km (haversine), accurate to well under 1% at department scale. */
fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0088
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

/** Department code from a postal code: "13290" -> "13", "20100" -> "2A"/"2B" unknown -> null, "97411" -> "974". */
fun departmentFromPostalCode(postalCode: String?): String? {
    val cp = postalCode?.trim() ?: return null
    if (!cp.matches(Regex("^\\d{5}$"))) return null
    return when {
        cp.startsWith("97") || cp.startsWith("98") -> cp.take(3)

        // Corsica shares "20": the API's own department code must be used instead.
        cp.startsWith("20") -> null

        else -> cp.take(2)
    }
}
