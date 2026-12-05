package platformer.engine.audio;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.system.MemoryStack;
import platformer.engine.animation.AssetManager;
import platformer.engine.audio.types.Ambience;
import platformer.engine.audio.types.Song;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.config.Settings;
import platformer.engine.core.loading.LoadingProgressTracker;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.shared.utils.ValueEnum;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * OpenAL implementation of {@link AudioPlayer} backed by buffer tables and a fixed-size SFX source pool.
 */
public class OpenAL implements AudioPlayer<Song, Sound, Ambience> {

    private static final int SFX_POOL_SIZE = 28;

    private final Map<Song, Integer> songBuffers = new ConcurrentHashMap<>();
    private final Map<Ambience, Integer> ambienceBuffers = new ConcurrentHashMap<>();
    private final Map<Sound, Integer> soundBuffers = new ConcurrentHashMap<>();

    private OpenALSource songSource;
    private OpenALSource ambienceSource;
    private final OpenALSource[] sfxPool = new OpenALSource[SFX_POOL_SIZE];
    private final Sound[] sfxPoolTag = new Sound[SFX_POOL_SIZE];
    private final boolean[] pausedPoolSlots = new boolean[SFX_POOL_SIZE];
    private int nextPoolIndex = 0;

    private Song currentSong = null;
    private float musicVolume = Settings.getInstance().getMusicVolume();
    private float sfxVolume = Settings.getInstance().getSfxVolume();
    private boolean songMute = Settings.getInstance().isMusicMute();
    private boolean soundMute = Settings.getInstance().isSfxMute();
    private final Random rand = new Random();
    private final LoadingProgressTracker progressTracker = LoadingProgressTracker.getInstance();

    private static final double INIT_PROGRESS = 0.1;
    private static final double SONGS_PROGRESS = 0.4;
    private static final double SOUNDS_PROGRESS = 0.3;
    private static final double AMBIENCE_PROGRESS = 0.2;

    private static final Sound[] SLASH_SOUNDS = { Sound.SLASH_1, Sound.SLASH_2, Sound.SLASH_3 };
    private static final Sound[] HIT_SOUNDS = { Sound.ENEMY_HIT_1, Sound.ENEMY_HIT_2 };
    private static final Sound[] ENEMY_BLOCK_SOUNDS = { Sound.ENEMY_BLOCK_1, Sound.ENEMY_BLOCK_2 };
    private static final Sound[] PLAYER_BLOCK_SOUNDS = { Sound.SWORD_BLOCK_1, Sound.SWORD_BLOCK_2, Sound.SWORD_BLOCK_3 };
    private static final Sound[] CRATE_BREAK_SOUNDS = { Sound.CRATE_BREAK_1, Sound.CRATE_BREAK_2 };

    private Song levelSong = Song.FOREST_1;
    private Ambience levelAmbience = Ambience.FOREST;
    private Ambience currentAmbience = null;

    /**
     * Initializes the OpenAL audio system. This involves setting up the audio device and context,
     * and loading all songs, sound effects, and ambient sounds from files into OpenAL buffers.
     */
    public OpenAL() {
        progressTracker.updateStatus("Initializing audio system");
        progressTracker.updateProgress(0.01);

        initAL();
        initSources();
        progressTracker.updateProgress(INIT_PROGRESS);

        progressTracker.updateStatus("Loading music");
        loadAudio(Song.values(), songBuffers, INIT_PROGRESS, SONGS_PROGRESS);
        updateSongVolume();
        progressTracker.updateProgress(INIT_PROGRESS + SONGS_PROGRESS);

        progressTracker.updateStatus("Loading sound effects");
        loadAudio(Sound.values(), soundBuffers, INIT_PROGRESS + SONGS_PROGRESS, SOUNDS_PROGRESS);
        updateSoundVolume();
        progressTracker.updateProgress(INIT_PROGRESS + SONGS_PROGRESS + SOUNDS_PROGRESS);

        progressTracker.updateStatus("Loading ambient sounds");
        loadAudio(Ambience.values(), ambienceBuffers, INIT_PROGRESS + SONGS_PROGRESS + SOUNDS_PROGRESS, AMBIENCE_PROGRESS);
        setListenerData();

        progressTracker.updateProgress(INIT_PROGRESS + SONGS_PROGRESS + SOUNDS_PROGRESS + AMBIENCE_PROGRESS);
        progressTracker.updateStatus("Audio loaded successfully!");
        Logger.getInstance().notify("Audio loaded successfully!", Message.INFORMATION);
    }

    /**
     * Initializes the OpenAL device and creates a context.
     * @throws IllegalStateException if the audio device or context cannot be created.
     */
    private void initAL() {
        long device = ALC10.alcOpenDevice((ByteBuffer) null);
        if (device == NULL) {
            throw new IllegalStateException("Failed to open the default OpenAL device.");
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer contextAttribList = stack.mallocInt(1).put(0).flip();
            long context = ALC10.alcCreateContext(device, contextAttribList);
            if (context == NULL) throw new IllegalStateException("Failed to create OpenAL context.");

            ALC10.alcMakeContextCurrent(context);
            AL.createCapabilities(ALC.createCapabilities(device));
        }
    }

    private void initSources() {
        this.songSource = new OpenALSource();
        this.ambienceSource = new OpenALSource();
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            sfxPool[i] = new OpenALSource();
        }
    }

    private <E extends Enum<E> & ValueEnum<String>> void loadAudio(E[] audioArray, Map<E, Integer> targetMap, double progressStart, double progressTotal) {
        if (audioArray.length == 0) return;
        double progressPerFile = progressTotal / audioArray.length;
        double currentProgress = progressStart;

        for (E audio : audioArray) {
            int bufferId = loadBuffer(audio);
            if (bufferId != -1) {
                targetMap.put(audio, bufferId);
            }
            currentProgress += progressPerFile;
            progressTracker.updateProgress(currentProgress);
        }
    }

    private int loadBuffer(ValueEnum<String> audio) {
        String basePath = "/audio/" + audio.getValue();
        String path = AssetManager.getInstance().hasAsset(basePath + ".ogg") ? (basePath + ".ogg") : (basePath + ".wav");
        try (WaveData waveFile = WaveData.create(path)) {
            int buffer = AL10.alGenBuffers();
            AL10.alBufferData(buffer, waveFile.format, waveFile.data, waveFile.samplerate);
            return buffer;
        } catch (Exception e) {
            Logger.getInstance().notify("Could not load audio file: " + path, Message.ERROR);
            return -1;
        }
    }

    /**
     * Sets the listener's position and velocity to default values at the center of the world.
     */
    public void setListenerData() {
        AL10.alListener3f(AL10.AL_POSITION, 0, 0, 0);
        AL10.alListener3f(AL10.AL_VELOCITY, 0, 0, 0);
    }

    @Override
    public synchronized void playSong(Song song) {
        playSong(song, 0);
    }

    @Override
    public synchronized void playSong(Song song, int offsetMs) {
        stopSong();
        if (song == null) return;
        Integer bufferId = songBuffers.get(song);
        if (bufferId == null) return;

        currentSong = song;
        updateSongVolume();

        songSource.play(bufferId, false, offsetMs);
        songSource.loop(true);

        if (song != levelSong) stopAmbience();
    }

    @Override
    public synchronized Song getCurrentSong() {
        if (currentSong != null && songSource.isPlaying()) {
            return currentSong;
        }
        return null;
    }

    @Override
    public synchronized void pauseSong() {
        if (currentSong != null) songSource.pause();
    }

    @Override
    public synchronized void unpauseSong() {
        if (currentSong != null) songSource.unpause();
    }

    @Override
    public synchronized void stopSong() {
        songSource.stop();
        currentSong = null;
    }

    @Override
    public synchronized void playSound(Sound sound) {
        if (sound == null) return;
        Integer bufferId = soundBuffers.get(sound);
        if (bufferId == null) return;

        int slot = acquireSfxSlot();
        float vol = soundMute ? 0f : Math.min(1.0f, sfxVolume * sound.getGain());
        sfxPoolTag[slot] = sound;
        pausedPoolSlots[slot] = false;
        sfxPool[slot].changeVolume(vol);
        sfxPool[slot].play(bufferId, true);
    }

    private int acquireSfxSlot() {
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            int idx = (nextPoolIndex + i) % SFX_POOL_SIZE;
            if (!sfxPool[idx].isPlaying() && !pausedPoolSlots[idx]) {
                nextPoolIndex = (idx + 1) % SFX_POOL_SIZE;
                return idx;
            }
        }
        // All voices busy: steal oldest slot in round-robin order
        int stolen = nextPoolIndex;
        nextPoolIndex = (nextPoolIndex + 1) % SFX_POOL_SIZE;
        return stolen;
    }

    @Override
    public synchronized void stopSound(Sound sound) {
        if (sound == null) return;
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            if (sfxPoolTag[i] == sound) {
                sfxPool[i].stop();
                sfxPoolTag[i] = null;
                pausedPoolSlots[i] = false;
            }
        }
    }

    @Override
    public synchronized void pauseSounds() {
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            if (sfxPool[i].isPlaying()) {
                sfxPool[i].pause();
                pausedPoolSlots[i] = true;
            }
        }
    }

    @Override
    public synchronized void unpauseSounds() {
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            if (pausedPoolSlots[i]) {
                sfxPool[i].unpause();
                pausedPoolSlots[i] = false;
            }
        }
    }

    @Override
    public synchronized void playAmbience(Ambience ambience) {
        if (ambience == null) {
            stopAmbience();
            return;
        }
        if (ambience == currentAmbience && ambienceSource.isPlaying()) return;
        Integer bufferId = ambienceBuffers.get(ambience);
        if (bufferId == null) return;

        currentAmbience = ambience;
        float vol = soundMute ? 0f : sfxVolume;
        ambienceSource.changeVolume(vol);
        ambienceSource.play(bufferId, false);
        ambienceSource.loop(true);
    }

    @Override
    public synchronized void stopAmbience() {
        ambienceSource.stop();
        currentAmbience = null;
    }

    @Override
    public synchronized void setLevelAudio(Song song, Ambience ambience) {
        this.levelSong = song;
        this.levelAmbience = ambience;
        if (song == null) {
            stopSong();
        }
        else if (song != currentSong || !songSource.isPlaying()) {
            playSong(song);
        }
        if (ambience != null) playAmbience(ambience);
        else stopAmbience();
    }

    @Override
    public synchronized void setLevelSong() {
        if (levelSong != null) playSong(levelSong);
        else stopSong();
        if (levelAmbience != null) playAmbience(levelAmbience);
        else stopAmbience();
    }

    @Override
    public void playSlashSound() {
        playSound(SLASH_SOUNDS[rand.nextInt(SLASH_SOUNDS.length)]);
    }

    @Override
    public void playHitSound() {
        playSound(HIT_SOUNDS[rand.nextInt(HIT_SOUNDS.length)]);
    }

    @Override
    public void playBlockSound(String type) {
        if ("Enemy".equals(type)) {
            playSound(ENEMY_BLOCK_SOUNDS[rand.nextInt(ENEMY_BLOCK_SOUNDS.length)]);
        }
        else if ("Player".equals(type)) {
            playSound(PLAYER_BLOCK_SOUNDS[rand.nextInt(PLAYER_BLOCK_SOUNDS.length)]);
        }
    }

    @Override
    public void playCrateSound() {
        playSound(CRATE_BREAK_SOUNDS[rand.nextInt(CRATE_BREAK_SOUNDS.length)]);
    }

    private void updateSongVolume() {
        float actualVolume = songMute ? 0f : musicVolume;
        songSource.changeVolume(actualVolume);
    }

    private void updateSoundVolume() {
        float baseVolume = soundMute ? 0f : sfxVolume;
        for (int i = 0; i < SFX_POOL_SIZE; i++) {
            float gain = (sfxPoolTag[i] != null) ? sfxPoolTag[i].getGain() : 1.0f;
            sfxPool[i].changeVolume(Math.min(1.0f, baseVolume * gain));
        }
        ambienceSource.changeVolume(baseVolume);
    }

    @Override
    public synchronized void songMute() {
        songMute = !songMute;
        updateSongVolume();
        Settings.getInstance().setMusicMute(songMute);
        Settings.getInstance().save();
    }

    @Override
    public synchronized void soundMute() {
        soundMute = !soundMute;
        updateSoundVolume();
        Settings.getInstance().setSfxMute(soundMute);
        Settings.getInstance().save();
    }

    @Override
    public synchronized void setMusicVolume(float musicVolume) {
        this.musicVolume = musicVolume;
        updateSongVolume();
        Settings.getInstance().setMusicVolume(musicVolume);
    }

    @Override
    public synchronized void setSfxVolume(float sfxVolume) {
        this.sfxVolume = sfxVolume;
        updateSoundVolume();
        Settings.getInstance().setSfxVolume(sfxVolume);
    }

    @Override
    public synchronized float getMusicVolume() {
        return musicVolume;
    }

    /**
     * {@inheritDoc}
     * <p>
     * This implementation deletes all OpenAL buffers and sources, then properly closes the OpenAL device and context to prevent resource leaks.
     */
    @Override
    public synchronized void destroy() {
        songSource.delete();
        ambienceSource.delete();
        for (OpenALSource source : sfxPool) source.delete();

        songBuffers.values().forEach(AL10::alDeleteBuffers);
        soundBuffers.values().forEach(AL10::alDeleteBuffers);
        ambienceBuffers.values().forEach(AL10::alDeleteBuffers);

        long context = ALC10.alcGetCurrentContext();
        long device = ALC10.alcGetContextsDevice(context);

        ALC10.alcMakeContextCurrent(NULL);
        ALC10.alcDestroyContext(context);
        ALC10.alcCloseDevice(device);
    }
}