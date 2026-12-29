package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import guitarstudio.model.Param;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Pedal ekle" window: every pedal with a picture of it and what it does.
 * Left: search box and the list; middle: the pedal itself on a pedalboard (its knobs can be
 * turned to get a feel, nothing is heard); right: what it does, its knobs, where it goes in
 * the chain and a tip. Double-click or "Ekle" adds it.
 */
final class PedalPicker extends JDialog {

    /** Longer texts for each pedal: kind, what it does, place in the chain, a tip, styles. */
    private record Guide(String kind, String what, String place, String tip, String styles) {
        Guide { kind = tr(kind); what = tr(what); place = tr(place); tip = tr(tip); styles = tr(styles); } // shown in the program's language
    }

    private static final Map<String, Guide> GUIDES = Map.ofEntries(
        Map.entry("noisegate", new Guide("Dinamik",
            "Sinyal belli bir seviyenin altına düşünce sesi kapatır. Çalmadığın anlarda yüksek gain'in vızıltısını ve uğultusunu keser; çaldığında kapı açılır.",
            "Zincirin en başı (ya da distortion'dan hemen sonra).",
            "Eşiği, notalarının sonu kesilmeyecek kadar aşağıda tut: önce yükselt, kuyruklar kesiliyorsa biraz geri al.",
            "Metal, djent, yüksek gain'li her şey")),
        Map.entry("compressor", new Guide("Dinamik",
            "Yüksek vuruşları bastırıp sessiz kısımları yükseltir: ses daha eşit, notalar daha uzun (sustain). Temiz tonlarda vuruşlara 'tok' bir oturuş verir.",
            "Başta: kapıdan sonra, drive pedallarından önce.",
            "Oranı 3-4 civarında tut; Eşik ne kadar düşükse o kadar sıkıştırır. Kazanç ile kaybolan seviyeyi geri ver.",
            "Funk, country, temiz arpejler, slide")),
        Map.entry("wah", new Guide("Filtre",
            "Dar ve rezonanslı bir frekans tepesini aşağı yukarı gezdirir; 'vak-vak' diye konuşan ses. Otomatik açıkken tepe vuruşun gücüne göre kendiliğinden açılır (envelope filter).",
            "Drive pedallarından önce: daha canlı ve klasik bir wah.",
            "Pedal düğmesini yarıda bırakırsan sabit bir 'yarı açık wah' tonu elde edersin, solo için bilinen bir hiledir.",
            "Funk, 70'ler rock, wah soloları")),
        Map.entry("boost", new Guide("Kazanç",
            "Sesi rengini çok değiştirmeden yükseltir. Solo anında öne çıkmak ya da amfiyi/distortion'ı daha sert sürmek için.",
            "Drive'dan önce (daha çok gain için) ya da zincirin sonunda (sadece daha yüksek ses için).",
            "Seviyeyi 6-10 dB aç, Ton ile biraz tiz eklemek solo sesini netleştirir.",
            "Her tarz; solo için")),
        Map.entry("overdrive", new Guide("Drive",
            "Sesi yumuşakça kırpar: sıcak, orta frekansları öne çıkan bir drive. Az açınca temiz sesi 'kirletir', çok açınca blues ve rock solo sesi verir. Yeşil kutulu klasik overdrive'lardan esinlenir.",
            "Kompresör/wah'tan sonra, amfiden önce.",
            "Drive düşük, Seviye yüksek: amfiyi boost'lar, tonu sıkılaştırır. Metalciler de distortion'ın önünde böyle kullanır.",
            "Blues, klasik rock, country")),
        Map.entry("distortion", new Guide("Drive",
            "Overdrive'dan daha sert ve yoğun kırpma: kalın, sıkıştırılmış, sustain'i uzun bir ses. Power chord ve riffler için.",
            "Drive bölümünde, amfi ve kabinden önce.",
            "Gain'i sonuna kadar açmak her zaman daha iyi değildir: kayıtta biraz daha az gain riffleri daha net duyurur.",
            "Hard rock, punk, metal")),
        Map.entry("fuzz", new Guide("Drive",
            "Sinyali neredeyse kare dalgaya çevirir: kalın, yünlü, vızıldayan bir ses. 60'ların psikedelik sesinin temeli.",
            "Drive'ların en başı, wah'tan önce ya da sonra (dene, ikisi de kullanılır).",
            "Gitarın ses düğmesini kısınca fuzz temizlenir: tek pedalla hem temiz hem kirli çalabilirsin.",
            "60'lar rock, stoner, shoegaze")),
        Map.entry("amp", new Guide("Amfi",
            "Lambalı bir amfi kafası: Gain ile kirlenmeyi, Bas/Orta/Tiz ile tonu, Presence ile parlaklığı, Master ile genel seviyeyi ayarlarsın. Tonun gövdesi buradan gelir.",
            "Drive pedallarından sonra, kabinden hemen önce.",
            "Orta frekansı kısmak 'scoop' metal sesi verir ama mikste kaybolur; kayıtta Orta'yı 5 civarında tutmak daha iyi duyulur.",
            "Her tarz")),
        Map.entry("cab", new Guide("Amfi",
            "Hoparlör kabinini taklit eder: amfi/distortion sesinin cızırtılı tizlerini yumuşatır ve 'odada çalan amfi' gibi duyurur. Distortion kullanıyorsan şarttır.",
            "Amfiden hemen sonra; modülasyon ve yankıdan önce.",
            "Boyut büyüdükçe bas kalınlaşır; Parlaklık ile mikrofonun hoparlöre yakınlığını ayarlar gibi düşün.",
            "Amfi ya da distortion olan her ton")),
        Map.entry("eq", new Guide("EQ",
            "Bas, orta ve tizi ayrı ayrı yükseltip alçaltır, alçak kesme ile gereksiz basları temizler. Tonun mikste yerini bulmasını sağlar.",
            "Amfi/kabinden sonra (ton düzeltme) ya da drive'dan önce (drive'ı şekillendirme).",
            "Kesmek, yükseltmekten daha doğal duyulur: önce sorunlu frekansı kıs.",
            "Her tarz")),
        Map.entry("phaser", new Guide("Modülasyon",
            "Frekans çentiklerini ileri geri süpürür: dönen, 'su altında' gibi hareketli bir ses.",
            "Drive ve amfiden sonra, delay ve reverb'den önce.",
            "Yavaş hız ve düşük geri besleme ritim partisyonlarına incelikli bir hareket katar.",
            "70'ler rock, funk, Van Halen tarzı riffler")),
        Map.entry("chorus", new Guide("Modülasyon",
            "Sesin hafif gecikmeli ve perdesi oynayan bir kopyasını ekler: birden fazla gitar çalıyormuş gibi geniş, parıltılı bir ses.",
            "Modülasyon bölümünde, delay ve reverb'den önce.",
            "Temiz tonda Karışım %50 parlak 80'ler sesi verir; distortion'la az kullan.",
            "80'ler, new wave, temiz arpejler")),
        Map.entry("flanger", new Guide("Modülasyon",
            "Çok kısa ve değişen bir gecikme: jet uçağı gibi 'vuuuş' süpürmeleri. Geri besleme arttıkça metalik ve keskinleşir.",
            "Modülasyon bölümünde, amfiden sonra.",
            "Negatif geri besleme daha oyuk, pozitif daha metalik bir renk verir.",
            "70'ler-80'ler rock, efekt anları")),
        Map.entry("tremolo", new Guide("Modülasyon",
            "Sesin seviyesini düzenli aralıklarla açıp kısar: eski amfilerin titreşen sesi. Sertlik arttıkça yumuşak dalgadan kesik kesik 'helikopter' sesine döner.",
            "Zincirin sonlarına doğru, delay ve reverb'den önce.",
            "Hızı şarkının temposuna yakın ayarla, dalga ritimle birlikte nefes alsın.",
            "Surf, rockabilly, blues, ambient")),
        Map.entry("delay", new Guide("Zaman",
            "Çaldığını gecikmeyle tekrarlar: tek bir yankıdan (slapback) uzayıp giden tekrarlara kadar. Solo sesine derinlik verir.",
            "Sonlarda: reverb'den önce.",
            "Tekrar %20-35 ve Karışım %20-25 çalarken duyulup mikste kaybolmaz. Noktalı sekizlik süre 'ambient rock' sesidir.",
            "Solo, ambient, U2 tarzı riffler, rockabilly")),
        Map.entry("reverb", new Guide("Zaman",
            "Sesi bir odada, salonda ya da katedralde çalıyormuş gibi duyurur: ses arkasında yumuşak bir kuyruk bırakır.",
            "Zincirin en sonu.",
            "Kayıtta az kullan (Karışım %15-25): fazla reverb mikste sesi geriye iter, sonra eklemek her zaman mümkün.",
            "Her tarz; ambient ve shoegaze'de bol")),
        Map.entry("swell", new Guide("Dinamik",
            "Bir duraklamadan sonra başlayan her notanın vuruşunu siler, sesi yavaşça açar: gitarın ses düğmesini serçe parmağınla açıyormuşsun gibi. Keman ya da yaylı çalgı gibi bir giriş.",
            "Başta, drive'dan önce; arkasına delay ve reverb koyunca çok güzel olur.",
            "Hassasiyet notalarını yakalayacak kadar düşük olsun; Yükselme 300-600 ms keman gibi, 1 sn üstü ambient pad gibi.",
            "Ambient, post-rock, film müziği")),
        Map.entry("volume", new Guide("Dinamik",
            "Ses pedalı: sesi kısıp açar. Kulağa eşit gelen (logaritmik) bir eğrisi var, düğmeyi oynatırken çıtırdamaz. En az düğmesi pedalın inebileceği en düşük seviyeyi belirler.",
            "Drive'dan sonra (gain değişmeden sadece ses kısılır), delay ve reverb'den önce (kuyruklar kesilmez).",
            "En az'ı 3-4'e alıp Ses'i kısarak sakin bölümler için hazır bir 'ritim seviyesi' elde edebilirsin.",
            "Her tarz; country ve ambient'te swell için")),
        Map.entry("octave", new Guide("Perde",
            "Çaldığın notanın bir oktav altını ve üstünü ekler. Alt oktav basçı varmış gibi kalın bir taban, üst oktav ise 60'ların oktav fuzz'ı gibi parlak, metalik bir renk verir.",
            "Zincirin başı: drive'dan ve modülasyondan önce, temiz sinyalde en iyi takip eder.",
            "Analog oktav pedalları gibi tek notalarda en iyisidir; akorlarda karışır. Gitarın boyun manyetiği ve ton düğmesini kısmak takibi kolaylaştırır.",
            "Funk, garage rock, Jack White tarzı riffler")),
        Map.entry("pitch", new Guide("Perde",
            "Çaldığını istediğin aralıkta (±12 yarım ton) kaydırır. Karışım düşükken temizle birlikte bir armoni (harmonizer), yüksekken başka perdeden çalan bir gitar olur. İnce ile birkaç cent kaydırmak hafif bir 'detune' kalınlığı verir.",
            "Başta, drive'dan önce: temiz sinyalde daha temiz kayar.",
            "Yarım ton +12 ve Karışım %50: oktav yukarı armoni. -12 ile Karışım %100: gitar basa dönüşür. Yarım tonu çalarken çevirirsen whammy gibi kayar.",
            "Rock soloları, armonili riffler, deneysel")),
        Map.entry("treble", new Guide("Kazanç",
            "60'ların tek transistörlü germanyum tiz yükselticisi: tizi çok, basları az yükseltir. Kirli bir amfinin önünde sesi bandın içinden keserek öne çıkarır.",
            "Zincirin başı, amfi ya da drive'dan önce.",
            "Aralık düşükken (300-600 Hz) daha dolgun, yüksekken (2-3 kHz) daha keskin bir ses verir. Tek başına temiz amfide sert duyulabilir, kirli amfiyle kullan.",
            "60'lar-70'ler İngiliz rock, blues rock")),
        Map.entry("cleandrive", new Guide("Drive",
            "'Şeffaf' overdrive: temiz sesi kırpılmış sesle karıştırır, böylece gitarın kendi karakteri kaybolmaz; ses sadece daha büyük ve itilmiş olur. Gain arttıkça temiz kısım azalır. Altın renkli efsane kutulardan esinlenir.",
            "Drive bölümünün başı; boost gibi başka bir drive'ın önünde de çok kullanılır.",
            "Gain 2-3, Çıkış yüksek: amfiye 'her zaman açık' bir canlılık. Gain'i açınca hafif kirli bir blues/rock sesi.",
            "Blues, indie, country, rock")),
        Map.entry("metal", new Guide("Drive",
            "Yüksek gain'li metal distortion: kırpmadan önce basları keserek sıkı bir taban, iki sert kırpma katmanıyla yoğun bir ses duvarı. Orta frekansı ve yerini ayrı ayrı ayarlayabilirsin.",
            "Drive bölümünde; önüne gürültü kapısı koymak neredeyse şarttır.",
            "Orta'yı biraz yükseltip Orta frek. 700-900 Hz'de tutmak mikste riffleri duyurur. Gain'i 10'a dayamak yerine 6-8 daha net.",
            "Metal, thrash, djent, metalcore")),
        Map.entry("acoustic", new Guide("Amfi",
            "Elektro gitarı akustiğe yaklaştırır: manyetiğin kalın orta frekanslarını oyar, akustik gövdenin bas rezonansını ve parlak, havadar tizleri ekler, biraz da 'ahşap' tını katar.",
            "Amfi ve kabin yerine kullan (onlarla birlikte değil); kompresörden sonra.",
            "Boyun manyetiğiyle ve temiz çal. Gövde fazla gelirse kıs; arkasına az bir reverb koymak gerçekçiliği artırır.",
            "Akustik bölümler, pop, folk")),
        Map.entry("geq", new Guide("EQ",
            "7 bantlı grafik EQ: 100 Hz'den 6,4 kHz'e kadar her oktavı ayrı ayrı ±15 dB ayarlarsın, bir de genel seviye. Klasik grafik EQ pedallarının bantları.",
            "Drive'dan önce (drive'ın rengini değiştirir) ya da amfiden sonra (son ton ayarı).",
            "800 Hz ve 1,6k'yı biraz kaldırıp Seviye'yi açmak klasik bir solo boost'tur. Uğultu varsa 200'ü, cızırtı varsa 6,4k'yı kıs.",
            "Her tarz")),
        Map.entry("lofi", new Guide("Deneysel",
            "Bit sayısını ve örnekleme hızını düşürür: tozlu, grenli, eski sampler ya da bozuk oyun konsolu sesi.",
            "Zincirde istediğin yerde; reverb'den önce daha 'kayıt gibi', sonra daha bozuk duyulur.",
            "Bit 8-10 ve Örnekleme 8-11 kHz hafif 'lo-fi', Bit 3-4 tam dijital bozulma. Karışım ile temizle harmanla.",
            "Lo-fi, chiptune, indie, deneysel")),
        Map.entry("ringmod", new Guide("Deneysel",
            "Gitarı bir sinüs dalgasıyla çarpar: notalar yerine frekansların toplamı ve farkı duyulur. Çan gibi, robotik, akortsuz sesler. Gezinme frekansı yavaşça oynatır.",
            "Drive'dan sonra ya da modülasyonun yanında.",
            "Düşük frekans (20-60 Hz) tremolo gibi titrer; 200 Hz üstü çan ve robot sesine döner. Tek notalarda en ilginç sonucu verir.",
            "Deneysel, stoner, sci-fi efektleri")),
        Map.entry("vibe", new Guide("Modülasyon",
            "60'ların sonunun nabız gibi atan, sulu dalgalanması. Aslında bir lambanın dört ışık sensörünü yakıp söndürmesiyle çalışır; aşamalar eşit olmadığı için phaser'dan farklı, daha düzensiz bir 'kalp atışı' vardır.",
            "Drive'dan sonra (klasik olarak fuzz'ın arkasında), delay'den önce.",
            "Karışım ortada chorus'a benzer, en üstte vibrato olur. Yavaş hız ve yüksek yoğunluk klasik 'sulu' solo sesi.",
            "Psikedelik rock, blues rock, Hendrix ve Gilmour tarzı")),
        Map.entry("doubler", new Guide("Modülasyon",
            "Partiyi iki kez çalıp kaydetmişsin gibi duyurur: birkaç on milisaniye geç ve zamanı hafifçe kayan bir kopya bir yana, orijinal öbür yana gider. Stüdyoda 'double tracking' denen geniş ritim sesi.",
            "Sonlara doğru, delay ve reverb'den önce.",
            "Süre 20-30 ms ve Genişlik yüksek: geniş distortion ritimleri. Kulaklıkla dinleyince fark daha net duyulur.",
            "Rock ve metal ritimleri, pop")),
        Map.entry("vibrato", new Guide("Modülasyon",
            "Sesin perdesini düzenli olarak hafifçe yükseltip alçaltır, şarkıcı vibratosu ya da hafifçe sallanan bir tremolo kolu gibi. Temiz ses karışmaz, bu yüzden chorus'tan farklı olarak 'akort dalgalanması' gibi duyulur.",
            "Modülasyon bölümünde, delay ve reverb'den önce.",
            "Az derinlik ve orta hız eski bant kaydı gibi, çok derinlik ve hız Leslie'ye benzer bir çalkantı verir.",
            "Indie, shoegaze, surf, lo-fi")),
        Map.entry("rotary", new Guide("Modülasyon",
            "Org kayıtlarının dönen hoparlör kabini: tizler dönen bir hornu, baslar dönen bir tamburdan çıkar. Ses yükselip alçalır, perdesi oynar (Doppler) ve sağla sol arasında döner. Hızı değiştirince motorlar gibi yavaşça hızlanıp yavaşlar.",
            "Drive'dan sonra; bu kabinin kendi lambalı amfisi var (Drive düğmesi).",
            "Hız'ı 1 Hz civarından 6 Hz'e çevirmek (yavaş/hızlı geçişi) bu efektin en bilinen hareketidir.",
            "Psikedelik rock, blues, gospel, 70'ler")),
        Map.entry("autopan", new Guide("Modülasyon",
            "Sesi kendiliğinden sağla sol arasında gezdirir: stereo bir tremolo. Kulaklıkta ve stereo mikste etkilidir.",
            "Sonlara doğru, delay ve reverb'den önce ya da sonra.",
            "Hızı temponun bir katına ayarla; yavaş hız ve orta derinlik mikse incelikli bir hareket katar.",
            "Ambient, psikedelik, elektronik")),
        Map.entry("tape", new Guide("Zaman",
            "Bant döngüsüne kaydeden eski eko makineleri: her tekrar biraz daha karanlık, ince ve bant doyumuyla hafif kirli. Bant hızı dalgalanır (Yıpranma), tekrarların perdesi oynar. Tekrar'ı %100 üstüne açınca kendi kendine çoğalır.",
            "Sonlarda, reverb'den önce; bazen amfinin önüne de konur.",
            "Süre'yi çalarken çevirmek tekrarların perdesini kaydırır, bantlı ekoların bilinen hilesidir. Yıpranma %20-40 sıcak, eski bir ses.",
            "Rockabilly, dub, psikedelik, ambient")),
        Map.entry("reverse", new Guide("Zaman",
            "Biraz önce çaldığını tersine çevirip geri getirir: notalar yükselerek gelir, ters çalınan bant gibi. Rüya gibi, gizemli bir ses.",
            "Sonlarda, reverb'den önce.",
            "Süre'yi şarkının bir ölçüsüne yakın ayarla; yavaş ve uzun notalarda en güzel sonucu verir. Karışım %100'de sadece ters ses duyulur.",
            "Psikedelik, ambient, shoegaze, film müziği")),
        Map.entry("looper", new Guide("Looper",
            "Çaldığını kaydedip döngü halinde tekrar tekrar çalar: önce ritmi kaydet, üstüne solo at; ya da katman katman bir parça kur. Ekranında ne yaptığı, döngü süresi ve döngünün neresinde olduğu görünür.",
            "Zincirin en sonu: döngü önündeki efektlerle birlikte kaydedilir. Ton değiştirince Looper yeni tonun sonuna taşınır ve döngü çalmaya devam eder: ritmi bir tonla kaydet, başka tonla solo at.",
            "Ayak düğmesi: 1. bas kayıt, 2. bas döngü çalar, sonra bas: üstüne kayıt / çal. Çift bas: durdur. Klavyeden L ve Shift+L. Kayıt yaparken çalan döngü kayda duyulduğu gibi girer; Kanala aktar düğmesi döngüyü ayrıca kendi kanalına koyar. En uzun döngü 60 sn.",
            "Tek kişilik canlı performans, pratik, beste")));

    /** The order of the groups in the list. */
    private static final List<String> KINDS = List.of(tr("Dinamik"), tr("Perde"), tr("Filtre"), tr("Kazanç"), tr("Drive"), tr("Amfi"), tr("EQ"),
            tr("Deneysel"), tr("Modülasyon"), tr("Zaman"), tr("Looper"));

    private String chosen;
    private final Set<String> inChain;
    private final JTextField search = new JTextField();
    private final JPanel list = Ui.column();
    private final JPanel preview = new JPanel(new BorderLayout());
    private final JPanel info = Ui.column();
    private final FlatButton addButton = FlatButton.primary(tr("Ekle")).icon(Glyph.ADD, 16, Theme.ON_AMBER).height(38);
    private String selected;
    private final List<String> visible = new ArrayList<>();

    private PedalPicker(Window owner, Set<String> inChain) {
        super(owner, tr("Pedal ekle"), ModalityType.APPLICATION_MODAL);
        this.inChain = inChain;
        setIconImages(Theme.appIcons());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.SURFACE);
        root.add(leftPanel(), BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(20, 0));
        right.setOpaque(false);
        right.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        preview.setOpaque(false);
        preview.setPreferredSize(new Dimension(390, 460));
        right.add(preview, BorderLayout.WEST);
        JPanel infoSide = new JPanel(new BorderLayout(0, 12));
        infoSide.setOpaque(false);
        info.setOpaque(false);
        info.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14)); // room for the scroll bar
        infoSide.add(Ui.verticalScroll(info, null), BorderLayout.CENTER);
        FlatButton cancel = FlatButton.secondary(tr("Vazgeç")).height(38);
        cancel.addActionListener(e -> dispose());
        addButton.addActionListener(e -> pick());
        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(addButton);
        infoSide.add(buttons, BorderLayout.SOUTH);
        infoSide.setPreferredSize(new Dimension(380, 460));
        right.add(infoSide, BorderLayout.CENTER);
        root.add(right, BorderLayout.CENTER);
        setContentPane(root);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> pick(), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> step(1), KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> step(-1), KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        fillList();
        if (!visible.isEmpty()) select(visible.get(0));
        pack();
        setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(search::requestFocusInWindow);
    }

    /** Shows the window; returns the chosen pedal id or null. inChain: ids already in the tone. */
    static String show(java.awt.Component parent, Set<String> inChain) {
        Window w = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        PedalPicker p = new PedalPicker(w, inChain);
        p.setVisible(true);
        return p.chosen;
    }

    private void pick() {
        if (selected == null) return;
        chosen = selected;
        dispose();
    }

    private void step(int dir) {
        int i = visible.indexOf(selected) + dir;
        if (i >= 0 && i < visible.size()) select(visible.get(i));
    }

    // ---- left: search and list ----

    private JComponent leftPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBackground(Theme.SURFACE_LOW);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE),
                BorderFactory.createEmptyBorder(20, 16, 16, 16)));
        p.setPreferredSize(new Dimension(270, 500));
        JPanel head = Ui.column();
        head.add(Ui.left(Ui.text(tr("Pedallar"), Theme.HEADLINE_MD, Theme.TEXT)));
        head.add(Ui.gap(2));
        head.add(Ui.left(Ui.text(tr("{0} pedal · seç, incele, ekle", BuiltIns.PEDALS.size()), Theme.LABEL_SM, Theme.TEXT_MUTED)));
        head.add(Ui.gap(10));

        search.setFont(Theme.BODY_MD);
        search.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        search.setOpaque(false);
        search.setToolTipText(tr("Ada, türe ya da sese göre: \"drive\", \"yankı\", \"funk\"..."));
        JLabel placeholder = Ui.text(tr("Pedal ara..."), Theme.BODY_MD, Theme.OUTLINE);
        JPanel layered = new JPanel(null) {
            @Override public void doLayout() {
                search.setBounds(0, 0, getWidth(), getHeight());
                placeholder.setBounds(4, 0, getWidth(), getHeight());
            }
            @Override public boolean isOptimizedDrawingEnabled() { return false; }
        };
        layered.setOpaque(false);
        layered.add(search);
        layered.add(placeholder);
        RoundPanel box = new RoundPanel(new BorderLayout(6, 0), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
        box.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
        box.add(new JLabel(new Glyph(Glyph.SEARCH, 18, Theme.TEXT_MUTED)), BorderLayout.WEST);
        box.add(layered, BorderLayout.CENTER);
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void any() {
                placeholder.setVisible(search.getText().isEmpty());
                fillList();
                if (!visible.contains(selected) && !visible.isEmpty()) select(visible.get(0));
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { any(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { any(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { any(); }
        });
        head.add(Ui.full(box, 34));
        p.add(head, BorderLayout.NORTH);
        list.setOpaque(false);
        p.add(Ui.verticalScroll(list, Theme.SURFACE_LOW), BorderLayout.CENTER);
        return p;
    }

    // Case rules of the UI language (Turkish dotted/dotless i only in Turkish).
    private static final Locale TR = guitarstudio.i18n.Lang.english() ? Locale.ROOT : Locale.forLanguageTag("tr");

    private boolean matches(BuiltIns.Pedal p, String q) {
        if (q.isEmpty()) return true;
        Guide g = GUIDES.get(p.id());
        String all = (p.name() + " " + p.id() + " " + p.description() + " "
                + (g == null ? "" : g.kind() + " " + g.what() + " " + g.styles())).toLowerCase(TR);
        for (String word : q.split("\\s+")) if (!all.contains(word)) return false;
        return true;
    }

    private void fillList() {
        list.removeAll();
        visible.clear();
        String q = search.getText().trim().toLowerCase(TR);
        boolean first = true;
        for (String kind : KINDS) {
            boolean header = false;
            for (BuiltIns.Pedal p : BuiltIns.PEDALS) {
                Guide g = GUIDES.get(p.id());
                if (g == null || !g.kind().equals(kind) || !matches(p, q)) continue;
                if (!header) {
                    JLabel k = Ui.text(kind.toUpperCase(TR), Theme.font(java.awt.Font.BOLD, 10), Theme.OUTLINE);
                    k.setBorder(BorderFactory.createEmptyBorder(first ? 0 : 8, 4, 4, 0));
                    list.add(Ui.left(k));
                    header = true;
                    first = false;
                }
                list.add(Ui.full(new Row(p), 44));
                list.add(Ui.gap(3));
                visible.add(p.id());
            }
        }
        if (visible.isEmpty()) list.add(Ui.left(Ui.note(tr("\"{0}\" ile eşleşen pedal yok.", search.getText().trim()), 220)));
        list.add(Box.createVerticalGlue());
        list.revalidate();
        list.repaint();
    }

    /** One pedal in the list: its paint colour, name and short description. */
    private final class Row extends JComponent {
        private final BuiltIns.Pedal pedal;
        private boolean hover;

        Row(BuiltIns.Pedal pedal) {
            this.pedal = pedal;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    select(pedal.id());
                    if (e.getClickCount() == 2) pick();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean on = pedal.id().equals(selected);
            if (on || hover) {
                g.setColor(on ? Theme.CONTAINER_HIGH : Theme.CONTAINER);
                g.fillRoundRect(0, 0, w, h, 8, 8);
            }
            if (on) {
                g.setColor(Theme.AMBER);
                g.fillRoundRect(0, 8, 3, h - 16, 3, 3);
            }
            // a tiny pedal in its colour with a knob and a footswitch
            Color c = new Color(pedal.color());
            int px = 12, py = (h - 30) / 2;
            g.setColor(c);
            g.fillRoundRect(px, py, 22, 30, 5, 5);
            g.setColor(Theme.alpha(Color.WHITE, 0.25f));
            g.drawRoundRect(px, py, 21, 29, 5, 5);
            g.setColor(new Color(0x1A1A1A));
            g.fillOval(px + 7, py + 4, 8, 8);
            g.setColor(new Color(0xC9CCD1));
            g.fillOval(px + 7, py + 19, 8, 8);

            g.setFont(Theme.LABEL_LG);
            g.setColor(on ? Theme.AMBER_LIGHT : Theme.TEXT);
            g.drawString(pedal.name(), 46, h / 2 - 3);
            g.setFont(Theme.BODY_SM);
            FontMetrics sm = g.getFontMetrics();
            g.setColor(Theme.TEXT_MUTED);
            int right = inChain.contains(pedal.id()) ? 58 : 8;
            g.drawString(ToneSwitcher.fit(sm, pedal.description(), w - 46 - right), 46, h / 2 + 13);
            if (inChain.contains(pedal.id())) {
                g.setFont(Theme.font(java.awt.Font.BOLD, 10));
                String s = tr("zincirde");
                int sw = g.getFontMetrics().stringWidth(s);
                g.setColor(Theme.alpha(Theme.TEAL, 0.25f));
                g.fillRoundRect(w - sw - 18, h / 2 - 17, sw + 10, 16, 8, 8);
                g.setColor(Theme.TEAL_LIGHT);
                g.drawString(s, w - sw - 13, h / 2 - 5);
            }
            g.dispose();
        }
    }

    // ---- right: the pedal and its story ----

    private void select(String id) {
        selected = id;
        list.repaint();
        BuiltIns.Pedal p = BuiltIns.pedal(id);
        Guide g = GUIDES.get(id);
        BuiltInPlugin plugin = BuiltIns.create(id);

        // the pedal itself on a small pedalboard; knobs work but nothing is heard
        preview.removeAll();
        Pedalboard board = new Pedalboard();
        board.add(Box.createHorizontalGlue());
        board.add(new PedalView(plugin, 0, 1, new PedalView.Actions() {
            @Override public void move(int index, int dir) {}
            @Override public void remove(int index) {}
            @Override public void changed() {}
        }, false));
        board.add(Box.createHorizontalGlue());
        RoundPanel frame = new RoundPanel(new BorderLayout(), null, Theme.LINE, 8, 0);
        frame.add(board);
        preview.add(frame, BorderLayout.CENTER);
        JLabel hint = Ui.text(tr("Düğmeleri çevirip deneyebilirsin (burada ses çıkmaz)"), Theme.LABEL_SM, Theme.OUTLINE);
        hint.setHorizontalAlignment(JLabel.CENTER);
        hint.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        preview.add(hint, BorderLayout.SOUTH);
        preview.revalidate();
        preview.repaint();

        info.removeAll();
        JPanel title = Ui.flow(10);
        title.add(Ui.text(p.name(), Theme.headline(26), Theme.TEXT));
        Color paint = new Color(p.color());
        Color chip = PedalView.luminance(paint) < 0.35 ? PedalView.mix(paint, Color.WHITE, 0.55f) : paint.brighter(); // dark boxes: readable
        if (g != null) title.add(Ui.chip(g.kind(), Theme.LABEL_SM, chip));
        info.add(Ui.left(title));
        info.add(Ui.gap(4));
        info.add(Ui.left(Ui.text(p.description(), Theme.BODY_MD, Theme.AMBER_LIGHT)));
        info.add(Ui.gap(14));
        if (g != null) {
            info.add(Ui.left(Ui.text(Theme.wrap(g.what(), 340), Theme.BODY_MD, Theme.TEXT)));
            info.add(Ui.gap(16));
        }
        info.add(section(tr("Düğmeler")));
        for (Param prm : plugin.params()) info.add(Ui.full(knobLine(prm)));
        if (g != null) {
            info.add(Ui.gap(14));
            info.add(section(tr("Zincirdeki yeri")));
            info.add(Ui.left(Ui.text(Theme.wrap(g.place(), 340), Theme.BODY_SM, Theme.TEXT_MUTED)));
            info.add(Ui.gap(14));
            RoundPanel tip = new RoundPanel(new BorderLayout(10, 0), Theme.alpha(Theme.TEAL, 0.10f), Theme.alpha(Theme.TEAL, 0.4f), 6, 12);
            tip.add(new JLabel(new Glyph(Glyph.INFO, 18, Theme.TEAL_LIGHT)), BorderLayout.WEST);
            tip.add(Ui.text(Theme.wrap(g.tip(), 290), Theme.BODY_SM, Theme.TEXT), BorderLayout.CENTER);
            info.add(Ui.full(tip));
            info.add(Ui.gap(14));
            info.add(section(tr("Sık duyulduğu tarzlar")));
            info.add(Ui.left(Ui.text(g.styles(), Theme.BODY_SM, Theme.TEXT_MUTED)));
        }
        info.add(Box.createVerticalGlue());
        info.revalidate();
        info.repaint();

        boolean already = inChain.contains(id);
        addButton.setText(already ? tr("Bir tane daha ekle") : tr("Ekle"));
    }

    private static JComponent section(String s) {
        JLabel l = Ui.text(s.toUpperCase(TR), Theme.font(java.awt.Font.BOLD, 11), Theme.OUTLINE);
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        return Ui.left(l);
    }

    /** "Drive   0 – 10   başlangıç 4" */
    private static JComponent knobLine(Param p) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(5, 0, 5, 0)));
        JPanel left = Ui.flow(8);
        JLabel dot = new JLabel(new Glyph(Glyph.TUNE, 14, Theme.AMBER_LIGHT));
        left.add(dot);
        left.add(Ui.text(p.label, Theme.LABEL_LG, Theme.TEXT));
        row.add(left, BorderLayout.WEST);
        String u = p.unit.isEmpty() ? "" : " " + p.unit;
        row.add(Ui.text(num(p.min) + " – " + num(p.max) + u + tr("   ·   başta {0}", num(p.defaultValue) + u), Theme.MONO_SM, Theme.TEXT_MUTED), BorderLayout.EAST);
        return row;
    }

    private static String num(float v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v).replace('.', guitarstudio.i18n.Lang.decimalMark());
    }
}
