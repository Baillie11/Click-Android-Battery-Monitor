package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import java.io.IOException;
import java.io.OutputStream;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class Certificate {
    static final int INK = Color.rgb(20, 38, 64);
    static final int BLUE = Color.rgb(40, 87, 197);

    static void save(Context context, Uri destination, Capacity data) throws IOException {
        PdfDocument pdf = new PdfDocument();
        try {
            PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
            Canvas canvas = page.getCanvas();
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            paint.setColor(INK);
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawRect(37, 38, 558, 804, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(BLUE);
            canvas.drawRect(59, 72, 536, 76, paint);
            Bitmap logo = BitmapFactory.decodeResource(context.getResources(), R.drawable.click_logo);
            if (logo != null) {
                float scale = 140f / Math.max(logo.getWidth(), logo.getHeight());
                canvas.drawBitmap(logo, null, new RectF(59, 90, 59 + logo.getWidth() * scale,
                        90 + logo.getHeight() * scale), paint);
            }
            write(canvas, paint, 59, 289, 33, true, "Battery Health Certificate");
            write(canvas, paint, 59, 316, 12, false, "Click eCommerce Australia");
            write(canvas, paint, 59, 359, 10, false, android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
            write(canvas, paint, 59, 340, 11, false,
                    data.source() + " • " + data.date().format(DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a XXX")));
            paint.setColor(Color.rgb(236, 244, 255));
            canvas.drawRect(59, 370, 536, 510, paint);
            paint.setColor(BLUE);
            canvas.drawRect(59, 370, 63, 510, paint);
            write(canvas, paint, 78, 401, 11, true, "BATTERY HEALTH");
            write(canvas, paint, 77, 461, 53, true, String.format(Locale.ROOT, "%.1f%%", data.percent()));
            write(canvas, paint, 79, 489, 12, false, "of original design capacity");
            write(canvas, paint, 60, 551, 12, false, "Full charge capacity");
            write(canvas, paint, 310, 551, 12, false, "Original design capacity");
            write(canvas, paint, 60, 581, 22, true, format(data.full(), data.unit()));
            write(canvas, paint, 310, 581, 22, true, format(data.design(), data.unit()));
            canvas.drawLine(59, 624, 536, 624, paint);
            write(canvas, paint, 60, 652, 11, false, "Battery health is full charge capacity divided by original design capacity.");
            write(canvas, paint, 60, 671, 11, false, "Actual unplugged runtime depends on how the device is used.");
            write(canvas, paint, 60, 771, 10, true, "Click Battery Monitor");
            write(canvas, paint, 376, 771, 10, false, "www.clickecommerce.com.au");
            pdf.finishPage(page);
            try (OutputStream output = context.getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException("Could not open the selected file.");
                pdf.writeTo(output);
            }
        } finally {
            pdf.close();
        }
    }

    static String format(double amount, String unit) {
        return String.format(Locale.getDefault(), "%.2f %s", amount, unit);
    }

    private static void write(Canvas canvas, Paint paint, int x, int y, int size, boolean bold, String text) {
        paint.setColor(INK);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        paint.setTextSize(size);
        canvas.drawText(text, x, y, paint);
    }
}
