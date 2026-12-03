package app.farvater.vpn.engine

object ProbeTokens {
    const val CONNECT_TIMEOUT_S = 4L
    const val READ_TIMEOUT_S = 4L
    const val CALL_TIMEOUT_S = 6L
    const val DETECT_TIMEOUT_S = 8L
    const val PROBE_TIMEOUT_MS = 20_000L
    const val LATENCY_TIMEOUT_MS = 8_000L
    const val MAX_BODY_BYTES = 256 * 1024
    const val BUFFER_BYTES = 8 * 1024
    const val SAMPLE_BYTES = 64 * 1024
    const val ENOUGH_BYTES = 32 * 1024
    const val ATTEMPTS = 2
    const val MIN_DELAY_MS = 1L
}
