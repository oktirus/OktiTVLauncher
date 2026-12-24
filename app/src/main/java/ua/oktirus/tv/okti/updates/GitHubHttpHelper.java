package ua.oktirus.tv.okti.updates;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.function.Consumer;

import javax.net.ssl.SSLException;

/**
 * Shared HTTPS GitHub request helper enforcing host allowlist, redirect cap,
 * timeouts, and cancellation checks across both Core updates and Theme Store.
 */
public final class GitHubHttpHelper {
    public interface ConnectionOpener {
        HttpURLConnection open(URL url) throws IOException;
    }

    public interface CancellationCheck {
        void check() throws IOException;
    }

    public static final class HttpStatusException extends IOException {
        public final int statusCode;

        public HttpStatusException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }
    }

    private GitHubHttpHelper() {}

    /** Error text for the screen. The app's own messages are Ukrainian, the system's ones are not shown. */
    public static String userMessage(Exception error, String fallback) {
        String text = error.getMessage();
        if (text != null && text.chars().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC)) {
            return text;
        }
        boolean offline = error instanceof UnknownHostException || error instanceof SocketException
                || error instanceof SocketTimeoutException || error instanceof SSLException;
        return offline ? "Немає зв’язку з GitHub. Перевірте інтернет." : fallback;
    }

    public static void validateGitHubUrl(String rawUrl) throws IOException {
        try {
            URI uri = URI.create(rawUrl);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || uri.getUserInfo() != null
                    || !("github.com".equals(host) || "api.github.com".equals(host)
                    || host.endsWith(".githubusercontent.com"))) {
                throw new IOException("Завантаження дозволено лише через захищені адреси GitHub.");
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Некоректна адреса.", e);
        }
    }

    public static HttpURLConnection openWithRedirects(
            String address,
            ConnectionOpener opener,
            Consumer<HttpURLConnection> activeTracker,
            CancellationCheck cancellationCheck,
            String userAgent,
            int readTimeoutMs,
            String msg404,
            String msgRateLimit,
            String msgHttpPrefix
    ) throws IOException {
        return openWithRedirects(address, opener, activeTracker, cancellationCheck,
                userAgent, readTimeoutMs, msg404, msgRateLimit, msgHttpPrefix, null);
    }

    public static HttpURLConnection openWithRedirects(
            String address,
            ConnectionOpener opener,
            Consumer<HttpURLConnection> activeTracker,
            CancellationCheck cancellationCheck,
            String userAgent,
            int readTimeoutMs,
            String msg404,
            String msgRateLimit,
            String msgHttpPrefix,
            Consumer<URL> visitedUrlTracker
    ) throws IOException {
        URL url;
        try {
            url = URI.create(address).toURL();
        } catch (IllegalArgumentException error) {
            throw new IOException("Некоректна адреса.", error);
        }

        for (int redirect = 0; redirect < 6; redirect++) {
            cancellationCheck.check();
            validateGitHubUrl(url.toString());
            if (visitedUrlTracker != null) visitedUrlTracker.accept(url);
            HttpURLConnection conn = opener.open(url);
            activeTracker.accept(conn);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", userAgent);
            if ("api.github.com".equals(url.getHost())) {
                conn.setRequestProperty("Accept", "application/vnd.github+json");
            }

            int code;
            try {
                cancellationCheck.check();
                code = conn.getResponseCode();
                cancellationCheck.check();
            } catch (IOException error) {
                conn.disconnect();
                activeTracker.accept(null);
                throw error;
            }

            if (code >= 300 && code <= 399) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                activeTracker.accept(null);
                if (location == null) throw new IOException("Відсутня адреса перенаправлення.");
                url = new URL(url, location);
                continue;
            }
            if (code != 200) {
                conn.disconnect();
                activeTracker.accept(null);
                if (code == 404) throw new HttpStatusException(code, msg404);
                if (code == 403 || code == 429) throw new HttpStatusException(code, msgRateLimit);
                throw new HttpStatusException(code, msgHttpPrefix + " (HTTP " + code + ").");
            }
            return conn;
        }
        throw new IOException("Забагато перенаправлень.");
    }
}
