package de.kerim.o2nachbuchen;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Absicherung: prüft spätestens alle 15 Minuten (überlebt auch einen Neustart). */
public class CheckJob extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        Checker.check(this, "Job");
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
