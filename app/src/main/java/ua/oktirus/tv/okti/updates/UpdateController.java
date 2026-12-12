package ua.oktirus.tv.okti.updates;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** All UI state is main-thread confined; each worker request has its own cancellation token. */
public final class UpdateController {
    private static final String LAST_CHECK = "last_successful_check";
    private static final String AVAILABLE_CODE = "available_code";
    private static final String AVAILABLE_NAME = "available_name";
    private static final long CHECK_INTERVAL_MS = 30 * 60 * 1000L;
    private static final long RETRY_INTERVAL_MS = 5 * 60 * 1000L;
    private final Activity activity;
    private final BooleanSupplier canPrompt;
    private final Consumer<String> onAvailability;
    private final Supplier<GitHubReleaseClient> clients;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final android.content.SharedPreferences state;
    private GitHubReleaseClient request;
    private UpdateInstaller.Installation installation;
    private AlertDialog dialog;
    private ReleaseUpdate readyUpdate;
    private ReleaseUpdate pendingUpdate;
    private long autoOfferedCode;
    private long lastFailureElapsed = -1L;
    private final Runnable offerPending = this::offerPendingUpdate;
    private final Runnable pollForUpdate = this::pollWhileResumed;
    private boolean resumed;
    private File readyApk;
    private boolean waitingForPermission;
    private boolean closed;
    private boolean busy;
    private boolean silentCheck;
    private long generation;

    public UpdateController(Activity activity, BooleanSupplier canPrompt, Consumer<String> onAvailability) {
        this(activity, canPrompt, onAvailability, GitHubReleaseClient::new);
    }

    UpdateController(Activity activity, BooleanSupplier canPrompt, Consumer<String> onAvailability,
                     Supplier<GitHubReleaseClient> clients) {
        this.activity = activity;
        this.canPrompt = canPrompt;
        this.onAvailability = onAvailability;
        this.clients = clients;
        state = activity.getSharedPreferences("launcher_updates", Context.MODE_PRIVATE);
    }

    public boolean isShowing() { return dialog != null && dialog.isShowing(); }

    public void restoreAvailability() {
        try {
            long available = state.getLong(AVAILABLE_CODE, 0);
            if (available == 0) return;
            if (available > installedVersionCode()) {
                onAvailability.accept(state.getString(AVAILABLE_NAME, null));
            } else {
                state.edit().remove(AVAILABLE_CODE).remove(AVAILABLE_NAME).apply();
                onAvailability.accept(null);
            }
        } catch (PackageManager.NameNotFoundException error) {
            android.util.Log.w("OktiUpdate", "Cannot read the installed version", error);
        }
    }

    private long installedVersionCode() throws PackageManager.NameNotFoundException {
        return UpdateInstaller.versionCode(activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0));
    }

    public void checkManually() {
        if (closed || (busy && !silentCheck)) return;
        if (readyUpdate != null && readyApk != null && readyApk.isFile()) {
            if (busy && silentCheck) cancel();
            showReady();
            return;
        }
        check(false);
    }

    public void checkAutomatically() {
        offerPendingUpdate();
        if (closed || busy || isShowing()) return;
        long now = System.currentTimeMillis();
        long previous = state.getLong(LAST_CHECK, 0);
        boolean needsPendingRestore = pendingUpdate == null && state.getLong(AVAILABLE_CODE, 0L) > 0L;
        if ((lastFailureElapsed < 0 || SystemClock.elapsedRealtime() - lastFailureElapsed >= RETRY_INTERVAL_MS)
                && (needsPendingRestore || now < previous || now - previous >= CHECK_INTERVAL_MS)) {
            check(true);
        }
    }

    public void onHomeAvailable() {
        if (closed || pendingUpdate == null || pendingUpdate.versionCode == autoOfferedCode) return;
        main.removeCallbacks(offerPending);
        main.post(offerPending);
    }

    private void offerPendingUpdate() {
        if (closed || !resumed || busy || isShowing() || pendingUpdate == null || pendingUpdate.versionCode == autoOfferedCode
                || !canPrompt.getAsBoolean()) return;
        autoOfferedCode = pendingUpdate.versionCode;
        showAvailable(pendingUpdate);
    }

    private void check(boolean silent) {
        long token = beginRequest();
        silentCheck = silent;
        GitHubReleaseClient client = request;
        if (!silent) showProgress("Перевірка оновлень…");
        worker.execute(() -> {
            try {
                ReleaseUpdate update = client.latest();
                long current = installedVersionCode();
                main.post(() -> {
                    if (!active(token)) return;
                    busy = false;
                    silentCheck = false;
                    if (!silent) dismissDialog();
                    lastFailureElapsed = -1L;
                    pendingUpdate = update.versionCode > current ? update : null;
                    if (readyUpdate != null && (pendingUpdate == null || pendingUpdate.versionCode != readyUpdate.versionCode)) {
                        discardReadyApk();
                    }
                    android.content.SharedPreferences.Editor preferences =
                            state.edit().putLong(LAST_CHECK, System.currentTimeMillis());
                    if (pendingUpdate == null) {
                        preferences.remove(AVAILABLE_CODE).remove(AVAILABLE_NAME);
                    } else {
                        preferences.putLong(AVAILABLE_CODE, update.versionCode).putString(AVAILABLE_NAME, update.versionName);
                    }
                    preferences.apply();
                    onAvailability.accept(pendingUpdate == null ? null : update.versionName);
                    if (silent) offerPendingUpdate();
                    else if (pendingUpdate != null) {
                        autoOfferedCode = update.versionCode;
                        showAvailable(update);
                    } else message("Оновлення", "Встановлено найновішу версію Okti TV.");
                });
            } catch (Exception error) { reportError(token, error, silent); }
        });
    }

    private long beginRequest() {
        dismissDialog();
        if (request != null) request.cancel();
        request = clients.get();
        busy = true;
        silentCheck = false;
        return ++generation;
    }

    private boolean active(long token) { return !closed && token == generation && !activity.isFinishing() && !activity.isDestroyed(); }

    static String formatMiB(long bytes) {
        return String.format(Locale.ROOT, "%.1f МіБ", Math.max(0L, bytes) / (1024.0 * 1024.0));
    }

    private void showAvailable(ReleaseUpdate update) {
        dialog = new AlertDialog.Builder(activity).setTitle("Доступно Okti TV " + update.versionName)
                .setMessage(update.notes + "\n\nРозмір: " + formatMiB(update.bytes) + ". Дані лаунчера збережуться.")
                .setPositiveButton("Завантажити", (d, w) -> download(update))
                .setNegativeButton("Пізніше", null).create();
        dialog.show();
    }

    private void download(ReleaseUpdate update) {
        long token = beginRequest();
        GitHubReleaseClient client = request;
        showProgress("Завантаження оновлення…");
        worker.execute(() -> {
            File apk = null;
            try {
                apk = client.download(update, new File(activity.getCacheDir(), "updates"), percent -> main.post(() -> {
                    if (active(token) && dialog != null) dialog.setMessage("Завантаження оновлення: " + percent + "%");
                }));
                UpdateInstaller.verifyPackage(activity, apk, update);
                File verifiedApk = apk;
                if (main.post(() -> {
                    if (!active(token)) {
                        verifiedApk.delete();
                        return;
                    }
                    busy = false;
                    discardReadyApk();
                    readyUpdate = update;
                    readyApk = verifiedApk;
                    dismissDialog();
                    showReady();
                })) apk = null;
            } catch (Exception error) { reportError(token, error, false); }
            finally { if (apk != null) apk.delete(); }
        });
    }

    private void showReady() {
        if (closed || readyUpdate == null || readyApk == null || !readyApk.isFile()) return;
        dismissDialog();
        dialog = new AlertDialog.Builder(activity).setTitle("Оновлення готове")
                .setMessage("Okti TV " + readyUpdate.versionName + " завантажено та перевірено. Android попросить підтвердити встановлення.")
                .setPositiveButton("Встановити", (d, w) -> requestInstall())
                .setNegativeButton("Пізніше", null).create();
        dialog.show();
    }

    private void requestInstall() {
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            waitingForPermission = true;
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
            } catch (ActivityNotFoundException | SecurityException error) {
                waitingForPermission = false;
                message("Потрібен дозвіл", "Дозвольте встановлення оновлень із Okti TV в системних налаштуваннях телевізора.");
            }
            return;
        }
        install();
    }

    public void onResume() {
        if (closed) return;
        resumed = true;
        main.removeCallbacks(pollForUpdate);
        main.post(pollForUpdate);
        if (!waitingForPermission) return;
        waitingForPermission = false;
        if (activity.getPackageManager().canRequestPackageInstalls()) showReady();
        else Toast.makeText(activity, "Дозвіл не надано. Поточна версія працює далі.", Toast.LENGTH_LONG).show();
    }

    public void onPause() {
        resumed = false;
        main.removeCallbacks(pollForUpdate);
    }

    private void pollWhileResumed() {
        if (!resumed || closed) return;
        checkAutomatically();
        main.postDelayed(pollForUpdate, RETRY_INTERVAL_MS);
    }

    private void install() {
        if (closed || readyUpdate == null || readyApk == null || !readyApk.isFile()) return;
        long token = beginRequest();
        UpdateInstaller.Installation operation = new UpdateInstaller.Installation();
        installation = operation;
        ReleaseUpdate update = readyUpdate;
        File apk = readyApk;
        showProgress("Передавання оновлення Android…");
        worker.execute(() -> {
            try {
                UpdateInstaller.install(activity, apk, update, operation);
                main.post(() -> {
                    if (!active(token)) return;
                    installation = null;
                    busy = false;
                    dismissDialog();
                });
            } catch (Exception error) { reportError(token, error, false); }
        });
    }

    private void showProgress(String text) {
        dialog = new AlertDialog.Builder(activity).setTitle("Оновлення Okti TV").setMessage(text)
                .setNegativeButton("Скасувати", null).setCancelable(false).create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) cancel();
            return true;
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view -> cancel());
    }

    private void reportError(long token, Exception error, boolean silent) {
        main.post(() -> {
            if (!active(token)) return;
            busy = false;
            silentCheck = false;
            if (!silent) dismissDialog();
            if (silent) {
                lastFailureElapsed = SystemClock.elapsedRealtime();
            } else {
                installation = null;
                discardReadyApk();
            }
            String detail = error.getMessage();
            if (!silent) message("Оновлення не виконано", error instanceof java.io.IOException
                    && detail != null && !detail.contains("http") ? detail
                    : "Не вдалося перевірити або встановити оновлення. Спробуйте пізніше.");
            android.util.Log.w("OktiUpdate", "Update request failed: " + error.getClass().getSimpleName());
        });
    }

    private void message(String title, String message) {
        dismissDialog();
        dialog = new AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("Зрозуміло", null).create();
        dialog.show();
    }

    private void dismissDialog() { if (dialog != null) { dialog.dismiss(); dialog = null; } }

    private void discardReadyApk() {
        if (readyApk != null) readyApk.delete();
        readyApk = null;
        readyUpdate = null;
    }

    public void cancel() {
        if (installation != null && !installation.cancel() && !closed) {
            if (dialog != null) {
                dialog.setMessage("Android приймає оновлення…");
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            }
            return;
        }
        main.removeCallbacks(offerPending);
        generation++;
        busy = false;
        silentCheck = false;
        waitingForPermission = false;
        installation = null;
        if (request != null) request.cancel();
        dismissDialog();
    }

    public void close() {
        closed = true;
        onPause();
        cancel();
        discardReadyApk();
        worker.shutdownNow();
    }
}
