package au.com.clickecommerce.batterytester;

import java.util.ArrayList;

final class ChargingSession {
    record Point(long time, double watts, double rolling, int segment) {}

    final ChargingDiagnostics.Source source;
    final long startTime;
    final int startPercent;
    long endTime, lastElapsed, chargingMillis, powerMillis, temperatureMillis;
    int endPercent, segment;
    double initial = Double.NaN, current = Double.NaN, peak = Double.NaN;
    double wattMillis, temperatureSum, minTemp = Double.NaN, maxTemp = Double.NaN;
    double peakRolling;
    ChargingDiagnostics.Speed highest;
    final ArrayList<Point> graph = new ArrayList<>();
    long graphInterval;
    private ChargingDiagnostics.Sample previous;

    ChargingSession(ChargingDiagnostics.Sample first) {
        this(first.source(), first.wallTime(), first.percent());
    }

    ChargingSession(ChargingDiagnostics.Source source, long startTime, int startPercent) {
        this.source = source;
        this.startTime = startTime;
        this.startPercent = startPercent;
    }

    boolean canResume(ChargingDiagnostics.Sample sample) {
        long elapsedGap = sample.elapsed() - lastElapsed;
        long wallGap = sample.wallTime() - endTime;
        return source == sample.source() && elapsedGap >= 0
                && elapsedGap <= ChargingDiagnostics.MAX_RESUME_GAP
                && Math.abs(wallGap - elapsedGap) <= 60_000;
    }

    void breakSampling() {
        if (previous != null) segment++;
        previous = null;
    }

    void add(ChargingDiagnostics.Sample next) {
        long interval = previous == null ? 0 : next.elapsed() - previous.elapsed();
        if (interval > ChargingDiagnostics.MAX_SAMPLE_GAP || interval < 0) {
            breakSampling();
            interval = 0;
        }
        if (interval > 0) {
            if (countsAsCharging(previous) && countsAsCharging(next)) chargingMillis += interval;
            if (Double.isFinite(previous.watts()) && Double.isFinite(next.watts())) {
                wattMillis += (previous.watts() + next.watts()) * 0.5 * interval;
                powerMillis += interval;
            }
            if (Double.isFinite(previous.temperature()) && Double.isFinite(next.temperature())) {
                temperatureSum += (previous.temperature() + next.temperature()) * 0.5 * interval;
                temperatureMillis += interval;
            }
        }
        current = next.watts();
        if (Double.isFinite(current)) {
            if (Double.isNaN(initial)) initial = current;
            if (Double.isNaN(peak) || current > peak) peak = current;
        }
        if (Double.isFinite(next.temperature())) {
            minTemp = Double.isNaN(minTemp) ? next.temperature() : Math.min(minTemp, next.temperature());
            maxTemp = Double.isNaN(maxTemp) ? next.temperature() : Math.max(maxTemp, next.temperature());
        }
        endTime = next.wallTime();
        endPercent = next.percent();
        lastElapsed = next.elapsed();
        previous = next;
    }

    void recordSpeed(ChargingDiagnostics.Speed speed, double rolling) {
        if (speed != null) {
            if (highest == null || speed.ordinal() > highest.ordinal()) highest = speed;
            peakRolling = Math.max(peakRolling, rolling);
        }
        if (graph.size() > 1) {
            Point last = graph.get(graph.size() - 1);
            Point earlier = graph.get(graph.size() - 2);
            if (last.segment == segment && earlier.segment == segment
                    && endTime - earlier.time < graphInterval) graph.remove(graph.size() - 1);
        }
        graph.add(new Point(endTime, current, rolling, segment));
        if (graph.size() > 240) {
            graphInterval = Math.max(8_000, graphInterval * 2);
            for (int i = graph.size() - 2; i > 0; i -= 2) graph.remove(i);
        }
    }

    double average() { return powerMillis == 0 ? Double.NaN : wattMillis / powerMillis; }
    double energy() { return powerMillis == 0 ? Double.NaN : wattMillis / 3_600_000; }
    double averageTemp() { return temperatureMillis == 0 ? Double.NaN : temperatureSum / temperatureMillis; }

    private static boolean countsAsCharging(ChargingDiagnostics.Sample sample) {
        return sample.state() == ChargingDiagnostics.State.CHARGING && sample.percent() < 100
                && (Double.isNaN(sample.watts()) || sample.watts() > 0);
    }
}
