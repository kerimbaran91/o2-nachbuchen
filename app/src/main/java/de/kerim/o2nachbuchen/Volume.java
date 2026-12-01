package de.kerim.o2nachbuchen;

import android.app.AppOpsManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Process;

/** Liest den Android-Zähler für mobile Daten und baut daraus den aktuellen Stand. */
public final class Volume {

    private Volume() {}

    /** Hat die App „Nutzungsdatenzugriff“? */
    @SuppressWarnings("deprecation")
    public static boolean hasAccess(Context c) {
        try {
            AppOpsManager ops = c.getSystemService(AppOpsManager.class);
            if (ops == null) return false;
            int mode;
            if (Build.VERSION.SDK_INT >= 29) {
                mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(), c.getPackageName());
            } else {
                mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(), c.getPackageName());
            }
            if (mode == AppOpsManager.MODE_DEFAULT) {
                return c.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Mobile Daten (Bytes, Empfang + Senden) im Zeitraum. -1 = nicht verfügbar. */
    @SuppressWarnings("deprecation")
    public static long mobileBytes(Context c, long start, long end) {
        if (!hasAccess(c)) return -1;
        try {
            NetworkStatsManager nsm = c.getSystemService(NetworkStatsManager.class);
            if (nsm == null) return -1;
            NetworkStats.Bucket b = nsm.querySummaryForDevice(
                    ConnectivityManager.TYPE_MOBILE, null, start, end);
            if (b == null) return -1;
            return b.getRxBytes() + b.getTxBytes();
        } catch (Exception e) {
            return -1;
        }
    }

    /** Aktueller Stand für die Entscheidungsregeln. */
    public static Plan.State state(Context c) {
        Cycle cy = Store.cycle(c);
        long used = mobileBytes(c, cy.start, System.currentTimeMillis() + 60_000L);
        return new Plan.State(Store.inclGb(c), Store.bookedThisCycle(c), used,
                Store.factor(c), Store.failUsage(c));
    }

    /**
     * Abgleich mit einem bekannten O2-Wert (in Bytes).
     * @return true, wenn der Abgleich übernommen wurde.
     */
    public static boolean calibrate(Context c, double o2Bytes, String source) {
        Cycle cy = Store.cycle(c);
        long used = mobileBytes(c, cy.start, System.currentTimeMillis() + 60_000L);
        float f = Plan.calibrate(o2Bytes, used);
        if (f < 0) {
            Store.log(c, "WARN", "Abgleich (" + source + ") nicht übernommen – Werte unplausibel (O2 "
                    + Plan.gb(o2Bytes) + ", Handy " + (used < 0 ? "?" : Plan.gb(used)) + ")");
            return false;
        }
        String info = source + ": O2 " + Plan.gb(o2Bytes) + " = Handy " + Plan.gb(used);
        Store.setFactor(c, f, info);
        Store.log(c, "OK", "Abgleich mit O2 (" + source + "): Handy " + Plan.gb(used) + " → O2 "
                + Plan.gb(o2Bytes) + String.format(java.util.Locale.GERMANY, " (Faktor %.3f)", f));
        return true;
    }
}
