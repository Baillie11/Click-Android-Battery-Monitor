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

    record Reading(Mode mode, int percent, long elapsed, ZonedDateTime time, double sourceWatts,
                   double batteryWatts, ChargingDiagnostics.Source source, ChargingDiagnostics.State state,
                   double temperature) {
        ChargingDiagnostics.Sample sample() {
            return new ChargingDiagnostics.Sample(elapsed, time.toInstant().toEpochMilli(),
                    mode == Mode.MISSING ? -1 : percent, source, state, batteryWatts, temperature);
        }
    }

    static Reading read(Context context) {
        Intent status = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = status == null ? -1 : status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        long elapsed = SystemClock.elapsedRealtime();
        ZonedDateTime time = ZonedDateTime.now();
        if (scale <= 0 || level < 0 || level > scale
                || !status.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
            return new Reading(Mode.MISSING, 0, elapsed, time, Double.NaN, Double.NaN,
                    null, ChargingDiagnostics.State.UNKNOWN, Double.NaN);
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
            if (maxCurrent > 0 && maxCurrent <= 30_000_000 && maxVoltage >= 2_000_000
                    && maxVoltage <= 60_000_000) {
                sourceWatts = maxCurrent * (double) maxVoltage / 1e12;
            }
        }
        BatteryManager manager = context.getSystemService(BatteryManager.class);
        int batteryVoltage = status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
        if (manager != null) {
            long current = manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            batteryWatts = ChargingDiagnostics.batteryWatts(current, batteryVoltage);
        }
        ChargingDiagnostics.State state = switch (charging) {
            case BatteryManager.BATTERY_STATUS_CHARGING -> ChargingDiagnostics.State.CHARGING;
            case BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargingDiagnostics.State.DISCHARGING;
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargingDiagnostics.State.NOT_CHARGING;
            case BatteryManager.BATTERY_STATUS_FULL -> ChargingDiagnostics.State.FULL;
            default -> ChargingDiagnostics.State.UNKNOWN;
        };
        return new Reading(mode, percent, elapsed, time, sourceWatts, batteryWatts, connection(plugged), state,
                ChargingDiagnostics.temperature(status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE)));
    }

    private static ChargingDiagnostics.Source connection(int plugged) {
        return switch (plugged) {
            case 0 -> ChargingDiagnostics.Source.NONE;
            case BatteryManager.BATTERY_PLUGGED_AC -> ChargingDiagnostics.Source.WIRED;
            case BatteryManager.BATTERY_PLUGGED_USB -> ChargingDiagnostics.Source.USB;
            case BatteryManager.BATTERY_PLUGGED_WIRELESS -> ChargingDiagnostics.Source.WIRELESS;
            case BatteryManager.BATTERY_PLUGGED_DOCK -> ChargingDiagnostics.Source.DOCK;
            default -> plugged < 0 ? null : ChargingDiagnostics.Source.UNKNOWN;
        };
    }
}
