package de.kerim.o2nachbuchen;

import java.util.Locale;

/**
 * Die Entscheidungsregeln – reines Java, ohne Android (damit sie getestet werden können).
 *
 *  80-%-SMS   -> nur buchen, wenn laut Zähler weniger als 1 GB übrig ist
 *  100-%-SMS  -> immer buchen
 *  Notfall    -> ohne SMS buchen, wenn laut Zähler weniger als 0,3 GB übrig ist
 *
 * Gerechnet wird in O2-Gigabyte (1 GB = 1024 MB = 1.073.741.824 Byte).
 * Der Verbrauch ergibt sich aus einem Startwert (O2-Wert zu einem Zeitpunkt) plus dem,
 * was der Handy-Zähler seitdem dazugezählt hat. So stören alte SIM-Daten im Zähler nicht.
 */
public final class Plan {

    public static final double GB = 1024d * 1024d * 1024d;   // O2-Gigabyte
    public static final double LIMIT_80 = 1.0 * GB;           // Rest-Grenze bei 80-%-SMS
    public static final double LIMIT_EMERGENCY = 0.3 * GB;    // Rest-Grenze für den Notfall
    public static final double RETRY_EXTRA = 0.15 * GB;       // nach Ablehnung: erst nach weiteren 150 MB

    private Plan() {}

    /** Zustand für eine Entscheidung. */
    public static final class State {
        public final int inclGb, booked;
        public final long usedAndroid;   // Rohwert Handy-Zähler seit Zeitraumbeginn, -1 = nicht verfügbar
        public final long baseAndroid;   // Handy-Zähler beim Startwert, -1 = kein Startwert
        public final long baseO2;        // O2-Verbrauch beim Startwert
        public final boolean trusted;    // App hat den Zähler seit Zeitraumbeginn selbst beobachtet
        public final long failUsage;     // Handy-Zähler bei der letzten O2-Ablehnung, -1 = keine

        public State(int inclGb, int booked, long usedAndroid, long baseAndroid, long baseO2,
                     boolean trusted, long failUsage) {
            this.inclGb = inclGb; this.booked = booked; this.usedAndroid = usedAndroid;
            this.baseAndroid = baseAndroid; this.baseO2 = baseO2; this.trusted = trusted;
            this.failUsage = failUsage;
        }

        public boolean hasCounter() { return usedAndroid >= 0; }
        public boolean hasBase() { return baseAndroid >= 0; }
        /** Darf dem Zähler vertraut werden? (Startwert vorhanden oder Zeitraum komplett beobachtet) */
        public boolean reliable() { return hasCounter() && (hasBase() || trusted); }

        public double allowance() { return (inclGb + (double) booked) * GB; }

        /** Verbrauch nach O2-Rechnung (Bytes). */
        public double usedO2() {
            if (!hasCounter()) return 0;
            if (hasBase()) return baseO2 + Math.max(0, usedAndroid - baseAndroid);
            return usedAndroid;
        }

        public double remaining() { return allowance() - usedO2(); }
    }

    public static final class Decision {
        public final boolean book;
        public final String reason;
        Decision(boolean book, String reason) { this.book = book; this.reason = reason; }
    }

    /** O2 meldet 80 %. */
    public static Decision on80(State s) {
        if (!s.reliable()) {
            // Ohne verlässlichen Zähler: erste 80-%-SMS im Zeitraum ist zu früh (10 GB Rest), später passt es.
            if (s.booked == 0) return new Decision(false,
                    "80-%-SMS, aber noch keine Nachbuchung im Zeitraum – zu früh");
            return new Decision(true, "80-%-SMS (Zähler noch ohne Startwert)");
        }
        double r = s.remaining();
        if (r < LIMIT_80) return new Decision(true, "80-%-SMS und laut Zähler nur noch " + gb(r) + " übrig");
        return new Decision(false, "80-%-SMS, aber laut Zähler noch " + gb(r) + " übrig – nicht gebucht");
    }

    /** O2 meldet 100 % – immer buchen. */
    public static Decision on100(State s) {
        return new Decision(true, "O2 meldet: Volumen aufgebraucht");
    }

    /** Regelmäßige Prüfung ohne SMS (Notfall). */
    public static Decision emergency(State s) {
        if (!s.hasCounter()) return new Decision(false, "kein Zähler-Zugriff");
        if (!s.reliable()) return new Decision(false, "noch kein Startwert – Notfall-Prüfung pausiert");
        double r = s.remaining();
        if (r >= LIMIT_EMERGENCY) return new Decision(false, "Rest " + gb(r));
        if (s.failUsage >= 0 && s.usedAndroid < s.failUsage + RETRY_EXTRA) {
            return new Decision(false, "O2 hat zuletzt abgelehnt – warte auf weitere 150 MB");
        }
        return new Decision(true, "Notfall: keine O2-SMS, laut Zähler nur noch " + gb(r) + " übrig");
    }

    /** SMS-Wert nur übernehmen, wenn er höher ist als die eigene (verlässliche) Rechnung. */
    public static boolean keepOwnValue(State s, double smsO2Bytes) {
        return s.reliable() && s.usedO2() >= smsO2Bytes;
    }

    /** Ist ein eingetragener O2-Wert plausibel? */
    public static boolean plausibleO2(double o2Bytes, int inclGb, int booked) {
        return o2Bytes >= 0 && o2Bytes <= (inclGb + booked + 5) * GB;
    }

    /** Anzeige in O2-Gigabyte, z. B. "21,39 GB". */
    public static String gb(double bytes) {
        return String.format(Locale.GERMANY, "%.2f GB", bytes / GB);
    }
}
