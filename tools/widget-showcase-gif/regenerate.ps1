#requires -Version 5.1
<#
  Regenerates the README animated style-showcase assets from tools/widget-showcase-gif.

  Defaults are repo-relative:
    * OutDir   -> <repo>\docs\screenshots              (GIFs, stage poster, contact sheet)
    * BuildDir -> <repo>\.cache\widget-showcase-gif    (git-ignored scratch: raw 2x frames,
                  previews, validation reports, optional Python deps in .\py or .\venv)
  .cache/ is git-ignored (see .gitignore), so scratch files never show up in git status
  or the VS Code git view. Override BuildDir with -BuildDir <dir> or OutDir with -OutDir.

  Requirements (nothing is added to the Gradle project or APK):
    * Node.js 22+ (global fetch + WebSocket for the CDP capture)
    * Microsoft Edge (auto-detected; set EDGE_PATH to override)
    * Python 3.14 tested, with the packages in requirements.txt. Pick one:
        A) Cache-local packages (recommended; reused automatically afterwards):
             powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -InstallDeps
           runs: python -m pip install --target .cache\widget-showcase-gif\py -r requirements.txt
        B) Cache-local virtualenv:
             python -m venv .cache\widget-showcase-gif\venv
             .cache\widget-showcase-gif\venv\Scripts\python.exe -m pip install -r tools\widget-showcase-gif\requirements.txt
             powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -Python .cache\widget-showcase-gif\venv\Scripts\python.exe
        C) An existing Python environment that already has Pillow + numpy, or -ToolsPath <folder>.

  On Windows the capture step launches headless Edge; in Orca's worker sandbox that needs
  the command to run outside the restricted sandbox.

  Examples (from the repo root):
    powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1
    powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -InstallDeps -ReviewArtifacts
    powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -Variant stage
    powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -Dither 8 -DitherFlat 16
#>
param(
  [ValidateSet('transparent', 'stage', 'both')] [string]$Variant = 'both',
  [string]$OutDir = '',
  [string]$BuildDir = '',
  [string]$ToolsPath = '',
  [string]$Python = 'python',
  [double]$Dither = 10,
  [double]$DitherFlat = 16,
  [int]$PaletteColors = 255,
  [switch]$ReviewArtifacts,
  [switch]$InstallDeps
)

$ErrorActionPreference = 'Stop'
$repoRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
if (-not $OutDir) { $OutDir = Join-Path $repoRoot 'docs\screenshots' }
if (-not $BuildDir) { $BuildDir = Join-Path $repoRoot '.cache\widget-showcase-gif' }
$OutDir = [System.IO.Path]::GetFullPath($OutDir)
$BuildDir = [System.IO.Path]::GetFullPath($BuildDir)

$requirements = Join-Path $PSScriptRoot 'requirements.txt'
$cachePkgs = Join-Path $BuildDir 'py'

function Test-ToolDeps {
  param([string]$Dir)
  return (Test-Path -LiteralPath (Join-Path $Dir 'PIL')) -and (Test-Path -LiteralPath (Join-Path $Dir 'numpy'))
}

New-Item -ItemType Directory -Force -Path $BuildDir | Out-Null

if ($InstallDeps) {
  Write-Host "== installing Python dependencies into $cachePkgs (git-ignored cache) =="
  New-Item -ItemType Directory -Force -Path $cachePkgs | Out-Null
  & $Python -m pip install --target $cachePkgs -r $requirements
  if ($LASTEXITCODE -ne 0) { throw "pip install failed for $requirements" }
}

if ($ToolsPath) {
  $ToolsPath = [System.IO.Path]::GetFullPath($ToolsPath)
  if (-not (Test-ToolDeps $ToolsPath)) {
    throw "Pillow and numpy not found at $ToolsPath. Install them with: $Python -m pip install --target `"$cachePkgs`" -r `"$requirements`""
  }
  if ($env:PYTHONPATH) { $env:PYTHONPATH = "$ToolsPath;$env:PYTHONPATH" } else { $env:PYTHONPATH = $ToolsPath }
} elseif (Test-ToolDeps $cachePkgs) {
  # Reuse packages installed into the git-ignored cache (via -InstallDeps or pip --target).
  if ($env:PYTHONPATH) { $env:PYTHONPATH = "$cachePkgs;$env:PYTHONPATH" } else { $env:PYTHONPATH = $cachePkgs }
} else {
  & $Python -c "import PIL, numpy" 2>$null
  if ($LASTEXITCODE -ne 0) {
    throw "Pillow and numpy are required. Run once with -InstallDeps to install them into the git-ignored cache ($cachePkgs), install `"$requirements`" into your Python/venv and pass -Python, or pass -ToolsPath <folder>."
  }
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$capture = Join-Path $PSScriptRoot 'capture.mjs'
$assemble = Join-Path $PSScriptRoot 'assemble.py'
if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
  throw 'Node.js 22+ is required on PATH for capture.mjs.'
}

function Invoke-ShowcaseVariant {
  param([string]$Name, [string]$VariantName, [string[]]$ExtraArgs)
  $frames = Join-Path $BuildDir "frames-$VariantName"
  if (Test-Path -LiteralPath $frames) { Remove-Item -LiteralPath $frames -Recurse -Force }
  Write-Host "== capture $VariantName -> $frames =="
  & node $capture --variant $VariantName --out $frames
  if ($LASTEXITCODE -ne 0) { throw "capture.mjs failed for $VariantName" }
  Write-Host "== assemble $Name -> $OutDir =="
  & $Python $assemble --frames $frames --out $OutDir --name $Name --palette-colors $PaletteColors `
    --dither $Dither --dither-flat $DitherFlat @ExtraArgs
  if ($LASTEXITCODE -ne 0) { throw "assemble.py failed for $Name" }
}

if ($Variant -eq 'transparent' -or $Variant -eq 'both') {
  $transparentArgs = @(
    '--no-poster',
    '--contact-sheet', (Join-Path $OutDir 'widget-styles-contact-sheet.png'),
    '--report', (Join-Path $BuildDir 'validation-report-widget-styles-showcase.json')
  )
  if ($ReviewArtifacts) {
    $transparentArgs += @('--previews', '--preview-prefix', 'widget-styles-preview', '--preview-dir', $BuildDir)
  }
  Invoke-ShowcaseVariant -Name 'widget-styles-showcase' -VariantName 'transparent' -ExtraArgs $transparentArgs
}

if ($Variant -eq 'stage' -or $Variant -eq 'both') {
  $stageArgs = @(
    '--poster-name', 'widget-styles-showcase-poster.png',
    '--report', (Join-Path $BuildDir 'validation-report-widget-styles-showcase-stage.json')
  )
  if ($ReviewArtifacts) {
    $stageArgs += @('--previews', '--preview-prefix', 'widget-styles-preview-stage', '--preview-dir', $BuildDir)
  }
  Invoke-ShowcaseVariant -Name 'widget-styles-showcase-stage' -VariantName 'stage' -ExtraArgs $stageArgs
}

Write-Host "Done. README assets are in $OutDir"
Write-Host "Scratch frames, validation reports and deps stay in the git-ignored cache: $BuildDir"
if ($ReviewArtifacts) { Write-Host "Light/dark review previews are in $BuildDir" }
