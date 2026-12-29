package guitarstudio.model;

import java.io.File;

/**
 * One camera recording (an MP4 without sound in the project's video/ folder).
 *
 * start is the timeline position (in samples) that the video's first frame belongs to.
 * It can be negative: the camera starts with the count-in, before the timeline position
 * where the audio take begins. length is the video's duration in samples.
 */
public record VideoTake(File file, long start, long length, String name) {

    public long end() { return start + length; }
}
