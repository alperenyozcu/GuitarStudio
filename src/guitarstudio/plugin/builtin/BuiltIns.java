package guitarstudio.plugin.builtin;

import java.util.List;

/**
 * The effects that come with the program.
 * ALL is the short list in the "Plugin ekle" menu; PEDALS is everything a tone
 * ("Efektler" screen) can be built from, in the usual pedalboard order.
 */
public final class BuiltIns {

    public record Entry(String id, String name, String description) {
        public Entry { name = guitarstudio.i18n.Lang.tr(name); description = guitarstudio.i18n.Lang.tr(description); }
    }

    /** A pedal of the "Efektler" screen; color is the paint of its box (0xRRGGBB). */
    public record Pedal(String id, String name, String description, int color) {
        public Pedal { name = guitarstudio.i18n.Lang.tr(name); description = guitarstudio.i18n.Lang.tr(description); }
    }

    public static final List<Entry> ALL = List.of(
            new Entry("noisegate", "Gürültü kapısı", "Çalmadığın anlardaki vızıltıyı keser"),
            new Entry("compressor", "Kompresör", "Sesi dengeler, sustain verir"),
            new Entry("eq", "EQ", "Bas, orta, tiz ve alçak kesme"),
            new Entry("chorus", "Chorus", "Dalgalanan, genişleyen ses"),
            new Entry("delay", "Delay", "Yankı / tekrar"),
            new Entry("reverb", "Reverb", "Oda ve salon ambiyansı"));

    /** Every pedal, in the usual order on a pedalboard (a new pedal goes to its place in the chain). */
    public static final List<Pedal> PEDALS = List.of(
            new Pedal("noisegate", "Gürültü kapısı", "Çalmadığın anlardaki vızıltıyı keser", 0x475569),
            new Pedal("compressor", "Kompresör", "Sesi dengeler, sustain verir", 0x2563EB),
            new Pedal("swell", "Swell", "Notalar vurulmadan, keman gibi yükselerek gelir", 0x6366F1),
            new Pedal("octave", "Octave", "Bir oktav alt ve üst ses ekler", 0x7E22CE),
            new Pedal("pitch", "Pitch Shifter", "Çaldığını istediğin aralıkta tize ya da pese taşır", 0xA21CAF),
            new Pedal("wah", "Wah", "Rezonanslı tepe; otomatik ile vuruşa göre açılır", 0x7C3AED),
            new Pedal("boost", "Boost", "Temiz seviye artışı, solo için", 0xCA8A04),
            new Pedal("treble", "Treble Booster", "60'ların tiz yükseltici kutusu", 0xD4D4D8),
            new Pedal("overdrive", "Overdrive", "Yeşil kutu: orta frekans vurgulu yumuşak drive", 0x16A34A),
            new Pedal("cleandrive", "Şeffaf Drive", "Gitarın sesini koruyan, temizle karışan drive", 0xB8860B),
            new Pedal("distortion", "Distortion", "Sert, yoğun distorsiyon", 0xEA580C),
            new Pedal("metal", "Metal", "Yüksek gain, sıkı bas, ayarlanır orta", 0x27272A),
            new Pedal("fuzz", "Fuzz", "Kalın, yünlü fuzz", 0xBE123C),
            new Pedal("amp", "Amfi", "Lambalı amfi kafası: gain, bas, orta, tiz", 0x92400E),
            new Pedal("cab", "Kabin", "4x12 hoparlör kabini (amfi/distortion sonrası)", 0x57534E),
            new Pedal("acoustic", "Akustik", "Elektro gitarı akustik gibi duyurur", 0xA16207),
            new Pedal("eq", "EQ", "Bas, orta, tiz ve alçak kesme", 0x0F766E),
            new Pedal("geq", "Grafik EQ", "7 bantlı grafik EQ, 100 Hz - 6,4 kHz", 0xE7E5E4),
            new Pedal("volume", "Volume", "Ses pedalı: kıs, aç, elle yükselt", 0x1F2937),
            new Pedal("lofi", "Lo-Fi", "Bit azaltma: tozlu, dijital, bozuk ses", 0x65A30D),
            new Pedal("ringmod", "Ring Mod", "Çan gibi, robotik, akortsuz sesler", 0x0D9488),
            new Pedal("phaser", "Phaser", "Dönen, süpürülen çentikler", 0xC2410C),
            new Pedal("vibe", "Vibe", "60'ların nabız gibi atan, sulu dalgalanması", 0x9D174D),
            new Pedal("chorus", "Chorus", "Dalgalanan, genişleyen ses", 0x0284C7),
            new Pedal("doubler", "Doubler", "İki kez kaydedilmiş gibi geniş stereo ses", 0x0891B2),
            new Pedal("vibrato", "Vibrato", "Perde titreşimi, şarkıcı vibratosu gibi", 0x4F46E5),
            new Pedal("flanger", "Flanger", "Jet uçağı vınlaması", 0x6D28D9),
            new Pedal("rotary", "Rotary", "Dönen hoparlör kabini, org sesi gibi", 0x7C2D12),
            new Pedal("tremolo", "Tremolo", "Ses seviyesi titreşimi", 0xB45309),
            new Pedal("autopan", "Auto Pan", "Ses sağla sol arasında gidip gelir", 0x059669),
            new Pedal("delay", "Delay", "Yankı / tekrar", 0x0E7490),
            new Pedal("tape", "Tape Echo", "Bantlı eko: sıcak, dalgalanan tekrarlar", 0x854D0E),
            new Pedal("reverse", "Reverse Delay", "Çaldığın ters dönerek geri gelir", 0x312E81),
            new Pedal("reverb", "Reverb", "Oda ve salon ambiyansı", 0x1D4ED8),
            new Pedal("looper", "Looper", "Çaldığını kaydedip döngüde çalar, üstüne katman ekle", 0x111827));

    private BuiltIns() {}

    public static Pedal pedal(String id) {
        for (Pedal p : PEDALS) if (p.id().equals(id)) return p;
        return null;
    }

    public static BuiltInPlugin create(String id) {
        switch (id) {
            case "noisegate": return new NoiseGate();
            case "compressor": return new Compressor();
            case "eq": return new Equalizer();
            case "chorus": return new Chorus();
            case "delay": return new Delay();
            case "reverb": return new Reverb();
            case "boost": return new Boost();
            case "overdrive": return new Overdrive();
            case "distortion": return new Distortion();
            case "fuzz": return new Fuzz();
            case "amp": return new Amp();
            case "cab": return new Cabinet();
            case "wah": return new Wah();
            case "phaser": return new Phaser();
            case "flanger": return new Flanger();
            case "tremolo": return new Tremolo();
            case "swell": return new Swell();
            case "octave": return new Octaver();
            case "pitch": return new PitchShifter();
            case "treble": return new TrebleBooster();
            case "cleandrive": return new CleanDrive();
            case "metal": return new Metal();
            case "acoustic": return new Acoustic();
            case "geq": return new GraphicEq();
            case "volume": return new Volume();
            case "lofi": return new LoFi();
            case "ringmod": return new RingMod();
            case "vibe": return new Vibe();
            case "doubler": return new Doubler();
            case "vibrato": return new Vibrato();
            case "rotary": return new Rotary();
            case "autopan": return new AutoPan();
            case "tape": return new TapeEcho();
            case "reverse": return new ReverseDelay();
            case "looper": return new Looper();
            case "tone": return new ToneRack();
            default: throw new IllegalArgumentException("Bilinmeyen plugin: " + id);
        }
    }
}
