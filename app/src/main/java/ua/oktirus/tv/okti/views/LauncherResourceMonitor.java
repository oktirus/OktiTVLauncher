package ua.oktirus.tv.okti.views;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Process;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Samples launcher CPU usage and device memory and storage while Home is active. */
public final class LauncherResourceMonitor {
    private static final long MIB = 1024L * 1024L;
    private static final long GIB = 1024L * MIB;
    private final TextView label;
    private final Handler mainHandler;
    private final ActivityManager activityManager;
    private final String storagePath;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> sampling;
    private int generation;
    private volatile boolean disposed;

    public LauncherResourceMonitor(TextView label, Handler mainHandler) {
        this.label = label;
        this.mainHandler = mainHandler;
        Context context = label.getContext().getApplicationContext();
        activityManager = context.getSystemService(ActivityManager.class);
        storagePath = context.getFilesDir().getAbsolutePath();
    }

    public void setActive(boolean active) {
        if (disposed && active) return;
        if (active == (sampling != null)) return;
        int sampleGeneration = ++generation;
        if (!active) {
            sampling.cancel(false);
            sampling = null;
            label.setVisibility(View.GONE);
            return;
        }
        label.setText("CPU … · RAM … · Диск вільно …");
        label.setVisibility(View.VISIBLE);
        sampling = worker.scheduleWithFixedDelay(new Runnable() {
            private long previousTime = SystemClock.elapsedRealtime();
            private long previousCpu = Process.getElapsedCpuTime();
            private final ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();

            @Override public void run() {
                if (disposed) return;
                long wall = SystemClock.elapsedRealtime();
                long cpu = Process.getElapsedCpuTime();
                int cores = Runtime.getRuntime().availableProcessors();
                long interval = wall - previousTime;
                String cpuText = interval > 0 ? String.format(Locale.ROOT, "%.1f%%",
                        100.0 * Math.max(0L, cpu - previousCpu) / interval / cores) : "…";
                previousTime = wall;
                previousCpu = cpu;
                if (activityManager != null) activityManager.getMemoryInfo(memory);
                String ramText = formatMemory(memory.totalMem, memory.availMem);
                String diskText = availableStorage();
                String text = "CPU " + cpuText + " · RAM " + ramText + " · Диск вільно " + diskText;
                mainHandler.post(() -> {
                    if (!disposed && sampleGeneration == generation) label.setText(text);
                });
            }
        }, 1, 3, TimeUnit.SECONDS);
    }

    private static String formatMemory(long total, long available) {
        if (total <= 0L) return "…";
        long used = total - Math.max(0L, Math.min(total, available));
        if (total < GIB) return Math.round((double) used / MIB) + "/" + Math.round((double) total / MIB) + " МіБ";
        return String.format(Locale.ROOT, "%.1f/%.1f ГіБ", (double) used / GIB, (double) total / GIB);
    }

    private String availableStorage() {
        try {
            long bytes = new StatFs(storagePath).getAvailableBytes();
            return bytes >= GIB ? String.format(Locale.ROOT, "%.1f ГіБ", (double) bytes / GIB)
                    : Math.round((double) bytes / MIB) + " МіБ";
        } catch (IllegalArgumentException unavailable) {
            return "…";
        }
    }

    public void close() {
        disposed = true;
        setActive(false);
        worker.shutdownNow();
    }
}
