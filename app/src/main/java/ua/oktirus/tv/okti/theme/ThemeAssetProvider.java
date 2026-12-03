package ua.oktirus.tv.okti.theme;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.SoundPool;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Unified read-only asset access for the active theme pack.
 * Transparently resolves files from either the bundled builtin theme (assets/builtin/)
 * or an installed external theme directory (filesDir/themes/<id>/), with fallback to
 * shared Core assets (e.g. fonts/NunitoSans.ttf).
 */
public interface ThemeAssetProvider {
    InputStream openStream(String relativePath) throws IOException;
    boolean exists(String relativePath);
    int loadSoundPool(SoundPool pool, String relativePath) throws IOException;
    void setMediaPlayerSource(MediaPlayer player, String relativePath) throws IOException;
    Typeface loadTypeface(String relativePath, int variationWeight) throws IOException;

    static String sanitizeRelativePath(String path) throws IOException {
        if (path == null) throw new IOException("Empty asset path");
        String norm = path.replace('\\', '/').trim();
        while (norm.startsWith("/")) norm = norm.substring(1);
        if (norm.isEmpty() || norm.contains("..") || norm.contains("\0")) {
            throw new IOException("Invalid asset path: " + path);
        }
        return norm;
    }

    static ThemeAssetProvider forBundled(Context context, String assetPrefix) {
        return new Bundled(context.getApplicationContext().getAssets(), assetPrefix);
    }

    static ThemeAssetProvider forDirectory(Context context, File themeDir) {
        return new Directory(context.getApplicationContext().getAssets(), themeDir);
    }

    final class Bundled implements ThemeAssetProvider {
        private final AssetManager assets;
        private final String prefix;

        Bundled(AssetManager assets, String prefix) {
            this.assets = assets;
            String clean = prefix == null ? "" : prefix.replace('\\', '/').trim();
            while (clean.startsWith("/")) clean = clean.substring(1);
            while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
            this.prefix = clean.isEmpty() ? "" : clean + "/";
        }

        private String resolveAssetPath(String relativePath) throws IOException {
            String rel = sanitizeRelativePath(relativePath);
            String prefixed = prefix + rel;
            if (assetExists(prefixed)) return prefixed;
            if (!prefix.isEmpty() && assetExists(rel)) return rel;
            return prefixed;
        }

        private boolean assetExists(String fullPath) {
            try (InputStream is = assets.open(fullPath)) {
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        public InputStream openStream(String relativePath) throws IOException {
            return assets.open(resolveAssetPath(relativePath));
        }

        @Override
        public boolean exists(String relativePath) {
            try {
                String rel = sanitizeRelativePath(relativePath);
                return assetExists(prefix + rel) || (!prefix.isEmpty() && assetExists(rel));
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        public int loadSoundPool(SoundPool pool, String relativePath) throws IOException {
            try (AssetFileDescriptor afd = assets.openFd(resolveAssetPath(relativePath))) {
                return pool.load(afd, 1);
            }
        }

        @Override
        public void setMediaPlayerSource(MediaPlayer player, String relativePath) throws IOException {
            try (AssetFileDescriptor afd = assets.openFd(resolveAssetPath(relativePath))) {
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            }
        }

        @Override
        public Typeface loadTypeface(String relativePath, int variationWeight) throws IOException {
            String resolved = resolveAssetPath(relativePath);
            if (!assetExists(resolved)) throw new FileNotFoundException(resolved);
            if (variationWeight > 0) {
                Typeface tf = new Typeface.Builder(assets, resolved)
                        .setFontVariationSettings("'wght' " + variationWeight)
                        .build();
                if (tf != null) return tf;
            }
            return Typeface.createFromAsset(assets, resolved);
        }
    }

    final class Directory implements ThemeAssetProvider {
        private final AssetManager sharedAssets;
        private final File rootDir;
        private final String canonicalRoot;

        Directory(AssetManager sharedAssets, File rootDir) {
            this.sharedAssets = sharedAssets;
            this.rootDir = rootDir;
            String canon;
            try {
                canon = rootDir.getCanonicalPath();
            } catch (IOException e) {
                canon = rootDir.getAbsolutePath();
            }
            this.canonicalRoot = canon.endsWith(File.separator) ? canon : canon + File.separator;
        }

        private File resolveFile(String relativePath) throws IOException {
            String rel = sanitizeRelativePath(relativePath);
            File target = new File(rootDir, rel);
            String canonicalTarget = target.getCanonicalPath();
            if (!canonicalTarget.startsWith(canonicalRoot)) {
                throw new IOException("Path escapes theme directory: " + relativePath);
            }
            return target;
        }

        private boolean sharedAssetExists(String rel) {
            try (InputStream is = sharedAssets.open(rel)) {
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        public InputStream openStream(String relativePath) throws IOException {
            File file = resolveFile(relativePath);
            if (file.isFile()) return new FileInputStream(file);
            String rel = sanitizeRelativePath(relativePath);
            return sharedAssets.open(rel);
        }

        @Override
        public boolean exists(String relativePath) {
            try {
                File file = resolveFile(relativePath);
                if (file.isFile()) return true;
                return sharedAssetExists(sanitizeRelativePath(relativePath));
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        public int loadSoundPool(SoundPool pool, String relativePath) throws IOException {
            File file = resolveFile(relativePath);
            if (file.isFile()) {
                return pool.load(file.getAbsolutePath(), 1);
            }
            String rel = sanitizeRelativePath(relativePath);
            try (AssetFileDescriptor afd = sharedAssets.openFd(rel)) {
                return pool.load(afd, 1);
            }
        }

        @Override
        public void setMediaPlayerSource(MediaPlayer player, String relativePath) throws IOException {
            File file = resolveFile(relativePath);
            if (file.isFile()) {
                player.setDataSource(file.getAbsolutePath());
                return;
            }
            String rel = sanitizeRelativePath(relativePath);
            try (AssetFileDescriptor afd = sharedAssets.openFd(rel)) {
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            }
        }

        @Override
        public Typeface loadTypeface(String relativePath, int variationWeight) throws IOException {
            File file = resolveFile(relativePath);
            if (file.isFile()) {
                if (variationWeight > 0) {
                    Typeface tf = new Typeface.Builder(file)
                            .setFontVariationSettings("'wght' " + variationWeight)
                            .build();
                    if (tf != null) return tf;
                }
                return Typeface.createFromFile(file);
            }
            String rel = sanitizeRelativePath(relativePath);
            if (!sharedAssetExists(rel)) throw new FileNotFoundException(rel);
            if (variationWeight > 0) {
                Typeface tf = new Typeface.Builder(sharedAssets, rel)
                        .setFontVariationSettings("'wght' " + variationWeight)
                        .build();
                if (tf != null) return tf;
            }
            return Typeface.createFromAsset(sharedAssets, rel);
        }
    }
}
