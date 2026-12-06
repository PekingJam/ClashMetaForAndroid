package com.github.kr328.clash.design.adapter

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.github.kr328.clash.design.HookLogDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.util.layoutInflater
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HookLogAdapter : RecyclerView.Adapter<HookLogAdapter.Holder>() {
    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val titleView: TextView = view.findViewById(R.id.title_view)
        val messageView: TextView = view.findViewById(R.id.message_view)
    }

    var entries: List<HookLogDesign.LogEntryView> = emptyList()

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return Holder(parent.context.layoutInflater.inflate(R.layout.adapter_hook_log, parent, false))
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val entry = entries[position]

        val level = when (entry.level) {
            HookLogDesign.LEVEL_DEBUG -> "D"
            HookLogDesign.LEVEL_INFO -> "I"
            HookLogDesign.LEVEL_WARN -> "W"
            HookLogDesign.LEVEL_ERROR -> "E"
            else -> "?"
        }

        holder.titleView.text = "%s %s [%s]".format(
            level,
            dateFormat.format(Date(entry.timestamp)),
            entry.source,
        )

        holder.messageView.text = if (entry.stackTrace.isNullOrEmpty()) {
            entry.message
        } else {
            "%s\n%s".format(entry.message, entry.stackTrace)
        }
    }

    override fun getItemCount(): Int {
        return entries.size
    }
}
