package au.com.clickecommerce.batterytester;

import java.util.ArrayDeque;

final class Trend {
    record Point(long elapsed, int percent) {}
    record Estimate(double rate, long minutes) {}

    private final ArrayDeque<Point> readings = new ArrayDeque<>();
    private Boolean charging;

    Estimate update(boolean charging, Point now) {
        Point previous = readings.peekLast();
        if (previous != null && (this.charging != charging || now.elapsed() - previous.elapsed() > 45_000
                || (charging ? now.percent() < previous.percent() : now.percent() > previous.percent()))) {
            clear();
        }
        this.charging = charging;
        readings.addLast(now);
        while (now.elapsed() - readings.getFirst().elapsed() > 900_000) {
            readings.removeFirst();
        }
        Point first = readings.getFirst();
        double minutes = (now.elapsed() - first.elapsed()) / 60_000.0;
        int change = charging ? now.percent() - first.percent() : first.percent() - now.percent();
        if (minutes < (charging ? 1 : 3) || change < (charging ? 1 : 2)) return null;
        int remaining = charging ? 100 - now.percent() : now.percent();
        return new Estimate(60 * change / minutes, (long) Math.ceil(remaining * minutes / change));
    }

    void clear() {
        readings.clear();
        charging = null;
    }
}
