package com.github.kr328.clash.design.fork

import android.content.Context
import android.view.View
import com.github.kr328.clash.core.util.trafficTotal
import com.github.kr328.clash.design.MainDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.databinding.ForkTvDesignMainBinding
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.resolveThemedColor
import com.github.kr328.clash.design.util.root
import com.github.kr328.clash.core.model.TunnelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FORK-only: Android TV home screen with a left navigation rail and large focusable cards.
 * It reuses all of MainDesign's request/fetch plumbing and only swaps the view layer.
 */
class ForkTvMainDesign(context: Context) : MainDesign(context) {
    private val tvBinding = ForkTvDesignMainBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = tvBinding.root

    init {
        tvBinding.self = this

        tvBinding.colorClashStarted = context.resolveThemedColor(
            com.google.android.material.R.attr.colorPrimary
        )
        tvBinding.colorClashStopped = context.resolveThemedColor(R.attr.colorClashStopped)

        applyFocusRings(tvBinding.root)
    }

    // FORK: LargeActionCard overrides its foreground in code, so paint the TV focus ring
    // on every card after inflation.
    private fun applyFocusRings(view: View) {
        if (view is com.google.android.material.card.MaterialCardView) {
            view.foreground = androidx.core.content.ContextCompat.getDrawable(
                view.context, R.drawable.fork_focus_foreground
            )
        }

        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) {
                applyFocusRings(view.getChildAt(index))
            }
        }
    }

    override suspend fun setProfileName(name: String?) {
        withContext(Dispatchers.Main) {
            tvBinding.profileName = name
        }
    }

    override suspend fun setClashRunning(running: Boolean) {
        withContext(Dispatchers.Main) {
            tvBinding.clashRunning = running
        }
    }

    override suspend fun setForwarded(value: Long) {
        withContext(Dispatchers.Main) {
            tvBinding.forwarded = value.trafficTotal()
        }
    }

    override suspend fun setMode(mode: TunnelState.Mode) {
        withContext(Dispatchers.Main) {
            tvBinding.mode = when (mode) {
                TunnelState.Mode.Direct -> context.getString(R.string.direct_mode)
                TunnelState.Mode.Global -> context.getString(R.string.global_mode)
                TunnelState.Mode.Rule -> context.getString(R.string.rule_mode)
                else -> context.getString(R.string.rule_mode)
            }
        }
    }

    override suspend fun setHasProviders(has: Boolean) {
        withContext(Dispatchers.Main) {
            tvBinding.hasProviders = has
        }
    }
}
