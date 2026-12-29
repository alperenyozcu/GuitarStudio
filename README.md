# GuitarStudio

Gitar kayıt programı. Java 17 + Swing. Ses doğrudan ASIO üzerinden (ASIO4ALL, FL Studio ASIO veya ses kartının kendi sürücüsü) ya da ASIO'su olmayan kartlarda Windows'un kendi ses sistemiyle (WASAPI). Kamerayla video da çekilir.

## Çalıştırma

1. **GuitarStudio** kısayoluna (turuncu logolu, proje klasöründe) çift tıkla. İlk açılışta kodu kendisi derler (`build.bat`). Kısayol programı siyah cmd penceresi açmadan başlatır (`GuitarStudio.vbs`); masaüstüne kopyalayabilirsin. `run.bat` da çalışır ama Windows her .bat dosyasında bir anlık cmd penceresi gösterir. Kısayol silinirse `build.bat` yeniden oluşturur.
2. Önce **başlangıç ekranı** açılır (aşağıya bak). Program son kullanılan ses kartına (ilk seferde ASIO4ALL v2) kendiliğinden bağlanır.
3. **Aygıtlar** ekranında gitarı çal: hangi giriş oynuyorsa kanalın girişini o yap.
4. **Kayıt** ekranında kanalın **K** düğmesi açıkken kendini kulaklıktan temiz (efektsiz) duyarsın. **Kayıt** (veya `R`) ile kayda başla. **Metronom** ve **Sayım** yeni projede kapalıdır, üst bardan açılır. Sayım açıksa kayıt bir ölçü sayarak başlar (tempoda vuruşlar, 4/4'te 4 vuruş) ve Kayıt düğmesinin yanında kalan vuruş turuncu sayılır: 4, 3, 2, 1, sonra kayıt.

## Başlangıç ekranı

Açılışta önce 2-3 saniyelik animasyonlu bir **giriş ekranı** gelir (`ui/Intro.java`): logo yaylanarak gelir ve içindeki ekolayzer çubukları oynar, "GuitarStudio" kayarak girer, sağda bir ses dalgası oynatma çizgisinin arkasından "kaydedilir", altta "designed by Alperen Yozcu" belirir ve ince bir çizgi dolar. Animasyonla birlikte bir açılış sesi çalar (`audio/IntroSound.java`, dosya yok, kodla üretilir): önce ters reverb gibi yumuşak bir parıltı yükselir, logo gelirken açık E add9 akoru sıcak bir pena ile alttan üste yavaşça (arp gibi) açılır (Karplus-Strong tel sentezi), "Studio" otururken 12. perde flajoleleri tınlar, programın kendi Delay ve Reverb pedallarıyla genişler ve pencereyle birlikte söner. Windows'un normal ses çıkışından çalar (ASIO değil) ve program açılmadan durur, ASIO4ALL ile çakışmaz; `-Dguitarstudio.introSound=false` ile sessiz olur. Tıklayınca geçilir. Dil değişince program kendini yeniden başlattığında gösterilmez; `-Dguitarstudio.intro=false` ile tamamen kapatılır. Üst çubuğun ortasındaki boşlukta da bir ses dalgası vardır (`ui/widgets/HeaderWave.java`): pencere açılınca soldan sağa parlayan bir oynatma çizgisinin arkasından "kaydedilir", sonra sakin bir resim olarak orada durur (artık hiç çizim yapmaz). Soldaki logonun arkasındaki sıcak ışık da (giriş ekranındaki "güneş") onunla birlikte doğar: önce biraz parlak yükselir, sonra sakin bir parıltıya oturup kalır (`TopBar.LogoGlow`).

Program açılınca seçim ekranı gelir:

- **Yeni proje**: bir pencere açılır: proje adı (öneri `project-NN`), kaydedileceği yer, tempo, ölçü, ilk kanalın adı, metronom ve sayım. Proje menüsündeki **Yeni proje...** aynı pencereyi açar (`ui/NewProjectDialog.java`).
- **Proje aç**: bilgisayardaki bir `project.gstudio` dosyasını seçtirir.
- **Son projeler**: son açılan 12 proje; tıklayınca açılır. Sağ tık: klasörünü göster / listeden kaldır / projeyi sil.
- **✕ (projeyi sil)**: "emin misiniz?" diye sorar (klasör yolu, dosya sayısı ve boyutuyla), sonra projenin klasörünü komple siler: kayıtlar, videolar, ayarlar. Dosyalar Geri Dönüşüm Kutusu'na gider, yanlışlıkla silinen geri alınabilir. Güvenlik için yalnızca kendi klasöründeki proje silinir: proje Masaüstü, Belgeler, İndirilenler gibi bir klasöre ya da `Belgeler\GuitarStudio` köküne kaydedildiyse silmez, klasörü elle silmeni söyler. O an programda açık olan projede ✕ yoktur ("açık" yazar).
- **Projesiz çal**: kaydetmeden sadece çalmak, ton denemek için. Kayıt yine yapılabilir ama geçici klasöre gider; beğendiğin bir kayıt olursa `Ctrl+S` onu kalıcı bir projeye çevirir. Kayıt varken çıkarken ya da başka projeye geçerken sorar.

Program açılırken bu ekranı kapatmak (X ya da `Esc`) programı kapatır, ana pencere açılmaz (program içinden açılan başlangıç ekranını kapatmak ise sadece ekranı kapatır). **Açılışta göster** kapatılırsa program doğrudan son projeyle açılır; ekran **Proje** menüsünden (`Başlangıç ekranı...`) her zaman açılabilir.

## Gecikme

Program sinyale hiçbir şey eklemez: giriş, aynı ASIO tamponunda çıkışa gider. Gecikmeyi yalnızca ASIO tamponu belirler.
Aygıtlar ekranındaki **ASIO panelini aç** düğmesiyle ASIO4ALL panelinden *ASIO Buffer Size*'ı 64-128 örnek yap. Cızırtı olursa bir kademe büyüt. Panel ayrı pencerede değil, programın içinde, düğmenin hemen üstünde açılır (sürücünün kendi penceresi başlık çubuğu alınıp oraya yerleştirilir; **Kapat** ile ya da düğmeye tekrar basarak kapanır, ayarlar kalır). Windows izin vermezse panel eskisi gibi kendi penceresinde açılır.

Altlığa eşlik ederken kaydedilen ses, sürücünün bildirdiği gecikme kadar otomatik olarak geri kaydırılır.

### ASIO'su olmayan ses kartları

**Aygıtlar** ekranındaki **Sürücü** listesinde ASIO sürücülerinin altında bilgisayardaki bütün ses kartları da var (`USB Audio CODEC · Windows`, `Realtek(R) Audio · Windows`...). Windows giriş ve çıkışı ayrı listeler; program ikisini karttaki adına göre eşleştirir.

- Bu yol WASAPI (Windows'un ses arayüzü, paylaşımlı mod): diğer programların sesi kesilmez, örnekleme hızını Windows çevirir.
- ASIO paneli yalnızca ASIO sürücülerinde görünür. Windows kartında onun yerine **Tampon** seçimi var.
- Gecikme ASIO'dan fazladır (yaklaşık 30-45 ms), çünkü Windows kendi tamponunu ekler. Gitarı bilgisayardan dinleyerek çalmak için ASIO4ALL daha iyi.
- **Çıkış** listesinden başka bir hoparlör/kulaklık seçilebilir (ör. giriş USB kartından, çıkış bilgisayarın hoparlöründen).

## Altlık (ses dosyası ekleme)

**Kayıt** ekranında **Ses dosyası ekle (altlık)** düğmesi. Birden fazla dosya seçilebilir, her biri yeni bir kanala başa yerleşir.

**YouTube** düğmesi (hemen yanında): YouTube linkini yapıştır (panoda link varsa kendiliğinden gelir), videonun sesi yeni bir kanala başa yerleşir. Swing içinde tarayıcı (iframe) olmadığı için ses indirilir: ücretsiz, açık kaynak **yt-dlp** aracıyla M4A olarak alınır, Windows çözer, projenin `audio` klasörüne WAV kopyası konur. yt-dlp yoksa ilk seferde sorulur ve `Belgeler\GuitarStudio\tools\yt-dlp.exe` olarak indirilir (PATH ya da `lib\` içindeki de kullanılır). Kod: `audio/YouTubeImport.java`, `Studio.importYouTube()`. Sadece hakkın olan içerikle / kişisel çalışma için kullan.

Dosya ve klasör seçerken (ses dosyası ekle, proje aç, dışa aktarma klasörü, VST klasörü) Windows'un kendi Aç penceresi açılır: Hızlı erişim, OneDrive, arama ve önizleme onda. Pencere koyu temada açılır, başlık çubuğu programın renginde (Windows 11). Windows dışında ya da pencere açılamazsa programın kendi seçicisi kullanılır.

- Desteklenen biçimler: WAV, MP3, M4A/AAC, FLAC, WMA, ALAC, AIFF, AU, MP4/MOV videonun sesi. OGG/Opus, Microsoft Store'daki ücretsiz *Web Media Extensions* yüklüyse açılır (Windows 11'de genelde yüklü).
- WAV ve AIFF Java ile, diğerleri Windows'un kendi çözücüleriyle (Media Foundation) okunur. Ek kütüphane yok.
- Dosya projenin örnekleme hızına çevrilir ve `audio\` klasörüne WAV olarak kopyalanır. Orijinal dosyayı silsen de taşısan da proje bozulmaz.

## Kamera ve video

**Kayıt** ekranında, "Kayıt durunca oluşacaklar" kartındaki **Kamera** düğmesiyle kamera açılır ve küçük bir önizleme çıkar. Birden fazla kamera varsa altından seçilir.

- Kamera açıkken **Kaydet**'e basınca ses ile birlikte video da çekilir. Video projenin `video\` klasörüne sessiz MP4 (H.264) olarak yazılır; ses yine `audio\` klasöründe ham WAV olarak durur.
- Kamera sayımla birlikte başlar. Video, sesle aynı zaman çizgisine otomatik hizalanır (sayım ve çıkış gecikmesi hesaba katılır).
- Kayıt bitince video aynı kartta görünür. **Çal**'a basınca video sesle senkron oynar: görüntü her an duyulan sesin karesini gösterir (çıkış gecikmesi hesaba katılır); çalma çizgisini sürükleyince de o anın karesi çıkar. Kamera açıkken durdurulmuşsa canlı görüntü, çalarken kaydedilen video görünür.
- Kamera açıkken (ya da projede video varken) kanalların altında bir **Video** satırı çıkar: her video, karelerinden oluşan bir film şeridi olarak sesle aynı zaman çizgisinde görünür; kayıt sürerken şerit canlı uzar.
- Video silmek: Video satırında videoya tıklayıp **Del**, sağ tık > **Videoyu sil**, ya da kameranın kartındaki **Sil** düğmesi. MP4 dosyası da diskten silinir; ses kayıtları kalır.
- **Videoya eklenecek kanallar** aynı kartta işaretlenir (Dışa aktar ekranındaki işaretlerle aynıdır, projeyle kaydedilir).
- **Dışa aktar** ekranında **Video (MP4)** seçeneği: hangi video kaydı ve hangi çıktılar:
  - **Sesli video (MP4)**: görüntü + seçilen kanalların sesi (pluginler ve mikser ayarlarıyla), AAC 192 kbit/s. Telefonda, YouTube'da, Instagram'da oynar.
  - **Videonun sesi ayrı** (seçilen ses biçiminde): aynı ses, videonun ilk karesinden başlar ve videoyla aynı uzunluktadır; başka bir programda videonun yanına konunca kayma olmaz.
  - **Sessiz video (MP4)**: sadece görüntü.
- Kamera ve kodlama Windows'un kendi Media Foundation bileşenleriyle yapılır (ek kütüphane yok). Bilgisayarda Intel/NVIDIA/AMD donanım kodlayıcı varsa o kullanılır.

## Canlı yayın

Kayıt ekranında **YouTube** düğmesinin yanındaki **Canlı yayın**: platform seçilir, yayın anahtarı yapıştırılır, **Yayını başlat**. Kamera (yoksa logo) ve ana çıkışın sesi (tüm kanallar, tonlar, pluginler; metronom hariç) RTMP/RTMPS ile gider. 720p, 30 kare/sn, yatay ya da dikey.

- Kodlama ve gönderme ayrı bir işlemde çalışan ücretsiz **FFmpeg** ile yapılır (`Belgeler\GuitarStudio\tools\ffmpeg.exe`, ilk seferde sorulup indirilir, SHA-256 ile doğrulanır). Çalışan ilk donanım kodlayıcı (NVIDIA, AMD, Intel) kullanılır, yoksa x264.
- Bağlantı koparsa kendiliğinden yeniden bağlanır. Yayın anahtarı Windows'un şifrelemesiyle (DPAPI) saklanır; Instagram ve TikTok anahtarı her yayında değiştiği için saklanmaz.
- **Yayını dene (10 sn)** aynı kodlayıcıyla yerel bir video çeker, internete bir şey göndermez.
- Yayındayken **Kaydet**: kanalların altında **Canlı yayın** satırı açılır, yayın `video\canli-*.mp4` olarak (sesli) kaydedilir. İnternet kesintisi bu kaydı etkilemez. **Dışa aktar** ekranında **Canlı yayın kaydı** ile alınır.
- Kod: `live/` (LiveTap: ses motorundan kopya, LiveAudio: saat, LivePicture: görüntü, LiveStream: FFmpeg), `video/LiveRecorder.java`, `ui/LiveDialog.java`.

## Pluginler

**Mikser** ekranında kanalı seç, sağdaki panelde **+ Plugin ekle**ye bas. Her kanalda 5 slot var (FL Studio mikseri gibi), ses yukarıdan aşağı slotlardan geçer.

- **Tonlarım:** Efektler ekranında kaydettiğin tonlar (bir kanalda bir ton).
- **Programın pluginleri:** Gürültü kapısı, Kompresör, EQ, Chorus, Delay, Reverb.
- **Bilgisayardaki pluginler:** 64-bit VST2 dosyaları (Guitar Rig 5, BIAS FX 2...). Standart VST klasörleri açılışta taranır. Başka bir yerdeyse menüden **Plugin klasörü ekle**.
- Slottaki ada tıkla: plugin penceresi açılır. Yuvarlak ışık: aç / kapat (bypass). Sağ tık: sırayı değiştir. ×: slottan çıkar.
- Kayıt her zaman ham alınır. Pluginler dinlerken ve dışa aktarırken uygulanır, yani sesi sonradan değiştirebilirsin.
- VST ayarları proje klasöründeki `plugins\` klasörüne kaydedilir.
- VST3 (.vst3) ve enstrüman (synth) pluginleri desteklenmiyor.

## Efektler ve tonlar

**Efektler** sekmesinde 35 gitar pedalından ton yazılır:

- Dinamik: Gürültü kapısı (vızıltıya sağır algılayıcı: 160 Hz altını dinlemez, şebeke uğultusu tek başına kapıyı açamaz; histerezis: eşikte açılır, 6 dB altında kapanır, sönen notada pır pır etmez), Kompresör, Swell (notalar keman gibi yükselerek gelir), Volume.
- Perde: Octave (bir oktav alt/üst), Pitch Shifter (±12 yarım ton, armoni).
- Filtre: Wah (otomatik wah dahil).
- Kazanç: Boost, Treble Booster.
- Drive: Overdrive (yeşil kutu tarzı), Şeffaf Drive (temizle karışan), Distortion, Metal (ayarlanır orta), Fuzz.
- Amfi: Amfi (gain, bas, orta, tiz, presence, master), Kabin (4x12), Akustik (elektro gitarı akustik gibi duyurur).
- EQ: EQ, Grafik EQ (7 bant).
- Deneysel: Lo-Fi (bit azaltma), Ring Mod.
- Modülasyon: Phaser, Vibe, Chorus, Doubler, Vibrato, Flanger, Rotary (dönen hoparlör), Tremolo, Auto Pan.
- Zaman: Delay, Tape Echo, Reverse Delay, Reverb.
- **Looper**: çaldığını kaydedip döngüde çalar (aşağıda).

- Pedallar gerçek pedal gibi çizilir: boyalı döküm kasa, tırtıllı düğmeler ve ölçek noktaları, LED, metal ayak düğmesi, yanlarda giriş/çıkış jakları, üstte 9V soketi. Pedallar tahtada birbirine açılı fişli kablolarla bağlı görünür: GİRİŞ (gitar) → pedallar → ÇIKIŞ (mikser).
- **+ Pedal ekle** pedal penceresini açar: solda arama kutusu ve türlerine göre pedallar (dinamik, perde, filtre, kazanç, drive, amfi, EQ, deneysel, modülasyon, zaman, looper), ortada seçilen pedalın kendisi (düğmeleri çevrilebilir, ses çıkmaz), sağda ne yaptığı, düğmeleri ve aralıkları, zincirdeki yeri, bir ipucu ve sık duyulduğu tarzlar. Arama ad, tür ya da sese göre çalışır ("drive", "yankı", "funk"). Çift tık ya da **Ekle**.
- **Looper**: ayak düğmesine 1. basış kayıt, 2. basış döngüyü kapatır ve çalar, sonraki basışlar üstüne kayıt / çal arasında geçer; çift basış durdurur. Pedalın ekranında durum, süre ve döngünün neresinde olunduğu görünür. Küçük düğmeler: durdur, son katmanı geri al (tekrar basınca geri gelir), sil, **kanala aktar**. Klavyeden **L** (kayıt / çal / üstüne kayıt) ve **Shift+L** (durdur), Ayarlar'dan değiştirilebilir. En uzun döngü 60 sn. *Katman* düğmesi her üstüne kayıtta eski katmanların ne kadar kalacağını belirler.
  - Ton değiştirince Looper yeni tonun sonuna taşınır ve döngü çalmaya devam eder: ritmi bir tonla kaydedip başka tonla solo atabilirsin.
  - Kayıt sırasında çalan döngü, kanalın efektli kaydına duyulduğu gibi girer. Döngüyü ayrıca kendi kanalına almak için **Kanala aktar**: döngüyü oynatma çizgisinden başlayarak 4 kez arka arkaya yeni bir "Looper" kanalına koyar (efektli haliyle); orada düzenlenebilir ve ayrı kanal olarak dışa aktarılabilir.
- Ses soldan sağa pedallardan geçer. Eklenen pedal her zamanki yerine girer (kapı başta, reverb sonda); oklarla taşınır, × ile çıkar. Ayak düğmesi aç/kapat, düğmeler sürükle veya teker.
- Ekrandaki ton, seçili kanalın plugin slotunda çalan tondur: her değişiklik anında duyulur. **Kaydet** tonu **Tonlarım**'a yazar (`Documents\GuitarStudio\tonlar.properties`, bütün projeler kullanır).
- Sol taraf üç sütunlu bir **ton tarayıcısı**: **Bankalar** (klasörler) · **Ton listesi** · **Detaylar**. Hazır tonlar **Hazır bankalarda** gelir: Temiz, Blues, Rock, Metal, Solo, Funk, Caz, Country, Pop / Indie, Ambient, Deneysel. **Favoriler** yıldızladığın tonları toplar (ton satırındaki yıldıza bas). **Kullanıcı bankaları**: **Tonlarım** (klasöre koymadığın kendi tonların) ve açtığın klasörler (**Yeni banka**; tona sağ tık → **Klasöre taşı**; bankaya sağ tık → adlandır/sil, tonlar silinmez). Çalan ton altın renkte yanar. **Detaylar** sütununda tonun pedallarının küçük resmi, adı, kimin (GuitarStudio / senin tonun), bankası, pedal sayısı, numarası, geçişte olup olmadığı, oluşturulma ve değiştirilme tarihi görünür. Üstteki arama kutusu bütün bankalarda arar (ton adı, banka adı ya da içindeki pedal: "delay" delay'li tonları bulur).
- Kütüphanedeki numaralar bankalara göre gider: önce Temiz bankasının tonları, sonra Blues... en sonda Tonlarım. Ton geçişinin sırası ise **Pedalım**'dır (Ayarlar > Ton geçişleri). Eski sürümden gelen hazır tonlar ilk açılışta kendi bankalarına kendiliğinden konur.
- **Yeni olarak kaydet** ya da listede olmayan bir tonu kaydederken ad ve klasör sorulur; klasör kutusuna yeni bir ad yazmak o klasörü oluşturur.
- Kayıtlı tonlar **Mikser > + Plugin ekle > Tonlarım** menüsünden (klasörler alt menü olarak), ya da **Kayıt** ekranındaki mikserde kanal kartının pedal simgesinden kanala eklenir.
- **Kayıt** ekranında mikserin başlığında işlemci ekranı gibi bir gösterge var: ortada çalan ton ve numarası, solda önceki, sağda sonraki ton. Kanalda harici bir plugin (Guitar Rig, BIAS FX gibi VST) varsa tek bir ton gibi listeye kendiliğinden eklenir (Pedalım'daki tonlardan sonra; Ayarlar > Ton geçişleri'nde de görünür). Aynı anda yalnızca biri çalar: plugine geçince ton kanaldan kalkar, bir tona geçince plugin bypass edilir; "ton + plugin" olmaz. Plugin yüklü kaldığı için geçiş anında olur ve pluginin kendi ayarları korunur. Mikserden kanala yeni bir VST eklenince de o çalar, ton kalkar. Oklarla ya da **→ / ←** tuşlarıyla tonlar arasında geçilir; geçiş tık sesi yapmaz (20 ms yumuşak geçiş). Altındaki **Temizle** tonu kanaldan kaldırır (gitar efektsiz çalar; ton Tonlarım'da kalır). Aynı düğme Efektler ekranında da var.
- 86 hazır ton gelir. İlk 22: (Temiz, Blues crunch, Rock crunch, Hard rock solo, Metal, Modern/djent, Grunge, 60'lar fuzz, Rockabilly slapback, Noktalı sekizlik delay, Funk wah, Surf tremolo, Ambient, Shoegaze, Akustik, Rotary / org, Oktav funk, Metal (Metal pedalı), Keman swell, Lo-fi bant, Looper pratik...). Sonra 64 tonluk koleksiyon (`tone/MoreTones.java`), banka banka: Kristal temiz, Stüdyo temiz, 80'ler temiz chorus, Kırılma eşiği; Teksas blues, Chicago blues, Tweed amfi, Slide blues; Klasik rock (Plexi), 70'ler hard rock, 80'ler stadyum, Punk, Garaj rock; Thrash, Modern metal ritim, Death metal, Metalcore breakdown, Nu metal, Black metal, Stoner / doom; Şarkı söyleyen solo, Shred solo, Fusion solo, Wah solo; Disko funk, Zarf wah, Clavinet funk, Neo-soul; Caz temiz, Bossa nova; Chicken pickin', Western twang; Indie jangle, Dream pop, Synthwave gece; Sonsuz pad, Shimmer, Ters dünya, Post-rock; Robot (ring mod), Bozuk radyo, Bas gitar (oktav)... Hepsinde gürültü kapısı var (gain arttıkça eşiği yüksek), yüksek gain tonlarında EQ ile 80-110 Hz altı kesilir (vızıltı ve çamur büyümesin), seviyeleri eşitlenmiştir (normal gitar sinyalinde yaklaşık -18 dB RMS; ton değiştirince ses zıplamaz). Programın yeni sürümüyle gelen hazır tonlar Tonlarım'a bir kez kendiliğinden eklenir; hiç düzenlemediğin hazır tonların ayarları iyileştirilirse (FactoryTones.REVISION) yenisi kendiliğinden gelir, düzenlediklerine dokunulmaz, ton geçişi listesine eklenmez. Ayarları amfi ve pedal rehberlerindeki yaygın başlangıç değerlerinden alındı; her gitarda biraz farklı duyulur, düğmelerle ince ayar yap. Silinenleri **Hazır tonlar** düğmesi geri getirir.

## Akort

**Akort** sekmesi kromatik bir gitar akort cihazıdır.

- Akort pedalı gibi, ekran açıkken **bütün sesler kısılır** (kayıt ve ölçüler devam eder); başka ekrana geçince sesler kendiliğinden geri gelir. Sağdaki düğmeyle açılabilir.
- Teli tek başına çal: ortada nota (E, A... ve Mi, La...), ibre en yakın notaya uzaklığı cent olarak gösterir (100 cent = yarım ton). ±3 cent içinde yeşil yanar ve **Akortlu** yazar; pesse "teli sıkıştır", tizse "teli gevşet" der. Alttaki strobe şeridi pesse sola, tizse sağa kayar, akortluyken durur.
- Akort düzenleri: Standart, Yarım ton pes, Drop D, Bir ton pes, Drop C, DADGAD, Open G, Open D ve Kromatik. Teller kartında bir tele tıklamak onu kilitler (sadece o tele göre gösterir); akort edilen tellerde ✓ çıkar.
- Referans La (A4) 415–466 Hz arası ayarlanır, varsayılan 440 Hz.
- Perde bulma YIN yöntemiyle yapılır (de Cheveigné ve Kawahara, 2002); denemelerde 55 Hz'den 1 kHz'e kadar hata 1 centin altında.

## Ayarlar

Sağ üstteki dişli simgesi **Ayarlar** ekranını açar. Yanındaki **?** düğmesi **Kullanım kılavuzu** ekranını açar: son kullanıcı için adım adım anlatım (16 bölüm: başlarken, ses kartı ve gecikme, kayıt, altlık ve YouTube, efektler, ton geçişi, pluginler, mikser, video, dışa aktarma, akort, ayarlar, kısayollar, sorun giderme) ve geliştirici bilgileri (Alperen Yozcu, alperenyozcu@hotmail.com; adrese tıklayınca e-posta programı açılır). Solda içindekiler listesi okunan bölümü takip eder. Metin kod değil düz HTML: `src/guitarstudio/help/kilavuz-tr.html` ve `manual-en.html` (dile göre); `build.bat` onları `out\guitarstudio\help\` içine kopyalar. Ekran: `ui/HelpScreen.java`.

- **Kısayollar:** her işin tuşu değiştirilebilir (Değiştir, sonra yeni tuş; Esc vazgeçer). Bir tuş tek işe bağlanır.
- **Dil:** Türkçe (varsayılan) veya English. Seçince proje kaydedilir ve program aynı projeyle yeniden açılır. İngilizce metinler `src/guitarstudio/i18n/en.txt` dosyasında `tr:` / `en:` satır çiftleri olarak durur; çevirisi olmayan metin Türkçe görünür. Kodda arayüz yazıları `Lang.tr("...")` ile yazılır. Kendi kaydettiğin ton adları çevrilmez (yalnızca hazır ton adları çevrilir).
- **Ton geçişleri:** solda bütün tonlar (bankalar klasör olarak, başta kapalı; tıklayınca açılır; üstte arama kutusu), sağda **Pedalım**. Soldaki tonun **Ekle** düğmesi onu Pedalım'ın sonuna koyar (**Pedalda** yazan düğme geri çıkarır). Kayıt ekranındaki ton göstergesinin okları ve Sonraki/Önceki ton tuşları yalnızca Pedalım'daki tonlar arasında, oradaki sırayla geçer; göstergedeki numara tonun Pedalım'daki yeridir. Pedalım'da sıra oklarla değişir, çöp kutusu tonu pedaldan çıkarır (ton silinmez), her tona ayrı tuş verilebilir. USB ayak pedalı (footswitch) tuş gönderiyorsa o tuş atanabilir. Eski sürümde işaretli olan tonlar ilk açılışta Pedalım'a geçer.

## Kısayollar

Varsayılanlar (Ayarlar ekranından değişir):

| Tuş | İş |
| --- | --- |
| Boşluk | Çal / durdur |
| R | Kayıt |
| Home | Başa dön |
| B | Seçili kanalda oynatma çizgisinden böl |
| Del | Seçili kaydı ya da videoyu sil (önce ona tıkla) |
| Ctrl+Z | Kayıtlardaki son düzenlemeyi geri al |
| Ctrl+S | Projeyi kaydet |
| M | Metronom aç / kapat |
| → / ← | Sonraki / önceki ton |
| Ctrl + teker | Yakınlaştır (sabit) |

Bir yazı kutusundayken (BPM, kanal adı) tuşlar yazıya gider; kutunun dışına tıklayınca kısayollar yine çalışır.

Kanal başlığındaki düğmeler: **K** kayda hazır, **S** solo, **M** sustur (mute). Alttaki hızlı mikserde hoparlör simgesi de aynı işi yapar.

- **Kayda özel efektler:** kayda sağ tık → **Efektler**: fade in / fade out, kaydın sesi, sesi eşitle, gürültü kapısı, kompresör, EQ, Lo-Fi, chorus, delay, reverb. Fade, kaydın üst köşelerindeki noktalar sürüklenerek de yapılır; kenarlar sürüklenince kayıt kırpılır. Ses dosyaları değişmez: ayarlar `project.gstudio` içinde durur, efektli ses proje açılırken yeniden hesaplanır (`audio/ClipEffects`).
- **Kayıtta ne duyduysan o kalır:** tonu (ya da plugini) olan bir kanalda kayıt yaparken temiz gitarın yanına tonun çıkardığı ses de kaydedilir. Kayıt sonra hep o sesle çalar, miksaja ve dışa aktarmaya da öyle girer; kayıttan sonra ton değiştirmek ya da Temizle'ye basmak o kaydı değiştirmez, yalnızca yeni çaldıklarını etkiler. Bir kaydı yeni tonla duymak istersen kayda sağ tık → **Kayıttaki efekti kaldır (kanalın tonuyla çal)**: temiz kayıt kanalın o anki tonundan çalar. Dışa aktarmadaki **ham kayıt** seçeneği her zaman temiz gitarı verir.

## Proje klasörü

Varsayılan yer: `Belgeler\GuitarStudio\project-01`

- `project.gstudio`: ayarlar (düz metin)
- `audio\`: ham kayıtlar (kayıt sırasında diske yazılır), tonu ya da plugini olan kanallarda yanlarında `-efekt.wav` (kayıtta duyulan efektli ses) ve eklenen altlıkların kopyaları, hepsi 32 bit float WAV
- `export\`: Dışa aktar ekranından çıkan MP3/WAV ve MP4 dosyaları
- `plugins\`: VST pluginlerinin ayarları
- `video\`: kamera kayıtları (sesi olmayan MP4)

## Dışa aktar

- Ses dosyaları **MP3** (varsayılan) ya da **WAV** olarak yazılır; seçim karışıma, ayrı kanallara ve videonun ayrı sesine uygulanır. Kalite: MP3'te 320 / 256 / 192 / 128 kbit/s, WAV'da 24 bit, 16 bit (CD), 32 bit float. Seçim hatırlanır.
- MP3, Windows'un kendi MP3 kodlayıcısıyla yazılır (Windows 8 ve sonrası); ek program gerekmez.
- **Dışa aktar**'a basınca **Dosya adları** penceresi açılır: oluşacak her ses ve video dosyasının adı değiştirilebilir. Aynı adda dosya varsa uyarır; Windows'un izin vermediği karakterler (`\ / : * ? " < > |`) `-` olur.

## Pencere

Program ekranı kaplayarak (tam boy, görev çubuğu açık) açılır; sağ üstteki düğme 1440x900 pencereye döndürür. Pencerenin çubuğu Windows'un değil programın kendi tasarımıdır: üst bar aynı zamanda başlık çubuğudur (sürükle: taşı, çift tık: ekranı kapla), sağ üstte küçült / ekranı kapla / kapat. Kenarlardan boyutlandırılır; ekranı kaplayınca görev çubuğu açık kalır. Mesaj kutuları ve dosya pencereleri de aynı renkte, logolu ve Türkçe. VST pluginlerinin kendi pencereleri Windows'un çerçevesiyle açılır.

Mikserde son kanalın yanında (kanal yoksa ana çıkışın yanında) kanal boyunda **+ Kanal ekle** kartı vardır.

## Kurulum dosyası (setup.exe)

`build-setup.bat` çift tıklanınca `dist\GuitarStudio-Setup-1.0.0.exe` oluşur (yaklaşık 28 MB, 20-30 saniye; başka sürüm için `build-setup.bat 1.1.0`). Gerekenler: JDK 17 ve Windows'un kendi .NET derleyicisi; GuitarStudio açıkken de çalışır (`out\` klasörüne dokunmaz).

- Kurulum dosyası programı, kendi Java'sını (`jlink` ile küçültülmüş) ve kurulum sihirbazını tek dosyada taşır; kuran kişinin Java yüklemesi gerekmez. Windows 10 (1803) ve sonrası, 64 bit.
- Sihirbaz (`installer/Wizard.cs`, WPF) programın renkleri ve yazı tipleriyle: dil, klasör ve kısayollar, ilerleme, bitiş. Türkçe / İngilizce; seçilen dil programın dili de olur.
- Yönetici izni istemez: `%LOCALAPPDATA%\Programs\GuitarStudio` altına, yalnız o kullanıcıya kurulur. Windows Ayarlar > Uygulamalar listesinde görünür, oradan kaldırılır (`Uninstall.exe`, aynı tasarım).
- Yeni sürüm eskisinin üstüne kurulur. Kurulan dosyalar `kurulum.txt` içinde yazılıdır; güncelleme ve kaldırma yalnız o dosyaları siler. Projeler, tonlar ve ayarlar kalır.
- Sessiz kurulum: `GuitarStudio-Setup-1.0.0.exe /silent /dir="D:\GuitarStudio" /lang=en /nodesktop /nostartmenu`.
- Dosya imzasızdır: indirilen kopyada Windows SmartScreen "bilinmeyen yayımcı" uyarısı gösterebilir (Ek bilgi > Yine de çalıştır).

## Kod yapısı

| Klasör | İçerik |
| --- | --- |
| `src/guitarstudio/audio` | Ses motoru (`AudioEngine`: ASIO; `WindowsAudio`: WASAPI), diske kayıt (`RecordWriter`), metronom, WAV, ses dosyası içe aktarma (`AudioImport`, `MediaFoundation`, `Resampler`), karıştırma, LUFS, MP3 yazma (`Mp3File`), akort için perde bulma (`PitchDetector`) |
| `src/guitarstudio/media` | Windows Media Foundation / COM yardımcıları (`Com`), JNA ile |
| `src/guitarstudio/video` | Kamera (`Camera`), MP4 yazma (`VideoWriter`), sesli video çıkışı (`VideoExport`), sesle senkron gösterim (`VideoPlayer`), zaman çizelgesindeki film şeridi kareleri (`Thumbnails`) |
| `src/guitarstudio/model` | Proje, kanal, kayıt parçası (clip), video kaydı (`VideoTake`) |
| `src/guitarstudio/plugin` | Plugin zinciri: `builtin` (programın efektleri ve 35 gitar pedalı, `Looper`, ortak DSP parçaları `Dsp`, `ToneRack` = slottaki ton), `vst` (VST2 host, JNA ile, C++ yok) |
| `src/guitarstudio/tone` | Ton (pedal zinciri), ton kütüphanesi (`ToneLibrary`), hazır tonlar (`FactoryTones`) |
| `src/guitarstudio/project` | Proje kaydetme / açma, son projeler listesi (`RecentProjects`) |
| `src/guitarstudio/i18n` | Dil desteği: `Lang` (seçili dil, `tr(...)`) ve İngilizce metinler `en.txt` |
| `src/guitarstudio/ui` | Ekranlar ve bileşenler (başlangıç ekranı: `StartScreen`, akort: `TunerScreen`, pedal penceresi: `PedalPicker`, Windows'un Aç penceresi: `FileDialogs`, Efektler: `EffectsScreen`, pedal çizimi `PedalView`, kablolu pedal tahtası `Pedalboard`, Ayarlar: `SettingsScreen`, kısayollar: `Shortcuts`, ton göstergesi: `ToneSwitcher`). Koyu tasarımın renkleri ve yazı tipleri `Theme`, ortak düzen parçaları `Ui`, çizilen bileşenler (düğme, fader, metre, açılır liste...) `widgets`; pencere çerçevesi ve başlık çubuğu `widgets/FlatRootPaneUI`, pencere düğmeleri `widgets/WindowButtons` |
| `lib` | JAsioHost (Java-ASIO köprüsü, LGPL), JNA (Java-DLL köprüsü, Apache 2.0) |
| `fonts` | Tasarımın yazı tipleri: Space Grotesk (başlıklar), Geist (metin), Space Mono (sayılar), hepsi SIL Open Font License; simgeler Material Icons (Apache 2.0). Klasör yoksa program Windows yazı tipleriyle açılır |
