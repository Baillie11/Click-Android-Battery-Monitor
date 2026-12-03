package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.List;
import java.util.Locale;

final class RuntimeChart extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float scale;

    RuntimeChart(Context context) {
        super(context);
        scale = getResources().getDisplayMetrics().density;
        setBackgroundColor(Color.WHITE);
        setContentDescription("Battery percentage by elapsed runtime");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        List<Trend.Point> points = RuntimeService.points;
        canvas.save();
        canvas.scale(scale, scale);
        float width = getWidth() / scale;
        float height = getHeight() / scale;
        float left = 39;
        float top = 26;
        float right = width - 15;
        float bottom = height - 46;
        paint.setTextSize(11);
        paint.setStrokeWidth(1);
        paint.setColor(Certificate.INK);
        canvas.drawText("Battery (%)", 10, 15, paint);
        for (int percent = 0; percent <= 100; percent += 25) {
            float y = bottom - (bottom - top) * percent / 100;
            paint.setColor(0xffe0e7ef);
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(Certificate.INK);
            canvas.drawText(Integer.toString(percent), 10, y + 4, paint);
        }
        long range = points.isEmpty() ? 60_000 : Math.max(60_000, points.get(points.size() - 1).elapsed());
        for (int division = 0; division <= 4; division++) {
            String label = String.format(Locale.getDefault(), "%.1f", range / 240_000.0 * division);
            float x = left + (right - left) * division / 4;
            canvas.drawText(label, x - paint.measureText(label) / 2, bottom + 16, paint);
        }
        String axis = "Elapsed time (minutes)";
        canvas.drawText(axis, (width - paint.measureText(axis)) / 2, height - 10, paint);

        paint.setColor(Certificate.BLUE);
        paint.setStrokeWidth(2);
        float previousX = left;
        float previousY = bottom;
        for (int i = 0; i < points.size(); i++) {
            Trend.Point point = points.get(i);
            float x = left + (right - left) * ((float) point.elapsed() / range);
            float y = bottom - (bottom - top) * point.percent() / 100;
            if (i == 0) canvas.drawCircle(x, y, 3, paint);
            else {
                canvas.drawLine(previousX, previousY, x, previousY, paint);
                canvas.drawLine(x, previousY, x, y, paint);
            }
            previousX = x;
            previousY = y;
        }
        canvas.restore();
    }
}
