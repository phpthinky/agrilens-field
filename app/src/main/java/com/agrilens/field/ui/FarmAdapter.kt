package com.agrilens.field.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.agrilens.field.databinding.ItemFarmBinding
import com.agrilens.field.model.FarmSize
import com.agrilens.field.model.FarmSummary

class FarmAdapter(
    private val onClick: (FarmSummary) -> Unit,
) : RecyclerView.Adapter<FarmAdapter.ViewHolder>() {

    private val items = mutableListOf<FarmSummary>()
    private var draftFarmIds: Set<Long> = emptySet()

    fun setDraftFarmIds(ids: Set<Long>) {
        draftFarmIds = ids
        notifyDataSetChanged()
    }

    fun submitList(newItems: List<FarmSummary>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemFarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemFarmBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(farm: FarmSummary) {
            binding.textName.text = farm.name
            binding.textMeta.text = listOfNotNull(
                farm.farm_type,
                FarmSize.describe(farm.area_hectares, farm.mapped_area_hectares),
            ).joinToString(" · ").ifEmpty { "—" } +
                if (farm.id in draftFarmIds) "\n⚠ Boundary captured on this phone, not uploaded yet" else ""
            binding.textAddress.text = farm.address ?: farm.barangay
            binding.root.setOnClickListener { onClick(farm) }
        }
    }
}
