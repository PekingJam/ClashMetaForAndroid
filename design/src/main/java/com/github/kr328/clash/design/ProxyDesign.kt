package com.github.kr328.clash.design

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.design.component.ProxyMenu
import com.github.kr328.clash.design.component.ProxyViewConfig
import com.github.kr328.clash.design.databinding.ForkDesignProxyBinding
import com.github.kr328.clash.design.fork.ForkUi
import com.github.kr328.clash.design.fork.ProxyGroupCardAdapter
import com.github.kr328.clash.design.model.ProxyState
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.design.util.applyFrom
import com.github.kr328.clash.design.util.bindInsets
import com.github.kr328.clash.design.util.getPixels
import com.github.kr328.clash.design.util.invalidateChildren
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.resolveThemedColor
import com.github.kr328.clash.design.util.root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FORK: the upstream page is a horizontal ViewPager2 of groups (swipe left/right between
 * groups). This version renders every group as a card in a vertical grid (2 per row, 3 on TV);
 * tapping a card expands its proxies as a vertical list. Upstream ProxyDesign/tabs/adapter stay
 * untouched so `git rebase upstream/main` only has to deal with this file.
 */
class ProxyDesign(
    context: Context,
    overrideMode: TunnelState.Mode?,
    private val groupNames: List<String>,
    private val uiStore: UiStore,
) : Design<ProxyDesign.Request>(context) {
    sealed class Request {
        object ReloadAll : Request()
        object ReLaunch : Request()

        data class PatchMode(val mode: TunnelState.Mode?) : Request()
        data class Reload(val index: Int) : Request()
        data class Select(val index: Int, val name: String) : Request()
        data class UrlTest(val index: Int) : Request()
        // FORK: delay test for a single node
        data class UrlTestProxy(val index: Int, val name: String) : Request()
    }

    private val binding = ForkDesignProxyBinding
        .inflate(context.layoutInflater, context.root, false)

    // FORK: nodes are cards, two per row
    private val config = ProxyViewConfig(context, 2)

    private val columns = ForkUi.groupColumns(context)

    private val menu: ProxyMenu by lazy {
        ProxyMenu(context, binding.menuView, overrideMode, uiStore, requests) {
            // grouping layout is fixed; ignore proxyLine changes from upstream menu
        }
    }

    private val adapter = ProxyGroupCardAdapter(
        config,
        groupNames,
        groupNames.indexOf(uiStore.proxyLastGroup).coerceAtLeast(0),
        columns,
        onGroupToggle = { group -> toggleGroup(group) },
        onProxyClick = { group, name ->
            requests.trySend(Request.Select(group, name))
        },
        onProxyTest = { group, name ->
            requests.trySend(Request.UrlTestProxy(group, name))
        },
    )

    private val urlTesting = mutableSetOf<Int>()

    override val root: View = binding.root

    suspend fun updateGroup(
        position: Int,
        proxies: List<Proxy>,
        selectable: Boolean,
        parent: ProxyState,
        links: Map<String, ProxyState>
    ) {
        adapter.updateGroup(position, proxies, selectable, parent, links)

        urlTesting.remove(position)

        updateUrlTestButtonStatus()

        if (ForkUi.isTelevision(context)) {
            focusGroup(adapter.expandedGroup)
        }
    }

    suspend fun requestRedrawVisible() {
        withContext(Dispatchers.Main) {
            adapter.refreshHeaders()

            binding.groupsView.invalidateChildren()
        }
    }

    suspend fun showModeSwitchTips() {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, R.string.mode_switch_tips, Toast.LENGTH_LONG).show()
        }
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        binding.menuView.setOnClickListener {
            menu.show()
        }

        if (groupNames.isEmpty()) {
            binding.emptyView.visibility = View.VISIBLE

            binding.urlTestView.visibility = View.GONE
            binding.elevationView.visibility = View.GONE
            binding.groupsView.visibility = View.GONE
            binding.urlTestFloatView.visibility = View.GONE
        } else {
            binding.urlTestFloatView.supportImageTintList = ColorStateList.valueOf(
                context.resolveThemedColor(com.google.android.material.R.attr.colorOnPrimary)
            )

            binding.groupsView.apply {
                layoutManager = GridLayoutManager(context, columns).apply {
                    spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int): Int {
                            return this@ProxyDesign.adapter.spanSize(position)
                        }
                    }
                }

                adapter = this@ProxyDesign.adapter

                bindInsets(surface, context.getPixels(R.dimen.toolbar_height))
            }

            if (ForkUi.isTelevision(context)) {
                focusGroup(adapter.expandedGroup)
            }
        }
    }

    fun requestUrlTesting() {
        requestUrlTesting(adapter.expandedGroup)
    }

    private fun requestUrlTesting(group: Int) {
        if (group < 0) {
            return
        }

        urlTesting.add(group)

        requests.trySend(Request.UrlTest(group))

        updateUrlTestButtonStatus()
    }

    private fun toggleGroup(group: Int) {
        adapter.toggleExpanded(group)

        if (adapter.expandedGroup >= 0) {
            uiStore.proxyLastGroup = groupNames[adapter.expandedGroup]
        }

        updateUrlTestButtonStatus()

        // TV remotes: keep focus on the card that was just expanded / collapsed
        if (ForkUi.isTelevision(context)) {
            focusGroup(group)
        }
    }

    private fun focusGroup(group: Int) {
        if (group < 0) {
            return
        }

        val position = adapter.headerPosition(group)

        if (position == RecyclerView.NO_POSITION) {
            return
        }

        binding.groupsView.postDelayed({
            binding.groupsView.scrollToPosition(position)
            binding.groupsView.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
        }, 60)
    }

    private fun updateUrlTestButtonStatus() {
        val testing = urlTesting.isNotEmpty()

        if (testing || adapter.expandedGroup < 0) {
            binding.urlTestFloatView.hide()
        } else {
            binding.urlTestFloatView.show()
        }

        if (testing) {
            binding.urlTestView.visibility = View.GONE
            binding.urlTestProgressView.visibility = View.VISIBLE
        } else {
            binding.urlTestView.visibility = View.VISIBLE
            binding.urlTestProgressView.visibility = View.GONE
        }
    }
}