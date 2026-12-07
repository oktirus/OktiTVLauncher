package ua.oktirus.tv.okti.theme;

import ua.oktirus.tv.okti.game.RunnerConfig;
import ua.oktirus.tv.okti.model.HighlightSound;
import ua.oktirus.tv.okti.model.MusicTrack;
import ua.oktirus.tv.okti.model.Quote;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.model.Technique;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Complete validated theme manifest parsed from theme.json. */
public final class ThemeDescriptor {
    public final String id;
    public final int version;
    public final int minCoreVersion;
    public final String name;
    public final String subtitle;
    public final String effectDriver;
    public final String glyphStyle;
    public final String brandLogoAsset;

    public final ThemePalette palette;
    public final ThemeStrings strings;

    public final String uiFontRegular;
    public final String uiFontBold;
    public final String displayFontRegular;
    public final String displayFontBold;
    public final String displayFontItalicBold;

    public final String defaultSceneId;
    public final String defaultTechniqueId;
    public final String defaultMusicId;
    public final boolean shuffleMusicOnStart;
    public final String defaultHighlightSoundId;
    public final String defaultRunnerHeroId;

    public final String uiConfirmAudio;
    public final String uiFocusFallbackAudio;

    public final List<Scene> scenes;
    public final Map<String, Quote> quotes;
    public final List<Technique> techniques;
    public final List<MusicTrack> musicTracks;
    public final List<HighlightSound> highlightSounds;
    public final RunnerConfig runnerConfig;

    public ThemeDescriptor(
            String id, int version, int minCoreVersion, String name, String subtitle,
            String effectDriver, String glyphStyle, String brandLogoAsset,
            ThemePalette palette, ThemeStrings strings,
            String uiFontRegular, String uiFontBold,
            String displayFontRegular, String displayFontBold, String displayFontItalicBold,
            String defaultSceneId, String defaultTechniqueId, String defaultMusicId, boolean shuffleMusicOnStart,
            String defaultHighlightSoundId, String defaultRunnerHeroId,
            String uiConfirmAudio, String uiFocusFallbackAudio,
            List<Scene> scenes, Map<String, Quote> quotes, List<Technique> techniques,
            List<MusicTrack> musicTracks, List<HighlightSound> highlightSounds,
            RunnerConfig runnerConfig) {
        this.id = id;
        this.version = version;
        this.minCoreVersion = minCoreVersion;
        this.name = name;
        this.subtitle = subtitle;
        this.effectDriver = effectDriver;
        this.glyphStyle = glyphStyle;
        this.brandLogoAsset = brandLogoAsset;
        this.palette = palette;
        this.strings = strings;
        this.uiFontRegular = uiFontRegular;
        this.uiFontBold = uiFontBold;
        this.displayFontRegular = displayFontRegular;
        this.displayFontBold = displayFontBold;
        this.displayFontItalicBold = displayFontItalicBold;
        this.defaultSceneId = defaultSceneId;
        this.defaultTechniqueId = defaultTechniqueId;
        this.defaultMusicId = defaultMusicId;
        this.shuffleMusicOnStart = shuffleMusicOnStart;
        this.defaultHighlightSoundId = defaultHighlightSoundId;
        this.defaultRunnerHeroId = defaultRunnerHeroId;
        this.uiConfirmAudio = uiConfirmAudio;
        this.uiFocusFallbackAudio = uiFocusFallbackAudio;
        this.scenes = Collections.unmodifiableList(scenes);
        this.quotes = Collections.unmodifiableMap(quotes);
        this.techniques = Collections.unmodifiableList(techniques);
        this.musicTracks = Collections.unmodifiableList(musicTracks);
        this.highlightSounds = Collections.unmodifiableList(highlightSounds);
        this.runnerConfig = runnerConfig != null ? runnerConfig : RunnerConfig.defaultBuiltin();
    }
}
