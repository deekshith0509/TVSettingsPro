package com.deekshith.tvsettingspro.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import com.deekshith.tvsettingspro.R

sealed class SettingsItem {
    data class Header(val title: String) : SettingsItem()
    data class Row(
        val title: String,
        val value: String = "",
        val tag: Any? = null
    ) : SettingsItem()
}

class SettingsAdapter(
    private val ctx: Context,
    private val items: MutableList<SettingsItem> = mutableListOf()
) : BaseAdapter() {

    private val inflater = LayoutInflater.from(ctx)

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ROW = 1
    }

    override fun getCount() = items.size
    override fun getItem(pos: Int) = items[pos]
    override fun getItemId(pos: Int) = pos.toLong()
    override fun getViewTypeCount() = 2
    override fun getItemViewType(pos: Int) = when (items[pos]) {
        is SettingsItem.Header -> TYPE_HEADER
        is SettingsItem.Row    -> TYPE_ROW
    }
    // Headers must be non-selectable/non-focusable. ListView only honours
    // isEnabled(pos) when areAllItemsEnabled() returns false.
    override fun areAllItemsEnabled() = false
    override fun isEnabled(pos: Int) = items[pos] is SettingsItem.Row

    fun update(newItems: List<SettingsItem>) {
        if (items == newItems) return
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun setValue(rowTitle: String, value: String) {
        val idx = items.indexOfFirst { it is SettingsItem.Row && it.title == rowTitle }
        if (idx >= 0) {
            val r = items[idx] as SettingsItem.Row
            items[idx] = r.copy(value = value)
            notifyDataSetChanged()
        }
    }

    private class HeaderHolder(val tvHeader: TextView)
    private class RowHolder(val tvTitle: TextView, val tvValue: TextView)

    override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
        return when (val item = items[pos]) {
            is SettingsItem.Header -> {
                val view = convertView
                    ?: inflater.inflate(R.layout.item_section_header, parent, false).also {
                        it.tag = HeaderHolder(it.findViewById(R.id.tv_header))
                    }
                (view.tag as HeaderHolder).tvHeader.text = item.title
                view
            }
            is SettingsItem.Row -> {
                val view = convertView
                    ?: inflater.inflate(R.layout.item_setting_row, parent, false).also {
                        it.tag = RowHolder(
                            it.findViewById(R.id.tv_row_title),
                            it.findViewById(R.id.tv_row_value)
                        )
                    }
                (view.tag as RowHolder).apply {
                    tvTitle.text = item.title
                    tvValue.text = item.value
                }
                view
            }
        }
    }
}
