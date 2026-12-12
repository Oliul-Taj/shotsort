<#
  build-exe.ps1 - build a single, dependency-free ShotSort-windows.exe on your own PC.

  Usage (from this folder, in PowerShell - no admin needed):
      powershell -ExecutionPolicy Bypass -File .\build-exe.ps1
      powershell -ExecutionPolicy Bypass -File .\build-exe.ps1 -Output C:\Tools\ShotSort-windows.exe -Version 2.0.0

  What it does:
    * Compiles a tiny native launcher with the C# compiler (csc.exe) that ships with
      Windows (.NET Framework 4.x) - nothing to download or install.
    * Embeds shotsort-core.ps1 inside the exe. At run time the launcher unpacks it to
      %LOCALAPPDATA%\ShotSort\ and runs it with Windows PowerShell, passing ALL arguments
      through unchanged:   ShotSort-windows.exe -DryRun | -User | -All [-NoPrompt] [-NoChart] ...
    * If csc.exe is not found it falls back to the 'ps2exe' PowerShell module
      (installed for the current user only, from the PowerShell Gallery).

  Extra exe switch:  ShotSort-windows.exe --version   (prints the version, does not start the cleaner)
#>
param(
  [string]$Output  = (Join-Path $PSScriptRoot 'dist\ShotSort-windows.exe'),
  [string]$Version = '2.0.0',
  [string]$Icon    = ''
)
$ErrorActionPreference = 'Stop'
if ($Icon -and -not (Test-Path -LiteralPath $Icon)) { Write-Host "Icon not found ($Icon) - building without a custom icon" -ForegroundColor Yellow; $Icon = '' }
$Core = Join-Path $PSScriptRoot 'shotsort-core.ps1'
if (-not (Test-Path -LiteralPath $Core)) { throw "shotsort-core.ps1 not found next to build-exe.ps1 ($Core)" }
if ($Version -notmatch '^\d+(\.\d+){1,3}$') { throw "Version must look like 2.0.0 (got '$Version')" }
$ver4 = (($Version.Split('.') + '0','0','0','0')[0..3]) -join '.'

# 1) refuse to build a broken script
$errs = $null; $null = [System.Management.Automation.Language.Parser]::ParseFile($Core, [ref]$null, [ref]$errs)
if ($errs -and $errs.Count) { $errs | ForEach-Object { Write-Host $_.Message -ForegroundColor Red }; throw 'shotsort-core.ps1 has syntax errors - not building.' }

$outDir = Split-Path -Parent $Output
if ($outDir -and -not (Test-Path -LiteralPath $outDir)) { New-Item -ItemType Directory -Path $outDir -Force | Out-Null }
$tmp = Join-Path ([IO.Path]::GetTempPath()) ('shotsort-build-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null
try {
  # embedded copy gets a UTF-8 BOM so Windows PowerShell 5.1 always reads it correctly
  $coreCopy = Join-Path $tmp 'shotsort-core.ps1'
  $text = [IO.File]::ReadAllText($Core)
  [IO.File]::WriteAllText($coreCopy, $text, (New-Object Text.UTF8Encoding($true)))

  # 2) launcher source (C# 5 compatible, so it builds with the csc.exe inside Windows)
  $src = @'
using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;

[assembly: AssemblyTitle("ShotSort")]
[assembly: AssemblyProduct("ShotSort - file and media sorting toolkit + cleaner")]
[assembly: AssemblyDescription("ShotSort for Windows (launcher for shotsort-core.ps1)")]
[assembly: AssemblyVersion("__VER4__")]
[assembly: AssemblyFileVersion("__VER4__")]

static class Program
{
    const string Version = "__VERSION__";

    [DllImport("kernel32.dll")]
    static extern uint GetConsoleProcessList(uint[] processList, uint processCount);

    // Quote one argument following the Windows command-line rules (CommandLineToArgvW)
    static string Quote(string a)
    {
        if (a.Length > 0 && a.IndexOfAny(new char[] { ' ', '\t', '\n', '\v', '"' }) < 0) return a;
        StringBuilder sb = new StringBuilder("\"");
        int bs = 0;
        foreach (char c in a)
        {
            if (c == '\\') { bs++; }
            else if (c == '"') { sb.Append('\\', bs * 2 + 1); sb.Append('"'); bs = 0; }
            else { sb.Append('\\', bs); bs = 0; sb.Append(c); }
        }
        sb.Append('\\', bs * 2);
        sb.Append('"');
        return sb.ToString();
    }

    static string Extract()
    {
        byte[] data;
        using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("shotsort-core.ps1"))
        {
            if (s == null) throw new InvalidOperationException("embedded script missing");
            using (MemoryStream ms = new MemoryStream()) { s.CopyTo(ms); data = ms.ToArray(); }
        }
        string hash;
        using (SHA256 sha = SHA256.Create())
        {
            byte[] h = sha.ComputeHash(data);
            hash = BitConverter.ToString(h).Replace("-", "").Substring(0, 12).ToLowerInvariant();
        }
        string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ShotSort");
        Directory.CreateDirectory(dir);
        string path = Path.Combine(dir, "shotsort-core-" + hash + ".ps1");
        if (!File.Exists(path) || new FileInfo(path).Length != data.Length)
        {
            string tmp = path + "." + Process.GetCurrentProcess().Id + ".tmp";
            File.WriteAllBytes(tmp, data);
            if (File.Exists(path)) File.Delete(path);
            File.Move(tmp, path);
        }
        return path;
    }

    static bool StartedFromExplorer()
    {
        try { return GetConsoleProcessList(new uint[4], 4) <= 1; } catch { return false; }
    }

    static int Main(string[] args)
    {
        if (args.Length == 1 && (args[0] == "--version" || args[0] == "-version" || args[0] == "-Version"))
        {
            Console.WriteLine("ShotSort " + Version);
            return 0;
        }
        string script;
        try { script = Extract(); }
        catch (Exception e) { Console.Error.WriteLine("ShotSort: cannot unpack the script: " + e.Message); return 1; }

        ProcessStartInfo psi = new ProcessStartInfo();
        psi.FileName = Path.Combine(Environment.SystemDirectory, @"WindowsPowerShell\v1.0\powershell.exe");
        if (!File.Exists(psi.FileName)) psi.FileName = "powershell.exe";
        StringBuilder a = new StringBuilder("-NoProfile -ExecutionPolicy Bypass -File " + Quote(script));
        foreach (string x in args) a.Append(' ').Append(Quote(x));
        psi.Arguments = a.ToString();
        psi.UseShellExecute = false;

        int code;
        try { using (Process p = Process.Start(psi)) { p.WaitForExit(); code = p.ExitCode; } }
        catch (Exception e) { Console.Error.WriteLine("ShotSort: cannot start PowerShell: " + e.Message); return 1; }

        if (args.Length == 0 && StartedFromExplorer())   // double-clicked: keep the window open
        {
            Console.WriteLine();
            Console.Write("Press any key to close...");
            try { Console.ReadKey(true); } catch { }
        }
        return code;
    }
}
'@
  $src = $src.Replace('__VER4__', $ver4).Replace('__VERSION__', $Version)
  $csFile = Join-Path $tmp 'launcher.cs'
  [IO.File]::WriteAllText($csFile, $src, (New-Object Text.UTF8Encoding($false)))

  # 3) compile with the csc.exe that ships with Windows
  $csc = Join-Path ([Runtime.InteropServices.RuntimeEnvironment]::GetRuntimeDirectory()) 'csc.exe'
  if (-not (Test-Path -LiteralPath $csc)) {
    $csc = @("$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe", "$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\csc.exe") |
           Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
  }
  if (Test-Path -LiteralPath $Output) { Remove-Item -LiteralPath $Output -Force }
  if ($csc) {
    Write-Host "Compiling with $csc ..." -ForegroundColor Cyan
    $cargs = @('/nologo', '/target:exe', '/optimize+', "/out:$Output", "/resource:$coreCopy,shotsort-core.ps1")
    if ($Icon) { $cargs += "/win32icon:$Icon" }
    $cargs += $csFile
    & $csc @cargs
    if ($LASTEXITCODE -ne 0) { throw "csc.exe failed (exit code $LASTEXITCODE)" }
  } else {
    Write-Host 'csc.exe not found - falling back to the ps2exe module ...' -ForegroundColor Yellow
    if (-not (Get-Module -ListAvailable -Name ps2exe)) { Install-Module ps2exe -Scope CurrentUser -Force -ErrorAction Stop }
    Import-Module ps2exe
    $p = @{ inputFile = $coreCopy; outputFile = $Output; noConfigFile = $true; title = 'ShotSort'; version = $ver4 }
    if ($Icon) { $p.iconFile = $Icon }
    Invoke-ps2exe @p | Out-Null
  }
  if (-not (Test-Path -LiteralPath $Output)) { throw 'Build finished but the exe was not created.' }
  $hash = (Get-FileHash -LiteralPath $Output -Algorithm SHA256).Hash.ToLower()
  Write-Host ''
  Write-Host "Built: $Output" -ForegroundColor Green
  Write-Host ("Size:  {0:N0} KB   SHA-256: {1}" -f ((Get-Item -LiteralPath $Output).Length / 1KB), $hash)
  Write-Host 'Try:   ShotSort-windows.exe -DryRun'
} finally { Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue }
