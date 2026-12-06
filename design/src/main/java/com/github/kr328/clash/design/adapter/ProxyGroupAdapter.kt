package com.github.kr328.clash.design.adapter

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.component.ProxyView
import com.github.kr328.clash.design.component.ProxyViewConfig
import com.github.kr328.clash.design.component.ProxyViewState
import com.github.kr328.clash.design.model.ProxyState
import com.github.kr328.clash.design.util.layoutInflater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProxyGroupAdapter(
    private val config: ProxyViewConfig,
    groupNames: List<String>,
    initialExpanded: Int,
    private val onGroupToggle: (Int) -> Unit,
    private val onProxyClick: (Int, String) -> Unit,
    private val onUrlTest: (Int) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private class GroupData {
        var selectable = false
        var parent: ProxyState? = null
        var states: List<ProxyViewState> = emptyList()
    }

    private class Entry(val group: Int, val state: ProxyViewState?)

    private val names = groupNames
    private val data = List(names.size) { GroupData() }

    var expandedGroup: Int = initialExpanded
        private set

    private var entries: List<Entry> = buildEntries()
    private val headerPositions = HashMap<Int, Int>()

    fun spanSize(position: Int): Int {
        return if (entries[position].state == null) {
            FULL_SPAN
        } else {
            when (config.proxyLine) {
                1 -> FULL_SPAN
                2 -> FULL_SPAN / 2
                else -> FULL_SPAN / 3
            }
        }
    }

    suspend fun updateGroup(
        position: Int,
        proxies: List<Proxy>,
        selectable: Boolean,
        parent: ProxyState,
        links: Map<String, ProxyState>,
    ) {
        val states = withContext(Dispatchers.Default) {
            proxies.map {
                val link = if (it.isGroup) links[it.name] else null

                ProxyViewState(config, it, parent, link)
            }
        }

        withContext(Dispatchers.Main) {
            data[position].apply {
                this.selectable = selectable
                this.parent = parent
                this.states = states
            }

            entries = buildEntries()

            notifyDataSetChanged()
        }
    }

    fun setExpanded(group: Int) {
        if (expandedGroup == group) {
            return
        }

        expandedGroup = group

        entries = buildEntries()

        notifyDataSetChanged()
    }

    fun toggleExpanded(group: Int) {
        expandedGroup = if (expandedGroup == group) NO_GROUP else group

        entries = buildEntries()

        notifyDataSetChanged()
    }

    fun refreshHeaders() {
        headerPositions.values.forEach {
            notifyItemChanged(it)
        }
    }

    fun onConfigChanged() {
        entries = buildEntries()

        notifyDataSetChanged()
    }

    private fun buildEntries(): List<Entry> {
        headerPositions.clear()

        val result = ArrayList<Entry>(names.size)

        names.indices.forEach { group ->
            headerPositions[group] = result.size

            result.add(Entry(group, null))

            if (group == expandedGroup) {
                data[group].states.forEach {
                    result.add(Entry(group, it))
                }
            }
        }

        return result
    }

    override fun getItemViewType(position: Int): Int {
        return if (entries[position].state == null) TYPE_HEADER else TYPE_PROXY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(parent.context.layoutInflater.inflate(R.layout.adapter_proxy_group_header, parent, false))
        } else {
            ProxyHolder(ProxyView(config.context, config))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val entry = entries[position]

        when (holder) {
            is HeaderHolder -> {
                val data = data[entry.group]

                holder.titleView.text = names[entry.group]
                holder.summaryView.text = data.parent?.now.orEmpty()
                holder.arrowView.rotation = if (entry.group == expandedGroup) 180f else 0f

                holder.itemView.setOnClickListener {
                    onGroupToggle(entry.group)
                }
                holder.testView.setOnClickListener {
                    onUrlTest(entry.group)
                }
            }
            is ProxyHolder -> {
                val current = entry.state!!

                holder.view.apply {
                    state = current

                    setOnClickListener {
                        onProxyClick(entry.group, current.proxy.name)
                    }

                    val isSelector = data[entry.group].selectable

                    isFocusable = isSelector
                    isClickable = isSelector

                    current.update(true)
                }
            }
        }
    }

    override fun getItemCount(): Int {
        return entries.size
    }

    class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        val titleView: TextView = view.findViewById(R.id.title_view)
        val summaryView: TextView = view.findViewById(R.id.summary_view)
        val testView: ImageView = view.findViewById(R.id.test_view)
        val arrowView: ImageView = view.findViewById(R.id.arrow_view)
    }

    class ProxyHolder(val view: ProxyView) : RecyclerView.ViewHolder(view)

    companion object {
        const val FULL_SPAN = 6

        private const val TYPE_HEADER = 0
        private const val TYPE_PROXY = 1
        private const val NO_GROUP = -1
    }
}
