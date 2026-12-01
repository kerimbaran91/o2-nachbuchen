package de.kerim.o2nachbuchen;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Regelmäßige Notfall-Prüfung: Kommt keine O2-SMS, aber der Zähler zeigt weniger als 0,3 GB Rest,
 * wird trotzdem nachgebucht. Je weniger übrig ist, desto öfter wird geprüft.
 */
public final class Checker {

    static final int JOB_ID = 4242;
    static final int ALARM_RC = 9100;

    private Checker() {}

    /** Prüfen und ggf. buchen. Läuft schnell, darf im Empfänger aufgerufen werden. */
    public static synchronized void check(Context ctx, String why) {
        Context c = ctx.getApplicationContext();
        try {
            Store.setLastCheck(c);
            if (!Store.isEnabled(c)) return;
            Plan.State s = Volume.state(c);
            Plan.Decision d = Plan.emergency(s);
            if (d.book) {
                Booker.book(c, -1, true, d.reason);
            }
        } catch (Exception e) {
            Store.log(c, "ERR", "Prüfung fehlgeschlagen: " + e.getMessage());
        } finally {
            schedule(c);
        }
    }

    /** Nächste Prüfung planen (Wecker) und den 15-Minuten-Job als Absicherung sicherstellen. */
    public static void schedule(Context ctx) {
        Context c = ctx.getApplicationContext();
        ensureJob(c);
        try {
            Plan.State s = Volume.state(c);
            if (!s.hasCounter() || !Store.isEnabled(c)) return;   // dann reicht der 15-Minuten-Job
            double r = s.remaining();
            long delay;
            if (r < 1.0 * Plan.GB) delay = 60_000L;               // < 1 GB: jede Minute
            else if (r < 3.0 * Plan.GB) delay = 3 * 60_000L;      // < 3 GB: alle 3 Minuten
            else return;                                          // sonst: 15-Minuten-Job genügt

            Intent i = new Intent(c, CheckReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, ALARM_RC, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            AlarmManager am = c.getSystemService(AlarmManager.class);
            if (am != null) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delay, pi);
            }
        } catch (Exception ignored) { }
    }

    static void ensureJob(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js == null) return;
            if (js.getPendingJob(JOB_ID) != null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, CheckJob.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Exception ignored) { }
    }
}
