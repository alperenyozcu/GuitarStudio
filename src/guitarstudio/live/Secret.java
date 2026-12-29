package guitarstudio.live;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.sun.jna.platform.win32.Crypt32Util;

/** Stream keys are saved encrypted by Windows: only this Windows user can read them back. */
public final class Secret {
    private Secret() {}

    public static String protect(String text) {
        if (text.isEmpty()) return "";
        try {
            return Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(text.getBytes(StandardCharsets.UTF_8)));
        } catch (RuntimeException | LinkageError e) {
            return ""; // not saved rather than saved readable
        }
    }

    public static String reveal(String saved) {
        if (saved.isEmpty()) return "";
        try {
            return new String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(saved)), StandardCharsets.UTF_8);
        } catch (RuntimeException | LinkageError e) {
            return "";
        }
    }
}
