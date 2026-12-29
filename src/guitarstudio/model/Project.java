package guitarstudio.model;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The whole session: tracks, tempo and where it lives on disk. */
public final class Project {

    public volatile String name = "project-01";
    public volatile File folder;             // e.g. Documents\GuitarStudio\project-01
    /** "Projesiz çal": the folder is a temporary one, nothing is kept unless the user saves it. */
    public volatile boolean scratch;
    public volatile int sampleRate = 48000;  // rate the clips were recorded at

    public volatile double bpm = 112;
    public volatile int beatsPerBar = 4;
    public volatile boolean metronome = false;
    public volatile boolean countIn = false; // one bar of clicks before recording

    /** Extra recording-latency correction on top of what the driver reports (ms). */
    public volatile double latencyOffsetMs = 0;

    public final Param masterVolume = new Param("master", "Ana çıkış", -60, 6, 0, "dB");
    /** Main output silenced (speakers, live stream). Not saved and not used by the export. */
    public volatile boolean masterMuted;
    public volatile float masterMeterL, masterMeterR;

    // Optional export range set on the ruler (samples), -1 = none.
    public volatile long regionStart = -1, regionEnd = -1;

    private volatile Track[] tracks = new Track[0];
    public volatile Track selected;

    /** Camera recordings, oldest first (see VideoTake). */
    private volatile VideoTake[] videos = new VideoTake[0];

    /** Recordings of live streams (MP4 with sound), oldest first. */
    private volatile VideoTake[] liveTakes = new VideoTake[0];

    /** UI listeners: called on the UI thread after structural changes. */
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public Track[] tracks() { return tracks; }

    public void addTrack(Track t) {
        List<Track> list = new ArrayList<>(List.of(tracks));
        list.add(t);
        tracks = list.toArray(new Track[0]);
        if (selected == null) selected = t;
        changed();
    }

    public void removeTrack(Track t) {
        List<Track> list = new ArrayList<>(List.of(tracks));
        list.remove(t);
        tracks = list.toArray(new Track[0]);
        if (selected == t) selected = list.isEmpty() ? null : list.get(0);
        changed();
    }

    public void setTracks(List<Track> list) {
        tracks = list.toArray(new Track[0]);
        selected = list.isEmpty() ? null : list.get(0);
        changed();
    }

    public VideoTake[] videos() { return videos; }

    public void addVideo(VideoTake v) {
        List<VideoTake> list = new ArrayList<>(List.of(videos));
        list.add(v);
        videos = list.toArray(new VideoTake[0]);
        changed();
    }

    /** Takes a camera or live stream recording out of the project. */
    public void removeVideo(VideoTake v) {
        List<VideoTake> list = new ArrayList<>(List.of(videos));
        list.remove(v);
        videos = list.toArray(new VideoTake[0]);
        List<VideoTake> live = new ArrayList<>(List.of(liveTakes));
        live.remove(v);
        liveTakes = live.toArray(new VideoTake[0]);
        changed();
    }

    public VideoTake[] liveTakes() { return liveTakes; }

    public void addLiveTake(VideoTake v) {
        List<VideoTake> list = new ArrayList<>(List.of(liveTakes));
        list.add(v);
        liveTakes = list.toArray(new VideoTake[0]);
        changed();
    }

    public void setLiveTakes(List<VideoTake> list) { liveTakes = list.toArray(new VideoTake[0]); }

    public void setVideos(List<VideoTake> list) { videos = list.toArray(new VideoTake[0]); }

    public long end() {
        long e = 0;
        for (Track t : tracks) e = Math.max(e, t.end());
        return e;
    }

    public boolean anySolo() {
        for (Track t : tracks) if (t.solo) return true;
        return false;
    }

    public double samplesPerBeat() { return sampleRate * 60.0 / bpm; }

    public void onChange(Runnable r) { listeners.add(r); }

    /** Tell the UI to rebuild lists (tracks added/removed, clips edited...). */
    public void changed() { for (Runnable r : listeners) r.run(); }
}
