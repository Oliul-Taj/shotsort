<#
  ShotSort for Windows - portable file & media sorter + safe temp cleaner.
  100% local and offline. No admin needed. Never touches apps, passwords, cookies, logins or browser data.

  Usage (PowerShell or ShotSort-windows.exe, both accept either style):
    ShotSort-windows.exe                      interactive menu (double-click)
    ShotSort-windows.exe -DryRun              preview: show + report what would be sorted, change nothing
    ShotSort-windows.exe -Sort                sort (COPY, originals stay) Screenshots, Pictures, Documents, Downloads
    ShotSort-windows.exe -Sort -Move          sort by MOVING files instead of copying
    ShotSort-windows.exe -Sort -Source "D:\Phone Dump" [-Recurse]
    ShotSort-windows.exe -Clean [-DryRun]     safe cleanup: your %TEMP% files older than 2 days + crash dumps
    ShotSort-windows.exe -NoPrompt            never ask questions (for scripts)
    ShotSort-windows.exe --version | --help   (also: --dry-run --sort --move --clean --recurse --no-prompt)

  Sorted files go to  <source>\sorted\<Category>\<yyyy-MM>\  (Screenshots, Photos, Videos, Documents,
  Spreadsheets, Presentations, Archives, Installers, Audio, Other). Existing files are never overwritten.
  A CSV report is written to  Documents\ShotSort Reports\ .
#>
$ErrorActionPreference = 'Stop'
$ShotSortVersion = '2.0.0'

# ---------- arguments (accept -DryRun and --dry-run styles) ----------
$DryRun = $false; $Sort = $false; $Move = $false; $Clean = $false; $Recurse = $false; $NoPrompt = $false
$Sources = @()
for ($i = 0; $i -lt $args.Count; $i++) {
  $a = [string]$args[$i]
  switch -Regex ($a.ToLower()) {
    '^--?(dryrun|dry-run|n)$'      { $DryRun = $true; continue }
    '^--?sort$'                    { $Sort = $true; continue }
    '^--?move$'                    { $Move = $true; continue }
    '^--?clean$'                   { $Clean = $true; continue }
    '^--?recurse$'                 { $Recurse = $true; continue }
    '^--?(noprompt|no-prompt|y)$'  { $NoPrompt = $true; continue }
    '^--?source$'                  { $i++; if ($i -lt $args.Count) { $Sources += [string]$args[$i] }; continue }
    '^--?(version|v)$'             { Write-Output "ShotSort $ShotSortVersion"; exit 0 }
    '^--?(help|h|\?)$'             { Get-Content -LiteralPath $PSCommandPath -TotalCount 20 | Select-Object -Skip 1 | ForEach-Object { $_ -replace '^\s{0,2}', '' }; exit 0 }
    default                        { Write-Host "Unknown option: $a (try --help)" -ForegroundColor Red; exit 2 }
  }
}

function Say($t, $c = 'Gray') { Write-Host $t -ForegroundColor $c }
function Human([double]$b) { if ($b -ge 1GB) { '{0:N1} GB' -f ($b / 1GB) } elseif ($b -ge 1MB) { '{0:N1} MB' -f ($b / 1MB) } else { '{0:N0} KB' -f ($b / 1KB) } }

# ---------- folders ----------
function KnownFolder([string]$name) { try { [Environment]::GetFolderPath($name) } catch { '' } }
$Pictures  = KnownFolder 'MyPictures'
$Documents = KnownFolder 'MyDocuments'
$Downloads = Join-Path $env:USERPROFILE 'Downloads'
if (-not $Sources -or $Sources.Count -eq 0) {
  $Sources = @((Join-Path $Pictures 'Screenshots'), $Pictures, $Documents, $Downloads) | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -Unique
}
$ReportDir = Join-Path $Documents 'ShotSort Reports'

# never opened: banking / private / app & system folders
$NeverTouch = @('*bank*', '*bkash*', '*nagad*', '*wallet*', '*finance*', '*private*', '*password*', '*passport*',
                'sorted', 'ShotSort Reports', 'AppData', 'node_modules', '.git', 'My Games', 'WindowsPowerShell', 'Visual Studio*')

function IsNeverTouch([string]$dirName) { foreach ($p in $NeverTouch) { if ($dirName -like $p) { return $true } }; return $false }

$Types = [ordered]@{
  'Photos'        = '.jpg .jpeg .png .heic .heif .webp .gif .bmp .tif .tiff .raw .cr2 .nef .arw .dng'
  'Videos'        = '.mp4 .mov .mkv .avi .wmv .webm .m4v .3gp'
  'Documents'     = '.pdf .doc .docx .odt .rtf .txt .md .epub'
  'Spreadsheets'  = '.xls .xlsx .ods .csv'
  'Presentations' = '.ppt .pptx .odp .key'
  'Archives'      = '.zip .rar .7z .tar .gz .bz2 .xz'
  'Installers'    = '.exe .msi .msix .apk .appx'
  'Audio'         = '.mp3 .wav .m4a .flac .aac .ogg .opus'
}
function CategoryOf([IO.FileInfo]$f) {
  $ext = $f.Extension.ToLower()
  if ($ext -match '^\.(png|jpg|jpeg|webp)$' -and ($f.Name -match '(?i)screen ?shot|screenshot|snip|capture' -or $f.DirectoryName -match '(?i)\\screenshots$')) { return 'Screenshots' }
  foreach ($k in $Types.Keys) { if ((' ' + $Types[$k] + ' ').Contains(' ' + $ext + ' ')) { return $k } }
  return 'Other'
}
function UniquePath([string]$dir, [string]$name) {
  $p = Join-Path $dir $name; if (-not (Test-Path -LiteralPath $p)) { return $p }
  $base = [IO.Path]::GetFileNameWithoutExtension($name); $ext = [IO.Path]::GetExtension($name)
  for ($n = 1; $n -lt 10000; $n++) { $p = Join-Path $dir ("{0} ({1}){2}" -f $base, $n, $ext); if (-not (Test-Path -LiteralPath $p)) { return $p } }
  throw "too many copies of $name"
}

function Get-Candidates([string]$src) {
  $out = New-Object System.Collections.Generic.List[IO.FileInfo]
  $stack = New-Object System.Collections.Stack; $stack.Push((Get-Item -LiteralPath $src))
  while ($stack.Count) {
    $d = $stack.Pop()
    try { $items = Get-ChildItem -LiteralPath $d.FullName -Force -ErrorAction Stop } catch { continue }
    foreach ($it in $items) {
      if ($it.Attributes -band [IO.FileAttributes]::Hidden -or $it.Attributes -band [IO.FileAttributes]::System) { continue }
      if ($it.Attributes -band [IO.FileAttributes]::ReparsePoint) { continue }
      if ($it.PSIsContainer) { if ($Recurse -and -not (IsNeverTouch $it.Name)) { $stack.Push($it) } ; continue }
      if ($it.Name -match '^(desktop\.ini|thumbs\.db)$' -or $it.Extension -match '^\.(lnk|url|tmp|crdownload|part|partial)$') { continue }
      $out.Add($it)
    }
  }
  return $out
}

function Invoke-Sort {
  $rows = New-Object System.Collections.Generic.List[object]
  $seen = @{}
  $verb = if ($DryRun) { 'Would ' + $(if ($Move) { 'move' } else { 'copy' }) } elseif ($Move) { 'Moved' } else { 'Copied' }
  Say ''; Say ("ShotSort {0} - {1}" -f $ShotSortVersion, $(if ($DryRun) { 'PREVIEW (nothing changes)' } elseif ($Move) { 'SORT (move)' } else { 'SORT (copy, originals stay)' })) 'Cyan'
  foreach ($src in $Sources) {
    if (-not (Test-Path -LiteralPath $src)) { Say "  skip (not found): $src" 'DarkYellow'; continue }
    if (IsNeverTouch (Split-Path -Leaf $src)) { Say "  skip (never-touch): $src" 'DarkYellow'; continue }
    $files = @(Get-Candidates $src)
    $counts = @{}
    foreach ($f in $files) {
      if ($seen.ContainsKey($f.FullName)) { continue }; $seen[$f.FullName] = 1
      $cat = CategoryOf $f
      $dest = Join-Path (Join-Path (Join-Path $src 'sorted') $cat) $f.LastWriteTime.ToString('yyyy-MM')
      $target = Join-Path $dest $f.Name
      $status = $verb
      if (-not $DryRun) {
        try {
          if (-not (Test-Path -LiteralPath $dest)) { New-Item -ItemType Directory -Path $dest -Force | Out-Null }
          $target = UniquePath $dest $f.Name
          if ($Move) { Move-Item -LiteralPath $f.FullName -Destination $target } else { Copy-Item -LiteralPath $f.FullName -Destination $target }
        } catch { $status = 'Error: ' + $_.Exception.Message }
      }
      $counts[$cat] = 1 + [int]$counts[$cat]
      $rows.Add([pscustomobject]@{ Time = (Get-Date).ToString('s'); Action = $status; Category = $cat; Source = $f.FullName; Destination = $target; SizeBytes = $f.Length })
    }
    $summary = ($counts.GetEnumerator() | Sort-Object Name | ForEach-Object { "$($_.Name) $($_.Value)" }) -join ', '
    Say ("  {0}: {1} file(s){2}" -f $src, $files.Count, $(if ($summary) { "  ($summary)" } else { '' }))
  }
  if (-not (Test-Path -LiteralPath $ReportDir)) { New-Item -ItemType Directory -Path $ReportDir -Force | Out-Null }
  $rep = Join-Path $ReportDir ("ShotSort-{0}-{1}.csv" -f $(if ($DryRun) { 'preview' } else { 'sort' }), (Get-Date).ToString('yyyy-MM-dd_HHmmss'))
  $rows | Export-Csv -LiteralPath $rep -NoTypeInformation -Encoding UTF8
  Say ''; Say ("{0} {1} file(s). Report: {2}" -f $verb, $rows.Count, $rep) 'Green'
  if ($DryRun) { Say 'Nothing was changed. Run with -Sort to do it.' 'DarkGray' }
}

# Safe cleanup: ONLY your own temp files (older than 2 days) and crash dumps. Never apps, browsers, cookies or logins.
function Invoke-Clean {
  Say ''; Say ("ShotSort safe clean - {0}" -f $(if ($DryRun) { 'PREVIEW' } else { 'cleaning' })) 'Cyan'
  $targets = @(@{ Path = $env:TEMP; MinAgeDays = 2 }, @{ Path = (Join-Path $env:LOCALAPPDATA 'CrashDumps'); MinAgeDays = 0 })
  $total = 0; $count = 0; $failed = 0
  foreach ($t in $targets) {
    if (-not $t.Path -or -not (Test-Path -LiteralPath $t.Path)) { continue }
    $limit = (Get-Date).AddDays(-$t.MinAgeDays)
    $files = Get-ChildItem -LiteralPath $t.Path -Recurse -Force -File -ErrorAction SilentlyContinue | Where-Object { $_.LastWriteTime -lt $limit }
    foreach ($f in $files) {
      if ($DryRun) { $total += $f.Length; $count++; continue }
      try { Remove-Item -LiteralPath $f.FullName -Force -ErrorAction Stop; $total += $f.Length; $count++ } catch { $failed++ }
    }
    Say ("  {0}" -f $t.Path)
  }
  Say ("{0} {1} file(s), {2}{3}" -f $(if ($DryRun) { 'Would delete' } else { 'Deleted' }), $count, (Human $total), $(if ($failed) { " ($failed in use, skipped)" } else { '' })) 'Green'
}

# ---------- run ----------
$interactive = -not $NoPrompt -and -not $Sort -and -not $Clean -and -not $DryRun -and [Environment]::UserInteractive
if ($interactive) {
  Say "ShotSort $ShotSortVersion  -  File and media sorting toolkit + cleaner" 'Cyan'
  Say "Folders: $($Sources -join '; ')"
  Say '  1) Preview sorting (dry run, changes nothing)'
  Say '  2) Sort now (copy - originals stay)'
  Say '  3) Sort now (move)'
  Say '  4) Safe clean (old temp files + crash dumps)'
  Say '  q) Quit'
  $c = Read-Host '  Choose'
  switch ($c) { '1' { $DryRun = $true; Invoke-Sort } '2' { Invoke-Sort } '3' { $Move = $true; Invoke-Sort } '4' { Invoke-Clean } default { exit 0 } }
  exit 0
}
if ($Clean) { Invoke-Clean }
if ($Sort -or ($DryRun -and -not $Clean)) { Invoke-Sort }
exit 0
