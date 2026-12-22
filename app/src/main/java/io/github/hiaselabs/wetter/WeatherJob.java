package io.github.hiaselabs.wetter;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Holt stündlich neues Wetter, sobald Netz da ist. Läuft nur, solange ein Widget liegt. */
public final class WeatherJob extends JobService {
    private static final int HOURLY = 1, ONCE = 2;

    static void schedule(Context ctx) {
        JobScheduler s = ctx.getSystemService(JobScheduler.class);
        if (s.getPendingJob(HOURLY) == null) s.schedule(job(ctx, HOURLY).setPeriodic(60 * 60_000L).build());
    }

    static void now(Context ctx) {
        ctx.getSystemService(JobScheduler.class).schedule(job(ctx, ONCE).build());
    }

    static void cancel(Context ctx) {
        ctx.getSystemService(JobScheduler.class).cancelAll();
    }

    private static JobInfo.Builder job(Context ctx, int id) {
        return new JobInfo.Builder(id, new ComponentName(ctx, WeatherJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            String error = Weather.refresh(this);
            Widgets.updateAll(this);
            jobFinished(p, error != null && Config.load(this).hasPlace && p.getJobId() == ONCE);
        }, "weather").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return true;
    }
}
