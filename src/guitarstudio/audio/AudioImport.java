package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

import guitarstudio.model.AudioData;

/**
 * Brings an audio file from anywhere (backing track, drum loop...) into the project.
 *
 * Which reader is used:
 *   WAV                    our own WavFile reader (16/24/32-bit, float)
 *   AIFF, AU               Java's built-in reader (javax.sound.sampled)
 *   everything else        Windows' decoders (MediaFoundation): MP3, M4A/AAC, WMA, FLAC...
 *
 * The result is resampled to the project's rate and saved as a 32-bit float WAV in the
 * project's audio/ folder, so the project keeps working when the original file is moved
 * and opening the project never needs to decode an MP3 again.
 */
public final class AudioImport {

    /** Extensions shown in the file chooser. */
    public static final String[] EXTENSIONS = {
        "wav", "mp3", "m4a", "aac", "flac", "ogg", "opus", "wma", "aif", "aiff", "au", "mp4", "mov", "webm"
    };

    private AudioImport() {}

    /** Decodes file and writes the project copy into audioFolder. */
    public static AudioData importFile(File file, int projectRate, File audioFolder) throws IOException {
        float[][] channels = decode(file, projectRate);
        File copy = freeName(audioFolder, baseName(file));
        WavFile.write(copy, channels, 0, channels[0].length, projectRate, 32);
        return new AudioData(channels, projectRate, copy);
    }

    /** Samples of the file at targetRate. */
    public static float[][] decode(File file, int targetRate) throws IOException {
        String ext = extension(file);
        if (ext.equals("wav")) {
            try {
                return WavFile.read(file, targetRate).channels;
            } catch (IOException e) {
                // compressed WAV variants (e.g. ADPCM) are left to Windows below
            }
        }
        if (ext.equals("aif") || ext.equals("aiff") || ext.equals("aifc") || ext.equals("au")) {
            return Resampler.resample(readJavaSound(file), rateOfJavaSound(file), targetRate);
        }
        MediaFoundation.Decoded d = MediaFoundation.decode(file);
        return Resampler.resample(d.channels(), d.sampleRate(), targetRate);
    }

    private static float[][] readJavaSound(File file) throws IOException {
        try (AudioInputStream src = AudioSystem.getAudioInputStream(file)) {
            AudioFormat f = src.getFormat();
            AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16, f.getChannels(), f.getChannels() * 2, f.getSampleRate(), false);
            try (AudioInputStream in = AudioSystem.getAudioInputStream(pcm, src)) {
                byte[] bytes = in.readAllBytes();
                int nc = f.getChannels(), frames = bytes.length / (2 * nc);
                float[][] out = new float[Math.min(nc, 2)][frames];
                for (int i = 0; i < frames; i++) {
                    for (int c = 0; c < out.length; c++) {
                        int o = (i * nc + c) * 2;
                        out[c][i] = (short) ((bytes[o] & 0xff) | bytes[o + 1] << 8) / 32768f;
                    }
                }
                return out;
            }
        } catch (UnsupportedAudioFileException e) {
            throw new IOException(tr("Bu dosya okunamadı: {0}", file.getName()));
        }
    }

    private static int rateOfJavaSound(File file) throws IOException {
        try {
            return Math.round(AudioSystem.getAudioFileFormat(file).getFormat().getSampleRate());
        } catch (UnsupportedAudioFileException e) {
            throw new IOException(tr("Bu dosya okunamadı: {0}", file.getName()));
        }
    }

    /** "Song.mp3" -> "Song"; never overwrites: Song.wav, Song-2.wav, Song-3.wav... */
    private static File freeName(File folder, String base) {
        String safe = base.replaceAll("[\\\\/:*?\"<>|]", "_");
        File f = new File(folder, safe + ".wav");
        for (int i = 2; f.exists(); i++) f = new File(folder, safe + "-" + i + ".wav");
        return f;
    }

    public static String baseName(File f) { return f.getName().replaceFirst("\\.[^.]+$", ""); }

    private static String extension(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
