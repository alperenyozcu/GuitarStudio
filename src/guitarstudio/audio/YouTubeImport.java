package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import guitarstudio.project.ProjectStore;

/**
 * Fetches the audio of a YouTube video so it can be used as a backing track.
 *
 * A web page (iframe) can't be shown inside a Swing window, and its sound wouldn't go
 * through our tracks anyway. So the audio is downloaded with yt-dlp, the free open-source
 * command line tool (https://github.com/yt-dlp/yt-dlp), and then decoded like any
 * other audio file (AudioImport: M4A/AAC through Windows' Media Foundation).
 *
 * yt-dlp.exe is looked up in: PATH, lib\, Documents\GuitarStudio\tools\. If it isn't
 * there, the program offers to download it into the tools folder (one file, no setup).
 */
public final class YouTubeImport {

    private YouTubeImport() {}

    /** Official release download link of the Windows build. */
    public static final String TOOL_URL = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe";

    /** Documents\GuitarStudio\tools */
    public static File toolsFolder() { return new File(ProjectStore.defaultRoot(), "tools"); }

    /** Accepts youtube.com/watch, youtu.be, shorts, music.youtube.com links. */
    public static boolean looksLikeYouTube(String s) {
        if (s == null) return false;
        String t = s.trim().toLowerCase();
        return t.matches("(https?://)?([a-z0-9-]+\\.)?(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)/\\S+");
    }

    /** yt-dlp.exe if it is installed somewhere we know, else null. */
    public static File findTool() {
        String name = isWindows() ? "yt-dlp.exe" : "yt-dlp";
        List<File> places = new ArrayList<>();
        places.add(new File(toolsFolder(), name));
        places.add(new File("lib", name));
        String path = System.getenv("PATH");
        if (path != null) for (String dir : path.split(File.pathSeparator)) if (!dir.isBlank()) places.add(new File(dir, name));
        for (File f : places) if (f.isFile()) return f;
        return null;
    }

    /** Downloads yt-dlp.exe into the tools folder. progress gets 0..1 (or -1 if size unknown). */
    public static File downloadTool(DoubleConsumer progress) throws IOException, InterruptedException {
        File folder = toolsFolder();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(tr("Klasör oluşturulamadı: {0}", folder));
        File target = new File(folder, "yt-dlp.exe");
        File part = new File(folder, "yt-dlp.exe.part");
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(TOOL_URL)).header("User-Agent", "GuitarStudio").GET().build();
        HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
        long total = res.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = res.body(); var out = Files.newOutputStream(part.toPath())) {
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                progress.accept(total > 0 ? (double) done / total : -1);
            }
        }
        if (part.length() < 1_000_000) { // the real exe is ~18 MB; anything tiny is an error page
            Files.deleteIfExists(part.toPath());
            throw new IOException(tr("yt-dlp indirilemedi (dosya eksik)"));
        }
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    /** What download() returns: the audio file on disk and the video title. */
    public record Result(File file, String title) {}

    private static final Pattern PERCENT = Pattern.compile("\\[download\\]\\s+([0-9.]+)%");
    private static final String FILE_MARK = "GS-FILE ";
    private static final String TITLE_MARK = "GS-TITLE ";

    /**
     * Downloads the audio of one video into folder, named after the video id.
     * M4A is preferred because Windows decodes it without extra tools; an MP4 with
     * video is the fallback (its audio track is used).
     */
    public static Result download(File tool, String url, File folder, DoubleConsumer progress)
            throws IOException, InterruptedException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(tr("Klasör oluşturulamadı: {0}", folder));
        List<String> cmd = new ArrayList<>(List.of(
                tool.getAbsolutePath(),
                "--no-playlist",                       // a watch?v=..&list=.. link fetches only that video
                "-f", "bestaudio[ext=m4a]/best[ext=mp4]/bestaudio",
                "-o", new File(folder, "youtube-%(id)s.%(ext)s").getAbsolutePath(),
                "--no-mtime", "--no-part", "--encoding", "utf-8",
                "--newline", "--progress", "--no-simulate",
                "--print", TITLE_MARK + "%(title)s",
                "--print", "after_move:" + FILE_MARK + "%(filepath)s"));
        // Newer YouTube pages need a JavaScript runtime; yt-dlp only looks for Deno by
        // itself, so also offer Node.js if it is installed.
        File node = onPath(isWindows() ? "node.exe" : "node");
        if (node != null) { cmd.add("--js-runtimes"); cmd.add("node:" + node.getAbsolutePath()); }
        cmd.add("--");
        cmd.add(url.trim());

        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        Process proc = pb.start();
        String file = null, title = null, lastError = null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith(FILE_MARK)) file = line.substring(FILE_MARK.length()).trim();
                else if (line.startsWith(TITLE_MARK)) title = line.substring(TITLE_MARK.length()).trim();
                else if (line.startsWith("ERROR:")) lastError = line.substring(6).trim();
                else {
                    Matcher m = PERCENT.matcher(line);
                    if (m.find()) progress.accept(Double.parseDouble(m.group(1)) / 100.0);
                }
            }
        } catch (IOException e) {
            proc.destroy();
            throw e;
        }
        int code = proc.waitFor();
        if (code != 0 || file == null || !new File(file).isFile())
            throw new IOException(lastError != null ? lastError : tr("yt-dlp çıkış kodu {0}", code));
        return new Result(new File(file), title == null || title.isBlank() ? new File(file).getName() : title);
    }

    private static File onPath(String name) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isBlank()) continue;
            File f = new File(dir, name);
            if (f.isFile()) return f;
        }
        return null;
    }

    private static boolean isWindows() { return System.getProperty("os.name", "").toLowerCase().contains("win"); }
}
