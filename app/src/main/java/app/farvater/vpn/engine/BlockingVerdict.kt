package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NetMode

enum class BlockSignal { PASS, TIMEOUT, REJECTED, DNS_FAILURE, FROZEN, UNKNOWN }

data class BlockingVerdict(val mode: NetMode?, val confidence: Int, val signal: BlockSignal)

object BlockingDetector {
    const val MIN_SAMPLES = 2
    const val MIN_CONFIDENCE = 2

    fun resolve(foreign: List<BlockSignal>, domestic: List<BlockSignal>): BlockingVerdict {
        val foreignPasses = foreign.count { it == BlockSignal.PASS }
        val domesticPasses = domestic.count { it == BlockSignal.PASS }
        val foreignBlocked = foreign.count { it != BlockSignal.PASS && it != BlockSignal.UNKNOWN }
        val domesticBlocked = domestic.count { it != BlockSignal.PASS && it != BlockSignal.UNKNOWN }
        val signal = foreign.firstOrNull { it != BlockSignal.PASS && it != BlockSignal.UNKNOWN }
            ?: domestic.firstOrNull { it != BlockSignal.PASS && it != BlockSignal.UNKNOWN }
            ?: BlockSignal.PASS
        val mode = when {
            foreignPasses >= MIN_SAMPLES && domesticBlocked >= MIN_SAMPLES -> NetMode.WHITE
            domesticPasses >= MIN_SAMPLES && foreignBlocked >= MIN_SAMPLES -> NetMode.BLACK
            foreignPasses > 0 && domesticPasses == 0 -> NetMode.BLACK
            domesticPasses > 0 && foreignPasses == 0 -> NetMode.WHITE
            else -> null
        }
        val confidence = if (mode == null) 0 else minOf(foreignPasses + domesticPasses, MIN_CONFIDENCE)
        return BlockingVerdict(mode, confidence, signal)
    }

    fun signalOf(error: Throwable?): BlockSignal = when {
        error == null -> BlockSignal.PASS
        error is java.net.SocketTimeoutException && !connectTimeout(error) -> BlockSignal.FROZEN
        error is java.net.SocketTimeoutException || error is kotlinx.coroutines.TimeoutCancellationException -> BlockSignal.TIMEOUT
        error is java.net.UnknownHostException -> BlockSignal.DNS_FAILURE
        else -> BlockSignal.REJECTED
    }

    private fun connectTimeout(error: java.net.SocketTimeoutException): Boolean =
        error.message?.contains("connect", ignoreCase = true) == true
}
