package guitarstudio;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.util.List;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;

import guitarstudio.audio.AudioEngine;
import guitarstudio.model.Project;
import guitarstudio.project.ProjectStore;
import guitarstudio.project.RecentProjects;
import guitarstudio.ui.MainWindow;
import guitarstudio.ui.StartScreen;
import guitarstudio.ui.Studio;

/** Program entry point. Start it with run.bat (it sets the path to the ASIO DLL). */
public final class Main {

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        SwingUtilities.invokeLater(() -> start(args));
    }

    /**
     * The command that starts this program again (used after a language change): the same Java
     * and JVM options, then --open project.gstudio or --free ("Projesiz çal"), so the start
     * screen is skipped.
     */
    public static List<String> restartCommand(File project, boolean free) {
        List<String> c = new java.util.ArrayList<>();
        c.add(ProcessHandle.current().info().command()
                .orElse(new File(new File(System.getProperty("java.home"), "bin"), "javaw.exe").getPath()));
        c.addAll(java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
        c.add("-cp");
        c.add(System.getProperty("java.class.path"));
        c.add(Main.class.getName());
        if (free) c.add("--free");
        else if (project != null) { c.add("--open"); c.add(project.getPath()); }
        return c;
    }

    private static void start(String[] args) {
        guitarstudio.ui.Theme.install(); // dark look of the design for every window and dialog
        ToolTipManager.sharedInstance().setInitialDelay(400);

        // the animated intro on a normal start; not when the program restarts itself
        // (--open / --free after a language change) or with -Dguitarstudio.intro=false
        boolean intro = args.length == 0 && !"false".equals(System.getProperty("guitarstudio.intro"));
        if (intro) guitarstudio.ui.Intro.play(() -> launch(args));
        else launch(args);
    }

    private static void launch(String[] args) {
        if (!asioLibraryAvailable()) {
            JOptionPane.showMessageDialog(null,
                    tr("ASIO köprüsü (lib\\jasiohost64.dll) yüklenemedi. Windows ses aygıtları yine kullanılabilir.\n\n")
                            + tr("Programı run.bat ile başlat; dosya lib klasöründe olmalı.\n")
                            + tr("Program 64-bit Java ile çalışmalı."),
                    "GuitarStudio", JOptionPane.ERROR_MESSAGE);
        }

        // start screen: new project, a recent one, or play without a project
        // (skipped when the program restarts itself: --open file or --free)
        StartScreen.Choice choice;
        if (args.length >= 2 && args[0].equals("--open")) choice = new StartScreen.Choice(StartScreen.Action.OPEN, new File(args[1]));
        else if (args.length >= 1 && args[0].equals("--free")) choice = new StartScreen.Choice(StartScreen.Action.FREE_PLAY, null);
        else choice = RecentProjects.showStartScreen() ? StartScreen.show(null) : null;
        // closing the start screen (X or Esc) without choosing anything quits the program;
        // only a start screen switched off ("Açılışta göster") goes on with the last project
        if (choice != null && choice.action == StartScreen.Action.CLOSED) {
            System.exit(0);
            return;
        }
        StartScreen.Action action = choice == null ? StartScreen.Action.CLOSED : choice.action;

        Project project = new Project();
        List<String> problems = List.of();
        File toOpen = action == StartScreen.Action.OPEN ? choice.file
                : action == StartScreen.Action.CLOSED ? RecentProjects.last() // closed or skipped: go on with the last project
                : null;
        boolean ready = false;
        if (toOpen != null && toOpen.isFile()) {
            try {
                problems = ProjectStore.load(project, toOpen);
                ready = true;
            } catch (Exception e) {
                problems = List.of(tr("Proje açılamadı: {0}", e.getMessage()));
            }
        }
        if (!ready) {
            if (action == StartScreen.Action.FREE_PLAY) ProjectStore.createScratch(project);
            else if (action == StartScreen.Action.NEW) ProjectStore.createNew(project, choice.project);
            else ProjectStore.createNew(project);
        }

        // remember real projects for the start screen ("Projesiz çal" sessions are not listed)
        File[] remembered = {null};
        Runnable remember = () -> {
            if (project.folder == null || project.scratch) return;
            File f = new File(project.folder, ProjectStore.FILE_NAME);
            if (!f.equals(remembered[0])) {
                remembered[0] = f;
                RecentProjects.add(f);
            }
        };
        project.onChange(remember);

        AudioEngine engine = new AudioEngine(project);
        Studio studio = new Studio(project, engine);
        studio.plugins.scanAsync(); // find Guitar Rig, BIAS FX... in the background
        MainWindow window = new MainWindow(studio);
        // opens maximized (screen minus the taskbar); the window button brings back 1440x900
        guitarstudio.ui.widgets.WindowButtons.toggleMaximized(window);
        window.setVisible(true);
        studio.saveQuietly();
        remember.run();
        if (project.scratch) studio.message(tr("Projesiz çalıyorsun: kayıtlar saklanmaz. Beğendiğin bir kayıt olursa Ctrl+S ile projeye çevir."));

        if (!problems.isEmpty()) studio.message(String.join("  ·  ", problems));

        // connect to the last used sound card straight away, like FL Studio does
        // (with no ASIO driver installed this is a Windows device, see DevicesScreen)
        if (!window.devices().connect()) window.show("devices");
    }

    private static boolean asioLibraryAvailable() {
        try {
            com.synthbot.jasiohost.AsioDriver.getDriverNames();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
