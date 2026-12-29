# Makes dist\GuitarStudio-Setup-<version>.exe: the program, its own Java and the install wizard in one file.
# Needs only JDK 17 and the .NET compiler that comes with Windows. Works in build\ (not in out\),
# so GuitarStudio can stay open meanwhile.
param([string]$Version = '1.0.0')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Invoke-Tool([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE)" }
}

# JDK: the one of the javac in use
$jdk = $env:JAVA_HOME
if (-not $jdk -or -not (Test-Path "$jdk\jmods")) {
    $line = cmd /c 'java -XshowSettings:properties -version 2>&1' | Where-Object { $_ -match '^\s*java\.home = ' } | Select-Object -First 1
    if ($line) { $jdk = ($line -replace '^\s*java\.home = ', '').Trim() }
}
if (-not $jdk -or -not (Test-Path "$jdk\jmods")) { throw 'JDK 17 (with jlink) was not found: set JAVA_HOME.' }
$csc = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"

$work = Join-Path $root 'build'
if (Test-Path $work) { Remove-Item -Recurse -Force $work }
$app = "$work\app"
New-Item -ItemType Directory -Force "$work\classes", "$app\lib", "$app\fonts", "$root\dist" | Out-Null

Write-Host '1/5 Program'
$cp = 'lib\JAsioHost.jar;lib\jna.jar;lib\jna-platform.jar'
$sources = Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }
[IO.File]::WriteAllLines("$work\sources.txt", [string[]]$sources) # without a BOM
Invoke-Tool "$jdk\bin\javac.exe" @('-encoding', 'UTF-8', '-d', "$work\classes", '-cp', $cp, "@$work\sources.txt")
Copy-Item src\guitarstudio\i18n\*.txt "$work\classes\guitarstudio\i18n\"
New-Item -ItemType Directory -Force "$work\classes\guitarstudio\help" | Out-Null
Copy-Item src\guitarstudio\help\*.html "$work\classes\guitarstudio\help\"
Invoke-Tool "$jdk\bin\jar.exe" @('--create', '--file', "$app\lib\GuitarStudio.jar", '--main-class', 'guitarstudio.Main', '-C', "$work\classes", '.')
Copy-Item lib\*.jar, lib\*.dll, lib\COPYING.LESSER "$app\lib\"
Copy-Item fonts\* "$app\fonts\"
Invoke-Tool "$jdk\bin\java.exe" @('-Djava.awt.headless=true', '-cp', "$work\classes;$cp", 'guitarstudio.ui.IconFile', "$work\logo.ico")

Write-Host '2/5 Java'
# jdk.crypto.ec: HTTPS downloads (yt-dlp, FFmpeg); jdk.charsets: output of Windows programs; localedata: Turkish formats
Invoke-Tool "$jdk\bin\jlink.exe" @('--module-path', "$jdk\jmods", '--output', "$app\runtime", '--strip-debug', '--no-header-files', '--no-man-pages',
    '--add-modules', 'java.base,java.desktop,java.logging,java.management,java.net.http,java.prefs,jdk.crypto.ec,jdk.crypto.mscapi,jdk.charsets,jdk.localedata,jdk.unsupported',
    '--include-locales', 'en,tr')

Write-Host '3/5 GuitarStudio.exe, Uninstall.exe'
$info = "$work\info.cs"
$text = @"
[assembly: System.Reflection.AssemblyTitle("GuitarStudio")]
[assembly: System.Reflection.AssemblyProduct("GuitarStudio")]
[assembly: System.Reflection.AssemblyCompany("Alperen Yozcu")]
[assembly: System.Reflection.AssemblyVersion("$Version.0")]
[assembly: System.Reflection.AssemblyFileVersion("$Version.0")]
"@
[IO.File]::WriteAllText($info, $text)
$common = @('/nologo', '/utf8output', '/optimize+', '/target:winexe', '/platform:x64', '/codepage:65001', "/win32icon:$work\logo.ico", '/win32manifest:installer\app.manifest')
Invoke-Tool $csc ($common + @("/out:$app\GuitarStudio.exe", '/r:System.Windows.Forms.dll', 'installer\Launcher.cs', $info))
$wpf = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\WPF"
$wizard = $common + @("/lib:$wpf", '/r:PresentationFramework.dll', '/r:PresentationCore.dll', '/r:WindowsBase.dll', '/r:System.Xaml.dll',
    '/r:System.Windows.Forms.dll', '/r:System.IO.Compression.dll', "/resource:$work\logo.ico,logo.ico",
    '/resource:fonts\Geist-Regular.ttf,Geist-Regular.ttf', '/resource:fonts\Geist-SemiBold.ttf,Geist-SemiBold.ttf', '/resource:fonts\SpaceGrotesk-Bold.ttf,SpaceGrotesk-Bold.ttf')
$code = @('installer\Engine.cs', 'installer\Wizard.cs', $info)
Invoke-Tool $csc ($wizard + @("/out:$app\Uninstall.exe") + $code)

Write-Host '4/5 Packing'
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($app, "$work\payload.zip", [IO.Compression.CompressionLevel]::Optimal, $false)

Write-Host '5/5 Setup'
$setup = "$root\dist\GuitarStudio-Setup-$Version.exe"
Invoke-Tool $csc ($wizard + @("/out:$setup", "/resource:$work\payload.zip,payload.zip") + $code)
Remove-Item -Recurse -Force $work
Write-Host ("Hazir: {0} ({1:N0} MB)" -f $setup, ((Get-Item $setup).Length / 1MB))
