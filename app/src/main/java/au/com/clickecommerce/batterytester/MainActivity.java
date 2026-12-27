package au.com.clickecommerce.batterytester;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int EXPORT_LOG = 10;
    private static final int EXPORT_PDF = 11;
    private static final int EXPORT_CHARGING_PDF = 12;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Trend trend = new Trend();
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 5000);
        }
    };
    private TextView percent, status, health, runtime, saved;
    private TextView chargingStatus;
    private Button sessionReports;
    private ChargingHistory chargingHistory;
    private ChargingDiagnostics diagnostics;
    private long nextSessionSave;
    private String selectedChargingReport;
    private ProgressBar level;
    private ScrollView scroll;
    private final android.graphics.drawable.GradientDrawable chargeOutline = new android.graphics.drawable.GradientDrawable();
    private final android.graphics.drawable.GradientDrawable chargeFill = new android.graphics.drawable.GradientDrawable();
    private final android.graphics.drawable.ClipDrawable chargeLevel = new android.graphics.drawable.ClipDrawable(
            chargeFill, android.view.Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
    private Button start, stop, certificate;
    private RuntimeChart chart;
    private PowerChart powerChart;
    private Capacity capacity;
    private long nextHealthCheck;
    private File selectedLog;
    private Capacity selectedCapacity;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        chargingHistory = new ChargingHistory(this);
        diagnostics = chargingHistory.restore();
        if (state != null) {
            selectedChargingReport = state.getString("chargingReport");
            String logName = state.getString("log");
            if (logName != null) selectedLog = new File(RuntimeService.logFolder(this), logName);
            String date = state.getString("certificateDate");
            if (date != null) {
                selectedCapacity = new Capacity(state.getDouble("design"), state.getDouble("full"),
                        state.getString("unit"), state.getString("source"), ZonedDateTime.parse(date));
            }
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(0xfff4f7fc);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int side = getResources().getConfiguration().isScreenRound()
                ? Math.round(getResources().getConfiguration().screenWidthDp * 0.18f) : 16;
        page.setPadding(dp(side), dp(36), dp(side), dp(36));
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);

        label(page, "Click Battery Monitor", 17, true);
        LinearLayout live = card(page);
        percent = label(live, "", 36, true);
        chargeOutline.setCornerRadius(dp(14));
        chargeOutline.setColor(Color.WHITE);
        chargeFill.setCornerRadius(dp(11));
        var meter = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] { chargeOutline, chargeLevel });
        int inset = dp(3);
        meter.setLayerInset(1, inset, inset, inset, inset);
        percent.setBackground(meter);
        percent.setPadding(dp(4), dp(4), dp(4), dp(4));
        level = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        level.setMax(100);
        level.setProgressTintList(ColorStateList.valueOf(Certificate.BLUE));
        live.addView(level, new LinearLayout.LayoutParams(-1, dp(12)));
        chargingStatus = label(live, "", 17, true);
        chargingStatus.setPadding(0, dp(10), 0, 0);
        status = label(live, "", 14, false);

        LinearLayout powerCard = card(page);
        label(powerCard, "Charge rate over time", 16, true);
        powerChart = new PowerChart(this);
        powerCard.addView(powerChart, new LinearLayout.LayoutParams(-1, dp(140)));
        label(powerCard, "Blue: instant · Teal: 30-second average\nDashed: session peak · − Battery draw", 12, false);
        sessionReports = button(powerCard, "Charging sessions", this::openChargingReports);

        LinearLayout healthCard = card(page);
        label(healthCard, "Battery health", 16, true);
        health = label(healthCard, "", 13, false);
        button(healthCard, "Enter capacities", this::editCapacity);
        certificate = button(healthCard, "Save PDF", this::prepareCertificate);

        LinearLayout testCard = card(page);
        label(testCard, "Unplugged runtime test", 16, true);
        runtime = label(testCard, "", 13, false);
        chart = new RuntimeChart(this);
        testCard.addView(chart, new LinearLayout.LayoutParams(-1, dp(125)));
        saved = label(testCard, "", 13, false);
        saved.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        testCard.addView(controls);
        start = button(controls, "Start test", this::startTest);
        stop = button(controls, "Stop test", () -> {
            startService(new Intent(this, RuntimeService.class).setAction(RuntimeService.STOP));
            handler.postDelayed(this::refresh, 150);
        });
        button(testCard, "Export CSV", this::openLogs);
        button(page, "Privacy policy", () -> new AlertDialog.Builder(this)
                .setTitle("Privacy policy")
                .setMessage(R.string.privacy_policy)
                .setPositiveButton("Close", null)
                .show());
        TextView website = label(page, "", 14, false);
        website.setMinHeight(dp(48));
        website.setLinkTextColor(Certificate.BLUE);
        SpannableString websiteLink = new SpannableString("Click eCommerce");
        websiteLink.setSpan(new URLSpan("https://www.clickecommerce.com.au") {
            @Override public void onClick(View widget) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getURL())));
                } catch (android.content.ActivityNotFoundException error) {
                    toast("No browser is available.");
                }
            }
        }, 0, websiteLink.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        website.setText(websiteLink);
        website.setMovementMethod(LinkMovementMethod.getInstance());
        label(page, "Version " + BuildConfig.VERSION_NAME, 12, false);
    }

    @Override protected void onStart() {
        super.onStart();
        nextHealthCheck = 0;
        poll.run();
    }

    @Override protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        diagnostics.resetWindow();
        if (diagnostics.active != null) diagnostics.active.breakSampling();
        chargingHistory.save(diagnostics);
        super.onStop();
    }

    private void refresh() {
        Battery.Reading reading = Battery.read(this);
        Battery.Mode mode = reading.mode();
        ChargingSession previousSession = diagnostics.active;
        long previousDisconnect = diagnostics.disconnectedAt;
        ChargingDiagnostics.Result diagnostic = diagnostics.record(reading.sample());
        if (diagnostics.active != previousSession || diagnostics.disconnectedAt != previousDisconnect
                || reading.elapsed() >= nextSessionSave) {
            if (diagnostics.active != null || previousSession != null) chargingHistory.save(diagnostics);
            nextSessionSave = reading.elapsed() + 15_000;
        }
        chargingStatus.setText(diagnostic.label());
        chargingStatus.setTextColor(diagnostic.speed() == null ? Certificate.INK : diagnostic.speed().color);
        sessionReports.setEnabled(diagnostics.active != null || !diagnostics.completed.isEmpty());
        percent.setText(mode == Battery.Mode.MISSING ? "Battery unavailable" : reading.percent() + "%");
        int accent = switch (mode) {
            case CHARGING, FULL -> 0xff19734a;
            case UNPLUGGED -> 0xffa52b35;
            case PAUSED -> 0xff855900;
            default -> 0xff42536e;
        };
        chargeOutline.setStroke(dp(2), accent);
        chargeFill.setColor(switch (mode) {
            case CHARGING, FULL -> 0xff9fdfb6;
            case UNPLUGGED -> 0xfff8b1b8;
            case PAUSED -> 0xffffdfa1;
            default -> 0xffdbe4f0;
        });
        chargeLevel.setLevel(reading.percent() * 100);
        level.setProgressTintList(ColorStateList.valueOf(accent));
        level.setProgress(reading.percent());
        String power = reading.source() == null ? "Connection unavailable" : reading.source().label;
        if (Double.isFinite(reading.temperature())) {
            power += "\nBattery temperature: " + ChargingReport.value(reading.temperature(), "°C");
        }
        if (mode == Battery.Mode.CHARGING || mode == Battery.Mode.UNPLUGGED) {
            boolean charging = mode == Battery.Mode.CHARGING;
            Trend.Estimate observed = trend.update(charging, new Trend.Point(reading.elapsed(), reading.percent()));
            long deviceMinutes = charging ? batteryChargeMinutes() : -1;
            double currentRate = charging && observed == null && deviceMinutes < 0
                    ? estimateRateFromBatteryCurrent(reading.percent()) : 0;
            if (observed == null && deviceMinutes < 0 && currentRate <= 0) {
                power += charging ? "\nWaiting for charge trend."
                        : "\nWaiting for discharge trend.";
            } else {
                long minutes = deviceMinutes > 0 ? deviceMinutes : observed != null ? observed.minutes()
                        : (long) Math.ceil(60.0 * (100 - reading.percent()) / currentRate);
                double rate = observed != null ? observed.rate() : deviceMinutes > 0
                        ? 60.0 * (100 - reading.percent()) / minutes : currentRate;
                ZonedDateTime time = reading.time().plusMinutes(minutes);
                String pattern = time.toLocalDate().equals(reading.time().toLocalDate()) ? "h:mm a" : "EEE d MMM, h:mm a";
                String eta = time.format(DateTimeFormatter.ofPattern(pattern));
                power += String.format(Locale.getDefault(), "\n%s%.1f%% per hour\nAbout %d min left.\n%s %s.",
                        observed == null ? "Estimated average rate: " : "Recent rate: ", rate, minutes,
                        charging ? "Estimated fully charged at" : "Estimated battery depletion at", eta);
            }
        } else {
            trend.clear();
        }

        if (mode == Battery.Mode.CHARGING || mode == Battery.Mode.FULL || mode == Battery.Mode.PAUSED) {
            power += Double.isNaN(reading.sourceWatts())
                    ? "\nCharger limit unavailable"
                    : String.format(java.util.Locale.getDefault(), "\nReported charger limit: %.1f W", reading.sourceWatts());
        }
        double watts = reading.batteryWatts();
        if (Double.isNaN(watts)) {
            power += "\nInstant net battery power: unavailable";
        } else if (watts > 0) {
            power += String.format(Locale.getDefault(), "\nInstant net battery power: +%.2f W", watts);
        } else if (watts < 0) {
            power += String.format(Locale.getDefault(), "\nInstant net battery power: %.2f W (draw)", watts);
        } else {
            power += "\nInstant net battery power: 0 W";
        }
        if (mode == Battery.Mode.CHARGING || mode == Battery.Mode.FULL || mode == Battery.Mode.PAUSED) {
            power += "\n30-second average: " + ChargingReport.value(diagnostic.rolling(), "W");
            if (diagnostics.active != null) {
                power += "\nSession average: " + ChargingReport.value(diagnostics.active.average(), "W")
                        + "\nSession peak: " + ChargingReport.value(diagnostics.active.peak, "W");
            }
            power += "\nCharger input and total device consumption unavailable";
        }
        if (!diagnostic.hint().isEmpty()) power += "\n" + diagnostic.hint();
        powerChart.record(reading, diagnostic.rolling(),
                reading.source() == ChargingDiagnostics.Source.NONE || diagnostics.active == null
                        ? Double.NaN : diagnostics.active.peak);
        status.setText(power);
        runtime.setText(RuntimeService.message);
        saved.setText(RuntimeService.saved);
        start.setEnabled(mode == Battery.Mode.UNPLUGGED && !RuntimeService.active);
        stop.setEnabled(RuntimeService.active);
        if (RuntimeService.active) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        chart.invalidate();
        if (reading.elapsed() >= nextHealthCheck) {
            refreshCapacity();
            nextHealthCheck = reading.elapsed() + 60_000;
        }
    }

    private double estimateRateFromBatteryCurrent(int percent) {
        if (percent < 10) return 0;
        var manager = getSystemService(android.os.BatteryManager.class);
        if (manager == null) return 0;
        long remaining = manager.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        long current = manager.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
        if (current == Long.MIN_VALUE) {
            current = manager.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        }
        if (remaining <= 0 || current <= 0) return 0;
        // Infer full capacity from the charge counter and current state of charge.
        double rate = current * (double) percent / remaining;
        return rate >= 0.1 && rate <= 600 ? rate : 0;
    }

    private long batteryChargeMinutes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return -1;
        var manager = getSystemService(android.os.BatteryManager.class);
        if (manager == null) return -1;
        long millis = manager.computeChargeTimeRemaining();
        return millis > 0 ? (long) Math.ceil(millis / 60_000.0) : -1;
    }

    private void startTest() {
        start.setEnabled(false);
        startForegroundService(new Intent(this, RuntimeService.class));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !getPreferences(MODE_PRIVATE).getBoolean("askedNotifications", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedNotifications", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        handler.postDelayed(this::refresh, 150);
    }

    private void refreshCapacity() {
        capacity = Capacity.read(this);
        health.setText(capacity == null ? "Capacity readings unavailable on this device."
                : String.format(Locale.getDefault(), "%.1f%%\nFull charge %s\nOriginal design %s\n%s",
                        capacity.percent(), Certificate.format(capacity.full(), capacity.unit()),
                        Certificate.format(capacity.design(), capacity.unit()), capacity.source()));
        certificate.setEnabled(capacity != null);
    }

    private void editCapacity() {
        var prefs = getSharedPreferences("capacity", MODE_PRIVATE);
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(12), 0, dp(12), dp(8));
        EditText design = capacityField(fields, "Design (mAh)", prefs.getFloat("design", 0));
        EditText full = capacityField(fields, "Full charge (mAh)", prefs.getFloat("full", 0));
        ScrollView form = new ScrollView(this);
        form.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Battery capacity")
                .setMessage("Use known values. The PDF labels manual readings.")
                .setView(form).setNegativeButton("Cancel", null)
                .setNeutralButton("Clear", (d, which) -> {
                    prefs.edit().clear().apply();
                    refreshCapacity();
                }).setPositiveButton("Save", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            double designValue = parseCapacity(design);
            double fullValue = parseCapacity(full);
            if (!Capacity.valid(designValue)) design.setError("Enter a positive capacity in mAh.");
            if (!Capacity.valid(fullValue)) full.setError("Enter a positive capacity in mAh.");
            if (!Capacity.valid(designValue) || !Capacity.valid(fullValue)) return;
            prefs.edit().putFloat("design", (float) designValue).putFloat("full", (float) fullValue)
                    .putString("date", ZonedDateTime.now().toString()).apply();
            refreshCapacity();
            dialog.dismiss();
        });
    }

    private EditText capacityField(LinearLayout parent, String title, float value) {
        EditText field = new EditText(this);
        field.setHint(title);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (value > 0) field.setText(Float.toString(value));
        parent.addView(field);
        return field;
    }

    private static double parseCapacity(EditText field) {
        try {
            return Double.parseDouble(field.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private void openLogs() {
        File[] logs = RuntimeService.logFolder(this).listFiles((folder, name) -> name.endsWith(".csv"));
        if (logs == null || logs.length == 0) {
            new AlertDialog.Builder(this).setTitle("Runtime logs").setMessage("No runtime logs yet.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        Arrays.sort(logs, Comparator.comparing(File::getName).reversed());
        String[] names = Arrays.stream(logs).map(File::getName).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("Choose a log to export")
                .setItems(names, (dialog, index) -> {
                    selectedLog = logs[index];
                    createDocument(EXPORT_LOG, "text/csv", selectedLog.getName());
                }).setNegativeButton("Cancel", null).show();
    }

    private void prepareCertificate() {
        refreshCapacity();
        if (capacity == null) {
            toast("Both battery capacities are required.");
            return;
        }
        selectedCapacity = capacity;
        createDocument(EXPORT_PDF, "application/pdf", "Click eCommerce Battery Health Certificate.pdf");
    }

    private void openChargingReports() {
        var sessions = new java.util.ArrayList<>(diagnostics.completed);
        if (diagnostics.active != null) sessions.add(0, diagnostics.active);
        String[] entries = new String[sessions.size()];
        for (int i = 0; i < entries.length; i++) {
            ChargingSession session = sessions.get(i);
            entries[i] = (session == diagnostics.active ? "Current · " : "") + session.source.label
                    + " · " + ChargingReport.date(session.startTime) + "\n"
                    + session.startPercent + "% → " + session.endPercent + "% · Average "
                    + ChargingReport.value(session.average(), "W") + " · Peak "
                    + ChargingReport.value(session.peak, "W");
        }
        new AlertDialog.Builder(this).setTitle("Charging sessions · save PDF")
                .setItems(entries, (dialog, index) -> prepareChargingReport(sessions.get(index)))
                .setNegativeButton("Close", null).show();
    }

    private void prepareChargingReport(ChargingSession session) {
        try {
            selectedChargingReport = ChargingHistory.encode(session).toString();
            String timestamp = java.time.Instant.ofEpochMilli(session.startTime)
                    .atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss"));
            createDocument(EXPORT_CHARGING_PDF, "application/pdf", "Charging session " + timestamp + ".pdf");
        } catch (org.json.JSONException error) {
            toast("Could not prepare the charging report.");
        }
    }

    private void saveChargingReport(Uri destination) throws IOException {
        try {
            var snapshot = ChargingHistory.decode(new org.json.JSONObject(selectedChargingReport));
            ChargingReport.save(this, destination, snapshot);
        } catch (org.json.JSONException | IllegalArgumentException error) {
            throw new IOException("Could not read the charging session.", error);
        }
    }

    private void createDocument(int request, String mime, String name) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(mime).putExtra(Intent.EXTRA_TITLE, name), request);
        } catch (android.content.ActivityNotFoundException error) {
            saveWatchExport(request, name);
        }
    }

    private void saveWatchExport(int request, String name) {
        File folder = getExternalFilesDir("exports");
        if (folder == null) {
            toast("Watch export storage is unavailable.");
            return;
        }
        File destination = new File(folder, name);
        try {
            if (request == EXPORT_PDF && selectedCapacity != null) {
                Certificate.save(this, Uri.fromFile(destination), selectedCapacity);
            } else if (request == EXPORT_CHARGING_PDF && selectedChargingReport != null) {
                saveChargingReport(Uri.fromFile(destination));
            } else if (request == EXPORT_LOG && selectedLog != null) {
                java.nio.file.Files.copy(selectedLog.toPath(), destination.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            toast("Saved to watch exports. Retrieve with ADB.");
        } catch (IOException | SecurityException error) {
            toast("Could not save the file. " + error.getLocalizedMessage());
        }
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_SCROLL
                && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            scroll.scrollBy(0, Math.round(-event.getAxisValue(MotionEvent.AXIS_SCROLL) * dp(40)));
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (selectedLog != null) state.putString("log", selectedLog.getName());
        if (selectedChargingReport != null) state.putString("chargingReport", selectedChargingReport);
        if (selectedCapacity != null) {
            state.putDouble("design", selectedCapacity.design());
            state.putDouble("full", selectedCapacity.full());
            state.putString("unit", selectedCapacity.unit());
            state.putString("source", selectedCapacity.source());
            state.putString("certificateDate", selectedCapacity.date().toString());
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri destination = data.getData();
        try {
            if (request == EXPORT_PDF && selectedCapacity != null) {
                Certificate.save(this, destination, selectedCapacity);
                toast("Battery health certificate saved.");
            } else if (request == EXPORT_CHARGING_PDF && selectedChargingReport != null) {
                saveChargingReport(destination);
                toast("Charging session report saved.");
            } else if (request == EXPORT_LOG && selectedLog != null) {
                try (var output = getContentResolver().openOutputStream(destination, "wt")) {
                    if (output == null) throw new IOException("Could not open the selected file.");
                    java.nio.file.Files.copy(selectedLog.toPath(), output);
                }
                toast("Runtime log exported.");
            }
        } catch (IOException | SecurityException error) {
            toast("Could not save the file. " + error.getLocalizedMessage());
        }
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(6), dp(8), dp(6), dp(8));
        var background = new android.graphics.drawable.GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(14));
        panel.setBackground(background);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(8);
        parent.addView(panel, layout);
        return panel;
    }

    private TextView label(LinearLayout parent, String text, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(Certificate.INK);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private Button button(LinearLayout parent, String title, Runnable action) {
        Button view = new Button(this);
        view.setText(title);
        view.setAllCaps(false);
        view.setMinHeight(dp(48));
        view.setTextSize(12);
        view.setPadding(dp(4), 0, dp(4), 0);
        view.setOnClickListener(v -> action.run());
        if (parent.getOrientation() == LinearLayout.HORIZONTAL) {
            parent.addView(view, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        }
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
