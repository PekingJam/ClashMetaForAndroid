package com.github.kr328.clash.design.model

data class ProxyState(
    var now: String,
    // FORK: filled from ProxyGroup so the proxy page can show group logos / fallback icons
    var icon: String = "",
    var type: String = "",
)