package ua.oktirus.tv.okti.store;

import org.json.JSONException;
import org.json.JSONObject;

import ua.oktirus.tv.okti.updates.GitHubHttpHelper;
import ua.oktirus.tv.okti.updates.GitHubReleaseClient;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;

/**
 * Cancellable HTTPS client for fetching themes-index.json and streaming theme .zip packs
 * from oktirus/OktiTVThemes GitHub Releases without buffering in RAM.
 */
public final class ThemeStoreClient {
    public interface ConnectionFactory {
        HttpURLConnection open(URL url) throws IOException;
    }

    private final ConnectionFactory connections;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private volatile HttpURLConnection activeConnection;

    public ThemeStoreClient() {
        this(url -> (HttpURLConnection) url.openConnection());
    }

    public ThemeStoreClient(ConnectionFactory connections) {
        this.connections = connections;
    }

    public void cancel() {
        cancelled.set(true);
        HttpURLConnection conn = activeConnection;
        if (conn != null) conn.disconnect();
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public static final String CATALOG_URL =
            "https://raw.githubusercontent.com/" + ThemeCatalogEntry.REPOSITORY + "/main/themes-index.json";
    public static final String RELEASE_CATALOG_URL =
            "https://github.com/" + ThemeCatalogEntry.REPOSITORY + "/releases/latest/download/themes-index.json";

    public static final class Catalog {
        public final List<ThemeCatalogEntry> entries;
        private final boolean fromRelease;

        public Catalog(List<ThemeCatalogEntry> entries, boolean fromRelease) {
            this.entries = List.copyOf(entries);
            this.fromRelease = fromRelease;
        }

        public Set<String> disabledIds(Set<String> previouslyDisabled) {
            Set<String> disabled = new LinkedHashSet<>();
            // The release catalog omits disabled rows and may lag behind main.
            if (fromRelease) disabled.addAll(previouslyDisabled);
            for (ThemeCatalogEntry entry : entries) {
                if (!entry.enabled) disabled.add(entry.id);
            }
            return disabled;
        }
    }

    public Catalog fetchCatalog() throws IOException, JSONException {
        try {
            return new Catalog(ThemeCatalogEntry.parseCatalog(readJson(CATALOG_URL)), false);
        } catch (GitHubHttpHelper.HttpStatusException error) {
            if (error.statusCode == 404 && !isCancelled()) {
                return new Catalog(ThemeCatalogEntry.parseCatalog(readJson(RELEASE_CATALOG_URL)), true);
            }
            throw error;
        }
    }

    public File downloadThemeZip(ThemeCatalogEntry entry, File downloadDir, IntConsumer progress) throws IOException {
        if (!downloadDir.isDirectory() && !downloadDir.mkdirs()) {
            throw new IOException("Не вдалося створити теку завантажень.");
        }
        long requiredBytes = (long) (entry.bytes * 2.5) + 10L * 1024 * 1024;
        if (downloadDir.getUsableSpace() < requiredBytes) {
            throw new IOException("Недостатньо вільного місця на телевізорі.");
        }

        HttpURLConnection conn = open(entry.zipUrl);
        File part = null;
        try {
            part = File.createTempFile(entry.id + "-", ".zip.part", downloadDir);
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                long contentLen = conn.getContentLengthLong();
                if (contentLen > 0 && contentLen != entry.bytes) {
                    throw new IOException("Сервер повернув неочікуваний розмір архіву.");
                }
                MessageDigest md = sha256();
                byte[] buf = new byte[32768];
                long total = 0;
                int n, lastPct = -1;
                while ((n = in.read(buf)) != -1) {
                    checkCancelled();
                    total += n;
                    if (total > entry.bytes) throw new IOException("Архів перевищує заявлений розмір.");
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    int pct = (int) (total * 100L / Math.max(1L, entry.bytes));
                    if (pct != lastPct) {
                        if (progress != null) progress.accept(pct);
                        lastPct = pct;
                    }
                }
                out.getFD().sync();
                String digest = GitHubReleaseClient.hex(md.digest());
                if (total != entry.bytes || !digest.equalsIgnoreCase(entry.sha256)) {
                    throw new IOException("Пошкоджений архів теми (SHA-256 не збігається).");
                }
            }
            checkCancelled();
            String name = part.getName();
            File complete = new File(downloadDir, name.substring(0, name.length() - ".part".length()));
            Files.move(part.toPath(), complete.toPath());
            return complete;
        } finally {
            conn.disconnect();
            activeConnection = null;
            if (part != null) Files.deleteIfExists(part.toPath());
        }
    }

    public byte[] downloadPreview(ThemeCatalogEntry entry) throws IOException {
        return readBytes(entry.previewUrl);
    }

    private JSONObject readJson(String address) throws IOException, JSONException {
        return new JSONObject(new String(readBytes(address), StandardCharsets.UTF_8));
    }

    private byte[] readBytes(String address) throws IOException {
        HttpURLConnection conn = open(address);
        try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                checkCancelled();
                if (out.size() + n > 256 * 1024) throw new IOException("Завелика відповідь GitHub.");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            conn.disconnect();
            activeConnection = null;
        }
    }

    private HttpURLConnection open(String address) throws IOException {
        return GitHubHttpHelper.openWithRedirects(
                address,
                connections::open,
                conn -> activeConnection = conn,
                this::checkCancelled,
                "Oktirus-OktiTV-ThemeStore",
                25_000,
                "Каталог тем ще не опубліковано на GitHub.",
                "GitHub тимчасово обмежив запити. Спробуйте пізніше.",
                "Помилка каталогу тем"
        );
    }

    private void checkCancelled() throws IOException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            throw new IOException("Операцію скасовано.");
        }
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
