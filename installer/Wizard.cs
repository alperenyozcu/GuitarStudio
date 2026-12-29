using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Threading;
using IOPath = System.IO.Path;
using Path = System.Windows.Shapes.Path;

/// GuitarStudio-Setup.exe and Uninstall.exe.
///   /silent             no window (exit code 0 = done)
///   /dir="C:\folder"    where to install
///   /lang=tr|en         language of the wizard and of the program
///   /nodesktop /nostartmenu
static class Program
{
    [STAThread]
    static int Main(string[] args)
    {
        string dir = null, from = null;
        bool silent = false, desktop = true, startMenu = true;
        Engine.English = Engine.StartsInEnglish();
        foreach (string a in args)
        {
            string l = a.ToLowerInvariant();
            if (l == "/silent") silent = true;
            else if (l == "/nodesktop") desktop = false;
            else if (l == "/nostartmenu") startMenu = false;
            else if (l.StartsWith("/lang=")) Engine.English = l == "/lang=en";
            else if (l.StartsWith("/dir=")) dir = a.Substring(5).Trim('"').TrimEnd('\\');
            else if (l.StartsWith("/from=")) from = a.Substring(6).Trim('"').TrimEnd('\\');
        }
        bool remove = !Engine.HasPayload;
        string self = System.Reflection.Assembly.GetExecutingAssembly().Location;
        if (remove && from == null)
        {
            // a running program cannot delete itself: go on from a copy in the temporary folder
            string copy = IOPath.Combine(IOPath.GetTempPath(), "GuitarStudio-Uninstall-" + Guid.NewGuid().ToString("N").Substring(0, 8) + ".exe");
            File.Copy(self, copy);
            Process.Start(new ProcessStartInfo(copy, "/from=\"" + IOPath.GetDirectoryName(self).TrimEnd('\\') + "\"" + (silent ? " /silent" : "")) { UseShellExecute = false, WorkingDirectory = IOPath.GetTempPath() });
            return 0;
        }
        try
        {
            if (silent)
            {
                try
                {
                    if (remove) Engine.Uninstall(from, delegate { });
                    else
                    {
                        string to = dir ?? Engine.DefaultFolder(), wrong = Engine.Problem(to, Engine.PayloadSize());
                        if (wrong != null) throw new SetupException(wrong);
                        Engine.Install(to, desktop, startMenu, delegate { }, delegate { return false; });
                    }
                    return 0;
                }
                catch (Exception e)
                {
                    Console.Error.WriteLine(e.Message);
                    return 1;
                }
            }
            Wizard w = new Wizard(remove ? from : dir ?? Engine.DefaultFolder(), remove);
            new Application().Run(w);
            return w.Finished ? 0 : 1;
        }
        finally
        {
            if (remove) // the copy in the temporary folder
                Process.Start(new ProcessStartInfo("cmd.exe", "/c ping -n 3 127.0.0.1 >nul & del \"" + self + "\"") { UseShellExecute = false, CreateNoWindow = true });
        }
    }
}

/// The window, in the look of the program: steps on the left, the current page on the right.
class Wizard : Window
{
    static readonly Brush Surface = Paint("#101418"), Lowest = Paint("#0B0E13"), Low = Paint("#191C21"), Card = Paint("#1D2025"),
        Line = Paint("#2E3036"), Outline = Paint("#75777D"), Ink = Paint("#E1E2E9"), Muted = Paint("#A9ABB2"),
        Amber = Paint("#F59E0B"), AmberLight = Paint("#FFC174"), OnAmber = Paint("#2A1700"), Green = Paint("#22C55E"), Wrong = Paint("#FFB4AB");

    static Brush Paint(string hex) { return (Brush)new BrushConverter().ConvertFromString(hex); }

    static string T(string tr, string en) { return Engine.T(tr, en); }

    public bool Finished;
    readonly bool remove;
    readonly long size;
    string dir;
    bool desktop = true, startMenu = true, start = true;
    internal int page;                       // 0 welcome, 1 folder (setup only), 2 working, 3 done
    string error;
    bool working;
    volatile bool cancel;
    bool leftovers;

    readonly FontFamily body, head;
    readonly StackPanel steps = new StackPanel();
    readonly Grid content = new Grid();
    readonly StackPanel buttons = new StackPanel();
    readonly Canvas wave = new Canvas();
    ProgressBar bar;
    TextBlock percent, current;
    DateTime lastShown;

    public Wizard(string dir, bool remove)
    {
        this.dir = dir;
        this.remove = remove;
        size = remove ? 0 : Engine.PayloadSize();
        body = Font("Geist-Regular.ttf", "Geist", "Geist-SemiBold.ttf");
        head = Font("SpaceGrotesk-Bold.ttf", "Space Grotesk", null);

        Title = remove ? T("GuitarStudio'yu kaldır", "Uninstall GuitarStudio") : T("GuitarStudio kurulumu", "GuitarStudio setup");
        Width = 780;
        Height = 520;
        WindowStyle = WindowStyle.None;
        ResizeMode = ResizeMode.CanMinimize;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;
        Background = Surface;
        Foreground = Ink;
        FontFamily = body;
        FontSize = 14;
        UseLayoutRounding = true;
        TextOptions.SetTextFormattingMode(this, TextFormattingMode.Display);
        Resources = (ResourceDictionary)XamlReader.Parse(Styles);
        BitmapFrame logo = Logo();
        Icon = logo;

        // left: logo, steps, sound wave
        DockPanel side = new DockPanel { Background = Low, Width = 236, LastChildFill = true };
        StackPanel brand = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(24, 28, 0, 36) };
        brand.Children.Add(new Image { Source = logo, Width = 40, Height = 40 });
        TextBlock name = new TextBlock { FontFamily = head, FontWeight = FontWeights.Bold, FontSize = 20, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) };
        name.Inlines.Add(new System.Windows.Documents.Run("Guitar") { Foreground = Ink });
        name.Inlines.Add(new System.Windows.Documents.Run("Studio") { Foreground = AmberLight });
        brand.Children.Add(name);
        DockPanel.SetDock(brand, Dock.Top);
        side.Children.Add(brand);
        wave.Height = 90;
        wave.Margin = new Thickness(24, 0, 24, 28);
        DockPanel.SetDock(wave, Dock.Bottom);
        side.Children.Add(wave);
        steps.Margin = new Thickness(24, 0, 12, 0);
        side.Children.Add(steps);
        MakeWave();

        // right: window buttons, page, buttons
        DockPanel main = new DockPanel { LastChildFill = true };
        StackPanel top = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right };
        top.Children.Add(WindowButton("M 0 6 L 10 6", T("Küçült", "Minimize"), delegate { WindowState = WindowState.Minimized; }));
        top.Children.Add(WindowButton("M 0 0 L 10 10 M 10 0 L 0 10", T("Kapat", "Close"), delegate { Close(); }));
        DockPanel.SetDock(top, Dock.Top);
        main.Children.Add(top);
        buttons.Orientation = Orientation.Horizontal;
        buttons.HorizontalAlignment = HorizontalAlignment.Right;
        buttons.Margin = new Thickness(0, 0, 36, 28);
        DockPanel.SetDock(buttons, Dock.Bottom);
        main.Children.Add(buttons);
        content.Margin = new Thickness(36, 6, 36, 12);
        main.Children.Add(content);

        DockPanel all = new DockPanel();
        DockPanel.SetDock(side, Dock.Left);
        all.Children.Add(side);
        all.Children.Add(main);
        Content = new Border { BorderBrush = Line, BorderThickness = new Thickness(1), Background = Surface, Child = all };
        MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); };
        Closing += delegate(object s, System.ComponentModel.CancelEventArgs e)
        {
            if (!working) return;
            e.Cancel = true; // the copied files are taken back first
            cancel = !remove;
        };
        Show(0);
    }

    // ---- pages ----

    internal void Show(int p)
    {
        page = p;
        content.Children.Clear();
        buttons.Children.Clear();
        ShowSteps();
        StackPanel box = new StackPanel();
        content.Children.Add(box);
        if (remove) RemovePage(box);
        else if (p == 0) Welcome(box);
        else if (p == 1) Folder(box);
        else if (p == 2) Working(box, T("Kuruluyor", "Installing"), T("Birkaç saniye sürer.", "This takes a few seconds."));
        else Done(box);
        content.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(180)));
    }

    void ShowSteps()
    {
        steps.Children.Clear();
        string[] names = remove ? new[] { T("Onay", "Confirm"), T("Kaldırma", "Removing"), T("Bitti", "Done") }
            : new[] { T("Hoş geldin", "Welcome"), T("Konum", "Location"), T("Kurulum", "Installing"), T("Bitti", "Done") };
        int now = remove && page > 0 ? page - 1 : page;
        for (int i = 0; i < names.Length; i++)
        {
            bool done = i < now || (i == now && page == 3);
            Grid mark = new Grid { Width = 26, Height = 26 };
            mark.Children.Add(new Ellipse { Fill = done ? Green : i == now ? Amber : Brushes.Transparent, Stroke = done || i == now ? null : Line, StrokeThickness = 1.5 });
            if (done) mark.Children.Add(new Path { Data = Geometry.Parse("M 8 13.5 L 11.5 17 L 18 10"), Stroke = Lowest, StrokeThickness = 2 });
            else mark.Children.Add(new TextBlock { Text = (i + 1).ToString(), FontWeight = FontWeights.SemiBold, FontSize = 12, Foreground = i == now ? OnAmber : Outline, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center });
            StackPanel row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 0, 0, 18) };
            row.Children.Add(mark);
            row.Children.Add(new TextBlock { Text = names[i], Margin = new Thickness(12, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center, Foreground = i == now ? Ink : Muted, FontWeight = i == now ? FontWeights.SemiBold : FontWeights.Normal });
            steps.Children.Add(row);
        }
    }

    void Welcome(StackPanel box)
    {
        string old = Engine.InstalledFolder() == null ? null : Engine.InstalledVersion();
        bool same = old == Engine.Version;
        box.Children.Add(Heading(old == null ? T("GuitarStudio'ya hoş geldin", "Welcome to GuitarStudio")
            : same ? T("GuitarStudio zaten kurulu", "GuitarStudio is already installed") : T("GuitarStudio'yu güncelle", "Update GuitarStudio")));
        box.Children.Add(Text(old == null
            ? T("Gitarını kaydet, tonlarını kur, altlık ekle, videonu çek ve canlı yayın yap. Bu sihirbaz programı bilgisayarına kurar.",
                "Record your guitar, build your tones, add backing tracks, shoot your video and go live. This wizard installs the program on your computer.")
            : same ? T("Sürüm " + old + " bilgisayarında kurulu. Devam edersen yeniden kurulur; projelerin, tonların ve ayarların aynen kalır.",
                "Version " + old + " is on your computer. If you go on it is installed again; your projects, tones and settings stay as they are.")
            : T("Bilgisayarında " + old + " sürümü kurulu. Sürüm " + Engine.Version + " onun yerine kurulur; projelerin, tonların ve ayarların aynen kalır.",
                "Version " + old + " is installed on your computer. Version " + Engine.Version + " takes its place; your projects, tones and settings stay as they are."), Muted));

        box.Children.Add(Label(T("Dil", "Language"), 26));
        StackPanel langs = new StackPanel { Orientation = Orientation.Horizontal };
        langs.Children.Add(Choice("Türkçe", !Engine.English, delegate { SetLanguage(false); }));
        langs.Children.Add(Choice("English", Engine.English, delegate { SetLanguage(true); }));
        box.Children.Add(langs);

        Border card = new Border { Background = Card, BorderBrush = Line, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(6), Padding = new Thickness(16, 12, 16, 12), Margin = new Thickness(0, 28, 0, 0) };
        StackPanel facts = new StackPanel();
        facts.Children.Add(Fact(T("Başka program yüklemen gerekmez, Java içindedir", "Nothing else to install, Java is included")));
        facts.Children.Add(Fact(T("Yönetici izni istemez, yalnız senin hesabına kurulur", "No administrator needed, installs for your account only")));
        facts.Children.Add(Fact(T("İstediğin zaman Windows Ayarlar'dan kaldırabilirsin", "Can be removed at any time in Windows Settings")));
        card.Child = facts;
        box.Children.Add(card);

        buttons.Children.Add(Push(T("Vazgeç", "Cancel"), false, delegate { Close(); }));
        buttons.Children.Add(Push(T("Devam", "Next"), true, delegate { error = null; Show(1); }));
    }

    void SetLanguage(bool english)
    {
        Engine.English = english;
        Title = T("GuitarStudio kurulumu", "GuitarStudio setup");
        Show(0);
    }

    void Folder(StackPanel box)
    {
        box.Children.Add(Heading(T("Nereye kurulsun?", "Where should it be installed?")));
        box.Children.Add(Text(T("Önerilen klasör çoğu kişi için uygundur.", "The suggested folder is fine for most people."), Muted));
        box.Children.Add(Label(T("Kurulum klasörü", "Install folder"), 24));
        TextBlock info = Text("", Muted);
        info.FontSize = 12.5;
        info.Margin = new Thickness(0, 8, 0, 0);
        info.MinHeight = 34;
        Button go = Push(Engine.InstalledFolder() == null ? T("Kur", "Install")
            : Engine.InstalledVersion() == Engine.Version ? T("Yeniden kur", "Reinstall") : T("Güncelle", "Update"), true, delegate { Install(); });
        TextBox path = new TextBox { Text = dir };
        Action check = delegate
        {
            string wrong = Engine.Problem(dir, size);
            go.IsEnabled = wrong == null;
            info.Foreground = wrong != null || error != null ? Wrong : Muted;
            info.Text = wrong ?? error ?? T("Gereken yer: ", "Space needed: ") + size / 1024 / 1024 + " MB";
        };
        path.TextChanged += delegate { dir = path.Text.Trim(); error = null; check(); };
        DockPanel row = new DockPanel();
        Button browse = Push(T("Gözat...", "Browse..."), false, delegate
        {
            using (System.Windows.Forms.FolderBrowserDialog d = new System.Windows.Forms.FolderBrowserDialog())
            {
                d.Description = T("GuitarStudio bu klasörün içine kurulur:", "GuitarStudio is installed inside this folder:");
                if (d.ShowDialog() != System.Windows.Forms.DialogResult.OK) return;
                string picked = d.SelectedPath;
                path.Text = string.Equals(IOPath.GetFileName(picked), Engine.App, StringComparison.OrdinalIgnoreCase) ? picked : IOPath.Combine(picked, Engine.App);
            }
        });
        browse.MinWidth = 96;
        DockPanel.SetDock(browse, Dock.Right);
        row.Children.Add(browse);
        row.Children.Add(path);
        box.Children.Add(row);
        box.Children.Add(info);
        check();

        box.Children.Add(Label(T("Kısayollar", "Shortcuts"), 16));
        CheckBox menu = Check(T("Başlat menüsüne ekle", "Add to the Start menu"), startMenu);
        menu.Click += delegate { startMenu = menu.IsChecked == true; };
        CheckBox desk = Check(T("Masaüstüne kısayol koy", "Put a shortcut on the desktop"), desktop);
        desk.Click += delegate { desktop = desk.IsChecked == true; };
        box.Children.Add(menu);
        box.Children.Add(desk);

        buttons.Children.Add(Push(T("Geri", "Back"), false, delegate { Show(0); }));
        buttons.Children.Add(go);
    }

    void Working(StackPanel box, string title, string text)
    {
        box.Children.Add(Heading(title));
        box.Children.Add(Text(text, Muted));
        percent = new TextBlock { Text = "%0", FontFamily = head, FontWeight = FontWeights.Bold, FontSize = 44, Foreground = AmberLight, Margin = new Thickness(0, 48, 0, 10) };
        box.Children.Add(percent);
        bar = new ProgressBar { Maximum = 1 };
        box.Children.Add(bar);
        current = new TextBlock { Foreground = Outline, FontSize = 12, Margin = new Thickness(0, 12, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis };
        box.Children.Add(current);
        if (!remove)
        {
            Button stop = null;
            stop = Push(T("İptal", "Cancel"), false, delegate { cancel = true; stop.IsEnabled = false; });
            buttons.Children.Add(stop);
        }
    }

    internal void Progress(double f, string text)
    {
        // called for every block of a file: the screen needs only some of them
        if (f < 1 && (DateTime.Now - lastShown).TotalMilliseconds < 30) return;
        lastShown = DateTime.Now;
        Dispatcher.BeginInvoke(new Action(delegate
        {
            if (bar == null) return;
            bar.Value = f;
            percent.Text = Engine.English ? (int)(f * 100) + "%" : "%" + (int)(f * 100);
            current.Text = text;
        }));
    }

    void Done(StackPanel box)
    {
        box.Children.Add(Tick());
        box.Children.Add(Heading(T("GuitarStudio hazır", "GuitarStudio is ready")));
        box.Children.Add(Text(T("Gitarını ses kartına tak, programda Aygıtlar ekranından ses kartını seç ve çalmaya başla.",
            "Plug your guitar into the sound card, pick the sound card on the Devices screen and start playing."), Muted));
        CheckBox run = Check(T("GuitarStudio'yu şimdi başlat", "Start GuitarStudio now"), start);
        run.Margin = new Thickness(0, 24, 0, 0);
        run.Click += delegate { start = run.IsChecked == true; };
        box.Children.Add(run);
        buttons.Children.Add(Push(T("Bitir", "Finish"), true, delegate
        {
            if (start)
                try { Process.Start(new ProcessStartInfo(IOPath.Combine(dir, Engine.App + ".exe")) { WorkingDirectory = dir, UseShellExecute = false }); }
                catch (Exception e) { MessageBox.Show(this, e.Message, Engine.App); }
            Close();
        }));
    }

    void RemovePage(StackPanel box)
    {
        if (page == 2)
        {
            Working(box, T("Kaldırılıyor", "Removing"), "");
            return;
        }
        if (page == 3)
        {
            box.Children.Add(Tick());
            box.Children.Add(Heading(T("GuitarStudio kaldırıldı", "GuitarStudio was removed")));
            box.Children.Add(Text(T("Projelerin ve tonların Belgeler\\GuitarStudio klasöründe duruyor.", "Your projects and tones are still in Documents\\GuitarStudio."), Muted));
            if (leftovers) box.Children.Add(Text(T("Program klasöründe sana ait dosyalar var, onlara dokunulmadı: ", "The program folder has files of yours, they were left alone: ") + dir, Muted));
            buttons.Children.Add(Push(T("Kapat", "Close"), true, delegate { Close(); }));
            return;
        }
        box.Children.Add(Heading(T("GuitarStudio kaldırılsın mı?", "Remove GuitarStudio?")));
        box.Children.Add(Text(T("Program ve kısayolları silinir. Projelerin, kayıtların, tonların ve ayarların silinmez; programı yeniden kurarsan kaldığın yerden devam edersin.",
            "The program and its shortcuts are deleted. Your projects, recordings, tones and settings are kept: install it again and go on where you left off."), Muted));
        box.Children.Add(Label(T("Klasör", "Folder"), 24));
        box.Children.Add(Text(dir, Ink));
        if (error != null)
        {
            TextBlock t = Text(error, Wrong);
            t.Margin = new Thickness(0, 20, 0, 0);
            box.Children.Add(t);
        }
        buttons.Children.Add(Push(T("Vazgeç", "Cancel"), false, delegate { Close(); }));
        buttons.Children.Add(Push(T("Kaldır", "Remove"), true, delegate
        {
            Work(delegate { leftovers = !Engine.Uninstall(dir, Progress); }, 0);
        }));
    }

    void Install()
    {
        string to = dir;
        Work(delegate { Engine.Install(to, desktop, startMenu, Progress, delegate { return cancel; }); }, 1);
    }

    /// Runs the job in the background; after a problem the page before is shown again with the reason.
    void Work(Action job, int back)
    {
        error = null;
        cancel = false;
        working = true;
        Show(2);
        Play(true);
        Thread t = new Thread(delegate()
        {
            string wrong = null;
            try { job(); }
            catch (CancelledException) { wrong = T("Kurulum iptal edildi, hiçbir şey değişmedi.", "Setup was cancelled, nothing was changed."); }
            catch (SetupException e) { wrong = e.Message; }
            catch (Exception e) { wrong = T("Olmadı: ", "That did not work: ") + e.Message; }
            Dispatcher.BeginInvoke(new Action(delegate
            {
                working = false;
                Play(false);
                bar = null;
                error = wrong;
                Finished = wrong == null;
                Show(wrong == null ? 3 : back);
            }));
        });
        t.IsBackground = true;
        t.Start();
    }

    // ---- small parts ----

    TextBlock Heading(string s) { return new TextBlock { Text = s, FontFamily = head, FontWeight = FontWeights.Bold, FontSize = 25, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 10) }; }

    static TextBlock Text(string s, Brush c) { return new TextBlock { Text = s, Foreground = c, TextWrapping = TextWrapping.Wrap, LineHeight = 21, Margin = new Thickness(0, 0, 0, 4) }; }

    static TextBlock Label(string s, double above) { return new TextBlock { Text = s, Foreground = Muted, FontSize = 12.5, Margin = new Thickness(0, above, 0, 8) }; }

    static UIElement Fact(string s)
    {
        StackPanel row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 5, 0, 5) };
        row.Children.Add(new Path { Data = Geometry.Parse("M 1 6 L 5 10 L 12 2"), Stroke = Green, StrokeThickness = 2, Width = 14, VerticalAlignment = VerticalAlignment.Center });
        row.Children.Add(new TextBlock { Text = s, FontSize = 13, Margin = new Thickness(12, 0, 0, 0) });
        return row;
    }

    static UIElement Tick()
    {
        Grid g = new Grid { Width = 64, Height = 64, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 24, 0, 24) };
        g.Children.Add(new Ellipse { Fill = Green });
        g.Children.Add(new Path { Data = Geometry.Parse("M 20 33 L 29 42 L 45 24"), Stroke = Lowest, StrokeThickness = 5, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round });
        return g;
    }

    Button Push(string text, bool primary, Action action)
    {
        Button b = new Button { Content = text, MinWidth = 116, Margin = new Thickness(12, 0, 0, 0), Style = (Style)Resources[primary ? "Primary" : "Plain"], IsDefault = primary };
        b.Click += delegate { action(); };
        return b;
    }

    RadioButton Choice(string text, bool on, Action action)
    {
        RadioButton r = new RadioButton { Content = text, IsChecked = on, Margin = new Thickness(0, 0, 10, 0) };
        r.Click += delegate { action(); };
        return r;
    }

    static CheckBox Check(string text, bool on) { return new CheckBox { Content = text, IsChecked = on, Margin = new Thickness(0, 2, 0, 8) }; }

    Button WindowButton(string shape, string name, Action action)
    {
        Button b = new Button { Style = (Style)Resources["Window"], ToolTip = name, Content = new Path { Data = Geometry.Parse(shape), Stroke = Muted, StrokeThickness = 1.2, Width = 11, Height = 11 } };
        System.Windows.Automation.AutomationProperties.SetName(b, name);
        b.Click += delegate { action(); };
        return b;
    }

    // ---- the wave at the bottom left: still, and moving while the wizard works ----

    void MakeWave()
    {
        const int n = 24;
        for (int i = 0; i < n; i++)
        {
            double h = 90 * (0.12 + 0.75 * Math.Abs(Math.Sin(i * 0.55) * Math.Sin(Math.PI * (i + 0.5) / n)));
            Rectangle r = new Rectangle { Width = 4, Height = h, RadiusX = 2, RadiusY = 2, Fill = Amber, Opacity = 0.35, RenderTransformOrigin = new Point(0.5, 0.5), RenderTransform = new ScaleTransform(1, 1) };
            Canvas.SetLeft(r, i * 8);
            Canvas.SetTop(r, 45 - h / 2);
            wave.Children.Add(r);
        }
    }

    void Play(bool on)
    {
        for (int i = 0; i < wave.Children.Count; i++)
        {
            Rectangle r = (Rectangle)wave.Children[i];
            r.Opacity = on ? 0.9 : 0.35;
            DoubleAnimation a = on ? new DoubleAnimation(0.35, 1.1, TimeSpan.FromMilliseconds(320 + i * 53 % 260)) { AutoReverse = true, RepeatBehavior = RepeatBehavior.Forever } : null;
            r.RenderTransform.BeginAnimation(ScaleTransform.ScaleYProperty, a);
        }
    }

    // ---- logo and fonts travel inside the exe ----

    static BitmapFrame Logo()
    {
        BitmapFrame best = null;
        foreach (BitmapFrame f in BitmapDecoder.Create(Engine.Resource("logo.ico"), BitmapCreateOptions.None, BitmapCacheOption.OnLoad).Frames)
            if (best == null || f.PixelWidth > best.PixelWidth) best = f;
        return best;
    }

    /// WPF reads fonts from files only; without them the font of Windows is used.
    static FontFamily Font(string file, string family, string second)
    {
        try
        {
            string folder = IOPath.Combine(IOPath.GetTempPath(), "GuitarStudio-Setup-fonts");
            Directory.CreateDirectory(folder);
            foreach (string f in new[] { file, second })
            {
                if (f == null) continue;
                string path = IOPath.Combine(folder, f);
                using (Stream s = Engine.Resource(f))
                    if (!File.Exists(path) || new FileInfo(path).Length != s.Length)
                        using (FileStream to = File.Create(path)) s.CopyTo(to);
            }
            return new FontFamily(new Uri(folder + "\\"), "./#" + family + ", Segoe UI");
        }
        catch (Exception) { return new FontFamily("Segoe UI"); }
    }

    // ---- looks of the controls ----

    const string Styles = @"
<ResourceDictionary xmlns='http://schemas.microsoft.com/winfx/2006/xaml/presentation' xmlns:x='http://schemas.microsoft.com/winfx/2006/xaml'>
  <Style x:Key='Focus'><Setter Property='Control.Template'><Setter.Value><ControlTemplate>
    <Rectangle Margin='-3' RadiusX='7' RadiusY='7' Stroke='#FFC174' StrokeThickness='1.5'/></ControlTemplate></Setter.Value></Setter></Style>
  <Style x:Key='Plain' TargetType='Button'>
    <Setter Property='Foreground' Value='#E1E2E9'/><Setter Property='Background' Value='#272A2F'/><Setter Property='BorderBrush' Value='#2E3036'/>
    <Setter Property='Height' Value='40'/><Setter Property='FontWeight' Value='SemiBold'/><Setter Property='Cursor' Value='Hand'/>
    <Setter Property='FocusVisualStyle' Value='{StaticResource Focus}'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='Button'>
      <Border x:Name='b' Background='{TemplateBinding Background}' BorderBrush='{TemplateBinding BorderBrush}' BorderThickness='1' CornerRadius='5' Padding='16,0'>
        <ContentPresenter HorizontalAlignment='Center' VerticalAlignment='Center'/></Border>
      <ControlTemplate.Triggers>
        <Trigger Property='IsMouseOver' Value='True'><Setter TargetName='b' Property='Opacity' Value='0.86'/></Trigger>
        <Trigger Property='IsPressed' Value='True'><Setter TargetName='b' Property='Opacity' Value='0.7'/></Trigger>
        <Trigger Property='IsEnabled' Value='False'><Setter TargetName='b' Property='Opacity' Value='0.35'/></Trigger>
      </ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style x:Key='Primary' TargetType='Button' BasedOn='{StaticResource Plain}'>
    <Setter Property='Background' Value='#F59E0B'/><Setter Property='BorderBrush' Value='#F59E0B'/><Setter Property='Foreground' Value='#2A1700'/></Style>
  <Style x:Key='Window' TargetType='Button'>
    <Setter Property='Width' Value='46'/><Setter Property='Height' Value='36'/><Setter Property='Focusable' Value='False'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='Button'>
      <Border x:Name='b' Background='Transparent'><ContentPresenter HorizontalAlignment='Center' VerticalAlignment='Center'/></Border>
      <ControlTemplate.Triggers><Trigger Property='IsMouseOver' Value='True'><Setter TargetName='b' Property='Background' Value='#32353A'/></Trigger></ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style TargetType='RadioButton'>
    <Setter Property='Foreground' Value='#A9ABB2'/><Setter Property='Cursor' Value='Hand'/><Setter Property='FocusVisualStyle' Value='{StaticResource Focus}'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='RadioButton'>
      <Border x:Name='b' Background='#0B0E13' BorderBrush='#2E3036' BorderThickness='1' CornerRadius='5' Padding='22,9'><ContentPresenter/></Border>
      <ControlTemplate.Triggers><Trigger Property='IsChecked' Value='True'><Setter TargetName='b' Property='BorderBrush' Value='#F59E0B'/>
        <Setter TargetName='b' Property='Background' Value='#272A2F'/><Setter Property='Foreground' Value='#FFC174'/><Setter Property='FontWeight' Value='SemiBold'/></Trigger></ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style TargetType='CheckBox'>
    <Setter Property='Foreground' Value='#E1E2E9'/><Setter Property='Cursor' Value='Hand'/><Setter Property='FocusVisualStyle' Value='{StaticResource Focus}'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='CheckBox'>
      <StackPanel Orientation='Horizontal' Background='Transparent'>
        <Border x:Name='b' Width='20' Height='20' CornerRadius='4' Background='#0B0E13' BorderBrush='#75777D' BorderThickness='1'>
          <Path x:Name='c' Data='M 4 9 L 7.5 12.5 L 14 5.5' Stroke='#2A1700' StrokeThickness='2.2' Visibility='Hidden'/></Border>
        <ContentPresenter Margin='10,0,0,0' VerticalAlignment='Center'/></StackPanel>
      <ControlTemplate.Triggers><Trigger Property='IsChecked' Value='True'><Setter TargetName='b' Property='Background' Value='#F59E0B'/>
        <Setter TargetName='b' Property='BorderBrush' Value='#F59E0B'/><Setter TargetName='c' Property='Visibility' Value='Visible'/></Trigger></ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style TargetType='TextBox'>
    <Setter Property='Foreground' Value='#E1E2E9'/><Setter Property='CaretBrush' Value='#E1E2E9'/><Setter Property='Height' Value='40'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='TextBox'>
      <Border x:Name='b' Background='#0B0E13' BorderBrush='#2E3036' BorderThickness='1' CornerRadius='5' Padding='10,0'>
        <ScrollViewer x:Name='PART_ContentHost' VerticalAlignment='Center'/></Border>
      <ControlTemplate.Triggers><Trigger Property='IsKeyboardFocused' Value='True'><Setter TargetName='b' Property='BorderBrush' Value='#F59E0B'/></Trigger></ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style TargetType='ProgressBar'>
    <Setter Property='Height' Value='8'/>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='ProgressBar'>
      <Grid><Border x:Name='PART_Track' Background='#0B0E13' BorderBrush='#2E3036' BorderThickness='1' CornerRadius='4'/>
        <Border x:Name='PART_Indicator' Background='#F59E0B' CornerRadius='4' HorizontalAlignment='Left'/></Grid>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
</ResourceDictionary>";
}
