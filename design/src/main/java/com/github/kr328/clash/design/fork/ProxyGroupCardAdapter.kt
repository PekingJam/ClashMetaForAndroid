package com.github.kr328.clash.design.fork

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.component.ProxyView
import com.github.kr328.clash.design.component.ProxyViewConfig
import com.github.kr328.clash.design.component.ProxyViewState
import com.github.kr328.clash.design.model.ProxyState
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.resolveThemedColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FORK-only adapter: proxy groups as cards in a grid (2 per row on phones, 3 on TV),
 * with the expanded group's proxies listed vertically underneath. The upstream
 * ProxyGroupAdapter is left untouched so upstream rebases stay trivial.
 */
class ProxyGroupCardAdapter(
    private val config: ProxyViewConfig,
    groupNames: List<String>,
    initialExpanded: Int,
    private val columns: Int,
    private val onGroupToggle: (Int) -> Unit,
    private val onProxyClick: (Int, String) -> Unit,
    private val onProxyTest: (Int, String) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val accent = config.context.resolveThemedColor(
        com.google.android.material.R.attr.colorPrimary
    )
    private val surface = config.context.resolveThemedColor(
        com.google.android.material.R.attr.colorSurface
    )
    private class GroupData {
        var selectable = false
        var parent: ProxyState? = null
        var states: List<ProxyViewState> = emptyList()
    }

    private sealed class Entry {
        class Group(val group: Int) : Entry()
        class Node(val group: Int, val state: ProxyViewState) : Entry()
        class Label(val group: Int) : Entry()
    }

    private val names = groupNames
    private val data = List(names.size) { GroupData() }

    var expandedGroup: Int = initialExpanded
        private set

    private val headerPositions = HashMap<Int, Int>()
    private var entries: List<Entry> = buildEntries()

    fun spanSize(position: Int): Int {
        return if (entries[position] is Entry.Label) columns else 1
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

    fun headerPosition(group: Int): Int = headerPositions[group] ?: RecyclerView.NO_POSITION

    private fun buildEntries(): List<Entry> {
        headerPositions.clear()

        val result = ArrayList<Entry>(names.size)

        names.indices.forEach { group ->
            headerPositions[group] = result.size

            result.add(Entry.Group(group))
        }

        // FORK: nodes live in their own section below the whole card grid, so
        // expanding a group never shifts the other group cards around.
        if (expandedGroup in names.indices) {
            result.add(Entry.Label(expandedGroup))

            data[expandedGroup].states.forEach {
                result.add(Entry.Node(expandedGroup, it))
            }
        }

        return result
    }

    override fun getItemViewType(position: Int): Int {
        return when (entries[position]) {
            is Entry.Group -> TYPE_GROUP
            is Entry.Node -> TYPE_PROXY
            is Entry.Label -> TYPE_LABEL
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_LABEL) {
            LabelHolder(
                parent.context.layoutInflater.inflate(
                    R.layout.fork_adapter_nodes_label, parent, false
                ) as TextView
            )
        } else if (viewType == TYPE_GROUP) {
            GroupHolder(
                parent.context.layoutInflater.inflate(
                    R.layout.fork_adapter_proxy_group_card, parent, false
                )
            )
        } else {
            NodeHolder(ProxyView(config.context, config).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val entry = entries[position]) {
            is Entry.Group -> bindGroup(holder as GroupHolder, entry.group)
            is Entry.Node -> bindNode(holder as NodeHolder, entry)
            is Entry.Label -> (holder as LabelHolder).view.text =
                config.context.getString(R.string.fork_nodes_of_group, names[entry.group])
        }
    }

    private fun bindGroup(holder: GroupHolder, group: Int) {
        val state = data[group].parent
        val expanded = group == expandedGroup

        holder.titleView.text = names[group]
        holder.summaryView.text = state?.now.orEmpty()
        holder.arrowView.rotation = if (expanded) 180f else 0f

        // FORK: expanded card stays in its cell, only tinted/bordered to show the link
        (holder.itemView as? MaterialCardView)?.apply {
            setCardBackgroundColor(
                if (expanded) ColorUtils.blendARGB(surface, accent, 0.10f) else surface
            )
            strokeColor = if (expanded) accent else Color.TRANSPARENT
            strokeWidth = if (expanded) (3 * resources.displayMetrics.density).toInt() else 0
        }

        GroupIconLoader.bind(
            holder.iconView,
            state?.icon,
            ForkUi.fallbackGroupIcon(names[group], state?.type.orEmpty())
        )

        holder.itemView.setOnClickListener {
            onGroupToggle(group)
        }
    }

    private fun bindNode(holder: NodeHolder, entry: Entry.Node) {
        val current = entry.state
        val isSelector = data[entry.group].selectable

        holder.view.apply {
            state = current

            isFocusable = isSelector
            isClickable = isSelector

            setOnClickListener(
                if (isSelector) {
                    View.OnClickListener {
                        onProxyClick(entry.group, current.proxy.name)
                    }
                } else {
                    null
                }
            )

            onDelayTest = {
                onProxyTest(entry.group, current.proxy.name)
            }

            current.update(true)
        }
    }

    override fun getItemCount(): Int {
        return entries.size
    }

    class GroupHolder(view: View) : RecyclerView.ViewHolder(view) {
        val iconView: ImageView = view.findViewById(R.id.fork_icon_view)
        val titleView: TextView = view.findViewById(R.id.fork_title_view)
        val summaryView: TextView = view.findViewById(R.id.fork_summary_view)
        val arrowView: ImageView = view.findViewById(R.id.fork_arrow_view)
    }

    class NodeHolder(val view: ProxyView) : RecyclerView.ViewHolder(view)

    class LabelHolder(val view: TextView) : RecyclerView.ViewHolder(view)

    companion object {
        private const val TYPE_GROUP = 0
        private const val TYPE_PROXY = 1
        private const val TYPE_LABEL = 2
        private const val NO_GROUP = -1
    }
}