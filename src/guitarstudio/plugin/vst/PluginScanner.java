package guitarstudio.plugin.vst;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds VST2 plugins installed on the computer without loading them.
 *
 * A file counts as a plugin when it is a 64-bit DLL that exports "VSTPluginMain" (or the old
 * name "main"). We read that from the DLL's header (the PE format), so a broken plugin
 * cannot crash the program just by being scanned.
 */
public final class PluginScanner {

    public record Found(String name, File file) {}

    private static final int MAX_DEPTH = 5;

    private PluginScanner() {}

    /** The usual VST2 folders on Windows, plus the one in the registry, plus the user's own. */
    public static List<File> defaultFolders() {
        Set<File> list = new LinkedHashSet<>();
        String pf = System.getenv().getOrDefault("ProgramFiles", "C:\\Program Files");
        String common = System.getenv().getOrDefault("CommonProgramFiles", pf + "\\Common Files");
        list.add(new File(pf, "VSTPlugins"));
        list.add(new File(pf, "Steinberg\\VSTPlugins"));
        list.add(new File(common, "VST2"));
        list.add(new File(common, "Steinberg\\VST2"));
        list.add(new File(pf, "Native Instruments\\VSTPlugins 64 bit"));
        try {
            String reg = com.sun.jna.platform.win32.Advapi32Util.registryGetStringValue(
                    com.sun.jna.platform.win32.WinReg.HKEY_LOCAL_MACHINE, "SOFTWARE\\VST", "VSTPluginsPath");
            if (reg != null && !reg.isBlank()) list.add(new File(reg.trim()));
        } catch (Throwable ignored) {
            // no registry entry
        }
        return new ArrayList<>(list);
    }

    public static List<Found> scan(List<File> folders) {
        Map<String, Found> found = new LinkedHashMap<>();
        for (File f : folders) walk(f, 0, found);
        List<Found> list = new ArrayList<>(found.values());
        list.sort(Comparator.comparing(x -> x.name().toLowerCase()));
        return list;
    }

    private static void walk(File dir, int depth, Map<String, Found> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                if (depth < MAX_DEPTH) walk(f, depth + 1, out);
            } else if (f.getName().toLowerCase().endsWith(".dll") && isVst64(f)) {
                String key;
                try { key = f.getCanonicalPath().toLowerCase(); } catch (IOException e) { key = f.getAbsolutePath().toLowerCase(); }
                out.putIfAbsent(key, new Found(displayName(f), f));
            }
        }
    }

    /** "BIAS FX 2_x64.dll" -> "BIAS FX 2". */
    static String displayName(File f) {
        return f.getName().replaceFirst("(?i)\\.dll$", "").replaceFirst("(?i)[ _-]?\\(?x64\\)?$", "").trim();
    }

    /** True for a 64-bit DLL that exports VSTPluginMain or main. */
    public static boolean isVst64(File f) {
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            if (in.length() < 512) return false;
            int pe = readInt(in, 0x3C);
            if (pe <= 0 || pe > in.length() - 256 || readInt(in, pe) != 0x00004550) return false; // "PE\0\0"
            if (readShort(in, pe + 4) != 0x8664) return false; // x64
            int sections = readShort(in, pe + 6);
            int optSize = readShort(in, pe + 20);
            long opt = pe + 24;
            if (readShort(in, opt) != 0x20B) return false; // PE32+
            int exportRva = readInt(in, opt + 112);
            if (exportRva == 0) return false;

            long sectionTable = opt + optSize;
            int[][] secs = new int[sections][];
            for (int i = 0; i < sections; i++) {
                long s = sectionTable + 40L * i;
                secs[i] = new int[]{readInt(in, s + 12), Math.max(readInt(in, s + 8), readInt(in, s + 16)), readInt(in, s + 20)};
            }
            long exp = toOffset(secs, exportRva);
            if (exp < 0) return false;
            int numNames = readInt(in, exp + 24);
            long names = toOffset(secs, readInt(in, exp + 32));
            if (names < 0 || numNames < 0) return false;
            byte[] buf = new byte[16];
            for (int i = 0; i < Math.min(numNames, 20000); i++) {
                long nameOff = toOffset(secs, readInt(in, names + 4L * i));
                if (nameOff < 0) continue;
                in.seek(nameOff);
                int len = in.read(buf);
                String s = cString(buf, len);
                if (s.equals("VSTPluginMain") || s.equals("main")) return true;
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static long toOffset(int[][] secs, int rva) {
        for (int[] s : secs) {
            if (Integer.compareUnsigned(rva, s[0]) >= 0 && Integer.compareUnsigned(rva - s[0], s[1]) < 0) {
                return (rva - s[0]) + (s[2] & 0xFFFFFFFFL);
            }
        }
        return -1;
    }

    private static String cString(byte[] b, int len) {
        int n = 0;
        while (n < len && b[n] != 0) n++;
        return new String(b, 0, n, java.nio.charset.StandardCharsets.US_ASCII);
    }

    private static int readInt(RandomAccessFile in, long pos) throws IOException {
        in.seek(pos);
        int a = in.read(), b = in.read(), c = in.read(), d = in.read();
        if ((a | b | c | d) < 0) throw new IOException("short file");
        return a | (b << 8) | (c << 16) | (d << 24);
    }

    private static int readShort(RandomAccessFile in, long pos) throws IOException {
        in.seek(pos);
        int a = in.read(), b = in.read();
        if ((a | b) < 0) throw new IOException("short file");
        return a | (b << 8);
    }
}
