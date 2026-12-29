package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NetMode

enum class BlockSignal { PASS, TIMEOUT, REJECTED, DNS_FAILURE, TLS_FAILURE, HTTP_UNAVAILABLE, INCOMPLETE, UNKNOWN, MIXED, UNREACHABLE }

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
        error is java.io.InterruptedIOException && error.message == "timeout" -> BlockSignal.TIMEOUT
        error is java.net.UnknownHostException -> BlockSignal.DNS_FAILURE
        error is javax.net.ssl.SSLException -> BlockSignal.TLS_FAILURE
        error is java.net.ConnectException -> BlockSignal.REJECTED
        else -> BlockSignal.UNKNOWN
    }
}

internal data class ProbeRound(val foreign: List<BlockSignal>, val domestic: List<BlockSignal>) {
    // Indexes are stable: awaitAll returns results in input order.
    fun confirm(next: ProbeRound): BlockingVerdict {
        fun stable(a: List<BlockSignal>, b: List<BlockSignal>) = a.zip(b) { x, y ->
            when {
                x == BlockSignal.PASS && y == BlockSignal.PASS -> BlockSignal.PASS
                x.failedConnection && y.failedConnection -> y
                else -> BlockSignal.UNKNOWN
            }
        }
        val external = stable(foreign, next.foreign)
        val local = stable(domestic, next.domestic)
        val completed = external.count { it == BlockSignal.PASS }
        if (completed >= BlockingDetector.MIN_SAMPLES) {
            return BlockingVerdict(NetMode.BLACK, completed, BlockSignal.PASS)
        }
        val evidence = BlockingDetector.resolve(external, local)
        val outside = foreign + next.foreign
        // Never infer an allowlist if even one external download succeeded.
        if (evidence.mode == NetMode.WHITE && BlockSignal.PASS !in outside) return evidence

        val all = outside + domestic + next.domestic
        val reason = when {
            all.isNotEmpty() && all.all { it.failedConnection } -> BlockSignal.UNREACHABLE
            external.count { it.failedConnection } >= BlockingDetector.MIN_SAMPLES && BlockSignal.PASS in outside ->
                BlockSignal.MIXED
            else -> all.firstOrNull { it in infrastructureErrors } ?: if (this == next) BlockSignal.UNKNOWN else BlockSignal.MIXED
        }
        return BlockingVerdict(null, 0, reason)
    }

    private val BlockSignal.failedConnection get() = this == BlockSignal.TIMEOUT || this == BlockSignal.REJECTED

    private companion object {
        val infrastructureErrors = setOf(BlockSignal.DNS_FAILURE, BlockSignal.TLS_FAILURE,
            BlockSignal.HTTP_UNAVAILABLE, BlockSignal.INCOMPLETE)
    }
}
