using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Windows.Forms;

/// GuitarStudio.exe of the installed program: starts the Java that was installed with it
/// (the same command as run.bat, in the program's own folder).
static class Launcher
{
    [STAThread]
    static int Main(string[] args)
    {
        string dir = AppDomain.CurrentDomain.BaseDirectory;
        StringBuilder line = new StringBuilder("-XX:+UseZGC -Xmx2g -Djava.library.path=lib "
            + "-cp \"lib\\GuitarStudio.jar;lib\\JAsioHost.jar;lib\\jna.jar;lib\\jna-platform.jar\" guitarstudio.Main");
        foreach (string a in args) line.Append(" \"").Append(a.TrimEnd('\\')).Append('"');
        try
        {
            ProcessStartInfo p = new ProcessStartInfo(Path.Combine(dir, "runtime\\bin\\javaw.exe"), line.ToString());
            p.WorkingDirectory = dir;
            p.UseShellExecute = false;
            Process.Start(p);
            return 0;
        }
        catch (Exception e)
        {
            MessageBox.Show("GuitarStudio: " + e.Message, "GuitarStudio", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
