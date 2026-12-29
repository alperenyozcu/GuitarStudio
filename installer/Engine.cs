using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Text;
using Microsoft.Win32;

/// A problem the user can read (in both languages).
class SetupException : Exception { public SetupException(string text) : base(text) { } }

class CancelledException : Exception { }

/// What the wizard does: copying, shortcuts, the entry in Windows' "Installed apps", and removing it all.
///
/// Every installed file is written down in kurulum.txt. An update and the uninstaller only ever
/// delete files from that list, so nothing the user put into the folder is lost.
static class Engine
{
    public const string App = "GuitarStudio";
    const string ListName = "kurulum.txt";
    const string StageName = ".yeni";
    const string UninstallKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\" + App;
    const string PrefsKey = @"Software\JavaSoft\Prefs\guitarstudio"; // where the program keeps its language

    public static bool English;

    public static string T(string tr, string en) { return English ? en : tr; }

    public static string Version
    {
        get { Version v = Assembly.GetExecutingAssembly().GetName().Version; return v.Major + "." + v.Minor + "." + v.Build; }
    }

    public static Stream Resource(string name) { return Assembly.GetExecutingAssembly().GetManifestResourceStream(name); }

    /// The setup carries the program; the uninstaller is the same code without it.
    public static bool HasPayload { get { return Array.IndexOf(Assembly.GetExecutingAssembly().GetManifestResourceNames(), "payload.zip") >= 0; } }

    // ---- what is on this computer ----

    /// Folder of the installed program, or null.
    public static string InstalledFolder()
    {
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(UninstallKey))
        {
            string dir = k == null ? null : k.GetValue("InstallLocation") as string;
            return dir != null && File.Exists(Path.Combine(dir, ListName)) ? dir : null;
        }
    }

    public static string InstalledVersion()
    {
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(UninstallKey))
            return k == null ? null : k.GetValue("DisplayVersion") as string;
    }

    public static string DefaultFolder()
    {
        return InstalledFolder() ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", App);
    }

    /// The language chosen in the program before, else that of Windows.
    public static bool StartsInEnglish()
    {
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(PrefsKey))
        {
            string saved = k == null ? null : k.GetValue("language") as string;
            if (saved != null) return saved == "en";
        }
        return System.Globalization.CultureInfo.CurrentUICulture.TwoLetterISOLanguageName != "tr";
    }

    public static long PayloadSize()
    {
        long sum = 0;
        using (ZipArchive zip = new ZipArchive(Resource("payload.zip"), ZipArchiveMode.Read))
            foreach (ZipArchiveEntry e in zip.Entries) sum += e.Length;
        return sum;
    }

    /// Why the program cannot be installed there, or null.
    public static string Problem(string dir, long size)
    {
        if (Environment.OSVersion.Version.Major < 10 || Environment.OSVersion.Version.Build < 17134)
            return T("GuitarStudio Windows 10 (sürüm 1803) ya da daha yenisini ister.", "GuitarStudio needs Windows 10 (version 1803) or newer.");
        try
        {
            if (dir.Length < 4 || !Path.IsPathRooted(dir) || dir.StartsWith("\\") || Path.GetFullPath(dir).TrimEnd('\\') != dir.TrimEnd('\\'))
                return T("Geçerli bir klasör yaz. Örnek: C:\\Programlar\\GuitarStudio", "Enter a valid folder. Example: C:\\Programs\\GuitarStudio");
            if (File.Exists(dir)) return T("Bu adda bir dosya var: başka bir klasör seç.", "There is a file with this name: choose another folder.");
            if (Directory.Exists(dir) && !File.Exists(Path.Combine(dir, ListName)))
                foreach (string f in Directory.GetFileSystemEntries(dir))
                    if (Path.GetFileName(f) != StageName) return T("Bu klasörde başka dosyalar var: boş ya da yeni bir klasör seç.", "This folder has other files in it: choose an empty or a new one.");
            DriveInfo d = new DriveInfo(Path.GetPathRoot(dir));
            if (!d.IsReady) return T("Bu sürücü bulunamadı.", "This drive was not found.");
            // while copying, the old and the new version are both on the disk
            if (d.AvailableFreeSpace < size + 50L * 1024 * 1024) return T("Bu sürücüde yeterli boş yer yok.", "There is not enough free space on this drive.");
        }
        catch (Exception e)
        {
            if (e is ArgumentException || e is NotSupportedException || e is IOException || e is UnauthorizedAccessException)
                return T("Bu klasör kullanılamıyor: başka bir klasör seç.", "This folder cannot be used: choose another one.");
            throw;
        }
        return null;
    }

    /// True while a program from this folder is running (its files cannot be replaced then).
    public static bool IsRunning(string dir)
    {
        string root = dir.TrimEnd('\\') + "\\";
        foreach (string name in new[] { "javaw", "java", App })
            foreach (Process p in Process.GetProcessesByName(name))
                using (p)
                    try { if (p.MainModule.FileName.StartsWith(root, StringComparison.OrdinalIgnoreCase)) return true; }
                    catch (Exception) { } // ended meanwhile, or belongs to another user
        return false;
    }

    static void RefuseWhileRunning(string dir)
    {
        if (IsRunning(dir)) throw new SetupException(T("GuitarStudio şu an açık. Projeni kaydedip kapat, sonra tekrar dene.",
            "GuitarStudio is open. Save your project and close it, then try again."));
    }

    // ---- installing ----

    public static void Install(string dir, bool desktop, bool startMenu, Action<double, string> progress, Func<bool> cancelled)
    {
        dir = dir.TrimEnd('\\');
        RefuseWhileRunning(dir);
        bool existed = Directory.Exists(dir);
        string stage = Path.Combine(dir, StageName);
        List<string> files = new List<string>();
        long size = 0;
        try
        {
            // 1) everything goes to a side folder first: an old version stays whole until all of it is there
            if (Directory.Exists(stage)) Directory.Delete(stage, true);
            Directory.CreateDirectory(stage);
            using (ZipArchive zip = new ZipArchive(Resource("payload.zip"), ZipArchiveMode.Read))
            {
                long total = 0;
                foreach (ZipArchiveEntry e in zip.Entries) total += e.Length;
                byte[] buffer = new byte[1 << 17];
                foreach (ZipArchiveEntry e in zip.Entries)
                {
                    string rel = e.FullName.Replace('/', '\\');
                    if (rel.EndsWith("\\")) continue;
                    if (!Safe(rel)) throw new IOException(rel);
                    string target = Path.Combine(stage, rel);
                    Directory.CreateDirectory(Path.GetDirectoryName(target));
                    using (Stream from = e.Open())
                    using (FileStream to = File.Create(target))
                    {
                        int n;
                        while ((n = from.Read(buffer, 0, buffer.Length)) > 0)
                        {
                            if (cancelled()) throw new CancelledException();
                            to.Write(buffer, 0, n);
                            size += n;
                            progress(0.92 * size / total, rel);
                        }
                    }
                    files.Add(rel);
                }
            }
            if (cancelled()) throw new CancelledException();
            RefuseWhileRunning(dir); // it could have been started meanwhile

            // 2) into place; from here on it is quick and cannot be cancelled
            progress(0.94, T("Dosyalar yerleştiriliyor", "Putting the files in place"));
            List<string> old = ReadList(dir, 'f'), links = ReadList(dir, 's');
            WriteList(dir, Union(old, files), links); // if the power goes out now, the uninstaller still knows every file
            foreach (string rel in files)
            {
                string target = Path.Combine(dir, rel);
                Directory.CreateDirectory(Path.GetDirectoryName(target));
                if (File.Exists(target)) File.Delete(target);
                File.Move(Path.Combine(stage, rel), target);
            }
            Directory.Delete(stage, true);
            HashSet<string> now = new HashSet<string>(files, StringComparer.OrdinalIgnoreCase);
            foreach (string rel in old) if (!now.Contains(rel)) DeleteFile(dir, rel);

            // 3) shortcuts, Windows' list of programs, language
            progress(0.97, T("Kısayollar oluşturuluyor", "Creating the shortcuts"));
            string exe = Path.Combine(dir, App + ".exe");
            foreach (string l in links) if (PointsTo(l, exe)) File.Delete(l);
            links.Clear();
            if (startMenu) links.Add(MakeLink(Environment.GetFolderPath(Environment.SpecialFolder.Programs), exe));
            if (desktop) links.Add(MakeLink(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), exe));
            WriteList(dir, files, links);
            Register(dir, size);
            using (RegistryKey k = Registry.CurrentUser.CreateSubKey(PrefsKey)) k.SetValue("language", English ? "en" : "tr");
            progress(1, "");
        }
        catch (Exception e)
        {
            try
            {
                if (Directory.Exists(stage)) Directory.Delete(stage, true);
                if (!existed && Directory.Exists(dir) && Directory.GetFileSystemEntries(dir).Length == 0) Directory.Delete(dir);
            }
            catch (Exception) { } // the first problem is the one to show
            if (e is UnauthorizedAccessException) throw new SetupException(T("Bu klasöre yazılamıyor: başka bir klasör seç.", "This folder cannot be written to: choose another one."));
            throw;
        }
    }

    static void Register(string dir, long size)
    {
        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(UninstallKey))
        {
            string un = Path.Combine(dir, "Uninstall.exe");
            k.SetValue("DisplayName", App);
            k.SetValue("DisplayVersion", Version);
            k.SetValue("Publisher", "Alperen Yozcu");
            k.SetValue("InstallLocation", dir);
            k.SetValue("DisplayIcon", Path.Combine(dir, App + ".exe"));
            k.SetValue("UninstallString", "\"" + un + "\"");
            k.SetValue("QuietUninstallString", "\"" + un + "\" /silent");
            k.SetValue("EstimatedSize", (int)(size / 1024), RegistryValueKind.DWord);
            k.SetValue("NoModify", 1, RegistryValueKind.DWord);
            k.SetValue("NoRepair", 1, RegistryValueKind.DWord);
        }
    }

    // ---- removing ----

    public static bool IsInstalledIn(string dir) { return File.Exists(Path.Combine(dir, ListName)); }

    /// Removes the program. Projects, tones and settings are not in its folder and stay.
    /// Returns false when files of others are left in the folder.
    public static bool Uninstall(string dir, Action<double, string> progress)
    {
        dir = dir.TrimEnd('\\');
        RefuseWhileRunning(dir);
        if (!IsInstalledIn(dir)) throw new SetupException(T("Bu klasörde kurulu bir GuitarStudio yok.", "GuitarStudio is not installed in this folder."));
        List<string> files = ReadList(dir, 'f');
        string exe = Path.Combine(dir, App + ".exe");
        foreach (string l in ReadList(dir, 's')) if (PointsTo(l, exe)) File.Delete(l);
        for (int i = 0; i < files.Count; i++)
        {
            progress((double)i / files.Count, files[i]);
            DeleteFile(dir, files[i]);
        }
        File.Delete(Path.Combine(dir, ListName)); // last: after a problem it can be started again
        using (RegistryKey k = Registry.CurrentUser.OpenSubKey(UninstallKey))
            if (k != null && !string.Equals(k.GetValue("InstallLocation") as string, dir, StringComparison.OrdinalIgnoreCase)) return !Directory.Exists(dir);
        Registry.CurrentUser.DeleteSubKeyTree(UninstallKey, false);
        if (Directory.Exists(dir) && Directory.GetFileSystemEntries(dir).Length == 0) Directory.Delete(dir);
        progress(1, "");
        return !Directory.Exists(dir);
    }

    /// Deletes one installed file and the folders that become empty with it.
    static void DeleteFile(string dir, string rel)
    {
        if (!Safe(rel)) return;
        string path = Path.Combine(dir, rel);
        for (int attempt = 0; File.Exists(path); attempt++)
        {
            try
            {
                File.SetAttributes(path, FileAttributes.Normal);
                File.Delete(path);
            }
            catch (Exception e) // the uninstaller itself needs a moment to end, virus scanners hold files briefly
            {
                if (!(e is IOException || e is UnauthorizedAccessException) || attempt >= 20) throw;
                System.Threading.Thread.Sleep(150);
            }
        }
        for (string d = Path.GetDirectoryName(path); d.Length > dir.Length && Directory.Exists(d); d = Path.GetDirectoryName(d))
        {
            if (Directory.GetFileSystemEntries(d).Length > 0) break;
            Directory.Delete(d);
        }
    }

    // ---- the list of installed files ("f" lines) and shortcuts ("s" lines) ----

    static bool Safe(string rel) { return rel.Length > 0 && !Path.IsPathRooted(rel) && !rel.Contains(".."); }

    static List<string> ReadList(string dir, char kind)
    {
        List<string> list = new List<string>();
        string file = Path.Combine(dir, ListName);
        if (File.Exists(file))
            foreach (string l in File.ReadAllLines(file, Encoding.UTF8)) if (l.Length > 2 && l[0] == kind && l[1] == ' ') list.Add(l.Substring(2));
        return list;
    }

    static void WriteList(string dir, List<string> files, List<string> links)
    {
        List<string> lines = new List<string>();
        lines.Add("# " + App + " " + Version + ": installed files, needed by Uninstall.exe");
        foreach (string f in files) lines.Add("f " + f);
        foreach (string s in links) lines.Add("s " + s);
        File.WriteAllLines(Path.Combine(dir, ListName), lines, Encoding.UTF8);
    }

    static List<string> Union(List<string> a, List<string> b)
    {
        HashSet<string> seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        List<string> all = new List<string>();
        foreach (string s in a) if (seen.Add(s)) all.Add(s);
        foreach (string s in b) if (seen.Add(s)) all.Add(s);
        return all;
    }

    // ---- shortcuts ----

    [ComImport, Guid("00021401-0000-0000-C000-000000000046")]
    class ShellLink { }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown), Guid("000214F9-0000-0000-C000-000000000046")]
    interface IShellLinkW
    {
        void GetPath([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder file, int max, IntPtr data, uint flags);
        void GetIDList(out IntPtr list);
        void SetIDList(IntPtr list);
        void GetDescription([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder name, int max);
        void SetDescription([MarshalAs(UnmanagedType.LPWStr)] string name);
        void GetWorkingDirectory([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder dir, int max);
        void SetWorkingDirectory([MarshalAs(UnmanagedType.LPWStr)] string dir);
        void GetArguments([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder args, int max);
        void SetArguments([MarshalAs(UnmanagedType.LPWStr)] string args);
        void GetHotkey(out short key);
        void SetHotkey(short key);
        void GetShowCmd(out int cmd);
        void SetShowCmd(int cmd);
        void GetIconLocation([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder path, int max, out int icon);
        void SetIconLocation([MarshalAs(UnmanagedType.LPWStr)] string path, int icon);
        void SetRelativePath([MarshalAs(UnmanagedType.LPWStr)] string path, uint reserved);
        void Resolve(IntPtr window, uint flags);
        void SetPath([MarshalAs(UnmanagedType.LPWStr)] string file);
    }

    /// A shortcut to the program. One with the same name that starts something else is left alone.
    static string MakeLink(string folder, string exe)
    {
        Directory.CreateDirectory(folder);
        string path = Path.Combine(folder, App + ".lnk");
        for (int i = 2; File.Exists(path) && !PointsTo(path, exe); i++) path = Path.Combine(folder, App + " (" + i + ").lnk");
        IShellLinkW link = (IShellLinkW)new ShellLink();
        link.SetPath(exe);
        link.SetWorkingDirectory(Path.GetDirectoryName(exe));
        link.SetIconLocation(exe, 0);
        link.SetDescription(App);
        ((IPersistFile)link).Save(path, true);
        return path;
    }

    static bool PointsTo(string path, string exe)
    {
        if (!File.Exists(path)) return false;
        try
        {
            IShellLinkW link = (IShellLinkW)new ShellLink();
            ((IPersistFile)link).Load(path, 0);
            StringBuilder target = new StringBuilder(1024);
            link.GetPath(target, target.Capacity, IntPtr.Zero, 0);
            return string.Equals(target.ToString(), exe, StringComparison.OrdinalIgnoreCase);
        }
        catch (Exception) { return false; }
    }
}
