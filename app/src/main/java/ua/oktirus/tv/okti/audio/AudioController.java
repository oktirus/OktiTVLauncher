package ua.oktirus.tv.okti.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import ua.oktirus.tv.okti.game.RunnerCue;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.HighlightSound;
import ua.oktirus.tv.okti.model.MusicTrack;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeAssetProvider;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Theme-agnostic audio controller using ThemeAssetProvider.
 * Combines Naruto runner cues with Ghibli v1.1.1 crossfade music rotation and preview cleanup.
 */
public class AudioController {
    public static final long LAUNCH_TIMEOUT_MS = 8_000L;
    public enum MusicState {
        IDLE, PREPARING, PREPARED, PLAYING, PAUSED, STOPPED, ERROR
    }

    private final PreferencesManager prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService soundLoader = Executors.newSingleThreadExecutor();
    private final java.util.Set<MediaPlayer> ownedPlayers = new java.util.HashSet<>();
    private final Map<MediaPlayer, java.util.List<Runnable>> fadeCallbacks = new HashMap<>();
    private boolean disposed;

    private SoundPool soundPool;
    private final Map<String, Integer> soundMap = new HashMap<>();
    private final Map<String, Integer> soundPathMap = new HashMap<>();
    private final Map<Integer, Boolean> loadedSounds = new HashMap<>();

    private MediaPlayer musicPlayer;
    private MusicState musicState = MusicState.IDLE;
    private MediaPlayer overlapPlayer;
    private MediaPlayer pendingMusicPlayer;
    private String currentMusicTrackId = null;
    private String musicSelection;
    private boolean rotateMusic;
    private float musicVolumeFactor = 1f;
    private boolean isMusicPaused = false;
    private long musicGeneration = 0;
    private Runnable loopScheduleRunnable = null;

    private MediaPlayer confirmPlayer;
    private MediaPlayer previewPlayer;
    private Runnable previewTimeout;
    private long previewGeneration;
    private Runnable pendingLaunchRunnable;
    private Runnable failsafeRunnable;
    private boolean isLaunching = false;
    private long launchGeneration = 0;

    private int activeFocusStreamId = 0;
    private final Map<RunnerCue, Integer> runnerStreams = new EnumMap<>(RunnerCue.class);
    private RunnerCue pendingRunnerCue;
    private long pendingRunnerCueUntil;

    public AudioController(Context context, PreferencesManager prefs) {
        this.prefs = prefs;
        initSoundPool();
    }

    private ThemeAssetProvider assets() {
        return ActiveTheme.current().assets();
    }

    private ThemeDescriptor descriptor() {
        return ActiveTheme.current().descriptor();
    }

    private void initSoundPool() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        soundPool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build();

        soundPool.setOnLoadCompleteListener((pool, sampleId, status) -> {
            synchronized (AudioController.this) {
                if (disposed || status != 0) return;
                loadedSounds.put(sampleId, true);
                RunnerCue cue = pendingRunnerCue;
                if (cue != null && Integer.valueOf(sampleId).equals(soundMap.get("runner_" + cue.assetName))) {
                    pendingRunnerCue = null;
                    if (SystemClock.uptimeMillis() <= pendingRunnerCueUntil) playRunnerSound(cue);
                }
            }
        });

        final ThemeAssetProvider provider = assets();
        final String themeId = descriptor().id;
        final String uiPath = descriptor().uiConfirmAudio;
        final List<HighlightSound> sounds = new ArrayList<>(CatalogData.getHighlightSounds());
        final boolean preloadTechniqueCues = shouldPreloadTechniqueCues(themeId);
        final String[] preloadRoles = techniqueCueRolesForPreload(themeId);
        final List<ua.oktirus.tv.okti.model.Technique> techniques =
                preloadTechniqueCues ? CatalogData.getTechniques() : java.util.Collections.emptyList();
        soundLoader.execute(() -> {
            if (!uiPath.isEmpty()) loadSoundWithProvider(provider, "ui", uiPath);
            for (HighlightSound hs : sounds) {
                if (disposed) return;
                loadSoundWithProvider(provider, hs.getId(), hs.getCueAsset());
            }
            for (var technique : techniques) {
                if (disposed) return;
                for (String role : preloadRoles) {
                    if (disposed) return;
                    String key = techniqueCueKey(technique.getId(), role);
                    String path = resolveTechniqueCueAsset(provider, themeId, technique.getId(), role);
                    if (!path.isEmpty()) loadSoundWithProvider(provider, key, path);
                }
            }
        });
    }

    static boolean shouldPreloadTechniqueCues(String themeId) {
        return "midnight".equals(themeId) || "hogwarts".equals(themeId);
    }

    static boolean preferHighlightSoundForFocus(String themeId) {
        return "hogwarts".equals(themeId);
    }

    static String[] techniqueCueRolesForPreload(String themeId) {
        if ("hogwarts".equals(themeId)) return new String[]{"confirm"};
        if ("midnight".equals(themeId)) return new String[]{"focus", "confirm"};
        return new String[0];
    }

    static String resolveTechniqueCueAsset(ThemeAssetProvider provider, String themeId, String techniqueId, String role) {
        if (provider == null || techniqueId == null || techniqueId.isEmpty() || role == null || role.isEmpty()) {
            return "";
        }
        String key = techniqueCueKey(techniqueId, role);
        String themed = "audio/" + themeId + "-" + key + ".wav";
        if (provider.exists(themed)) return themed;
        if ("hogwarts".equals(themeId)) {
            String hpLegacy = "audio/hp-" + key + ".wav";
            if (provider.exists(hpLegacy)) return hpLegacy;
        } else if ("naruto".equals(themeId) && "confirm".equals(role)) {
            String v5Legacy = "audio/v5-" + techniqueId + "-confirm.wav";
            if (provider.exists(v5Legacy)) return v5Legacy;
        }
        return "";
    }

    private synchronized void loadSound(String key, String assetPath) {
        loadSoundWithProvider(assets(), key, assetPath);
    }

    private synchronized void loadSoundWithProvider(ThemeAssetProvider provider, String key, String assetPath) {
        if (disposed || soundPool == null || assetPath == null || assetPath.isEmpty()) return;
        Integer existing = soundPathMap.get(assetPath);
        if (existing != null) {
            soundMap.put(key, existing);
            return;
        }
        try {
            int soundId = provider.loadSoundPool(soundPool, assetPath);
            soundMap.put(key, soundId);
            soundPathMap.put(assetPath, soundId);
            loadedSounds.put(soundId, false);
        } catch (IOException ignored) {}
    }

    public synchronized void playUiSound() {
        if (disposed || !prefs.isAudioEnabled() || soundPool == null) return;
        Integer soundId = soundMap.get("ui");
        if (soundId != null && Boolean.TRUE.equals(loadedSounds.get(soundId))) {
            float vol = prefs.getVolume() * 0.45f;
            soundPool.play(soundId, vol, vol, 1, 0, 1.0f);
        }
    }

    public synchronized void playTechniqueSelectionSound(String techniqueId) {
        if (disposed || !prefs.isAudioEnabled() || soundPool == null) return;
        Integer sample = soundMap.get(techniqueCueKey(techniqueId, "confirm"));
        if (sample == null || !Boolean.TRUE.equals(loadedSounds.get(sample))) {
            playUiSound();
            return;
        }
        float volume = prefs.getVolume() * 0.76f;
        soundPool.play(sample, volume, volume, 1, 0, 1f);
    }

    private static String techniqueCueKey(String techniqueId, String role) {
        return techniqueId + "-" + role;
    }

    public synchronized void playFocusSound() {
        if (disposed || !prefs.isAudioEnabled() || isLaunching || soundPool == null) return;
        String soundKey = prefs.getHighlightSound();
        Integer soundId;
        if (preferHighlightSoundForFocus(descriptor().id)) {
            soundId = soundMap.get(soundKey);
        } else {
            soundId = soundMap.get(techniqueCueKey(prefs.getTechnique(), "focus"));
            if (soundId == null || !Boolean.TRUE.equals(loadedSounds.get(soundId))) {
                soundId = soundMap.get(soundKey);
            }
        }
        if (soundId == null) {
            final String fallback = descriptor().uiFocusFallbackAudio;
            if (!fallback.isEmpty()) {
                final ThemeAssetProvider provider = assets();
                try {
                    soundLoader.execute(() -> loadSoundWithProvider(provider, soundKey, fallback));
                } catch (java.util.concurrent.RejectedExecutionException ignored) {}
            }
            return;
        }

        if (soundId != null && Boolean.TRUE.equals(loadedSounds.get(soundId))) {
            if (activeFocusStreamId != 0) {
                soundPool.stop(activeFocusStreamId);
            }
            float vol = prefs.getVolume() * 0.7f;
            activeFocusStreamId = soundPool.play(soundId, vol, vol, 1, 0, 1.0f);
        }
    }

    public synchronized void prepareRunnerSounds() {
        if (disposed || !prefs.isAudioEnabled()) return;
        final ThemeAssetProvider provider = assets();
        final List<RunnerCue> missing = new ArrayList<>();
        for (RunnerCue cue : RunnerCue.values()) {
            if (!soundMap.containsKey("runner_" + cue.assetName)) {
                missing.add(cue);
            }
        }
        if (missing.isEmpty()) return;
        try {
            soundLoader.execute(() -> {
                for (RunnerCue cue : missing) {
                    if (disposed) return;
                    String key = "runner_" + cue.assetName;
                    String path = "audio/runner/" + cue.assetName + ".wav";
                    if (provider.exists(path)) loadSoundWithProvider(provider, key, path);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public synchronized void playRunnerSound(RunnerCue cue) {
        if (disposed || !prefs.isAudioEnabled() || soundPool == null) return;
        Integer sample = soundMap.get("runner_" + cue.assetName);
        if (sample == null) return;
        if (!Boolean.TRUE.equals(loadedSounds.get(sample))) {
            if (cue == RunnerCue.START) {
                pendingRunnerCue = cue;
                pendingRunnerCueUntil = SystemClock.uptimeMillis() + 350;
            }
            return;
        }
        Integer active = runnerStreams.remove(cue);
        if (active != null) soundPool.stop(active);
        float volume = prefs.getVolume() * 0.65f;
        int stream = soundPool.play(sample, volume, volume, 1, 0, 1.0f);
        if (stream != 0) runnerStreams.put(cue, stream);
    }

    public synchronized void stopRunnerSounds() {
        pendingRunnerCue = null;
        if (soundPool != null) {
            for (int stream : runnerStreams.values()) soundPool.stop(stream);
        }
        runnerStreams.clear();
    }

    private String resolveMusicAsset(String trackId) {
        if (trackId == null || trackId.isEmpty()) return "";
        for (MusicTrack track : CatalogData.getMusicTracks()) {
            if (track.getId().equals(trackId)) return track.getAssetPath();
        }
        return "";
    }

    public synchronized MusicState getMusicState() {
        return musicState;
    }

    public synchronized long millisecondsUntilNextTrack() {
        if (!rotateMusic || musicState != MusicState.PLAYING || musicPlayer == null || isMusicPaused) return -1L;
        try {
            int duration = musicPlayer.getDuration();
            if (duration <= 0) return -1L;
            return Math.max(0, duration - overlapDurationForTheme(duration) - musicPlayer.getCurrentPosition());
        } catch (IllegalStateException unavailable) {
            return -1L;
        }
    }

    private int overlapDurationForTheme(int duration) {
        // Let the carols finish their last verse before repeating or rotating.
        if ("midnight".equals(descriptor().id)) return 0;
        return overlapDuration(duration);
    }

    private static int overlapDuration(int duration) {
        return duration > 8000 ? Math.min(3500, duration / 4) : 0;
    }

    public synchronized void updateMusic() {
        updateMusic(false);
    }

    public synchronized String displayedMusicTrack() {
        return descriptor().shuffleMusicOnStart && currentMusicTrackId != null
                ? currentMusicTrackId : prefs.getMusicTrack();
    }

    public synchronized void selectMusicTrack(String trackId) {
        prefs.setMusicTrack(trackId);
        updateMusic(true);
    }

    private void updateMusic(boolean explicitSelection) {
        if (disposed) return;
        List<MusicTrack> tracks = CatalogData.getMusicTracks();
        if (!prefs.isAudioEnabled() || !prefs.isAmbienceEnabled() || tracks.isEmpty()) {
            stopMusic();
            return;
        }

        if (isMusicPaused) return;

        String selectedTrack = prefs.getMusicTrack();
        if (selectedTrack.isEmpty()) {
            stopMusic();
            return;
        }
        boolean rotationEnabled = prefs.isMusicRotationEnabled() && tracks.size() > 1;
        boolean playlistChanged = rotationEnabled != rotateMusic;
        boolean selectionChanged = !selectedTrack.equals(musicSelection);
        boolean shuffleStart = descriptor().shuffleMusicOnStart && tracks.size() > 1;
        String trackId = currentMusicTrackId;
        if (explicitSelection || (trackId != null && selectionChanged) || (!shuffleStart && !rotationEnabled)) {
            trackId = selectedTrack;
        } else if (trackId == null) {
            trackId = shuffleStart
                    ? tracks.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(tracks.size())).getId()
                    : selectedTrack;
        }
        musicSelection = selectedTrack;
        rotateMusic = rotationEnabled;
        float targetVol = prefs.getMusicVolume();

        if (musicPlayer != null && musicState != MusicState.ERROR && trackId.equals(currentMusicTrackId)) {
            if (musicState == MusicState.PLAYING) {
                if (!fadeCallbacks.containsKey(musicPlayer)) {
                    try {
                        musicPlayer.setVolume(targetVol, targetVol);
                    } catch (Exception ignored) {}
                }
                if (playlistChanged) {
                    safeReleasePlayer(pendingMusicPlayer);
                    pendingMusicPlayer = null;
                    scheduleLoopOverlap(musicPlayer, musicGeneration);
                }
            } else if (musicState == MusicState.PAUSED && !isMusicPaused) {
                resumeMusic();
            }
            return;
        }

        if (musicPlayer != null && musicState == MusicState.PLAYING) {
            cancelFades(musicPlayer);
            safeReleasePlayer(pendingMusicPlayer);
            pendingMusicPlayer = null;
            safeReleasePlayer(overlapPlayer);
            overlapPlayer = musicPlayer;
            musicPlayer = null;
            musicState = MusicState.IDLE;
            startFadeOut(overlapPlayer, 1200, musicVolumeFactor);
        } else {
            stopMusic();
        }

        startTrack(trackId);
    }

    private void startTrack(String trackId) {
        if (loopScheduleRunnable != null) {
            mainHandler.removeCallbacks(loopScheduleRunnable);
            loopScheduleRunnable = null;
        }
        String assetPath = resolveMusicAsset(trackId);
        if (assetPath.isEmpty()) {
            musicState = MusicState.IDLE;
            return;
        }

        currentMusicTrackId = trackId;
        final long currentGen = ++musicGeneration;
        musicState = MusicState.PREPARING;

        safeReleasePlayer(pendingMusicPlayer);
        pendingMusicPlayer = null;

        MediaPlayer mp = null;
        try {
            mp = new MediaPlayer();
            ownedPlayers.add(mp);
            musicPlayer = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            assets().setMediaPlayerSource(mp, assetPath);
            mp.setLooping(false);
            mp.setVolume(0.0f, 0.0f);

            final MediaPlayer playerInstance = mp;
            playerInstance.setOnPreparedListener(player -> {
                synchronized (AudioController.this) {
                    if (disposed || currentGen != musicGeneration || player != musicPlayer) {
                        safeReleasePlayer(player);
                        if (musicPlayer == player) musicPlayer = null;
                        return;
                    }
                    musicState = MusicState.PREPARED;
                    if (isMusicPaused || !prefs.isAudioEnabled() || !prefs.isAmbienceEnabled()) {
                        musicState = MusicState.PAUSED;
                        return;
                    }
                    try {
                        player.start();
                        musicState = MusicState.PLAYING;
                        startFadeIn(player, currentGen, 1200);
                        scheduleLoopOverlap(player, currentGen);
                    } catch (Exception e) {
                        if (loopScheduleRunnable != null) {
                            mainHandler.removeCallbacks(loopScheduleRunnable);
                            loopScheduleRunnable = null;
                        }
                        safeReleasePlayer(player);
                        musicPlayer = null;
                        musicState = MusicState.ERROR;
                    }
                }
            });

            playerInstance.setOnErrorListener((player, what, extra) -> {
                synchronized (AudioController.this) {
                    if (currentGen == musicGeneration && player == musicPlayer) {
                        if (loopScheduleRunnable != null) {
                            mainHandler.removeCallbacks(loopScheduleRunnable);
                            loopScheduleRunnable = null;
                        }
                        safeReleasePlayer(player);
                        musicPlayer = null;
                        musicState = MusicState.ERROR;
                    } else {
                        safeReleasePlayer(player);
                    }
                }
                return true;
            });

            playerInstance.setOnCompletionListener(player -> {
                synchronized (AudioController.this) {
                    finishMusicTrack(player, currentGen);
                }
            });

            playerInstance.prepareAsync();
        } catch (Exception e) {
            if (loopScheduleRunnable != null) {
                mainHandler.removeCallbacks(loopScheduleRunnable);
                loopScheduleRunnable = null;
            }
            if (mp != null) safeReleasePlayer(mp);
            musicPlayer = null;
            musicState = MusicState.ERROR;
        }
    }

    private void scheduleLoopOverlap(MediaPlayer mp, long gen) {
        if (loopScheduleRunnable != null) {
            mainHandler.removeCallbacks(loopScheduleRunnable);
            loopScheduleRunnable = null;
        }
        try {
            int duration = mp.getDuration();
            final int fadeMs = overlapDurationForTheme(duration);
            if (fadeMs == 0) return;
            int triggerMs = duration - fadeMs;
            int currentPos = 0;
            try { currentPos = mp.getCurrentPosition(); } catch (Exception ignored) {}
            long delay = Math.max(50, triggerMs - currentPos);

            loopScheduleRunnable = () -> {
                synchronized (AudioController.this) {
                    if (gen != musicGeneration || mp != musicPlayer || musicState != MusicState.PLAYING || isMusicPaused) {
                        return;
                    }
                    triggerLoopOverlap(followingTrack(), fadeMs, gen);
                }
            };
            mainHandler.postDelayed(loopScheduleRunnable, delay);
        } catch (Exception ignored) {}
    }

    private String followingTrack() {
        List<MusicTrack> tracks = CatalogData.getMusicTracks();
        if (!rotateMusic || tracks.isEmpty()) return currentMusicTrackId;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).getId().equals(currentMusicTrackId)) {
                return tracks.get((i + 1) % tracks.size()).getId();
            }
        }
        return musicSelection;
    }

    private void finishMusicTrack(MediaPlayer player, long gen) {
        if (gen != musicGeneration || player != musicPlayer) return;
        String nextTrack = followingTrack();
        if (loopScheduleRunnable != null) {
            mainHandler.removeCallbacks(loopScheduleRunnable);
            loopScheduleRunnable = null;
        }
        safeReleasePlayer(player);
        musicPlayer = null;
        musicState = MusicState.IDLE;
        if (!disposed && !isMusicPaused && prefs.isAudioEnabled() && prefs.isAmbienceEnabled()) {
            startTrack(nextTrack);
        }
    }

    private void triggerLoopOverlap(String trackId, int fadeMs, long parentGen) {
        if (disposed || isMusicPaused || trackId == null || trackId.isEmpty()) return;
        String assetPath = resolveMusicAsset(trackId);
        if (assetPath.isEmpty()) return;

        safeReleasePlayer(pendingMusicPlayer);
        pendingMusicPlayer = null;
        safeReleasePlayer(overlapPlayer);
        overlapPlayer = null;

        MediaPlayer nextMp = null;
        try {
            nextMp = new MediaPlayer();
            ownedPlayers.add(nextMp);
            pendingMusicPlayer = nextMp;
            nextMp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            assets().setMediaPlayerSource(nextMp, assetPath);
            nextMp.setLooping(false);
            nextMp.setVolume(0f, 0f);

            final MediaPlayer candidate = nextMp;
            candidate.setOnPreparedListener(player -> {
                synchronized (AudioController.this) {
                    if (disposed || parentGen != musicGeneration || player != pendingMusicPlayer
                            || isMusicPaused || musicState != MusicState.PLAYING || musicPlayer == null) {
                        safeReleasePlayer(player);
                        if (pendingMusicPlayer == player) pendingMusicPlayer = null;
                        return;
                    }
                    pendingMusicPlayer = null;
                    try {
                        int remaining = musicPlayer.getDuration() - musicPlayer.getCurrentPosition();
                        int transitionMs = Math.max(180, Math.min(fadeMs, remaining));
                        player.start();
                        safeReleasePlayer(overlapPlayer);
                        overlapPlayer = musicPlayer;
                        startFadeOut(overlapPlayer, transitionMs, musicVolumeFactor);

                        musicPlayer = player;
                        currentMusicTrackId = trackId;
                        musicState = MusicState.PLAYING;
                        startFadeIn(player, parentGen, transitionMs);
                        scheduleLoopOverlap(player, parentGen);
                    } catch (Exception e) {
                        safeReleasePlayer(player);
                        if (musicPlayer == player) {
                            musicPlayer = null;
                            musicState = MusicState.ERROR;
                        }
                    }
                }
            });

            candidate.setOnErrorListener((player, what, extra) -> {
                synchronized (AudioController.this) {
                    if (parentGen == musicGeneration) {
                        if (player == musicPlayer) {
                            if (loopScheduleRunnable != null) {
                                mainHandler.removeCallbacks(loopScheduleRunnable);
                                loopScheduleRunnable = null;
                            }
                            safeReleasePlayer(player);
                            musicPlayer = null;
                            musicState = MusicState.ERROR;
                        } else if (player == pendingMusicPlayer) {
                            safeReleasePlayer(player);
                            pendingMusicPlayer = null;
                        } else if (player == overlapPlayer) {
                            safeReleasePlayer(player);
                            overlapPlayer = null;
                        } else {
                            safeReleasePlayer(player);
                        }
                    } else {
                        safeReleasePlayer(player);
                    }
                }
                return true;
            });

            candidate.setOnCompletionListener(player -> {
                synchronized (AudioController.this) {
                    if (parentGen == musicGeneration) {
                        if (player == musicPlayer) {
                            finishMusicTrack(player, parentGen);
                        } else if (player == overlapPlayer) {
                            safeReleasePlayer(player);
                            overlapPlayer = null;
                        }
                    }
                }
            });

            candidate.prepareAsync();
        } catch (Exception e) {
            if (nextMp != null) {
                safeReleasePlayer(nextMp);
                if (pendingMusicPlayer == nextMp) pendingMusicPlayer = null;
            }
        }
    }

    private void startFadeIn(MediaPlayer mp, long gen, int durationMs) {
        cancelFades(mp);
        musicVolumeFactor = 0f;
        java.util.List<Runnable> jobs = new java.util.ArrayList<>();
        fadeCallbacks.put(mp, jobs);
        final int steps = Math.max(8, durationMs / 80);
        for (int i = 1; i <= steps; i++) {
            final float factor = (float) i / steps;
            final boolean last = i == steps;
            Runnable job = () -> {
                synchronized (AudioController.this) {
                    if (!disposed && ownedPlayers.contains(mp) && gen == musicGeneration && !isMusicPaused && mp == musicPlayer && musicState == MusicState.PLAYING) {
                        musicVolumeFactor = factor;
                        float v = prefs.getMusicVolume() * factor;
                        try { mp.setVolume(v, v); } catch (Exception ignored) {}
                    }
                    if (last && fadeCallbacks.get(mp) == jobs) fadeCallbacks.remove(mp);
                }
            };
            jobs.add(job);
            mainHandler.postDelayed(job, Math.max(20, (long) durationMs * i / steps));
        }
    }

    private void startFadeOut(MediaPlayer mp, int durationMs, float initialFactor) {
        if (mp == null) return;
        cancelFades(mp);
        java.util.List<Runnable> jobs = new java.util.ArrayList<>();
        fadeCallbacks.put(mp, jobs);
        final int steps = Math.max(8, durationMs / 80);
        for (int i = 1; i <= steps; i++) {
            final float factor = initialFactor * (1.0f - ((float) i / steps));
            final boolean isLast = (i == steps);
            Runnable job = () -> {
                synchronized (AudioController.this) {
                    if (disposed || isMusicPaused || mp != overlapPlayer || !ownedPlayers.contains(mp)) return;
                    try {
                        float currentDesired = prefs.getMusicVolume();
                        float v = currentDesired * factor;
                        mp.setVolume(v, v);
                        if (isLast) {
                            safeReleasePlayer(mp);
                            overlapPlayer = null;
                        }
                    } catch (Exception e) {
                        safeReleasePlayer(mp);
                        if (overlapPlayer == mp) overlapPlayer = null;
                    }
                }
            };
            jobs.add(job);
            mainHandler.postDelayed(job, Math.max(20, (long) durationMs * i / steps));
        }
    }

    private void cancelFades(MediaPlayer player) {
        java.util.List<Runnable> jobs = fadeCallbacks.remove(player);
        if (jobs != null) for (Runnable job : jobs) mainHandler.removeCallbacks(job);
    }

    public synchronized void pauseMusic() {
        stopTechniquePreview();
        isMusicPaused = true;
        if (loopScheduleRunnable != null) {
            mainHandler.removeCallbacks(loopScheduleRunnable);
            loopScheduleRunnable = null;
        }
        safeReleasePlayer(pendingMusicPlayer);
        pendingMusicPlayer = null;
        cancelFades(musicPlayer);

        if (musicState == MusicState.PLAYING && musicPlayer != null) {
            try { musicPlayer.pause(); } catch (Exception ignored) {}
            musicState = MusicState.PAUSED;
        }
        safeReleasePlayer(overlapPlayer);
        overlapPlayer = null;
    }

    public synchronized void resumeMusic() {
        if (disposed) return;
        isMusicPaused = false;
        if (!prefs.isAudioEnabled() || !prefs.isAmbienceEnabled() || CatalogData.getMusicTracks().isEmpty()) {
            stopMusic();
            return;
        }

        if (!prefs.getMusicTrack().equals(musicSelection) || prefs.isMusicRotationEnabled() != rotateMusic) {
            updateMusic();
            return;
        }

        if (musicState == MusicState.PAUSED && musicPlayer != null) {
            try {
                musicPlayer.start();
                musicState = MusicState.PLAYING;
                musicVolumeFactor = 1f;
                float vol = prefs.getMusicVolume();
                musicPlayer.setVolume(vol, vol);
                scheduleLoopOverlap(musicPlayer, musicGeneration);
            } catch (Exception e) {
                if (loopScheduleRunnable != null) {
                    mainHandler.removeCallbacks(loopScheduleRunnable);
                    loopScheduleRunnable = null;
                }
                safeReleasePlayer(musicPlayer);
                musicPlayer = null;
                musicState = MusicState.ERROR;
            }
        } else if (musicState == MusicState.IDLE || musicState == MusicState.STOPPED || musicState == MusicState.ERROR || musicPlayer == null) {
            updateMusic();
        }
    }

    public synchronized void stopMusic() {
        musicGeneration++;
        if (loopScheduleRunnable != null) {
            mainHandler.removeCallbacks(loopScheduleRunnable);
            loopScheduleRunnable = null;
        }
        safeReleasePlayer(pendingMusicPlayer);
        pendingMusicPlayer = null;

        safeReleasePlayer(musicPlayer);
        musicPlayer = null;
        musicState = MusicState.STOPPED;

        safeReleasePlayer(overlapPlayer);
        overlapPlayer = null;

        currentMusicTrackId = null;
    }

    private void safeReleasePlayer(MediaPlayer mp) {
        if (mp == null || !ownedPlayers.remove(mp)) return;
        cancelFades(mp);
        try {
            mp.setOnPreparedListener(null);
            mp.setOnCompletionListener(null);
            mp.setOnErrorListener(null);
            try { mp.stop(); } catch (Exception ignored) {}
        } finally {
            try { mp.release(); } catch (Exception ignored) {}
        }
    }

    private String confirmCueAsset(String techniqueId) {
        String resolved = resolveTechniqueCueAsset(assets(), descriptor().id, techniqueId, "confirm");
        if (!resolved.isEmpty()) return resolved;
        return descriptor().uiConfirmAudio;
    }

    public synchronized boolean playTechniquePreview(String techniqueId) {
        stopTechniquePreview();
        if (disposed || !prefs.isAudioEnabled() || isLaunching || isMusicPaused) return false;
        String cueAsset = confirmCueAsset(techniqueId);
        if (cueAsset == null || cueAsset.isEmpty()) return false;
        final long generation = previewGeneration;
        try {
            MediaPlayer player = new MediaPlayer();
            ownedPlayers.add(player);
            previewPlayer = player;
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            assets().setMediaPlayerSource(player, cueAsset);
            player.setVolume(prefs.getVolume(), prefs.getVolume());
            player.setOnPreparedListener(mp -> {
                synchronized (AudioController.this) {
                    if (generation != previewGeneration || mp != previewPlayer || disposed) return;
                    try {
                        if (prefs.isAudioEnabled()) mp.start();
                        else stopTechniquePreview();
                    } catch (IllegalStateException error) {
                        stopTechniquePreview();
                    }
                }
            });
            player.setOnCompletionListener(mp -> {
                synchronized (AudioController.this) {
                    if (mp == previewPlayer) stopTechniquePreview();
                }
            });
            player.setOnErrorListener((mp, what, extra) -> {
                synchronized (AudioController.this) {
                    if (mp == previewPlayer) stopTechniquePreview();
                }
                return true;
            });
            previewTimeout = () -> {
                synchronized (AudioController.this) {
                    if (generation == previewGeneration) stopTechniquePreview();
                }
            };
            mainHandler.postDelayed(previewTimeout, 8000);
            player.prepareAsync();
            return true;
        } catch (IOException | IllegalStateException error) {
            stopTechniquePreview();
            return false;
        }
    }

    public synchronized void stopTechniquePreview() {
        previewGeneration++;
        if (previewTimeout != null) mainHandler.removeCallbacks(previewTimeout);
        previewTimeout = null;
        safeReleasePlayer(previewPlayer);
        previewPlayer = null;
    }

    public synchronized boolean launchWithTechnique(String techniqueId, Runnable onLaunch) {
        if (disposed || isLaunching) return false;
        stopTechniquePreview();

        String cueAsset = confirmCueAsset(techniqueId);
        if (!prefs.isAudioEnabled() || cueAsset == null || cueAsset.isEmpty()) {
            onLaunch.run();
            return true;
        }

        isLaunching = true;
        pendingLaunchRunnable = onLaunch;
        cleanupConfirmPlayer(true);

        final long currentLaunchGen = ++launchGeneration;

        failsafeRunnable = () -> {
            synchronized (AudioController.this) {
                if (currentLaunchGen == launchGeneration && isLaunching) {
                    cleanupConfirmPlayer(true);
                    if (pendingLaunchRunnable != null) {
                        Runnable action = pendingLaunchRunnable;
                        pendingLaunchRunnable = null;
                        isLaunching = false;
                        action.run();
                    }
                }
            }
        };
        mainHandler.postDelayed(failsafeRunnable, LAUNCH_TIMEOUT_MS);

        try {
            MediaPlayer player = new MediaPlayer();
            ownedPlayers.add(player);
            confirmPlayer = player;
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            assets().setMediaPlayerSource(player, cueAsset);

            float vol = prefs.getVolume();
            player.setVolume(vol, vol);

            player.setOnPreparedListener(mp -> {
                synchronized (AudioController.this) {
                    if (currentLaunchGen == launchGeneration && isLaunching && mp == confirmPlayer) {
                        try {
                            mp.start();
                        } catch (Exception e) {
                            triggerFailsafeLaunch(currentLaunchGen);
                        }
                    }
                }
            });

            player.setOnCompletionListener(mp -> {
                synchronized (AudioController.this) {
                    if (currentLaunchGen == launchGeneration && isLaunching) {
                        cleanupConfirmPlayer(true);
                        if (pendingLaunchRunnable != null) {
                            Runnable action = pendingLaunchRunnable;
                            pendingLaunchRunnable = null;
                            isLaunching = false;
                            action.run();
                        }
                    }
                }
            });

            player.setOnErrorListener((mp, what, extra) -> {
                synchronized (AudioController.this) {
                    if (currentLaunchGen == launchGeneration && isLaunching) {
                        triggerFailsafeLaunch(currentLaunchGen);
                    }
                }
                return true;
            });

            player.prepareAsync();
        } catch (Exception e) {
            triggerFailsafeLaunch(currentLaunchGen);
        }

        return true;
    }

    private synchronized void triggerFailsafeLaunch(long currentLaunchGen) {
        if (currentLaunchGen == launchGeneration && isLaunching) {
            cleanupConfirmPlayer(true);
            if (pendingLaunchRunnable != null) {
                Runnable action = pendingLaunchRunnable;
                pendingLaunchRunnable = null;
                isLaunching = false;
                action.run();
            }
        }
    }

    public synchronized boolean cancelPendingLaunch() {
        if (!isLaunching) return false;
        launchGeneration++;
        isLaunching = false;
        pendingLaunchRunnable = null;
        cleanupConfirmPlayer(true);
        return true;
    }

    public synchronized boolean isLaunching() {
        return isLaunching;
    }

    private void cleanupConfirmPlayer(boolean cancelFailsafe) {
        if (cancelFailsafe && failsafeRunnable != null) {
            mainHandler.removeCallbacks(failsafeRunnable);
            failsafeRunnable = null;
        }
        if (confirmPlayer != null) {
            safeReleasePlayer(confirmPlayer);
            confirmPlayer = null;
        }
    }

    public synchronized void release() {
        disposed = true;
        soundLoader.shutdownNow();
        stopTechniquePreview();
        stopMusic();
        cancelPendingLaunch();
        stopRunnerSounds();
        mainHandler.removeCallbacksAndMessages(null);
        if (soundPool != null) {
            try { soundPool.release(); } catch (Exception ignored) {}
            soundPool = null;
        }
    }
}
