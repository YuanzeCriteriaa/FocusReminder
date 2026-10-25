package com.example.focusreminder

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.focusreminder.databinding.ItemAppBinding

class AppAdapter(
    private val onClick: (String, String) -> Unit
) : ListAdapter<AppAdapter.AppInfo, AppAdapter.VH>(DIFF) {

    data class AppInfo(val packageName: String, val label: String)

    class VH(val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.binding.tvLabel.text = item.label
        holder.binding.tvPackage.text = item.packageName
        holder.binding.root.setOnClickListener { onClick(item.packageName, item.label) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<AppInfo>() {
            override fun areItemsTheSame(a: AppInfo, b: AppInfo) = a.packageName == b.packageName
            override fun areContentsTheSame(a: AppInfo, b: AppInfo) = a == b
        }
    }
}
