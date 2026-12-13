package com.github.kr328.clash

import com.github.kr328.clash.design.MainDesign
import com.github.kr328.clash.design.fork.ForkTvMainDesign

/**
 * FORK: launcher activity for Android TV (LEANBACK_LAUNCHER). It is a MainActivity whose
 * design layer is the left-rail TV layout.
 */
class TvMainActivity : MainActivity() {
    override fun createDesign(): MainDesign = ForkTvMainDesign(this)
}
