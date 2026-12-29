package guitarstudio.plugin;

/**
 * Song position and tempo, updated by the audio engine every buffer.
 * VST plugins ask for it (tempo-synced delays in Guitar Rig, for example).
 */
public final class PluginTransport {
    public static volatile double bpm = 120;
    public static volatile int beatsPerBar = 4;
    public static volatile long position;   // samples
    public static volatile boolean playing;

    private PluginTransport() {}
}
