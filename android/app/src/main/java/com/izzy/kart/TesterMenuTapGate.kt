package com.izzy.kart

/** Hidden gesture. Reset on success or when the Credits view is closed. */
internal class TesterMenuTapGate {
    private var taps = 0

    fun tap(): Boolean {
        if (++taps < 10) return false
        taps = 0
        return true
    }
}
