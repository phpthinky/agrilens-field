package com.agrilens.field.model

/** One boundary corner. `samples` = GPS readings averaged into it (null for points made on the website). */
data class BoundaryPoint(
    val lat: Double,
    val lng: Double,
    val source: String = "live",
    val accuracy: Double? = null,
    val samples: Int? = null,
)

data class FarmBoundary(
    val id: Long,
    val name: String,
    val farmer_name: String?,
    val barangay: String?,
    val area_hectares: String?,
    val mapped_area_hectares: Double?,
    val polygon_coordinates: List<BoundaryPoint>?,
    val updated_at: String?,
)

data class FarmBoundaryResponse(val farm: FarmBoundary?, val message: String? = null)

data class SaveBoundaryRequest(
    val polygon_coordinates: List<BoundaryPoint>,
    val base_updated_at: String?,
    val force: Boolean = false,
)
