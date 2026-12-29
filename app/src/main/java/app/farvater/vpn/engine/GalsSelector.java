package app.farvater.vpn.engine;

import app.farvater.vpn.core.model.ProxyNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Stable, single-pass candidate selection without sorting or allocating pairs. */
final class GalsSelector {
    private GalsSelector() {}

    static ProxyNode next(List<ProxyNode> nodes, Map<String, TestResult> results,
            Set<String> dead, Set<String> tried, Set<String> failedKinds, Set<String> failedHosts,
            long now, Map<String, Integer> fails, boolean quality, long since) {
        ProxyNode best = null;
        long bestScore = Long.MIN_VALUE;
        boolean bestFailed = true;
        for (ProxyNode node : nodes) {
            String id = node.getId();
            if (tried.contains(id) || dead.contains(id)) continue;
            TestResult result = results.get(id);
            if (result == null || result.getAt() < since) continue;
            if (quality ? !NodeQuality.INSTANCE.isFresh(result, now) : !result.getConfirmed()) continue;
            boolean failed = failedKinds.contains(GalsPlan.INSTANCE.kind(node))
                    || failedHosts.contains(node.getAddress().toLowerCase(Locale.ROOT));
            if (failed && !bestFailed) continue;
            long score = quality
                    ? NodeQuality.INSTANCE.score(result, now, fails.getOrDefault(id, 0))
                    : -result.getDelayMs();
            if (best == null || (bestFailed && !failed) || score > bestScore) {
                best = node;
                bestFailed = failed;
                bestScore = score;
            }
        }
        return best;
    }
}
