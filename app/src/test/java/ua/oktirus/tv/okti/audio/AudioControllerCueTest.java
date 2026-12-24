package ua.oktirus.tv.okti.audio;

import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.SoundPool;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import ua.oktirus.tv.okti.theme.ThemeAssetProvider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AudioControllerCueTest {

    private static ThemeAssetProvider fakeProvider(String... paths) {
        Set<String> available = new HashSet<>(Arrays.asList(paths));
        return new ThemeAssetProvider() {
            @Override public InputStream openStream(String relativePath) throws IOException {
                if (!available.contains(relativePath)) throw new IOException(relativePath);
                return new ByteArrayInputStream(new byte[0]);
            }
            @Override public boolean exists(String relativePath) {
                return available.contains(relativePath);
            }
            @Override public int loadSoundPool(SoundPool pool, String relativePath) {
                return 0;
            }
            @Override public void setMediaPlayerSource(MediaPlayer player, String relativePath) {}
            @Override public Typeface loadTypeface(String relativePath, int variationWeight) {
                return null;
            }
        };
    }

    @Test
    public void hogwartsPrefersHighlightSoundOverTechniqueFocusCue() {
        assertTrue(AudioController.preferHighlightSoundForFocus("hogwarts"));
        assertFalse(AudioController.preferHighlightSoundForFocus("midnight"));
        assertFalse(AudioController.preferHighlightSoundForFocus("naruto"));
        org.junit.Assert.assertArrayEquals(new String[]{"confirm"},
                AudioController.techniqueCueRolesForPreload("hogwarts"));
        org.junit.Assert.assertArrayEquals(new String[]{"focus", "confirm"},
                AudioController.techniqueCueRolesForPreload("midnight"));
    }

    @Test
    public void hogwartsAndMidnightPreloadTechniqueCues() {
        assertTrue(AudioController.shouldPreloadTechniqueCues("hogwarts"));
        assertTrue(AudioController.shouldPreloadTechniqueCues("midnight"));
        assertFalse(AudioController.shouldPreloadTechniqueCues("naruto"));
        assertFalse(AudioController.shouldPreloadTechniqueCues("ghibli"));
    }

    @Test
    public void hogwartsPrefersThemedCueAndFallsBackToHpPrefix() {
        ThemeAssetProvider fallbackOnly = fakeProvider(
                "audio/hp-lumos-focus.wav",
                "audio/hp-lumos-confirm.wav",
                "audio/hp-patronus-confirm.wav"
        );
        assertEquals("audio/hp-lumos-focus.wav",
                AudioController.resolveTechniqueCueAsset(fallbackOnly, "hogwarts", "lumos", "focus"));
        assertEquals("audio/hp-lumos-confirm.wav",
                AudioController.resolveTechniqueCueAsset(fallbackOnly, "hogwarts", "lumos", "confirm"));
        assertEquals("audio/hp-patronus-confirm.wav",
                AudioController.resolveTechniqueCueAsset(fallbackOnly, "hogwarts", "patronus", "confirm"));
        assertEquals("",
                AudioController.resolveTechniqueCueAsset(fallbackOnly, "hogwarts", "unknown", "confirm"));

        ThemeAssetProvider overridden = fakeProvider(
                "audio/hogwarts-lumos-confirm.wav",
                "audio/hp-lumos-confirm.wav"
        );
        assertEquals("audio/hogwarts-lumos-confirm.wav",
                AudioController.resolveTechniqueCueAsset(overridden, "hogwarts", "lumos", "confirm"));
    }

    @Test
    public void narutoKeepsV5ConfirmFallbackOnlyForConfirmRole() {
        ThemeAssetProvider provider = fakeProvider("audio/v5-rasengan-confirm.wav");
        assertEquals("audio/v5-rasengan-confirm.wav",
                AudioController.resolveTechniqueCueAsset(provider, "naruto", "rasengan", "confirm"));
        assertEquals("",
                AudioController.resolveTechniqueCueAsset(provider, "naruto", "rasengan", "focus"));
        assertEquals("",
                AudioController.resolveTechniqueCueAsset(fakeProvider(Collections.emptyList().toArray(new String[0])),
                        "ghibli", "totoro", "confirm"));
    }
}
