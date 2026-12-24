package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NetMode

enum class BlockSignal { PASS, TIMEOUT, REJECTED, DNS_FAILURE, TLS_FAILURE, HTTP_UNAVAILABLE, INCOMPLETE, UNKNOWN }

data class BlockingVerdict(val mode: NetMode?, val confidence: Int, val signal: BlockSignal)

object BlockingDetector {
    const val MIN_SAMPLES = 2
    const val MIN_CONFIDENCE = 2

    fun resolve(foreign: List<BlockSignal>, domestic: List<BlockSignal>): BlockingVerdict {
        val foreignPasses = foreign.count { it == BlockSignal.PASS }
        val domesticPasses = domestic.count { it == BlockSignal.PASS }
        val foreignBlocked = foreign.count { it == BlockSignal.TIMEOUT || it == BlockSignal.REJECTED }
        val uncertain = foreign.any { it == BlockSignal.TLS_FAILURE || it == BlockSignal.DNS_FAILURE ||
            it == BlockSignal.HTTP_UNAVAILABLE || it == BlockSignal.INCOMPLETE }
        val mode = when {
            uncertain -> null
            foreignPasses >= MIN_SAMPLES && foreignBlocked == 0 -> NetMode.BLACK
            foreignPasses == 0 && domesticPasses >= MIN_SAMPLES && foreignBlocked >= MIN_SAMPLES -> NetMode.WHITE
            else -> null
        }
        val signal = when (mode) {
            NetMode.BLACK -> BlockSignal.PASS
            NetMode.WHITE -> foreign.first { it == BlockSignal.TIMEOUT || it == BlockSignal.REJECTED }
            null -> BlockSignal.UNKNOWN
        }
        val confidence = if (mode == null) 0 else MIN_CONFIDENCE
        return BlockingVerdict(mode, confidence, signal)
    }

    fun signalOf(error: Throwable?): BlockSignal = when {
        error == null -> BlockSignal.PASS
        error is java.net.SocketTimeoutException || error is kotlinx.coroutines.TimeoutCancellationException -> BlockSignal.TIMEOUT
        error is java.net.UnknownHostException -> BlockSignal.DNS_FAILURE
        error is javax.net.ssl.SSLException -> BlockSignal.TLS_FAILURE
        error is java.net.ConnectException -> BlockSignal.REJECTED
        else -> BlockSignal.UNKNOWN
    }
}
