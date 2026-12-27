package au.com.clickecommerce.batterytester;

import java.util.ArrayDeque;
import java.util.ArrayList;

final class ChargingDiagnostics {
    static final long WINDOW = 30_000, MAX_SAMPLE_GAP = 10_000, RECONNECT_GRACE = 10_000;
    static final long MAX_RESUME_GAP = 15 * 60_000;
    static final double HYSTERESIS = 0.25;

    enum Speed {
        VERY_SLOW(0, "Very Slow Charging", 0xffa52b35),
        SLOW(2.5, "Slow Charging", 0xffa34400),
        NORMAL(5, "Normal Charging", 0xff855900),
        FAST(10, "Fast Charging", 0xff19734a),
        SUPER_FAST(20, "Super Fast Charging", 0xff007488),
        ULTRA_FAST(30, "Ultra Fast Charging", 0xff7139a0);

        final double minimum;
        final String label;
        final int color;

        Speed(double minimum, String label, int color) {
            this.minimum = minimum;
            this.label = label;
            this.color = color;
        }

        static Speed classify(double watts, Speed previous) {
            if (!Double.isFinite(watts) || watts <= 0) return null;
            Speed result = VERY_SLOW;
            for (Speed candidate : values()) {
                double threshold = candidate.minimum;
                if (previous != null && candidate != VERY_SLOW) {
                    threshold += candidate.ordinal() > previous.ordinal() ? HYSTERESIS : -HYSTERESIS;
                }
                if (watts >= threshold) result = candidate;
            }
            return result;
        }
    }

    enum Source {
        NONE("On battery"), WIRED("Wired"), USB("USB"), WIRELESS("Wireless"),
        DOCK("Dock"), UNKNOWN("Unknown charging source");

        final String label;

        Source(String label) { this.label = label; }
    }

    enum State {
        UNKNOWN, CHARGING, DISCHARGING, NOT_CHARGING, FULL
    }

    record Sample(long elapsed, long wallTime, int percent, Source source, State state,
                  double watts, double temperature) {
        boolean charging() {
            return source != null && source != Source.NONE && state == State.CHARGING
                    && percent >= 0 && percent < 100 && watts > 0;
        }
    }

    record Result(String label, Speed speed, double rolling, String hint) {}

    static double batteryWatts(long microamps, int millivolts) {
        if (microamps < -30_000_000 || microamps > 30_000_000 || millivolts < 2_000 || millivolts > 20_000) {
            return Double.NaN;
        }
        return microamps * (double) millivolts / 1e9;
    }

    static double temperature(int tenths) {
        return tenths >= -400 && tenths <= 1000 ? tenths / 10.0 : Double.NaN;
    }

    final ArrayDeque<Sample> window = new ArrayDeque<>();
    final ArrayList<ChargingSession> completed = new ArrayList<>();
    ChargingSession active;
    private Speed speed;
    long disconnectedAt = -1;

    Result record(Sample sample) {
        updateSession(sample);
        if (!sample.charging() || (!window.isEmpty()
                && sample.elapsed - window.getLast().elapsed > MAX_SAMPLE_GAP)) resetWindow();
        if (sample.charging() && (window.isEmpty() || sample.elapsed > window.getLast().elapsed)) {
            window.addLast(sample);
        }
        long cutoff = sample.elapsed - WINDOW;
        while (window.size() > 1) {
            var iterator = window.iterator();
            iterator.next();
            if (iterator.next().elapsed > cutoff) break;
            window.removeFirst();
        }
        double rolling = rollingAverage(cutoff);
        speed = Speed.classify(rolling, speed);
        if (active != null && sample.source != null && sample.source != Source.NONE && sample.percent >= 0) {
            active.recordSpeed(speed, rolling);
        }
        boolean reducing = speed != null && active != null && sample.percent >= 80
                && active.peakRolling >= rolling + 1 && rolling <= active.peakRolling * 0.7;

        String label;
        if (sample.percent < 0) label = "Battery unavailable";
        else if (sample.source == null) label = "Connection status unavailable";
        else if (sample.source == Source.NONE) label = "Discharging";
        else if (sample.state == State.FULL || sample.percent == 100) label = "Fully Charged";
        else if (sample.watts < 0) label = "Discharging While Connected";
        else if (sample.state == State.NOT_CHARGING) label = "Charging Paused";
        else if (sample.state != State.CHARGING || sample.watts == 0) label = "Connected — Not Charging";
        else if (!Double.isFinite(sample.watts)) label = "Charging Rate Unavailable";
        else label = speed == null ? "Measuring Charging Speed" : speed.label;

        String hint = reducing ? "Charge Rate Reducing. Charging power can fall as the battery approaches full capacity." : "";
        if (sample.temperature >= 40 && sample.source != null && sample.source != Source.NONE) {
            hint += (hint.isEmpty() ? "" : "\n") + "Battery temperature is elevated. Charging speed may be limited.";
        }
        if (sample.state == State.NOT_CHARGING && sample.source != null && sample.source != Source.NONE && sample.percent < 100) {
            hint += (hint.isEmpty() ? "" : "\n") + "The device reports that charging is paused or limited.";
        }
        if (sample.source != null && sample.source != Source.NONE && sample.watts < 0) {
            hint += (hint.isEmpty() ? "" : "\n") + "Device usage may be reducing net battery charging power.";
        }
        return new Result(label, speed, rolling, hint);
    }

    void resetWindow() {
        window.clear();
        speed = null;
    }

    private double rollingAverage(long cutoff) {
        if (window.size() < 4 || window.getFirst().elapsed > cutoff) return Double.NaN;
        Sample previous = null;
        double wattMillis = 0;
        for (Sample sample : window) {
            if (previous != null) {
                long start = Math.max(cutoff, previous.elapsed);
                double startWatts = previous.watts + (sample.watts - previous.watts)
                        * (start - previous.elapsed) / (sample.elapsed - previous.elapsed);
                wattMillis += (startWatts + sample.watts) * 0.5 * (sample.elapsed - start);
            }
            previous = sample;
        }
        return wattMillis / WINDOW;
    }

    private void updateSession(Sample sample) {
        if (sample.source == null || sample.percent < 0) {
            if (active != null) active.breakSampling();
            return;
        }
        if (sample.source == Source.NONE) {
            if (active == null) return;
            active.breakSampling();
            if (disconnectedAt < 0) disconnectedAt = sample.elapsed;
            if (sample.elapsed - disconnectedAt >= RECONNECT_GRACE) finishSession();
            return;
        }
        if (active != null && (!active.canResume(sample)
                || disconnectedAt >= 0 && sample.elapsed - disconnectedAt >= RECONNECT_GRACE)) {
            finishSession();
        }
        if (active == null) {
            active = new ChargingSession(sample);
            resetWindow();
        }
        disconnectedAt = -1;
        active.add(sample);
    }

    private void finishSession() {
        completed.add(0, active);
        if (completed.size() > 10) completed.remove(completed.size() - 1);
        active = null;
    }
}
