' Starts GuitarStudio without a console window.
' (run.bat works too, but Windows shows a black cmd window for a moment with every .bat file.)
' The "GuitarStudio" shortcut next to this file runs this script; build.bat creates it.
Option Explicit
Dim sh, fs, dir
Set sh = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
dir = fs.GetParentFolderName(WScript.ScriptFullName)
sh.CurrentDirectory = dir

If Not fs.FileExists(dir & "\out\guitarstudio\Main.class") Then
    ' first start: compile in a visible window, so an error can be read
    sh.Run "cmd /c build.bat || pause", 1, True
    If Not fs.FileExists(dir & "\out\guitarstudio\Main.class") Then WScript.Quit 1
End If

' the same command as run.bat; 0 = no window
sh.Run "javaw -XX:+UseZGC -Xmx2g -Djava.library.path=lib -cp ""out;lib\JAsioHost.jar;lib\jna.jar;lib\jna-platform.jar"" guitarstudio.Main", 0, False
