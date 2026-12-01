package de.kerim.o2nachbuchen;

import java.util.Locale;

/**
 * Die Entscheidungsregeln – reines Java, ohne Android (damit sie getestet werden können).
 *
 *  80-%-SMS   -> nur buchen, wenn laut Zähler weniger als 1 GB übrig ist
 *  100-%-SMS  -> immer buchen
 *  Notfall    -> ohne SMS buchen, wenn laut Zähler weniger als 0,3 GB übrig ist
 */
public final class Plan {

    public static final double GB = 1_000_000_000d;
    public static final double LIMIT_80 = 1.0 * GB;          // Rest-Grenze bei 80-%-SMS
    public static final double LIMIT_EMERGENCY = 0.3 * GB;   // Rest-Grenze für den Notfall
    public static final double RETRY_EXTRA = 0.15 * GB;      // nach Ablehnung: erst nach weiteren 150 MB
    public static final float MIN_FACTOR = 0.7f, MAX_FACTOR = 1.3f;

    private Plan() {}

    /** Zustand für eine Entscheidung. usedAndroid < 0 = Zähler nicht verfügbar. */
    public static final class State {
        public final int inclGb, booked;
        public final long usedAndroid;
        public final float factor;
        public final long failUsage;

        public State(int inclGb, int booked, long usedAndroid, float factor, long failUsage) {
            this.inclGb = inclGb; this.booked = booked; this.usedAndroid = usedAndroid;
            this.factor = factor; this.failUsage = failUsage;
        }

        public boolean hasCounter() { return usedAndroid >= 0; }
        public double allowance() { return (inclGb + (double) booked) * GB; }
        public double usedO2() { return usedAndroid * (double) factor; }
        public double remaining() { return allowance() - usedO2(); }
    }

    public static final class Decision {
        public final boolean book;
        public final String reason;
        Decision(boolean book, String reason) { this.book = book; this.reason = reason; }
    }

    /** O2 meldet 80 %. */
    public static Decision on80(State s) {
        if (!s.hasCounter()) {
            // Ohne Zähler: erste 80-%-SMS im Zeitraum ist zu früh (10 GB Rest), später passt es.
            if (s.booked == 0) return new Decision(false,
                    "80-%-SMS, aber noch keine Nachbuchung im Zeitraum – zu früh (kein Zähler-Zugriff)");
            return new Decision(true, "80-%-SMS (ohne Zähler)");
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
        double r = s.remaining();
        if (r >= LIMIT_EMERGENCY) return new Decision(false, "Rest " + gb(r));
        if (s.failUsage >= 0 && s.usedAndroid < s.failUsage + RETRY_EXTRA) {
            return new Decision(false, "O2 hat zuletzt abgelehnt – warte auf weitere 150 MB");
        }
        return new Decision(true, "Notfall: keine O2-SMS, laut Zähler nur noch " + gb(r) + " übrig");
    }

    /**
     * Neuer Umrechnungswert aus einem bekannten O2-Wert.
     * @return Faktor oder -1, wenn der Wert unplausibel ist.
     */
    public static float calibrate(double o2Bytes, long usedAndroid) {
        if (usedAndroid < 2 * GB || o2Bytes <= 0) return -1;
        float f = (float) (o2Bytes / usedAndroid);
        if (f < MIN_FACTOR || f > MAX_FACTOR) return -1;
        return f;
    }

    public static String gb(double bytes) {
        return String.format(Locale.GERMANY, "%.2f GB", bytes / GB);
    }
}
