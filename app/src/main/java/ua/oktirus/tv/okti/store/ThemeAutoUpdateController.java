package ua.oktirus.tv.okti.store;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Silently checks oktirus/OktiTVThemes in the background and automatically updates
 * installed external themes when a newer compatible pack version is published.
 *
 * All UI state is main-thread confined; active theme reload is deferred until the
 * Home screen is idle so foreground panels, app launches, or the runner are never interrupted.
 */
public final class ThemeAutoUpdateController {
    private static final String TAG = "OktiThemeAutoUpdate";
    private static final String PREFS_NAME = "theme_auto_updates";
    private static final String LAST_CHECK = "last_successful_check";
    static final long CHECK_INTERVAL_MS = 30 * 60 * 1000L;
    static final long RETRY_INTERVAL_MS = 5 * 60 * 1000L;

    public interface Listener {
        void onActiveThemeUpdated(String themeId);
        void onPackUpdated(String themeId);
    }

    private final Activity activity;
    private final Context appContext;
    private final BooleanSupplier canApplyNow;
    private final BooleanSupplier isStoreBusy;
    private final Listener listener;
    private final Supplier<ThemeStoreClient> clients;
    private final LongSupplier wallClockMs;
    private final LongSupplier elapsedClockMs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker;
    private final SharedPreferences state;
    private final Runnable applyPendingTask = this::applyPendingActiveTheme;

    private ThemeStoreClient activeClient;
    private volatile ThemeInstaller.Installation activeInstallation;
    private String pendingActiveThemeId;
    private long lastFailureElapsed = -1L;
    private long generation;
    private boolean busy;
    private volatile boolean closed;

    public ThemeAutoUpdateController(Activity activity,
                                     BooleanSupplier canApplyNow,
                                     BooleanSupplier isStoreBusy,
                                     Listener listener) {
        this(activity, canApplyNow, isStoreBusy, listener,
                ThemeStoreClient::new,
                Executors.newSingleThreadExecutor(),
                System::currentTimeMillis,
                SystemClock::elapsedRealtime);
    }

    ThemeAutoUpdateController(Activity activity,
                              BooleanSupplier canApplyNow,
                              BooleanSupplier isStoreBusy,
                              Listener listener,
                              Supplier<ThemeStoreClient> clients,
                              ExecutorService worker,
                              LongSupplier wallClockMs,
                              LongSupplier elapsedClockMs) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
        this.canApplyNow = canApplyNow;
        this.isStoreBusy = isStoreBusy;
        this.listener = listener;
        this.clients = clients;
        this.worker = worker;
        this.wallClockMs = wallClockMs;
        this.elapsedClockMs = elapsedClockMs;
        this.state = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void checkAutomatically() {
        onHomeAvailable();
        if (closed || busy || isStoreBusy.getAsBoolean()) return;
        long now = wallClockMs.getAsLong();
        long previous = state.getLong(LAST_CHECK, 0L);
        long elapsed = elapsedClockMs.getAsLong();
        boolean retryAllowed = lastFailureElapsed < 0L || elapsed - lastFailureElapsed >= RETRY_INTERVAL_MS;
        boolean intervalElapsed = previous == 0L || now < previous || now - previous >= CHECK_INTERVAL_MS;
        if (!retryAllowed || !intervalElapsed) return;

        final long token = ++generation;
        busy = true;
        final ThemeStoreClient client = clients.get();
        activeClient = client;

        try {
            worker.execute(() -> runBackgroundSync(token, client));
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            busy = false;
            activeClient = null;
        }
    }

    public void onHomeAvailable() {
        if (closed) return;
        if (pendingActiveThemeId == null && ThemeManager.isActivePackChanged()) {
            ActiveTheme current = ActiveTheme.currentOrNull();
            if (current != null && !ThemeManager.BUILTIN_THEME_ID.equals(current.descriptor().id)) {
                pendingActiveThemeId = current.descriptor().id;
            }
        }
        if (pendingActiveThemeId == null) return;
        main.removeCallbacks(applyPendingTask);
        main.post(applyPendingTask);
    }

    public void cancel() {
        main.removeCallbacks(applyPendingTask);
        generation++;
        busy = false;
        ThemeInstaller.Installation inst = activeInstallation;
        activeInstallation = null;
        if (inst != null) inst.cancel();
        ThemeStoreClient client = activeClient;
        activeClient = null;
        if (client != null) client.cancel();
    }

    public void close() {
        closed = true;
        pendingActiveThemeId = null;
        cancel();
        worker.shutdownNow();
    }

    private void runBackgroundSync(long token, ThemeStoreClient client) {
        boolean hadFailure = false;
        try {
            ThemeStoreClient.Catalog catalog = client.fetchCatalog();
            if (client.isCancelled()) return;

            PreferencesManager prefs = new PreferencesManager(appContext);
            Set<String> disabled = catalog.disabledIds(prefs.getDisabledThemeIds());
            main.post(() -> {
                if (isActive(token, client)) prefs.setDisabledThemeIds(disabled);
            });

            List<ThemeManager.InstalledThemeSummary> installed = ThemeManager.listInstalledThemes(appContext);
            Map<String, ThemeCatalogEntry> remoteById = new LinkedHashMap<>();
            for (ThemeCatalogEntry entry : catalog.entries) {
                remoteById.put(entry.id, entry);
            }

            ActiveTheme currentTheme = ActiveTheme.currentOrNull();
            String activeId = currentTheme != null ? currentTheme.descriptor().id : ThemeManager.BUILTIN_THEME_ID;

            List<ThemeCatalogEntry> updates = collectUpdates(installed, remoteById, disabled, activeId);
            File dlDir = new File(appContext.getCacheDir(), "theme-auto-updates");

            for (ThemeCatalogEntry remote : updates) {
                if (client.isCancelled() || closed || isStoreBusy.getAsBoolean()) {
                    hadFailure = true;
                    break;
                }
                File zip = null;
                ThemeInstaller.Installation installation = new ThemeInstaller.Installation();
                activeInstallation = installation;
                if (client.isCancelled() || closed) {
                    activeInstallation = null;
                    hadFailure = true;
                    break;
                }
                try {
                    zip = client.downloadThemeZip(remote, dlDir, null);
                    ThemeDescriptor updated = ThemeInstaller.upgradeInstalledPack(appContext, zip, remote, installation);
                    if (updated != null) main.post(() -> onThemeInstalled(updated.id));
                } catch (Exception error) {
                    hadFailure = true;
                    if (!client.isCancelled() && !closed) {
                        Log.w(TAG, "Auto-update failed for theme '" + remote.id + "': " + error.getMessage());
                    }
                    if (client.isCancelled() || closed) break;
                } finally {
                    if (zip != null) zip.delete();
                    if (activeInstallation == installation) activeInstallation = null;
                }
            }
        } catch (Exception error) {
            hadFailure = true;
            if (!client.isCancelled() && !closed) {
                Log.w(TAG, "Theme catalog auto-check failed: " + error.getClass().getSimpleName());
            }
        }

        final boolean failed = hadFailure;
        main.post(() -> finishSync(token, client, failed));
    }

    private static List<ThemeCatalogEntry> collectUpdates(
            List<ThemeManager.InstalledThemeSummary> installed,
            Map<String, ThemeCatalogEntry> remoteById,
            Set<String> disabled,
            String activeId) {
        List<ThemeCatalogEntry> updates = new ArrayList<>();
        for (ThemeManager.InstalledThemeSummary local : installed) {
            if (local.builtin) continue;
            ThemeCatalogEntry remote = remoteById.get(local.id);
            if (remote == null || disabled.contains(local.id)) continue;
            if (remote.version <= local.version) continue;
            if (remote.minCoreVersion > ThemeCatalogEntry.CURRENT_CORE_VERSION) continue;
            if (local.id.equals(activeId)) updates.add(0, remote);
            else updates.add(remote);
        }
        return updates;
    }

    private void onThemeInstalled(String themeId) {
        if (closed || activity.isFinishing() || activity.isDestroyed()) return;
        ActiveTheme active = ActiveTheme.currentOrNull();
        boolean isActiveTheme = active != null && themeId.equals(active.descriptor().id);
        if (listener != null) listener.onPackUpdated(themeId);
        if (isActiveTheme && ThemeManager.isActivePackChanged()) {
            pendingActiveThemeId = themeId;
            applyPendingActiveTheme();
        }
    }

    private void finishSync(long token, ThemeStoreClient client, boolean failed) {
        if (!isActive(token, client)) return;
        busy = false;
        activeClient = null;
        activeInstallation = null;
        if (failed) {
            lastFailureElapsed = elapsedClockMs.getAsLong();
        } else {
            lastFailureElapsed = -1L;
            state.edit().putLong(LAST_CHECK, wallClockMs.getAsLong()).apply();
        }
        applyPendingActiveTheme();
    }

    private void applyPendingActiveTheme() {
        if (closed || pendingActiveThemeId == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!canApplyNow.getAsBoolean()) return;
        String themeId = pendingActiveThemeId;
        pendingActiveThemeId = null;
        ActiveTheme current = ActiveTheme.currentOrNull();
        if (current == null || !themeId.equals(current.descriptor().id)) return;
        if (listener != null) listener.onActiveThemeUpdated(themeId);
    }

    private boolean isActive(long token, ThemeStoreClient client) {
        return !closed && token == generation && activeClient == client
                && !activity.isFinishing() && !activity.isDestroyed();
    }
}
