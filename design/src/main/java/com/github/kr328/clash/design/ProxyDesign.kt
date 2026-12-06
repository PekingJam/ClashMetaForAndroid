package com.github.kr328.clash.design

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.design.adapter.ProxyGroupAdapter
import com.github.kr328.clash.design.component.ProxyMenu
import com.github.kr328.clash.design.component.ProxyViewConfig
import com.github.kr328.clash.design.databinding.DesignProxyBinding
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
    }

    private val binding = DesignProxyBinding
        .inflate(context.layoutInflater, context.root, false)

    private var config = ProxyViewConfig(context, uiStore.proxyLine)

    private val menu: ProxyMenu by lazy {
        ProxyMenu(context, binding.menuView, overrideMode, uiStore, requests) {
            config.proxyLine = uiStore.proxyLine

            onProxyLineChanged()
        }
    }

    private val adapter = ProxyGroupAdapter(
        config,
        groupNames,
        groupNames.indexOf(uiStore.proxyLastGroup).coerceAtLeast(0),
        onGroupToggle = { group -> toggleGroup(group) },
        onProxyClick = { group, name ->
            requests.trySend(Request.Select(group, name))
        },
        onUrlTest = { group -> requestUrlTesting(group) },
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
                layoutManager = GridLayoutManager(context, ProxyGroupAdapter.FULL_SPAN).apply {
                    spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int): Int {
                            return this@ProxyDesign.adapter.spanSize(position)
                        }
                    }
                }

                adapter = this@ProxyDesign.adapter

                bindInsets(surface, context.getPixels(R.dimen.toolbar_height))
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
    }

    private fun onProxyLineChanged() {
        (binding.groupsView.layoutManager as? GridLayoutManager)
            ?.spanSizeLookup
            ?.invalidateSpanIndexCache()

        adapter.onConfigChanged()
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
