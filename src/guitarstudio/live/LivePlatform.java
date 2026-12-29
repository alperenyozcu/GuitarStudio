package guitarstudio.live;

import static guitarstudio.i18n.Lang.tr;

/** Where a stream can go. All of them take RTMP: a server address plus a stream key. */
public enum LivePlatform {
    YOUTUBE("YouTube", "rtmps://a.rtmps.youtube.com/live2",
            "Anahtar: studio.youtube.com > Oluştur > Canlı yayına başla > Yayın anahtarı. İlk kez canlı yayın açan kanalda telefon doğrulaması ve 24 saate kadar bekleme gerekir."),
    TWITCH("Twitch", "rtmp://live.twitch.tv/app",
            "Anahtar: dashboard.twitch.tv > Ayarlar > Yayın > Birincil Yayın Anahtarı."),
    KICK("Kick", "",
            "Sunucu adresi ve anahtar: Kick'in yayın ayarlarında (Stream URL ve Stream Key). İkisini de buraya yapıştır."),
    INSTAGRAM("Instagram", "",
            "instagram.com > Oluştur > Canlı video ekranındaki adres ve anahtarı yapıştır; her yayında değişir. Yayın başlayınca Instagram'da ayrıca \"Canlı yayına geç\"e bas. Dikey görüntü seç. Herkese açık hesap ve en az 1.000 takipçi istenir."),
    TIKTOK("TikTok", "",
            "TikTok LIVE Center'daki sunucu adresi ve anahtarı yapıştır. TikTok bu anahtarı her hesaba vermez. Dikey görüntü seç."),
    CUSTOM("Başka (RTMP)", "",
            "RTMP ya da RTMPS kabul eden herhangi bir sunucunun adresi ve anahtarı.");

    private final String label;
    /** Known address, or "" when the user has to paste it. */
    public final String server;
    private final String help;

    LivePlatform(String label, String server, String help) {
        this.label = label;
        this.server = server;
        this.help = help;
    }

    public String help() { return tr(help); }

    @Override public String toString() { return tr(label); }

    /** What is wrong with the address or key, or null. */
    public static String problem(String server, String key) {
        if (!server.trim().matches("(?i)rtmps?://[^\\s/\"]+\\S*")) return tr("Sunucu adresi rtmp:// ya da rtmps:// ile başlamalı.");
        if (key.trim().isEmpty()) return tr("Yayın anahtarını yapıştır.");
        if (key.trim().matches(".*[\\s\"].*")) return tr("Yayın anahtarında boşluk olmamalı: yeniden kopyala.");
        return null;
    }

    /** Address and key joined into the one address FFmpeg needs. */
    public static String url(String server, String key) {
        String s = server.trim().replaceAll("/+$", "");
        // Kick shows its address without the application name; OBS copes, FFmpeg needs it
        if (s.matches("(?i)rtmps?://[^/]+\\.live-video\\.net(:\\d+)?")) s += "/app";
        return s + "/" + key.trim();
    }
}
