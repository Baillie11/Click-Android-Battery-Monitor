package au.com.clickecommerce.batterytester;

import static au.com.clickecommerce.batterytester.ChargingDiagnostics.Source.*;
import static au.com.clickecommerce.batterytester.ChargingDiagnostics.State.*;
import static au.com.clickecommerce.batterytester.ChargingDiagnostics.Speed.*;

final class ChargingDiagnosticsChecks {
    private static final long BASE = 1_800_000_000_000L;
    private static int checks;

    public static void main(String[] args) {
        double[] thresholds = {0.01, 2.5, 5, 10, 20, 30};
        var speeds = ChargingDiagnostics.Speed.values();
        for (int i = 0; i < speeds.length; i++) {
            var engine = new ChargingDiagnostics();
            equal("Measuring Charging Speed", record(engine, 0, thresholds[i], 40).label());
            for (int time = 5000; time < 30_000; time += 5000) record(engine, time, thresholds[i], 40);
            equal(speeds[i], record(engine, 30_000, thresholds[i], 40).speed());
            if (i > 0) equal(speeds[i - 1], classify(Math.nextDown(thresholds[i]), null));
        }

        var baseline = new ChargingDiagnostics();
        var normal = stable(baseline, 0, 7.2, 40);
        equal("Normal Charging", normal.label());
        near(7.2, normal.rolling());
        near(7.2, baseline.active.average());
        near(7.2, baseline.active.initial);
        near(7.2, baseline.active.peak);
        near(0.06, baseline.active.energy());
        near(30_000, baseline.active.chargingMillis);
        near(30, baseline.active.averageTemp());
        equal(NORMAL, baseline.active.highest);
        equal(40, baseline.active.startPercent);
        equal(BASE + 30_000, baseline.active.endTime);

        equal(NORMAL, classify(10.01, NORMAL));
        equal(FAST, classify(9.99, FAST));
        equal(FAST, classify(10.25, NORMAL));
        equal(NORMAL, classify(9.74, FAST));
        for (int t = 35_000; t <= 110_000; t += 5_000) {
            var reading = record(baseline, t, t % 10_000 == 0 ? 9.95 : 10.05, 45);
            equal(NORMAL, reading.speed());
        }

        var irregular = new ChargingDiagnostics();
        for (long t : new long[]{0, 7000, 11_000, 19_000, 22_000, 31_000}) {
            record(irregular, t, 3 + t / 10_000.0, 60);
        }
        near(4.6, irregular.record(sample(31_000, WIRED, CHARGING, 60, 6.1, 30)).rolling());
        equal("Measuring Charging Speed", record(irregular, 46_000, 7.2, 60).label());
        near(7.2, ChargingDiagnostics.batteryWatts(1_800_000, 4000));
        near(-7.2, ChargingDiagnostics.batteryWatts(-1_800_000, 4000));
        near(0, ChargingDiagnostics.batteryWatts(0, 4000));
        check(Double.isNaN(ChargingDiagnostics.batteryWatts(Long.MIN_VALUE, 4000)), "unsupported current");
        check(Double.isNaN(ChargingDiagnostics.batteryWatts(Integer.MIN_VALUE, 4000)), "invalid current");
        check(Double.isNaN(ChargingDiagnostics.batteryWatts(1000, 0)), "invalid voltage");
        near(43.5, ChargingDiagnostics.temperature(435));
        check(Double.isNaN(ChargingDiagnostics.temperature(Integer.MIN_VALUE)), "missing temperature");

        var statuses = new ChargingDiagnostics();
        equal("Charging Paused", statuses.record(sample(0, WIRELESS, NOT_CHARGING, 80, 0, 30)).label());
        equal(WIRELESS, statuses.active.source);
        equal("Discharging While Connected", statuses.record(sample(5000, WIRELESS, DISCHARGING, 80, -3, 30)).label());
        equal("Connected — Not Charging", statuses.record(sample(10_000, WIRELESS, CHARGING, 80, 0, 30)).label());
        equal("Charging Rate Unavailable", statuses.record(sample(15_000, WIRELESS, CHARGING, 80, Double.NaN, 30)).label());
        equal("Fully Charged", statuses.record(sample(20_000, WIRELESS, FULL, 100, 0, 30)).label());
        equal("Discharging", statuses.record(sample(25_000, NONE, DISCHARGING, 100, -1, 30)).label());
        check(statuses.record(sample(30_000, WIRELESS, CHARGING, 95, 2, 43)).hint().contains("elevated"), "temperature hint");
        equal(0, statuses.completed.size());
        statuses.record(sample(35_000, NONE, DISCHARGING, 95, -1, 30));
        statuses.record(sample(45_000, NONE, DISCHARGING, 94, -1, 30));
        equal(1, statuses.completed.size());
        equal(95, statuses.completed.get(0).endPercent);
        statuses.record(sample(50_000, USB, CHARGING, 94, 7, 30));
        equal(USB, statuses.active.source);
        equal(null, statuses.active.highest);
        check(Double.isNaN(statuses.active.average()), "new session starts with fresh integrals");
        statuses.record(sample(55_000, DOCK, CHARGING, 94, 8, 30));
        equal(DOCK, statuses.active.source);
        equal(2, statuses.completed.size());

        var net = new ChargingDiagnostics();
        net.record(sample(0, WIRED, CHARGING, 40, 6, 30));
        net.record(sample(5000, WIRED, CHARGING, 40, 0, 35));
        net.record(sample(10_000, WIRED, DISCHARGING, 40, -12, 40));
        near(-1.5, net.active.average());
        near(-15_000 / 3_600_000.0, net.active.energy());
        near(30, net.active.minTemp);
        near(40, net.active.maxTemp);
        near(35, net.active.averageTemp());
        near(0, net.active.chargingMillis);
        for (long t = 15_000; t < 3_600_000; t += 5000) record(net, t, 7.2, 42);
        check(net.active.graph.size() <= 240, "bounded graph history");
        near(7.2, net.active.peak);
        equal(BASE, net.active.graph.get(0).time());

        var taper = new ChargingDiagnostics();
        stable(taper, 0, 15, 75);
        var reduced = stable(taper, 35_000, 7.2, 91);
        check(reduced.hint().contains("Charge Rate Reducing"), "taper hint");
        equal(FAST, taper.active.highest);
        long observed = taper.active.chargingMillis;
        taper.resetWindow();
        taper.active.breakSampling();
        equal("Measuring Charging Speed", record(taper, 125_000, 7.2, 92).label());
        near(observed, taper.active.chargingMillis);
        var restored = new ChargingDiagnostics();
        restored.active = taper.active;
        restored.active.breakSampling();
        equal("Measuring Charging Speed", record(restored, 130_000, 7.2, 93).label());
        near(observed, restored.active.chargingMillis);
        record(restored, 1_200_000, 7.2, 94);
        equal(1, restored.completed.size());

        var trend = new Trend();
        Trend.Estimate estimate = null;
        for (int t = 0; t <= 180_000; t += 30_000) {
            estimate = trend.update(false, new Trend.Point(t, 60 - t / 90_000));
        }
        near(40, estimate.rate());
        equal(87L, estimate.minutes());
        equal(null, trend.update(true, new Trend.Point(185_000, 58)));
        System.out.println("Passed " + checks + " simulated charging and runtime assertions.");
    }

    private static ChargingDiagnostics.Result stable(ChargingDiagnostics engine, long start, double watts, int percent) {
        for (long t = start; t < start + 30_000; t += 5_000) record(engine, t, watts, percent);
        return record(engine, start + 30_000, watts, percent);
    }

    private static ChargingDiagnostics.Result record(ChargingDiagnostics engine, long time, double watts, int percent) {
        return engine.record(sample(time, WIRED, CHARGING, percent, watts, 30));
    }

    private static ChargingDiagnostics.Sample sample(long time, ChargingDiagnostics.Source source,
            ChargingDiagnostics.State state, int percent, double watts, double temperature) {
        return new ChargingDiagnostics.Sample(time, BASE + time, percent, source, state, watts, temperature);
    }

    private static void equal(Object expected, Object actual) {
        check(java.util.Objects.equals(expected, actual), "Expected " + expected + ", got " + actual);
    }

    private static void near(double expected, double actual) {
        check(Math.abs(expected - actual) < 1e-8, "Expected " + expected + ", got " + actual);
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
        checks++;
    }
}
