# Creates GuitarStudio.lnk next to this file: starts the program through GuitarStudio.vbs
# (no console window) and shows the program's logo. build.bat runs this once.
$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$s = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $dir 'GuitarStudio.lnk'))
$s.TargetPath = Join-Path $env:WINDIR 'System32\wscript.exe'
$s.Arguments = '"' + (Join-Path $dir 'GuitarStudio.vbs') + '"'
$s.WorkingDirectory = $dir
$s.IconLocation = (Join-Path $dir 'GuitarStudio.ico') + ',0'
$s.Description = 'GuitarStudio - designed by Alperen Yozcu'
$s.Save()
