package ua.oktirus.tv.okti.updates;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.*;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;

/** Uses Android's installer; never clears data or changes the user's HOME. */
public final class UpdateInstaller {
    private UpdateInstaller() {}

    static final class Installation {
        private volatile boolean cancelled;
        private boolean committing;

        synchronized boolean cancel() {
            if (committing) return false;
            cancelled = true;
            return true;
        }

        void checkCancelled() throws IOException {
            if (cancelled || Thread.currentThread().isInterrupted()) {
                throw new IOException("Операцію скасовано.");
            }
        }

        synchronized void beginCommit() throws IOException {
            checkCancelled();
            committing = true;
        }
    }

    public static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    interface PackageReader {
        PackageInfo archive(String path, int flags);
        PackageInfo installed(String packageName, int flags) throws PackageManager.NameNotFoundException;
    }

    @SuppressWarnings("deprecation")
    public static void verifyPackage(Context context, File apk, ReleaseUpdate update) throws IOException {
        PackageManager manager = context.getPackageManager();
        verifyPackage(new PackageReader() {
            @Override public PackageInfo archive(String path, int flags) {
                return manager.getPackageArchiveInfo(path, flags);
            }
            @Override public PackageInfo installed(String packageName, int flags) throws PackageManager.NameNotFoundException {
                return manager.getPackageInfo(packageName, flags);
            }
        }, context.getPackageName(), apk, update);
    }

    @SuppressWarnings("deprecation")
    static void verifyPackage(PackageReader reader, String packageName, File apk, ReleaseUpdate update) throws IOException {
        String path = apk.getAbsolutePath();
        PackageInfo archive = loadArchiveInfo(reader, path);
        PackageInfo installed = loadInstalledInfo(reader, packageName);
        if (archive == null || !packageName.equals(archive.packageName)
                || versionCode(archive) != update.versionCode || versionCode(archive) <= versionCode(installed)) {
            throw new IOException("APK має інший застосунок або невідповідну версію.");
        }
        Set<String> actual = signingCertificates(archive);
        Set<String> expected = signingCertificates(installed);
        if (actual.isEmpty() || !actual.equals(expected)) {
            throw new IOException("Підпис APK відрізняється від установленого лаунчера. Встановлення скасовано.");
        }
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo loadArchiveInfo(PackageReader reader, String path) {
        if (Build.VERSION.SDK_INT < 28) {
            return reader.archive(path, PackageManager.GET_SIGNATURES);
        }
        PackageInfo info = reader.archive(path, PackageManager.GET_SIGNING_CERTIFICATES);
        if (info != null && !signingCertificates(info).isEmpty()) return info;
        // Android 9-11 AOSP bug (b/159537841): getPackageArchiveInfo leaves signingInfo null
        // when called with GET_SIGNING_CERTIFICATES alone unless legacy GET_SIGNATURES is included.
        PackageInfo combined = reader.archive(path, PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES);
        if (combined != null && !signingCertificates(combined).isEmpty()) return combined;
        PackageInfo legacy = reader.archive(path, PackageManager.GET_SIGNATURES);
        if (legacy != null && !signingCertificates(legacy).isEmpty()) return legacy;
        return info != null ? info : (combined != null ? combined : legacy);
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo loadInstalledInfo(PackageReader reader, String packageName) throws IOException {
        try {
            if (Build.VERSION.SDK_INT < 28) {
                PackageInfo info = reader.installed(packageName, PackageManager.GET_SIGNATURES);
                if (info == null) throw new IOException("Не вдалося перевірити встановлену версію.");
                return info;
            }
            PackageInfo info = reader.installed(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
            if (info != null && !signingCertificates(info).isEmpty()) return info;
            PackageInfo combined = reader.installed(packageName, PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES);
            if (combined != null && !signingCertificates(combined).isEmpty()) return combined;
            PackageInfo legacy = reader.installed(packageName, PackageManager.GET_SIGNATURES);
            if (legacy != null && !signingCertificates(legacy).isEmpty()) return legacy;
            PackageInfo fallback = info != null ? info : (combined != null ? combined : legacy);
            if (fallback == null) throw new IOException("Не вдалося перевірити встановлену версію.");
            return fallback;
        } catch (PackageManager.NameNotFoundException error) {
            throw new IOException("Не вдалося перевірити встановлену версію.", error);
        }
    }

    @SuppressWarnings("deprecation")
    static Set<String> signingCertificates(PackageInfo info) {
        Set<String> result = new HashSet<>();
        if (info == null) return result;
        Signature[] signatures = null;
        if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            signatures = info.signingInfo.getApkContentsSigners();
        }
        if (signatures == null || signatures.length == 0) {
            signatures = info.signatures;
        }
        if (signatures != null) {
            for (Signature signature : signatures) {
                if (signature == null) continue;
                result.add(GitHubReleaseClient.hex(GitHubReleaseClient.sha256().digest(signature.toByteArray())));
            }
        }
        return result;
    }

    static void install(Context context, File apk, ReleaseUpdate update, Installation installation) throws IOException {
        installation.checkCancelled();
        verifyPackage(context, apk, update);
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(update.bytes);
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int sessionId = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            MessageDigest digest = GitHubReleaseClient.sha256();
            long bytes = 0;
            try (InputStream input = new FileInputStream(apk); OutputStream output = session.openWrite("base.apk", 0, update.bytes)) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    installation.checkCancelled();
                    bytes += count;
                    if (bytes > update.bytes) throw new IOException("Розмір APK змінився.");
                    digest.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                }
                session.fsync(output);
            }
            GitHubReleaseClient.verifyDownload(update, bytes, digest.digest());
            Intent result = new Intent(context, InstallResultReceiver.class)
                    .setAction(context.getPackageName() + ".INSTALL_RESULT");
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent callback = PendingIntent.getBroadcast(context, sessionId, result, flags);
            installation.beginCommit();
            session.commit(callback.getIntentSender());
            committed = true;
        } finally {
            if (!committed) installer.abandonSession(sessionId);
        }
    }
}
