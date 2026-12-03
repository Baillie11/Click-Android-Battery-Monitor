package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.SystemClock;
import java.time.ZonedDateTime;

final class Battery {
    enum Mode {
        MISSING("Battery unavailable"), UNPLUGGED("Unplugged"), CHARGING("Charging"),
        FULL("Fully charged"), PAUSED("Plugged in, charging paused");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    record Reading(Mode mode, int percent, long elapsed, ZonedDateTime time, double sourceWatts, double batteryWatts) {}

    static Reading read(Context context) {
        Intent status = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = status == null ? -1 : status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        long elapsed = SystemClock.elapsedRealtime();
        ZonedDateTime time = ZonedDateTime.now();
        if (scale <= 0 || level < 0 || level > scale
                || !status.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
            return new Reading(Mode.MISSING, 0, elapsed, time, Double.NaN, Double.NaN);
        }
        int percent = Math.round(100f * level / scale);
        int plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
        int charging = status.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        Mode mode;
        if (plugged < 0) mode = Mode.MISSING;
        else if (plugged == 0) mode = Mode.UNPLUGGED;
        else if (percent == 100 || charging == BatteryManager.BATTERY_STATUS_FULL) mode = Mode.FULL;
        else if (charging == BatteryManager.BATTERY_STATUS_CHARGING) mode = Mode.CHARGING;
        else mode = Mode.PAUSED;
        double sourceWatts = Double.NaN;
        double batteryWatts = Double.NaN;
        if (plugged > 0) {
            // Some devices include charger limits in the battery broadcast.
            int maxCurrent = status.getIntExtra("max_charging_current", -1);
            int maxVoltage = status.getIntExtra("max_charging_voltage", -1);
            if (maxCurrent > 0 && maxVoltage > 0) {
                sourceWatts = maxCurrent * (double) maxVoltage / 1e12;
            }
            BatteryManager manager = context.getSystemService(BatteryManager.class);
            int batteryVoltage = status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
            if (manager != null && batteryVoltage > 0 && mode == Mode.CHARGING) {
                long current = manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (current > 0 && current <= Integer.MAX_VALUE) {
                    batteryWatts = current * (double) batteryVoltage / 1e9;
                }
            }
        }
        return new Reading(mode, percent, elapsed, time, sourceWatts, batteryWatts);
    }
}
