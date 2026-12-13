package com.github.kr328.clash.design.fork

import android.content.Context
import android.content.res.Configuration
import com.github.kr328.clash.design.R

/**
 * FORK-only helpers. Everything here is new code (no upstream file), so upstream rebases
 * never conflict with it — see FORK.md.
 */
object ForkUi {
    fun isTelevision(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode
        return (uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
    }

    /** Columns of the proxy-group card grid. */
    fun groupColumns(context: Context): Int = if (isTelevision(context)) 3 else 2

    /** Built-in fallback logo for groups whose config carries no `icon:`. */
    fun fallbackGroupIcon(name: String, type: String): Int {
        val n = name.lowercase()

        fun any(vararg keys: String) = keys.any { n.contains(it) }

        return when {
            any("reject", "block", "adblock", "拦截", "广告", "廣告") ->
                R.drawable.ic_outline_not_interested
            any("direct", "直连", "直連") ->
                R.drawable.ic_baseline_dns
            any("auto", "urltest", "url-test", "fallback", "自动", "自動", "故障") ->
                R.drawable.ic_baseline_swap_vertical_circle
            any("stream", "media", "netflix", "disney", "youtube", "流媒体", "流媒體", "媒体", "媒體") ->
                R.drawable.ic_fork_play
            any("load", "balance", "负载", "負載", "均衡") ->
                R.drawable.ic_baseline_stack
            type == "Selector" -> R.drawable.ic_baseline_apps
            else -> R.drawable.ic_baseline_vpn_lock
        }
    }
}
