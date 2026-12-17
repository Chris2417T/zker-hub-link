package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/**
 * The unnamed-ID scan: which reading IDs next to the catalogue's named ones does the car say it supports? An ID is
 * {@code 0xMMGGIIzz}: module, group, item, low byte. For every module+group seen among the named reading IDs, the
 * items from 0x01 up to the highest named item plus 0x10 (never past 0xFF) that no constant names are asked about.
 *
 * <p>Support queries only. The scan gets an {@link Asker}, which has the two support questions and nothing else, so
 * it cannot read a value even by mistake; {@code ProbeTests} also fails the build if this file names a value read.
 * Found IDs are listed in the capture and never join the support check's readable list or any watch.</p>
 */
final class UnnamedScan {
    static final long BUDGET_MS = 20_000;
    static final int MAX_QUERIES = 20_000;
    /** At most this many supported IDs are listed in the detail. */
    static final int MAX_DETAIL = 2000;
    /** IDs in modules no constant uses: a car that says "supported" to these answers yes to anything. */
    static final int CONTROLS = 8;

    /** The two questions the scan may ask. */
    interface Asker {
        EcarxReader.Reading functionSupported(int id);

        EcarxReader.Reading sensorSupported(int id);
    }

    /** Every constant the catalogue named (private-looking ones too), split by kind. */
    static final class Named {
        /** Every int constant value, for "has a name". */
        final Set<Integer> all = new HashSet<>();
        final Set<Integer> functions = new HashSet<>();
        final Set<Integer> sensors = new HashSet<>();

        boolean isEmpty() {
            return functions.isEmpty() && sensors.isEmpty();
        }
    }

    static final class Run {
        int queried;
        int groups;
        int supportedCount;
        int controlsAsked;
        int controlsSupported;
        boolean detailTruncated;
        String stoppedBy;
        final Json.Arr rows = Json.arr();

        boolean unreliable() {
            return controlsSupported > 0;
        }
    }

    /** Module+group (the top two bytes) to the highest named item byte; unsigned shifts keep 0x8xxxxxxx IDs correct. */
    static TreeMap<Integer, Integer> groupsOf(Set<Integer> ids) {
        TreeMap<Integer, Integer> out = new TreeMap<>();
        for (int id : ids) {
            int group = id >>> 16;
            int item = (id >>> 8) & 0xFF;
            Integer top = out.get(group);
            if (top == null || item > top) {
                out.put(group, item);
            }
        }
        return out;
    }

    /** The last item byte asked about in a group whose highest named item is {@code highest}. */
    static int lastItem(int highest) {
        return Math.min(highest + 0x10, 0xFF);
    }

    /** IDs no named constant shares a module with, to check the car doesn't answer "supported" to everything. */
    static List<Integer> controlIds(Named named) {
        Set<Integer> usedModules = new HashSet<>();
        for (int id : named.all) {
            usedModules.add(id >>> 24);
        }
        for (int id : named.functions) {
            usedModules.add(id >>> 24);
        }
        for (int id : named.sensors) {
            usedModules.add(id >>> 24);
        }
        List<Integer> out = new ArrayList<>();
        for (int m = 0x7F; m > 0 && out.size() < CONTROLS; m--) {
            if (!usedModules.contains(m)) {
                out.add((m << 24) | (0x01 << 16) | (0x01 << 8));
            }
        }
        return out;
    }

    static Run scan(Named named, Asker car, GuidedSession.Clock clock, long budgetMs, int maxQueries) {
        Run run = new Run();
        long deadline = clock.now() + budgetMs;
        // Names are compared at the item level (top three bytes), so a constant with another low byte still counts
        Set<Integer> namedItems = new HashSet<>();
        for (int id : named.all) {
            namedItems.add(id >>> 8);
        }
        for (int id : named.functions) {
            namedItems.add(id >>> 8);
        }
        for (int id : named.sensors) {
            namedItems.add(id >>> 8);
        }

        List<Integer> controls = controlIds(named);
        for (int i = 0; i < controls.size(); i++) {
            if (run.queried >= maxQueries) {
                run.stoppedBy = "queries";
                return run;
            }
            run.queried++;
            run.controlsAsked++;
            EcarxReader.Reading r = i % 2 == 0 ? car.functionSupported(controls.get(i)) : car.sensorSupported(controls.get(i));
            if (EcarxReader.saysSupported(r)) {
                run.controlsSupported++;
            }
        }

        TreeMap<Integer, Integer> functionGroups = groupsOf(named.functions);
        TreeMap<Integer, Integer> sensorGroups = groupsOf(named.sensors);
        run.groups = functionGroups.size() + sensorGroups.size();
        // Item by item across every group, so a stop part way still covers all modules' first items
        for (int item = 1; item <= 0xFF; item++) {
            for (int kind = 0; kind < 2; kind++) {
                boolean sensor = kind == 1;
                TreeMap<Integer, Integer> groups = sensor ? sensorGroups : functionGroups;
                for (java.util.Map.Entry<Integer, Integer> g : groups.entrySet()) {
                    if (item > lastItem(g.getValue())) {
                        continue;
                    }
                    int id = (g.getKey() << 16) | (item << 8);
                    if (namedItems.contains(id >>> 8)) {
                        continue;
                    }
                    if (clock.now() > deadline) {
                        run.stoppedBy = "time";
                        return run;
                    }
                    if (run.queried >= maxQueries) {
                        run.stoppedBy = "queries";
                        return run;
                    }
                    run.queried++;
                    EcarxReader.Reading r = sensor ? car.sensorSupported(id) : car.functionSupported(id);
                    if (!EcarxReader.saysSupported(r)) {
                        continue;
                    }
                    run.supportedCount++;
                    if (run.rows.size() >= MAX_DETAIL) {
                        run.detailTruncated = true;
                    } else {
                        // "<id> f|s <answer>" (f = function, s = sensor): 2000 of these stay small
                        run.rows.add(VehicleSignals.hex(id) + (sensor ? " s " : " f ") + r.text());
                    }
                }
            }
        }
        return run;
    }
}
