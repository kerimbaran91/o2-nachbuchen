package de.kerim.o2nachbuchen;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Abrechnungszeitraum von O2 (z. B. 17. bis 16. des Folgemonats). Reines Java, ohne Android. */
public final class Cycle {

    public final long start;   // inklusive, 00:00 Uhr am Stichtag
    public final long end;     // exklusive, 00:00 Uhr am nächsten Stichtag

    private Cycle(long start, long end) { this.start = start; this.end = end; }

    /** Zeitraum, in dem der Zeitpunkt {@code now} liegt. */
    public static Cycle of(long now, int day) {
        if (day < 1) day = 1;
        if (day > 31) day = 31;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int today = c.get(Calendar.DAY_OF_MONTH);
        int stichtagDiesenMonat = Math.min(day, c.getActualMaximum(Calendar.DAY_OF_MONTH));

        Calendar s = Calendar.getInstance();
        s.setTimeInMillis(now);
        s.set(Calendar.HOUR_OF_DAY, 0);
        s.set(Calendar.MINUTE, 0);
        s.set(Calendar.SECOND, 0);
        s.set(Calendar.MILLISECOND, 0);
        if (today >= stichtagDiesenMonat) {
            s.set(Calendar.DAY_OF_MONTH, stichtagDiesenMonat);
        } else {
            s.set(Calendar.DAY_OF_MONTH, 1);
            s.add(Calendar.MONTH, -1);
            s.set(Calendar.DAY_OF_MONTH, Math.min(day, s.getActualMaximum(Calendar.DAY_OF_MONTH)));
        }

        Calendar e = (Calendar) s.clone();
        e.set(Calendar.DAY_OF_MONTH, 1);
        e.add(Calendar.MONTH, 1);
        e.set(Calendar.DAY_OF_MONTH, Math.min(day, e.getActualMaximum(Calendar.DAY_OF_MONTH)));

        return new Cycle(s.getTimeInMillis(), e.getTimeInMillis());
    }

    /** Eindeutiger Schlüssel des Zeitraums, z. B. "20261117". */
    public String key() {
        return new SimpleDateFormat("yyyyMMdd", Locale.GERMANY).format(new Date(start));
    }

    /** Anzeige, z. B. "17.11. – 16.12.". */
    public String label() {
        SimpleDateFormat f = new SimpleDateFormat("dd.MM.", Locale.GERMANY);
        return f.format(new Date(start)) + " – " + f.format(new Date(end - 1));
    }
}
