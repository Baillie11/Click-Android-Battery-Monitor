package au.com.clickecommerce.batterytester;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.time.ZonedDateTime;

public final class ChargingIntegrationChecks extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            var engine = new ChargingDiagnostics();
            for (long t = 0; t <= 30_000; t += 5000) {
                engine.record(new ChargingDiagnostics.Sample(t, 1_800_000_000_000L + t, 50,
                        ChargingDiagnostics.Source.USB, ChargingDiagnostics.State.CHARGING, 7.2, 32));
            }
            var store = new ChargingHistory(getContext());
            store.save(engine);
            var restored = store.restore();
            require(restored.active.highest == ChargingDiagnostics.Speed.NORMAL, "sustained speed");
            require(Math.abs(restored.active.average() - 7.2) < 0.001, "persisted power");
            require(restored.window.isEmpty(), "new rolling window after restart");
            require(restored.active.graph.size() == 7, "persisted graph");

            var app = getTargetContext();
            File charging = File.createTempFile("charging-test-", ".pdf", app.getCacheDir());
            File certificate = File.createTempFile("certificate-test-", ".pdf", app.getCacheDir());
            try {
                ChargingReport.save(app, Uri.fromFile(charging), restored.active);
                verifyPdf(charging);
                var capacity = new Capacity(5000, 4000, "mAh", "Test values", ZonedDateTime.now());
                require(capacity.percent() == 80, "battery health calculation");
                Certificate.save(app, Uri.fromFile(certificate), capacity);
                verifyPdf(certificate);
            } finally {
                charging.delete();
                certificate.delete();
            }
            results.putString("stream", "\nCharging history, charging PDF and health certificate checks passed.\n");
            finish(Activity.RESULT_OK, results);
        } catch (Exception | AssertionError error) {
            results.putString("shortMsg", error.toString());
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    private static void verifyPdf(File file) throws Exception {
        try (var descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
             var pdf = new PdfRenderer(descriptor)) {
            require(pdf.getPageCount() == 1, "PDF page count");
            try (var page = pdf.openPage(0)) {
                require(page.getWidth() == 595 && page.getHeight() == 842, "PDF page size");
            }
        }
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
