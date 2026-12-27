package au.com.clickecommerce.batterytester;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

public final class RuntimeService extends Service {
    static final String STOP = "stop";
    static boolean active;
    static String message = "Unplug the charger, then start a test. Keep the device awake during the test.";
    static String saved = "";
    static final ArrayList<Trend.Point> points = new ArrayList<>();
    private static final String CHANNEL = "runtime";
    private static final String HEADER = "Timestamp,ElapsedSeconds,BatteryPercent,Event\r\n";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::poll;
    private Battery.Reading start;
    private Battery.Reading lastUnplugged;
    private long lastSaved;
    private File log;
    private String pending;

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && STOP.equals(intent.getAction())) {
            if (active) {
                end("Stopped");
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (active) return START_NOT_STICKY;

        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Runtime test",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, RuntimeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.battery)
                .setContentTitle("Click Battery Monitor").setContentText("Recording unplugged runtime")
                .setOngoing(true).setContentIntent(open).addAction(
                        new Notification.Action.Builder(null, "Stop test", stop).build()).build());

        Battery.Reading first = Battery.read(this);
        if (first.mode() != Battery.Mode.UNPLUGGED) {
            message = "Unplug the charger before starting.";
            stopSelf();
            return START_NOT_STICKY;
        }
        File folder = logFolder(this);
        String timestamp = first.time().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT));
        File candidate = new File(folder, "Runtime-" + timestamp + "-" + UUID.randomUUID().toString().substring(0, 8) + ".csv");
        try {
            Files.createDirectories(folder.toPath());
            Files.write(candidate.toPath(), (HEADER + row(first, first, "Started")).getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException error) {
            message = "Could not start the runtime log.";
            saved = error.getLocalizedMessage();
            stopSelf();
            return START_NOT_STICKY;
        }

        log = candidate;
        start = first;
        lastUnplugged = first;
        lastSaved = first.elapsed();
        points.clear();
        points.add(new Trend.Point(0, first.percent()));
        active = true;
        message = "Elapsed 00:00:00. Saving every 30 seconds.";
        saved = "Saved " + log.getName();
        handler.postDelayed(tick, 5000);
        return START_NOT_STICKY;
    }

    private void poll() {
        Battery.Reading now = Battery.read(this);
        if (pending != null) end(pending);
        else if (now.elapsed() - lastUnplugged.elapsed() > 45_000) end("Monitoring interrupted");
        else if (now.mode() == Battery.Mode.MISSING) end("Power status unavailable");
        else if (now.mode() != Battery.Mode.UNPLUGGED) end("Plugged in");
        else {
            lastUnplugged = now;
            points.add(new Trend.Point(now.elapsed() - start.elapsed(), now.percent()));
            message = "Elapsed " + duration(now.elapsed() - start.elapsed()) + ". Saving every 30 seconds.";
            if (now.elapsed() - lastSaved >= 30_000 && append(now, "Sample")) {
                lastSaved = now.elapsed();
                saved = "Last saved " + now.time().format(DateTimeFormatter.ofPattern("h:mm:ss a"));
            }
        }
        if (active) handler.postDelayed(tick, 5000);
    }

    private void end(String reason) {
        if (pending == null) pending = reason;
        if (!append(lastUnplugged, pending)) return;
        message = "Test ended (" + pending + ").\n" + duration(lastUnplugged.elapsed() - start.elapsed())
                + " unplugged, " + lastUnplugged.percent() + "% at last reading.";
        saved = "Saved " + log.getName();
        active = false;
        handler.removeCallbacks(tick);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private boolean append(Battery.Reading reading, String event) {
        try (RandomAccessFile output = new RandomAccessFile(log, "rw")) {
            long previousSize = output.length();
            output.seek(previousSize);
            try {
                output.write(row(reading, start, event).getBytes(StandardCharsets.UTF_8));
            } catch (IOException error) {
                output.setLength(previousSize);
                throw error;
            }
            return true;
        } catch (IOException error) {
            saved = "Save failed. Retrying. " + error.getLocalizedMessage();
            return false;
        }
    }

    static File logFolder(android.content.Context context) {
        return new File(context.getFilesDir(), "logs");
    }

    private static String row(Battery.Reading reading, Battery.Reading start, String event) {
        return String.format(Locale.ROOT, "%s,%.1f,%d,%s\r\n",
                reading.time().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                (reading.elapsed() - start.elapsed()) / 1000.0, reading.percent(), event);
    }

    private static String duration(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (active) end("App closed");
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        if (active) {
            end("Monitoring interrupted");
            active = false;
        }
        super.onDestroy();
    }
}

