package ua.oktirus.tv.okti.apps;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import ua.oktirus.tv.okti.R;

/** User-approved HOME selection, with a one-time suggestion after first launch. */
public final class HomeScreenSetup {
    private static final String TAG = "HomeScreenSetup";
    private static final String PROMPT_SHOWN = "prompt_shown";
    private static final int REQUEST_HOME_ROLE = 501;
    private static final String STATE_AWAITING_ROLE = "homeSetup.awaitingRole";
    private static final String STATE_AWAITING_SETTINGS = "homeSetup.awaitingSettings";
    private final Activity activity;
    private final SharedPreferences preferences;
    private AlertDialog prompt;
    private boolean awaitingRoleResult;
    private boolean awaitingSettingsResult;

    public HomeScreenSetup(Activity activity) {
        this(activity, null);
    }

    public HomeScreenSetup(Activity activity, Bundle savedState) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("home_screen_setup", Context.MODE_PRIVATE);
        if (savedState != null) {
            awaitingRoleResult = savedState.getBoolean(STATE_AWAITING_ROLE);
            awaitingSettingsResult = savedState.getBoolean(STATE_AWAITING_SETTINGS);
        }
    }

    public boolean isDefaultHome() {
        return activity.getPackageName().equals(resolvedHomePackage(activity));
    }

    static String resolvedHomePackage(Context context) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = context.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && resolved.activityInfo != null
                ? resolved.activityInfo.packageName : null;
    }

    public void onWindowFocus() {
        reportSettingsReturn();
    }

    private void showPrompt(AlertDialog.Builder builder) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (prompt != null) prompt.dismiss();
        prompt = builder.create();
        prompt.setOnDismissListener(dialog -> {
            if (prompt == dialog) prompt = null;
        });
        prompt.show();
    }

    public void saveState(Bundle outState) {
        outState.putBoolean(STATE_AWAITING_ROLE, awaitingRoleResult);
        outState.putBoolean(STATE_AWAITING_SETTINGS, awaitingSettingsResult);
    }

    public void showFirstRunPrompt() {
        if (activity.isFinishing() || activity.isDestroyed() || isPromptShowing()
                || preferences.getBoolean(PROMPT_SHOWN, false)) return;
        if (isDefaultHome()) {
            preferences.edit().putBoolean(PROMPT_SHOWN, true).apply();
            return;
        }
        showPrompt(new AlertDialog.Builder(activity)
                .setTitle("Зробити Okti TV домашнім екраном?")
                .setMessage("У системному списку обери «Okti TV» як домашній екран. "
                        + "Якщо з’явиться вибір «Лише раз» або «Завжди», обери «Завжди». "
                        + "Після повернення перевіримо, чи застосувався вибір.")
                .setPositiveButton("Обрати", (dialog, which) -> openSelection())
                .setNegativeButton("Пізніше", null));
        preferences.edit().putBoolean(PROMPT_SHOWN, true).apply();
    }

    public void openSelection() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = activity.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)
                    && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    awaitingRoleResult = true;
                    activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_HOME_ROLE);
                    return;
                } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException error) {
                    awaitingRoleResult = false;
                    Log.w(TAG, "HOME role request unavailable; trying system settings", error);
                }
            }
        }
        openSystemSettings();
    }

    private void openSystemSettings() {
        for (String action : new String[]{Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS}) {
            awaitingSettingsResult = true;
            try {
                activity.startActivity(new Intent(action));
                return;
            } catch (ActivityNotFoundException | SecurityException error) {
                awaitingSettingsResult = false;
                Log.w(TAG, "System settings unavailable: " + action, error);
            }
        }
        Toast.makeText(activity, "Не вдалося відкрити вибір домашнього екрана. "
                + "Перевірте його в системних налаштуваннях телевізора.", Toast.LENGTH_LONG).show();
    }

    public boolean onActivityResult(int requestCode) {
        if (requestCode != REQUEST_HOME_ROLE || !awaitingRoleResult) return false;
        awaitingRoleResult = false;
        showSelectionResult();
        return true;
    }

    public void onResume() {
        reportSettingsReturn();
    }

    private void reportSettingsReturn() {
        if (awaitingSettingsResult) {
            awaitingSettingsResult = false;
            showSelectionResult();
        }
    }

    private void showSelectionResult() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (isDefaultHome()) {
            showPrompt(new AlertDialog.Builder(activity)
                    .setTitle(R.string.home_selection_saved)
                    .setMessage(R.string.home_selection_check)
                    .setPositiveButton(android.R.string.ok, null));
            return;
        }
        showPrompt(new AlertDialog.Builder(activity)
                .setTitle("Домашній екран ще не змінено")
                .setMessage("У системних налаштуваннях обери «Okti TV» домашнім екраном і перевір кнопку Home.")
                .setNegativeButton("Пізніше", null)
                .setPositiveButton("Налаштування HOME", (d, which) -> openSystemSettings()));
    }

    public void close() {
        awaitingRoleResult = false;
        awaitingSettingsResult = false;
        if (prompt != null) {
            prompt.dismiss();
            prompt = null;
        }
    }

    public boolean isPromptShowing() {
        return prompt != null && prompt.isShowing();
    }
}
