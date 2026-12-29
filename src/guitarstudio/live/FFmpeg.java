package guitarstudio.live;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import guitarstudio.audio.YouTubeImport;

/**
 * FFmpeg, the free open-source program that encodes and sends the live stream (OBS uses its
 * libraries too). Like yt-dlp it is a separate exe in Documents\GuitarStudio\tools, downloaded
 * once when the user agrees; one in lib\ or on the PATH is used as well.
 */
public final class FFmpeg {
    private FFmpeg() {}

    /**
     * The Windows build that ffmpeg.org links to, from its GitHub page. One fixed version,
     * because options change between versions: test live streaming before moving to a newer one.
     */
    private static final String URL = "https://github.com/GyanD/codexffmpeg/releases/download/9.1/ffmpeg-9.1-essentials_build.zip";
    private static final String SHA256 = "b9bbbb3acece000cbeec994f856649354e52c773807841e78908374b24d658fd";

    public static File find() {
        File own = new File(YouTubeImport.toolsFolder(), "ffmpeg.exe");
        if (own.isFile()) return own;
        File lib = new File("lib", "ffmpeg.exe");
        if (lib.isFile()) return lib;
        String path = System.getenv("PATH");
        if (path != null) for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, "ffmpeg.exe");
            if (!dir.isBlank() && f.isFile()) return f;
        }
        return null;
    }

    /** Downloads the zip, checks it and keeps only ffmpeg.exe. progress gets 0..1 or -1. */
    public static File download(DoubleConsumer progress) throws IOException, InterruptedException {
        return download(YouTubeImport.toolsFolder(), progress);
    }

    static File download(File folder, DoubleConsumer progress) throws IOException, InterruptedException {
        Files.createDirectories(folder.toPath());
        File zip = new File(folder, "ffmpeg.zip.part"), part = new File(folder, "ffmpeg.exe.part"), exe = new File(folder, "ffmpeg.exe");
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        try {
            HttpResponse<InputStream> res = http.send(HttpRequest.newBuilder(URI.create(URL)).build(), HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
            long total = res.headers().firstValueAsLong("Content-Length").orElse(-1), done = 0;
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream in = res.body(); var out = Files.newOutputStream(zip.toPath())) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    done += n;
                    progress.accept(total > 0 ? (double) done / total : -1);
                }
            }
            String got = java.util.HexFormat.of().formatHex(sha.digest());
            if (!got.equals(SHA256)) throw new IOException(tr("FFmpeg eksik ya da bozuk indi, yeniden dene."));
            boolean found = false;
            try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip.toPath()))) {
                for (ZipEntry e; !found && (e = in.getNextEntry()) != null; ) {
                    if (!e.getName().endsWith("/bin/ffmpeg.exe")) continue;
                    Files.copy(in, part.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    found = true;
                }
            }
            if (!found) throw new IOException(tr("FFmpeg eksik ya da bozuk indi, yeniden dene."));
            Files.move(part.toPath(), exe.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return exe;
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(zip.toPath());
            Files.deleteIfExists(part.toPath());
        }
    }

    // ---- encoders ----

    private static final List<String> HARDWARE = List.of("h264_nvenc", "h264_amf", "h264_qsv");
    private static String encoder;

    /**
     * The best H.264 encoder that really works on this PC: the graphics card's (NVIDIA, AMD,
     * Intel), else x264 on the processor. Each one is tried with a second of black picture,
     * because an old driver only fails when it is used.
     */
    static synchronized String encoder(File exe) throws IOException, InterruptedException {
        if (encoder != null) return encoder;
        for (String e : HARDWARE) {
            Process p = new ProcessBuilder(exe.getAbsolutePath(), "-hide_banner", "-v", "error", "-nostdin", "-f", "lavfi",
                    "-i", "color=black:s=1280x720:r=30", "-frames:v", "30", "-c:v", e, "-b:v", "4000k", "-f", "null", "-")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly();
            else if (p.exitValue() == 0) return encoder = e;
        }
        return encoder = "libx264";
    }

    static synchronized void useSoftwareEncoder() { encoder = "libx264"; }
}
