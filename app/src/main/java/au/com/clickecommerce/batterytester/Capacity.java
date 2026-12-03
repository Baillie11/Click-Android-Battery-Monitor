package au.com.clickecommerce.batterytester;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZonedDateTime;

record Capacity(double design, double full, String unit, String source, ZonedDateTime date) {
    static Capacity read(Context context) {
        File[] supplies = new File("/sys/class/power_supply").listFiles();
        if (supplies != null) {
            for (File supply : supplies) {
                try {
                    if (!readText(supply, "type").equals("Battery")) continue;
                    Capacity energy = readPair(supply, "energy", "Wh");
                    if (energy != null) return energy;
                    Capacity charge = readPair(supply, "charge", "mAh");
                    if (charge != null) return charge;
                } catch (IOException | SecurityException ignored) {
                    // Access to power-supply properties varies by device.
                }
            }
        }
        var prefs = context.getSharedPreferences("capacity", Context.MODE_PRIVATE);
        double design = prefs.getFloat("design", 0);
        double full = prefs.getFloat("full", 0);
        String date = prefs.getString("date", null);
        return valid(design) && valid(full) && date != null
                ? new Capacity(design, full, "mAh", "User-entered capacities", ZonedDateTime.parse(date)) : null;
    }

    private static Capacity readPair(File supply, String kind, String unit) {
        try {
            double divisor = unit.equals("Wh") ? 1_000_000.0 : 1000.0;
            double design = Long.parseLong(readText(supply, kind + "_full_design")) / divisor;
            double full = Long.parseLong(readText(supply, kind + "_full")) / divisor;
            return valid(design) && valid(full)
                    ? new Capacity(design, full, unit, "Device-reported capacities", ZonedDateTime.now()) : null;
        } catch (IOException | NumberFormatException | SecurityException ignored) {
            return null;
        }
    }

    private static String readText(File folder, String name) throws IOException {
        // Some sysfs nodes report a nominal size larger than their textual content.
        try (var input = Files.newInputStream(new File(folder, name).toPath())) {
            byte[] bytes = new byte[128];
            int count = input.read(bytes);
            return count > 0 ? new String(bytes, 0, count, StandardCharsets.US_ASCII).trim() : "";
        }
    }

    static boolean valid(double value) {
        return Double.isFinite(value) && value > 0 && value <= 1_000_000;
    }

    double percent() {
        return 100 * full / design;
    }
}
