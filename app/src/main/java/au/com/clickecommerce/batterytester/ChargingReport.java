package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ChargingReport {
    private static final String NOTE = "Charging speed classifications are based on measured net battery charging "
            + "power and are not necessarily equivalent to charger output power or manufacturer-defined charging "
            + "protocols. Charging performance may vary with battery percentage, temperature, device usage and "
            + "operating system charging management.";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm:ss z");

    static void save(Context context, Uri destination, ChargingSession session) throws IOException {
        PdfDocument pdf = new PdfDocument();
        try {
            var page = pdf.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
            Canvas canvas = page.getCanvas();
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            paint.setColor(Certificate.BLUE);
            canvas.drawRect(48, 42, 547, 46, paint);
            var logo = BitmapFactory.decodeResource(context.getResources(), R.drawable.click_logo);
            if (logo != null) {
                float scale = Math.min(130f / logo.getWidth(), 65f / logo.getHeight());
                canvas.drawBitmap(logo, null, new RectF(48, 53, 48 + logo.getWidth() * scale,
                        53 + logo.getHeight() * scale), paint);
            }
            paint.setColor(Certificate.INK);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(26);
            canvas.drawText("Charging Session Report", 48, 153, paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(12);
            String details = "Start: " + date(session.startTime) + "\nLast observed: " + date(session.endTime)
                    + "\nConnection: " + session.source.label
                    + "\nBattery level: " + session.startPercent + "% to " + session.endPercent + "%"
                    + "\nObserved charging duration: " + duration(session.chargingMillis)
                    + "\nInitial / last net power: " + value(session.initial, "W") + " / " + value(session.current, "W")
                    + "\nAverage / peak net power: " + value(session.average(), "W") + " / " + value(session.peak, "W")
                    + "\nHighest sustained speed: " + (session.highest == null ? "Unavailable" : session.highest.label)
                    + "\nEstimated net battery energy: " + value(session.energy(), "Wh")
                    + "\nBattery temperature (min / max / avg): " + value(session.minTemp, "°C") + " / "
                    + value(session.maxTemp, "°C") + " / " + value(session.averageTemp(), "°C");
            paragraph(canvas, paint, details, 173);
            canvas.drawText("Net battery power (W)  •  Blue: instant  •  Teal: 30-second average  •  Dashed: peak",
                    48, 383, paint);
            canvas.save();
            canvas.translate(48, 392);
            PowerChart.draw(canvas, session.graph, session.peak, 499, 191);
            canvas.restore();
            paint.setTextSize(11);
            paragraph(canvas, paint, NOTE + "\n\n"
                    + "Averages and energy use valid observed intervals. Background gaps, unavailable readings "
                    + "and unplugged periods were excluded. Graph points may be reduced for long sessions. "
                    + "Charger input and total device consumption are unavailable from these readings.", 605);
            canvas.drawText("Click eCommerce Australia", 48, 782, paint);
            pdf.finishPage(page);
            try (var output = context.getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException("Could not open the selected file.");
                pdf.writeTo(output);
            }
        } finally {
            pdf.close();
        }
    }

    static String date(long millis) { return DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())); }

    static String duration(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.getDefault(), "%dh %02dm %02ds", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    static String value(double amount, String unit) {
        return Double.isFinite(amount) ? Certificate.format(amount, unit) : "Unavailable";
    }

    private static void paragraph(Canvas canvas, TextPaint paint, String text, int top) {
        var layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, 499)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(3, 1).build();
        canvas.save();
        canvas.translate(48, top);
        layout.draw(canvas);
        canvas.restore();
    }
}
