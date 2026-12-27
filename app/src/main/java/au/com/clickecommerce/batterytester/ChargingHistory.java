package au.com.clickecommerce.batterytester;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class ChargingHistory {
    private final SharedPreferences preferences;

    ChargingHistory(Context context) {
        preferences = context.getSharedPreferences("charging_history_v1", Context.MODE_PRIVATE);
    }

    ChargingDiagnostics restore() {
        ChargingDiagnostics diagnostics = new ChargingDiagnostics();
        try {
            JSONObject saved = new JSONObject(preferences.getString("history", "{}"));
            diagnostics.disconnectedAt = saved.optLong("disconnectedAt", -1);
            JSONArray completed = saved.optJSONArray("completed");
            for (int i = 0; completed != null && i < completed.length(); i++) {
                diagnostics.completed.add(decode(completed.getJSONObject(i)));
            }
            if (saved.has("active")) {
                diagnostics.active = decode(saved.getJSONObject("active"));
                diagnostics.active.segment++;
            }
        } catch (JSONException | IllegalArgumentException error) {
            Log.w("ChargingHistory", "Could not restore charging history", error);
        }
        return diagnostics;
    }

    void save(ChargingDiagnostics diagnostics) {
        try {
            JSONArray completed = new JSONArray();
            for (ChargingSession session : diagnostics.completed) completed.put(encode(session));
            JSONObject saved = new JSONObject().put("completed", completed)
                    .put("disconnectedAt", diagnostics.disconnectedAt);
            if (diagnostics.active != null) saved.put("active", encode(diagnostics.active));
            preferences.edit().putString("history", saved.toString()).apply();
        } catch (JSONException error) {
            Log.w("ChargingHistory", "Could not save charging history", error);
        }
    }

    static JSONObject encode(ChargingSession session) throws JSONException {
        JSONArray graph = new JSONArray();
        for (ChargingSession.Point point : session.graph) {
            graph.put(new JSONArray().put(point.time()).put(finite(point.watts()))
                    .put(finite(point.rolling())).put(point.segment()));
        }
        return new JSONObject().put("source", session.source.name())
                .put("start", session.startTime).put("startPercent", session.startPercent)
                .put("end", session.endTime).put("endPercent", session.endPercent)
                .put("elapsed", session.lastElapsed).put("chargingMs", session.chargingMillis)
                .put("powerMs", session.powerMillis).put("wattMs", session.wattMillis)
                .put("tempMs", session.temperatureMillis).put("tempSum", session.temperatureSum)
                .put("minimumTemp", finite(session.minTemp)).put("maximumTemp", finite(session.maxTemp))
                .put("initial", finite(session.initial)).put("current", finite(session.current))
                .put("peak", finite(session.peak)).put("peakRolling", session.peakRolling)
                .put("highest", session.highest == null ? JSONObject.NULL : session.highest.name())
                .put("segment", session.segment).put("graphInterval", session.graphInterval).put("graph", graph);
    }

    static ChargingSession decode(JSONObject saved) throws JSONException {
        ChargingSession session = new ChargingSession(ChargingDiagnostics.Source.valueOf(saved.getString("source")),
                saved.getLong("start"), saved.getInt("startPercent"));
        session.endTime = saved.getLong("end");
        session.endPercent = saved.getInt("endPercent");
        session.lastElapsed = saved.getLong("elapsed");
        session.chargingMillis = saved.getLong("chargingMs");
        session.powerMillis = saved.getLong("powerMs");
        session.wattMillis = saved.getDouble("wattMs");
        session.temperatureMillis = saved.getLong("tempMs");
        session.temperatureSum = saved.getDouble("tempSum");
        session.minTemp = saved.optDouble("minimumTemp");
        session.maxTemp = saved.optDouble("maximumTemp");
        session.initial = saved.optDouble("initial");
        session.current = saved.optDouble("current");
        session.peak = saved.optDouble("peak");
        session.peakRolling = saved.getDouble("peakRolling");
        if (!saved.isNull("highest")) session.highest = ChargingDiagnostics.Speed.valueOf(saved.getString("highest"));
        session.segment = saved.getInt("segment");
        session.graphInterval = saved.getLong("graphInterval");
        JSONArray graph = saved.getJSONArray("graph");
        for (int i = 0; i < graph.length(); i++) {
            JSONArray point = graph.getJSONArray(i);
            session.graph.add(new ChargingSession.Point(point.getLong(0), point.optDouble(1),
                    point.optDouble(2), point.getInt(3)));
        }
        return session;
    }

    private static Object finite(double value) {
        return Double.isFinite(value) ? value : JSONObject.NULL;
    }
}
