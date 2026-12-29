package app.farvater.vpn.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class NativeSample(
    @SerialName("Delay") val delay: Long,
    @SerialName("Cold") val cold: Long,
    @SerialName("Attempts") val attempts: Int,
    @SerialName("Successes") val successes: Int,
    @SerialName("Median") val median: Long,
    @SerialName("Spread") val spread: Long,
    @SerialName("Verified") val verified: Boolean,
    @SerialName("Failure") val failure: TestFailure,
) {
    companion object {
        fun decode(raw: String?, id: String, deep: Boolean, queue: Long, startup: Long): TestResult {
            val sample = raw?.let { runCatching { Json.decodeFromString<NativeSample>(it) }.getOrNull() }
            val stale = TestResult(id, -1, TestMethod.REAL, reason = TestFailure.STALE)
            if (sample == null) return stale
            with(sample) {
                val repeated = deep && cold > 0
                if (attempts !in 1..3 || successes !in 0..attempts || repeated && attempts != 3) return stale
                if (delay > 0 && (failure != TestFailure.UNKNOWN || successes < 1 ||
                        deep && (!repeated || !verified || median != delay))) return stale
                val stats = ProbeStats(queue, startup, cold.takeIf { it > 0 }, attempts, successes,
                    median.takeIf { repeated && it > 0 }, spread.takeIf { repeated && successes >= 2 },
                    verified.takeIf { repeated })
                return TestResult(id, delay, TestMethod.REAL, reason = failure, stats = stats)
            }
        }
    }
}
