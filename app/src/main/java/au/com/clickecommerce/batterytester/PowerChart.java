package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayDeque;
import java.util.Locale;

final class PowerChart extends View {
    private static final long WINDOW_MS = 15 * 60_000L;
    private static final long MAX_GAP_MS = 10_000L;
    private final ArrayDeque<Battery.Reading> samples = new ArrayDeque<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private long started;

    PowerChart(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setContentDescription("Net battery power in watts over time. Positive values are charging and negative values are battery draw.");
    }

    void record(Battery.Reading reading) {
        if (samples.isEmpty()) started = reading.elapsed();
        samples.addLast(reading);
        while (samples.getFirst().elapsed() < reading.elapsed() - WINDOW_MS) samples.removeFirst();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (samples.isEmpty()) return;
        canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float height = getHeight() / density;
        float top = 12, bottom = height - 35, right = width - 14;
        double min = 0, max = 0;
        for (Battery.Reading sample : samples) {
            if (Double.isFinite(sample.batteryWatts())) {
                min = Math.min(min, sample.batteryWatts());
                max = Math.max(max, sample.batteryWatts());
            }
        }
        min = Math.floor(min * 10) / 10;
        max = Math.ceil(max * 10) / 10;
        if (min == max) max = 0.1;
        paint.setTextSize(9);
        String minLabel = wattsLabel(min);
        String maxLabel = wattsLabel(max);
        float left = Math.max(paint.measureText(minLabel), paint.measureText(maxLabel)) + 5;
        axisLine(canvas, left, right, top, maxLabel);
        axisLine(canvas, left, right, bottom, minLabel);
        if (min < 0 && max > 0) {
            axisLine(canvas, left, right, bottom - (float) (-min / (max - min)) * (bottom - top), "");
        }

        long now = samples.getLast().elapsed();
        long start = Math.max(started, now - WINDOW_MS);
        long duration = Math.max(60_000L, now - start);
        paint.setColor(Certificate.INK);
        canvas.drawText(minutesLabel(start - started), left, bottom + 13, paint);
        String endLabel = minutesLabel(start - started + duration);
        canvas.drawText(endLabel, right - paint.measureText(endLabel), bottom + 13, paint);
        String axis = "Elapsed time (min)";
        canvas.drawText(axis, (width - paint.measureText(axis)) / 2, height - 7, paint);

        paint.setStrokeWidth(1.5f);
        paint.setColor(Certificate.BLUE);
        Battery.Reading previous = null;
        float previousX = 0, previousY = 0;
        boolean hasReading = false;
        for (Battery.Reading sample : samples) {
            if (!Double.isFinite(sample.batteryWatts())) {
                previous = null;
                continue;
            }
            hasReading = true;
            float x = left + (right - left) * (sample.elapsed() - start) / duration;
            float y = bottom - (bottom - top) * (float) ((sample.batteryWatts() - min) / (max - min));
            if (previous != null && sample.elapsed() - previous.elapsed() <= MAX_GAP_MS) {
                canvas.drawLine(previousX, previousY, x, y, paint);
            } else {
                canvas.drawCircle(x, y, 2, paint);
            }
            previous = sample;
            previousX = x;
            previousY = y;
        }
        if (!hasReading) {
            paint.setColor(Certificate.INK);
            String message = "Battery power unavailable";
            canvas.drawText(message, (width - paint.measureText(message)) / 2, (top + bottom) / 2, paint);
        }
        canvas.restore();
    }

    private void axisLine(Canvas canvas, float left, float right, float y, String label) {
        paint.setStrokeWidth(1);
        paint.setColor(0xffb9c6d7);
        canvas.drawLine(left, y, right, y, paint);
        paint.setColor(Color.DKGRAY);
        canvas.drawText(label, 0, y + 3, paint);
    }

    private static String wattsLabel(double watts) {
        return String.format(Locale.getDefault(), "%.1f W", watts);
    }

    private static String minutesLabel(long elapsed) {
        return String.format(Locale.getDefault(), "%.1f", elapsed / 60_000.0);
    }
}
