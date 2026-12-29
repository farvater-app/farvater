package app.farvater.vpn.engine;

import java.util.ArrayList;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class GalsQueueTest {
    @Test public void skipsSaturatedHostsAndNames() {
        GalsQueue queue = new GalsQueue(new String[]{"a","a","b","c"},
                new String[]{"x","y","x","z"}, 1, 1);
        assertEquals(0, queue.claim());
        assertEquals(3, queue.claim());
        assertEquals(GalsQueue.WAIT, queue.claim());
        queue.release(0);
        int a = queue.claim(), b = queue.claim();
        assertTrue((a == 1 && b == 2) || (a == 2 && b == 1));
        assertEquals(GalsQueue.DONE, queue.claim());
        queue.release(a);
        queue.release(b);
        queue.release(3);
    }

    @Test public void randomCompletionsPreserveCapacityAndProgress() {
        Random random = new Random(123);
        for (int run = 0; run < 200; run++) {
            int n = 100;
            String[] h = new String[n], s = new String[n];
            int[] hosts = new int[10], names = new int[10];
            boolean[] seen = new boolean[n];
            for (int i = 0; i < n; i++) {
                h[i] = "" + random.nextInt(10);
                s[i] = "" + random.nextInt(10);
            }
            GalsQueue queue = new GalsQueue(h, s, 3, 6);
            ArrayList<Integer> active = new ArrayList<>();
            for (int done = 0; done < n; done++) {
                while (true) {
                    int i = queue.claim();
                    if (i < 0) {
                        for (int k = 0; k < n; k++) {
                            if (!seen[k]) assertTrue(hosts[Integer.parseInt(h[k])] >= 3 ||
                                    names[Integer.parseInt(s[k])] >= 6);
                        }
                        break;
                    }
                    assertTrue(!seen[i]);
                    seen[i] = true;
                    active.add(i);
                    assertTrue(++hosts[Integer.parseInt(h[i])] <= 3);
                    assertTrue(++names[Integer.parseInt(s[i])] <= 6);
                }
                int i = active.remove(random.nextInt(active.size()));
                hosts[Integer.parseInt(h[i])]--;
                names[Integer.parseInt(s[i])]--;
                queue.release(i);
            }
            assertEquals(GalsQueue.DONE, queue.claim());
        }
    }
}
