package ru.lumen.curtain

// Only retry a known curtain in the foreground. Explicit disconnect and an
// intentional search for another device take priority over a pending retry.
internal class RestorePolicy(private var enabled: Boolean) {
    private var visible = false
    private var attempts = 0

    fun visibility(active: Boolean) {
        visible=active
        if (!active) attempts=0
    }

    fun pause() { enabled=false }

    fun confirmed() {
        enabled=true
        attempts=0
    }

    fun nextDelay(): Long? {
        if (!visible || !enabled) return null
        return when (attempts++) {
            0 -> 400L
            1 -> 3000L
            2 -> 9000L
            else -> null
        }
    }
}
