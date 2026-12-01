package de.kerim.o2nachbuchen;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Einstellungen, Zähler und Protokoll (alles lokal auf dem Handy). */
public final class Store {

    public static final String PREFS = "o2nachbuchen";

    static final String K_ENABLED = "enabled";
    static final String K_LAST_AUTO = "last_auto_ms";
    static final String K_LAST_ANY = "last_any_ms";
    static final String K_LAST_SUB = "last_sub_id";
    static final String K_DAY = "day_key";
    static final String K_DAY_COUNT = "day_count";
    static final String K_LAST_OK = "last_ok_ms";
    static final String K_LOG = "log";

    // ab v1.3: Abrechnungszeitraum statt Kalendermonat
    static final String K_CYCLE = "cycle_key";
    static final String K_CYCLE_COUNT = "cycle_count";
    static final String K_INCL = "incl_gb";
    static final String K_CYCLE_DAY = "cycle_day";
    static final String K_FAIL_USAGE = "fail_usage";
    static final String K_FAIL_CYCLE = "fail_cycle";
    static final String K_LAST_CHECK = "last_check_ms";

    private static final int MAX_LOG = 100;

    public static final class Entry {
        public final long time;
        public final String type;   // OK, INFO, WARN, ERR
        public final String text;
        Entry(long time, String type, String text) {
            this.time = time; this.type = type; this.text = text;
        }
    }

    private Store() {}

    static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ Grundeinstellungen

    public static boolean isEnabled(Context c) { return p(c).getBoolean(K_ENABLED, true); }
    public static void setEnabled(Context c, boolean on) { p(c).edit().putBoolean(K_ENABLED, on).apply(); }

    public static long lastAuto(Context c) { return p(c).getLong(K_LAST_AUTO, 0); }
    public static long lastAny(Context c) { return p(c).getLong(K_LAST_ANY, 0); }
    public static long lastOk(Context c) { return p(c).getLong(K_LAST_OK, 0); }

    public static int lastSubId(Context c) { return p(c).getInt(K_LAST_SUB, -1); }
    public static void setLastSubId(Context c, int sub) {
        if (sub >= 0) p(c).edit().putInt(K_LAST_SUB, sub).apply();
    }

    /** Inklusiv-Volumen in GB (Standard 50). */
    public static int inclGb(Context c) { return p(c).getInt(K_INCL, 50); }
    public static void setInclGb(Context c, int gb) { p(c).edit().putInt(K_INCL, gb).commit(); }

    /** Stichtag des Abrechnungszeitraums (Standard 17.). */
    public static int cycleDay(Context c) { return p(c).getInt(K_CYCLE_DAY, 17); }
    public static void setCycleDay(Context c, int d) { p(c).edit().putInt(K_CYCLE_DAY, d).commit(); }

    public static Cycle cycle(Context c) { return Cycle.of(System.currentTimeMillis(), cycleDay(c)); }

    // ------------------------------------------------------------ Tagesgrenze

    static String dayKey(long t) { return new SimpleDateFormat("yyyyMMdd", Locale.GERMANY).format(new Date(t)); }

    /** Anzahl Sendeversuche heute (für die Tagesgrenze). */
    public static synchronized int attemptsToday(Context c) {
        SharedPreferences sp = p(c);
        String today = dayKey(System.currentTimeMillis());
        if (!today.equals(sp.getString(K_DAY, ""))) return 0;
        return sp.getInt(K_DAY_COUNT, 0);
    }

    /** Merkt sich einen Sendeversuch (vor dem Senden aufgerufen). */
    public static synchronized void markAttempt(Context c, boolean auto) {
        SharedPreferences sp = p(c);
        long now = System.currentTimeMillis();
        String today = dayKey(now);
        int day = today.equals(sp.getString(K_DAY, "")) ? sp.getInt(K_DAY_COUNT, 0) : 0;
        SharedPreferences.Editor e = sp.edit()
                .putString(K_DAY, today)
                .putInt(K_DAY_COUNT, day + 1)
                .putLong(K_LAST_ANY, now);
        if (auto) e.putLong(K_LAST_AUTO, now);
        e.commit();
    }

    // ------------------------------------------------------------ Nachbuchungen im Zeitraum

    /** Erfolgreich verschickte WEITER-SMS im aktuellen Abrechnungszeitraum zählen. */
    public static synchronized void markSent(Context c) {
        SharedPreferences sp = p(c);
        String k = cycle(c).key();
        int n = k.equals(sp.getString(K_CYCLE, "")) ? sp.getInt(K_CYCLE_COUNT, 0) : 0;
        sp.edit().putString(K_CYCLE, k).putInt(K_CYCLE_COUNT, n + 1)
                .putLong(K_LAST_OK, System.currentTimeMillis()).commit();
    }

    /** O2 hat eine Buchung abgelehnt -> wieder abziehen. */
    public static synchronized void undoSent(Context c) {
        SharedPreferences sp = p(c);
        String k = cycle(c).key();
        int n = k.equals(sp.getString(K_CYCLE, "")) ? sp.getInt(K_CYCLE_COUNT, 0) : 0;
        if (n > 0) sp.edit().putString(K_CYCLE, k).putInt(K_CYCLE_COUNT, n - 1).commit();
    }

    /** Anzahl Nachbuchungen (je 1 GB) im aktuellen Abrechnungszeitraum. */
    public static synchronized int bookedThisCycle(Context c) {
        SharedPreferences sp = p(c);
        if (!cycle(c).key().equals(sp.getString(K_CYCLE, ""))) return 0;
        return sp.getInt(K_CYCLE_COUNT, 0);
    }

    // ------------------------------------------------------------ Startwert (Abgleich mit O2)

    static final String K_BASE_CYCLE = "base_cycle";
    static final String K_BASE_ANDROID = "base_android";
    static final String K_BASE_O2 = "base_o2";
    static final String K_BASE_INFO = "base_info";
    static final String K_TRACK_FROM = "track_from_ms";

    /** Handy-Zähler (Rohwert, Bytes) beim letzten Abgleich – -1, wenn im aktuellen Zeitraum keiner da ist. */
    public static long baseAndroid(Context c) {
        SharedPreferences sp = p(c);
        if (!cycle(c).key().equals(sp.getString(K_BASE_CYCLE, ""))) return -1;
        return sp.getLong(K_BASE_ANDROID, -1);
    }
    /** O2-Verbrauch (Bytes) beim letzten Abgleich. */
    public static long baseO2(Context c) { return p(c).getLong(K_BASE_O2, 0); }
    public static String baseInfo(Context c) {
        return baseAndroid(c) >= 0 ? p(c).getString(K_BASE_INFO, "") : "";
    }
    public static void setBase(Context c, long android, long o2, String info) {
        p(c).edit().putString(K_BASE_CYCLE, cycle(c).key()).putLong(K_BASE_ANDROID, android)
                .putLong(K_BASE_O2, o2).putString(K_BASE_INFO, info).commit();
    }

    /** Ab wann die App den Zähler selbst beobachtet (erster Start von v1.4). */
    public static long trackFrom(Context c) {
        SharedPreferences sp = p(c);
        long t = sp.getLong(K_TRACK_FROM, 0);
        if (t == 0) {
            t = System.currentTimeMillis();
            sp.edit().putLong(K_TRACK_FROM, t).commit();
        }
        return t;
    }

    /** Android-Verbrauch (Bytes), bei dem O2 zuletzt abgelehnt hat – nur im aktuellen Zeitraum gültig. */
    public static long failUsage(Context c) {
        SharedPreferences sp = p(c);
        if (!cycle(c).key().equals(sp.getString(K_FAIL_CYCLE, ""))) return -1;
        return sp.getLong(K_FAIL_USAGE, -1);
    }
    public static void setFailUsage(Context c, long bytes) {
        p(c).edit().putLong(K_FAIL_USAGE, bytes).putString(K_FAIL_CYCLE, cycle(c).key()).commit();
    }

    public static long lastCheck(Context c) { return p(c).getLong(K_LAST_CHECK, 0); }
    public static void setLastCheck(Context c) { p(c).edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).apply(); }

    // ------------------------------------------------------------ Protokoll

    public static synchronized void log(Context c, String type, String text) {
        try {
            SharedPreferences sp = p(c);
            JSONArray old = new JSONArray(sp.getString(K_LOG, "[]"));
            JSONArray neu = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("y", type);
            o.put("x", text);
            neu.put(o);
            for (int i = 0; i < old.length() && neu.length() < MAX_LOG; i++) neu.put(old.get(i));
            sp.edit().putString(K_LOG, neu.toString()).commit();
        } catch (Exception ignored) {
            // Protokoll darf die eigentliche Funktion nie stören
        }
    }

    public static synchronized List<Entry> readLog(Context c) {
        List<Entry> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString(K_LOG, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                list.add(new Entry(o.optLong("t"), o.optString("y"), o.optString("x")));
            }
        } catch (Exception ignored) { }
        return list;
    }

    public static synchronized void clearLog(Context c) {
        p(c).edit().putString(K_LOG, "[]").apply();
    }
}
