package app.farvater.vpn.engine;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** One queue per check. Workers only claim a batch if both limits allow it. */
final class GalsQueue {
    private static final class Gate {
        int free;
        final ArrayDeque<Integer> waiting = new ArrayDeque<>();
        Gate(int limit) { free = limit; }
    }

    private final Gate[] hosts;
    private final Gate[] names;
    private final ArrayDeque<Integer> ready = new ArrayDeque<>();
    private int remaining;

    GalsQueue(String[] addresses, String[] sni, int perHost, int perName) {
        if (addresses.length != sni.length || perHost < 1 || perName < 1)
            throw new IllegalArgumentException();
        remaining = addresses.length;
        hosts = new Gate[remaining];
        names = new Gate[remaining];
        Map<String, Gate> byHost = new HashMap<>();
        Map<String, Gate> byName = new HashMap<>();
        for (int i = 0; i < remaining; i++) {
            hosts[i] = byHost.computeIfAbsent(addresses[i], k -> new Gate(perHost));
            names[i] = byName.computeIfAbsent(sni[i], k -> new Gate(perName));
            ready.addLast(i);
        }
    }

    static final int DONE = -1;
    static final int WAIT = -2;

    synchronized int claim() {
        while (!ready.isEmpty()) {
            int i = ready.removeFirst();
            Gate host = hosts[i], name = names[i];
            if (host.free == 0) { host.waiting.addLast(i); promote(name, hosts); }
            else if (name.free == 0) { name.waiting.addLast(i); promote(host, names); }
            else {
                host.free--;
                name.free--;
                remaining--;
                return i;
            }
        }
        return remaining == 0 ? DONE : WAIT;
    }

    synchronized void release(int i) {
        reopen(hosts[i], names);
        reopen(names[i], hosts);
    }

    private void reopen(Gate gate, Gate[] other) {
        gate.free++;
        promote(gate, other);
    }

    private void promote(Gate gate, Gate[] other) {
        if (gate.free == 0) return;
        while (!gate.waiting.isEmpty()) {
            int index = gate.waiting.removeFirst();
            Gate second = other[index];
            if (second.free == 0) second.waiting.addLast(index);
            else {
                ready.addFirst(index);
                break;
            }
        }
    }
}
