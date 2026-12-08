package ua.oktirus.tv.okti.store;

import android.content.Context;

import org.json.JSONException;

import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;
import ua.oktirus.tv.okti.theme.ThemeParser;
import ua.oktirus.tv.okti.updates.GitHubReleaseClient;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Safe Theme Pack ZIP installer with SHA-256 verification, Zip Slip guard,
 * Zip Bomb limits, pre-commit theme.json validation, and atomic directory swap.
 */
public final class ThemeInstaller {
    private static final int MAX_ZIP_ENTRIES = 600;
    private static final long MAX_UNCOMPRESSED_BYTES = 120L * 1024 * 1024;

    private ThemeInstaller() {}

    public static final class Installation {
        private volatile boolean cancelled;
        private boolean committing;

        public synchronized boolean cancel() {
            if (committing) return false;
            cancelled = true;
            return true;
        }

        private void checkCancelled() throws IOException {
            if (cancelled || Thread.currentThread().isInterrupted()) {
                throw new IOException("Операцію скасовано.");
            }
        }

        private synchronized void beginCommit() throws IOException {
            checkCancelled();
            committing = true;
        }
    }

    public static ThemeDescriptor installFromZipFile(Context context, File zipFile, String expectedSha256)
            throws IOException, JSONException {
        return installFromZipFile(context, zipFile, expectedSha256, new Installation());
    }

    public static ThemeDescriptor installFromZipFile(Context context, File zipFile, String expectedSha256,
                                                     Installation installation) throws IOException, JSONException {
        return installFromZipFile(context, zipFile, expectedSha256, null, installation, false);
    }

    public static ThemeDescriptor installCatalogPack(Context context, File zipFile, ThemeCatalogEntry entry,
                                                     Installation installation) throws IOException, JSONException {
        return installFromZipFile(context, zipFile, entry.sha256, entry, installation, false);
    }

    /** Returns null if the installed pack was removed or is already at this version or newer. */
    static ThemeDescriptor upgradeInstalledPack(Context context, File zipFile, ThemeCatalogEntry entry,
                                                Installation installation) throws IOException, JSONException {
        return installFromZipFile(context, zipFile, entry.sha256, entry, installation, true);
    }

    private static ThemeDescriptor installFromZipFile(Context context, File zipFile, String expectedSha256,
                                                      ThemeCatalogEntry entry, Installation installation,
                                                      boolean upgradeOnly)
            throws IOException, JSONException {
        installation.checkCancelled();
        if (zipFile == null || !zipFile.isFile()) {
            throw new IOException("Файл паку теми не знайдено.");
        }
        if (expectedSha256 != null && !expectedSha256.isEmpty()) {
            String actual = sha256(zipFile, installation);
            if (!actual.equalsIgnoreCase(expectedSha256)) {
                throw new IOException("Перевірка SHA-256 паку теми не пройшла.");
            }
        }

        File themesRoot = ThemeManager.getThemesRootDir(context);
        if (!themesRoot.isDirectory() && !themesRoot.mkdirs()) {
            throw new IOException("Не вдалося створити каталог тем.");
        }

        File stagingDir = new File(themesRoot, "_import-" + System.nanoTime() + ".staging");
        if (!stagingDir.mkdirs()) {
            throw new IOException("Не вдалося створити тимчасову теку розпакування.");
        }

        boolean committed = false;
        try {
            extractSafely(zipFile, stagingDir, installation);

            File manifestFile = new File(stagingDir, "theme.json");
            if (!manifestFile.isFile()) {
                throw new IOException("У пакеті відсутній theme.json.");
            }
            ThemeDescriptor descriptor;
            try (InputStream is = new FileInputStream(manifestFile)) {
                descriptor = ThemeParser.parse(is);
            }
            if (entry != null && (!entry.id.equals(descriptor.id) || entry.version != descriptor.version
                    || entry.minCoreVersion != descriptor.minCoreVersion)) {
                throw new IOException("Пак теми не відповідає запису в Магазині тем.");
            }
            if (ThemeManager.BUILTIN_THEME_ID.equals(descriptor.id)) {
                throw new IOException("Заборонено перезаписувати вбудовану тему.");
            }
            if (descriptor.minCoreVersion > ThemeCatalogEntry.CURRENT_CORE_VERSION) {
                throw new IOException("Тема потребує новішої версії Okti TV.");
            }
            // Verify required scene & branding assets exist safely inside stagingDir
            String canonStaging = stagingDir.getCanonicalPath();
            if (!canonStaging.endsWith(File.separator)) canonStaging += File.separator;
            if (!descriptor.scenes.isEmpty()) {
                ua.oktirus.tv.okti.model.Scene targetScene = descriptor.scenes.get(0);
                for (ua.oktirus.tv.okti.model.Scene sc : descriptor.scenes) {
                    if (sc.getId().equals(descriptor.defaultSceneId)) {
                        targetScene = sc;
                        break;
                    }
                }
                verifyStagedFile(stagingDir, canonStaging, targetScene.getImageAsset(), "обов’язкові шпалери");
                verifyStagedFile(stagingDir, canonStaging, targetScene.getThumbAsset(), "мініатюра шпалер");
            }
            verifyStagedFile(stagingDir, canonStaging, descriptor.brandLogoAsset, "логотип бренду");

            File finalDir = ThemeManager.getThemeDir(context, descriptor.id);
            // Share the lock with ThemeManager.deleteTheme and other installs during the swap.
            synchronized (ThemeManager.class) {
                if (upgradeOnly) {
                    File installedManifest = new File(finalDir, "theme.json");
                    if (!installedManifest.isFile()) return null;
                    try (InputStream input = new FileInputStream(installedManifest)) {
                        if (ThemeParser.parse(input).version >= descriptor.version) return null;
                    }
                }
                installation.beginCommit();
                File backupDir = new File(themesRoot, descriptor.id + ".old");
                deleteRecursively(backupDir);
                boolean hadExisting = finalDir.exists();
                if (hadExisting && !finalDir.renameTo(backupDir)) {
                    throw new IOException("Не вдалося підготувати оновлення теми.");
                }
                if (!stagingDir.renameTo(finalDir)) {
                    if (hadExisting) backupDir.renameTo(finalDir);
                    throw new IOException("Не вдалося завершити встановлення теми.");
                }
                ThemeManager.onPackInstalled(descriptor.id);
                deleteRecursively(backupDir);
            }
            committed = true;
            return descriptor;
        } finally {
            if (!committed) deleteRecursively(stagingDir);
        }
    }

    private static void extractSafely(File zipFile, File destDir, Installation installation) throws IOException {
        String canonRoot = destDir.getCanonicalPath();
        if (!canonRoot.endsWith(File.separator)) canonRoot += File.separator;

        int entries = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[16384];

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                installation.checkCancelled();
                entries++;
                if (entries > MAX_ZIP_ENTRIES) {
                    throw new IOException("Архів містить забагато файлів.");
                }
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty() || name.startsWith("/") || name.contains("..") || name.contains("\0")) {
                    throw new IOException("Небезпечний шлях в архіві: " + name);
                }
                File target = new File(destDir, name);
                String canonTarget = target.getCanonicalPath();
                if (!canonTarget.startsWith(canonRoot)) {
                    throw new IOException("Заблоковано Zip Slip: " + name);
                }

                if (entry.isDirectory()) {
                    if (!target.isDirectory() && !target.mkdirs()) {
                        throw new IOException("Не вдалося створити теку " + name);
                    }
                } else {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Не вдалося створити теку для " + name);
                    }
                    try (FileOutputStream fos = new FileOutputStream(target)) {
                        int count;
                        while ((count = zis.read(buffer)) != -1) {
                            installation.checkCancelled();
                            totalBytes += count;
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw new IOException("Розпакований розмір теми перевищує ліміт.");
                            }
                            fos.write(buffer, 0, count);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    public static String sha256(File file) throws IOException {
        return sha256(file, new Installation());
    }

    private static String sha256(File file, Installation installation) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[32768];
            try (InputStream is = new FileInputStream(file)) {
                int n;
                while ((n = is.read(buf)) != -1) {
                    installation.checkCancelled();
                    md.update(buf, 0, n);
                }
            }
            return GitHubReleaseClient.hex(md.digest()).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void verifyStagedFile(File stagingDir, String canonStaging, String relativePath, String label) throws IOException {
        if (relativePath == null || relativePath.isEmpty()) return;
        File candidate = new File(stagingDir, relativePath);
        String canonFile = candidate.getCanonicalPath();
        if (!canonFile.startsWith(canonStaging)) {
            throw new IOException("Небезпечний шлях асету (" + relativePath + ").");
        }
        if (!candidate.isFile()) {
            throw new IOException("У пакеті відсутні " + label + " (" + relativePath + ").");
        }
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File child : kids) deleteRecursively(child);
            }
        }
        f.delete();
    }
}
