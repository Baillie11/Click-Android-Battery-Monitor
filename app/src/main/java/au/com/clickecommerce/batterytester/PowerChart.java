package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayDeque;
import java.util.Locale;

final class PowerChart extends View {
    static final int ROLLING_COLOR = 0xff087488;
    private static final long WINDOW_MS = 15 * 60_000L;
    private final ArrayDeque<ChargingSession.Point> samples = new ArrayDeque<>();
    private final float density;
    private int segment;
    private double peak = Double.NaN;

    PowerChart(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setContentDescription("Net battery power graph in watts. Blue is instant, teal is the 30-second average "
                + "and the dashed line marks the session peak. Negative values are battery draw.");
    }

    void record(Battery.Reading reading, double rolling, double sessionPeak) {
        peak = sessionPeak;
        if (!samples.isEmpty() && reading.elapsed() - samples.getLast().time() > ChargingDiagnostics.MAX_SAMPLE_GAP) {
            segment++;
        }
        samples.addLast(new ChargingSession.Point(reading.elapsed(), reading.batteryWatts(), rolling, segment));
        while (samples.getFirst().time() < reading.elapsed() - WINDOW_MS) samples.removeFirst();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (samples.isEmpty()) return;
        canvas.save();
        canvas.scale(density, density);
        draw(canvas, samples, peak, getWidth() / density, getHeight() / density);
        canvas.restore();
    }

    static void draw(Canvas canvas, Iterable<ChargingSession.Point> points, double peak, float width, float height) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        double min = 0, max = 0;
        long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
        boolean valid = false;
        for (ChargingSession.Point point : points) {
            first = Math.min(first, point.time());
            last = Math.max(last, point.time());
            if (Double.isFinite(point.watts())) {
                valid = true;
                min = Math.min(min, point.watts());
                max = Math.max(max, point.watts());
            }
            if (Double.isFinite(point.rolling())) max = Math.max(max, point.rolling());
        }
        paint.setColor(Certificate.INK);
        paint.setTextSize(10);
        if (!valid) {
            String message = "Battery power unavailable";
            canvas.drawText(message, Math.max(0, (width - paint.measureText(message)) / 2), height / 2, paint);
            return;
        }
        min = Math.floor(min * 10) / 10;
        max = Math.ceil(Math.max(max, Double.isFinite(peak) ? peak : 0) * 10) / 10;
        if (min == max) max = 0.1;
        String minLabel = Certificate.format(min, "W"), maxLabel = Certificate.format(max, "W");
        float left = Math.max(paint.measureText(minLabel), paint.measureText(maxLabel)) + 5;
        float right = Math.max(left + 1, width - 8);
        float top = 12, bottom = height - 22;
        axis(canvas, paint, left, right, top, maxLabel);
        axis(canvas, paint, left, right, bottom, minLabel);
        if (min < 0 && max > 0) axis(canvas, paint, left, right, y(0, min, max, top, bottom), "0");
        if (Double.isFinite(peak) && peak > 0) {
            float peakY = y(peak, min, max, top, bottom);
            paint.setColor(0xff7139a0);
            paint.setPathEffect(new DashPathEffect(new float[]{5, 4}, 0));
            canvas.drawLine(left, peakY, right, peakY, paint);
            paint.setPathEffect(null);
            paint.setColor(Certificate.INK);
        }
        long duration = Math.max(60_000, last - first);
        canvas.drawText("0 min", left, height - 5, paint);
        String end = String.format(Locale.getDefault(), "%.1f min", duration / 60_000.0);
        canvas.drawText(end, right - paint.measureText(end), height - 5, paint);

        for (boolean rolling : new boolean[]{false, true}) {
            paint.setColor(rolling ? ROLLING_COLOR : Certificate.BLUE);
            paint.setStrokeWidth(rolling ? 2 : 1.4f);
            ChargingSession.Point previous = null;
            float previousX = 0, previousY = 0;
            for (ChargingSession.Point point : points) {
                double watts = rolling ? point.rolling() : point.watts();
                if (!Double.isFinite(watts)) {
                    previous = null;
                    continue;
                }
                float x = left + (right - left) * (point.time() - first) / duration;
                float pointY = y(watts, min, max, top, bottom);
                if (previous != null && previous.segment() == point.segment() && previous.time() <= point.time()) {
                    canvas.drawLine(previousX, previousY, x, pointY, paint);
                } else {
                    canvas.drawCircle(x, pointY, 1.8f, paint);
                }
                previous = point;
                previousX = x;
                previousY = pointY;
            }
        }
    }

    private static float y(double watts, double min, double max, float top, float bottom) {
        return bottom - (bottom - top) * (float) ((watts - min) / (max - min));
    }

    private static void axis(Canvas canvas, Paint paint, float left, float right, float y, String label) {
        paint.setStrokeWidth(1);
        paint.setColor(0xffb9c6d7);
        canvas.drawLine(left, y, right, y, paint);
        paint.setColor(Certificate.INK);
        canvas.drawText(label, 0, y + 3, paint);
    }
}
