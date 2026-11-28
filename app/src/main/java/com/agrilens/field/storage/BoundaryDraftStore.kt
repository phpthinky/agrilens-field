package com.agrilens.field.storage

import android.content.Context
import com.agrilens.field.model.BoundaryPoint
import com.google.gson.Gson

/** A boundary captured on the phone that hasn't been uploaded yet (e.g. no signal on the farm). */
data class BoundaryDraft(
    val farmId: Long,
    val farmName: String,
    val points: List<BoundaryPoint>,
    /** Farm's updated_at when the draft was started; "unknown" when it was started offline. */
    val baseUpdatedAt: String?,
    val savedAt: Long,
)

class BoundaryDraftStore(context: Context) {

    private val prefs = context.getSharedPreferences("boundary_drafts", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(farmId: Long): BoundaryDraft? = runCatching {
        prefs.getString(key(farmId), null)?.let { gson.fromJson(it, BoundaryDraft::class.java) }
    }.getOrNull()

    fun save(draft: BoundaryDraft) {
        prefs.edit().putString(key(draft.farmId), gson.toJson(draft)).apply()
    }

    fun delete(farmId: Long) {
        prefs.edit().remove(key(farmId)).apply()
    }

    fun farmIds(): Set<Long> =
        prefs.all.keys.mapNotNull { it.removePrefix(PREFIX).toLongOrNull() }.toSet()

    private fun key(farmId: Long) = "$PREFIX$farmId"

    private companion object {
        const val PREFIX = "farm_"
    }
}
