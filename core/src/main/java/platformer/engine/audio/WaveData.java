package platformer.engine.audio;

import org.lwjgl.openal.AL10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;
import platformer.engine.animation.AssetManager;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Loads and decodes .ogg and .wav audio data into OpenAL buffers using explicit native memory management so the JVM GC can never prematurely free active buffers.
 */
public class WaveData implements AutoCloseable {

    private static final double TARGET_SFX_RMS = 4600.0;
    private static final int SILENCE_THRESHOLD = 350;
    private static final int ONSET_THRESHOLD = 1800;

    public final int format;
    public final int samplerate;
    public final ByteBuffer data;
    private final AudioFormat audioFormat;

    private WaveData(int format, int samplerate, ByteBuffer data, AudioFormat audioFormat) {
        this.format = format;
        this.samplerate = samplerate;
        this.data = data;
        this.audioFormat = audioFormat;
    }

    public static WaveData create(String file) {
        byte[] audioBytes = AssetManager.getInstance().getAsset(file);
        if (audioBytes == null) {
            throw new RuntimeException("Asset not found in bundle: " + file);
        }
        if (file.endsWith(".ogg")) return createFromOgg(file, audioBytes);
        return createFromWav(file, audioBytes);
    }

    private static WaveData createFromOgg(String file, byte[] audioBytes) {
        ByteBuffer vorbisBuffer = MemoryUtil.memAlloc(audioBytes.length);
        try {
            vorbisBuffer.put(audioBytes);
            vorbisBuffer.flip();

            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer channelsBuf = stack.mallocInt(1);
                IntBuffer sampleRateBuf = stack.mallocInt(1);
                ShortBuffer rawPcm = STBVorbis.stb_vorbis_decode_memory(vorbisBuffer, channelsBuf, sampleRateBuf);
                if (rawPcm == null) {
                    throw new RuntimeException("Failed to decode OGG file: " + file);
                }
                try {
                    int channels = channelsBuf.get(0);
                    int sampleRate = sampleRateBuf.get(0);
                    int frameSize = channels * 2;
                    int totalSamples = rawPcm.remaining();

                    byte[] pcmBytes = new byte[totalSamples * 2];
                    for (int i = 0; i < totalSamples; i++) {
                        short s = rawPcm.get(i);
                        pcmBytes[i * 2] = (byte) (s & 0xFF);
                        pcmBytes[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
                    }

                    pcmBytes = postProcessSfx(file, pcmBytes, frameSize);
                    ByteBuffer buffer = MemoryUtil.memAlloc(pcmBytes.length);
                    buffer.put(pcmBytes);
                    buffer.flip();

                    int alFormat = (channels == 1) ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
                    AudioFormat jFormat = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, channels, frameSize, sampleRate, false);
                    return new WaveData(alFormat, sampleRate, buffer, jFormat);
                } finally {
                    LibCStdlib.free(rawPcm);
                }
            }
        } finally {
            Reference.reachabilityFence(vorbisBuffer);
            MemoryUtil.memFree(vorbisBuffer);
        }
    }

    private static WaveData createFromWav(String file, byte[] audioBytes) {
        try {
            AudioInputStream ais = AudioSystem.getAudioInputStream(new ByteArrayInputStream(audioBytes));
            AudioFormat baseFormat = ais.getFormat();
            int frameSize = baseFormat.getChannels() * 2;
            AudioFormat decodeFormat = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, baseFormat.getSampleRate(), 16, baseFormat.getChannels(), frameSize, baseFormat.getSampleRate(), false);
            AudioInputStream dais = AudioSystem.getAudioInputStream(decodeFormat, ais);

            byte[] bytes = postProcessSfx(file, dais.readAllBytes(), frameSize);
            ByteBuffer buffer = MemoryUtil.memAlloc(bytes.length);
            buffer.put(bytes);
            buffer.flip();

            int format = baseFormat.getChannels() == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
            return new WaveData(format, (int) baseFormat.getSampleRate(), buffer, baseFormat);
        } catch (IOException | UnsupportedAudioFileException e) {
            throw new RuntimeException("Failed to load WAV file: " + file, e);
        }
    }

    private static byte[] postProcessSfx(String file, byte[] bytes, int frameSize) {
        if (file.contains("/sfx/")) {
            normalizePcm16Loudness(bytes);
            if (file.contains("/bosses/roric/")) {
                bytes = trimLeadingSilencePcm16(bytes, frameSize);
            }
        }
        return bytes;
    }

    private static byte[] trimLeadingSilencePcm16(byte[] pcmBytes, int frameSize) {
        if (pcmBytes == null || pcmBytes.length <= frameSize * 128) return pcmBytes;

        int firstOnsetByte = -1;
        for (int i = 0; i + 1 < pcmBytes.length; i += 2) {
            short sample = (short) ((pcmBytes[i] & 0xFF) | (pcmBytes[i + 1] << 8));
            if (Math.abs(sample) >= ONSET_THRESHOLD) {
                firstOnsetByte = (i / frameSize) * frameSize;
                break;
            }
        }

        if (firstOnsetByte <= frameSize * 64) return pcmBytes;
        int startByte = Math.max(0, firstOnsetByte - (frameSize * 48));
        return Arrays.copyOfRange(pcmBytes, startByte, pcmBytes.length);
    }

    private static void normalizePcm16Loudness(byte[] pcmBytes) {
        if (pcmBytes == null || pcmBytes.length < 4) return;

        int maxPeak = 0;
        double sumSquares = 0.0;
        int activeSamples = 0;

        for (int i = 0; i + 1 < pcmBytes.length; i += 2) {
            short sample = (short) ((pcmBytes[i] & 0xFF) | (pcmBytes[i + 1] << 8));
            int abs = Math.abs((int) sample);
            if (abs > maxPeak) maxPeak = abs;
            if (abs > SILENCE_THRESHOLD) {
                sumSquares += (double) sample * sample;
                activeSamples++;
            }
        }

        if (maxPeak < 100 || activeSamples == 0) return;

        double rms = Math.sqrt(sumSquares / activeSamples);
        double gain = TARGET_SFX_RMS / Math.max(1.0, rms);
        double maxPeakGain = 34000.0 / maxPeak;
        gain = Math.max(0.28, Math.min(3.20, Math.min(gain, Math.max(0.28, maxPeakGain))));

        if (Math.abs(gain - 1.0) < 0.05) return;

        for (int i = 0; i + 1 < pcmBytes.length; i += 2) {
            short sample = (short) ((pcmBytes[i] & 0xFF) | (pcmBytes[i + 1] << 8));
            double val = sample * gain;
            if (Math.abs(val) > 24000.0) {
                double sign = Math.signum(val);
                double excess = (Math.abs(val) - 24000.0) / 8500.0;
                val = sign * (24000.0 + 8500.0 * Math.tanh(excess));
            }
            int clamped = Math.max(-32767, Math.min(32767, (int) Math.round(val)));
            pcmBytes[i] = (byte) (clamped & 0xFF);
            pcmBytes[i + 1] = (byte) ((clamped >> 8) & 0xFF);
        }
    }

    @Override
    public void close() {
        if (data != null) MemoryUtil.memFree(data);
    }

    public AudioFormat getAudioFormat() {
        return audioFormat;
    }
}