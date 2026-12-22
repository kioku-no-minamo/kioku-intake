# Kioku Intake - manual build chain for Windows (no Gradle, no network).
# Mirrors build.sh step by step:
#   aapt2 compile -> aapt2 link -> javac(R.java) -> kotlinc -> d8 -> zip(classes.dex)
#   -> zipalign -> apksigner
#
# Toolchain locations can be overridden with environment variables:
#   KIOKU_TOOLCHAIN  root holding kotlin\kotlinc and keystore\debug.keystore
#   ANDROID_SDK_ROOT    Android SDK root (falls back to ANDROID_HOME, then
#                       %LOCALAPPDATA%\Android\Sdk)
#   ANDROID_PLATFORM    platform dir name, e.g. android-37.0
#   ANDROID_BUILD_TOOLS build-tools version, e.g. 36.0.0

[CmdletBinding()]
param(
    [string]$OutDir = "",
    [switch]$KeepWork
)

$ErrorActionPreference = "Stop"
$Proj = $PSScriptRoot

# ------------------------------------------------------------------ config
$Toolchain = if ($env:KIOKU_TOOLCHAIN) { $env:KIOKU_TOOLCHAIN } else { "C:\ProgramData\kioku-ledger-toolchain" }
$PlatformName = if ($env:ANDROID_PLATFORM) { $env:ANDROID_PLATFORM } else { "android-37.0" }
$BuildToolsVer = if ($env:ANDROID_BUILD_TOOLS) { $env:ANDROID_BUILD_TOOLS } else { "36.0.0" }

# SDK lookup order: explicit env var, then the machine-wide copy that ships with
# this toolchain (C:\ProgramData\kioku-ledger-toolchain\android-sdk, readable by every
# user), then a per-user Android Studio install.
$BundledSdk = Join-Path $Toolchain "android-sdk"
$Sdk = if ($env:ANDROID_SDK_ROOT) {
    $env:ANDROID_SDK_ROOT
} elseif ($env:ANDROID_HOME) {
    $env:ANDROID_HOME
} elseif (Test-Path (Join-Path $BundledSdk "platforms\$PlatformName\android.jar")) {
    $BundledSdk
} else {
    Join-Path $env:LOCALAPPDATA "Android\Sdk"
}

$Platform = Join-Path $Sdk "platforms\$PlatformName\android.jar"
$BT = Join-Path $Sdk "build-tools\$BuildToolsVer"
$KotlinHome = Join-Path $Toolchain "kotlin\kotlinc"
$Kotlinc = Join-Path $KotlinHome "bin\kotlinc.bat"
$StdLib = Join-Path $KotlinHome "lib\kotlin-stdlib.jar"
$Keystore = Join-Path $Toolchain "keystore\debug.keystore"
$OcrAar = Join-Path $Proj "third_party\ocr\rapidocr-android-onnx-1.3.0.aar"
$BarcodeJar = Join-Path $Proj "third_party\barcode\zxing-core-3.5.3.jar"

$Manifest = Join-Path $Proj "app\src\main\AndroidManifest.xml"
$ResDir = Join-Path $Proj "app\src\main\res"
$AssetDir = Join-Path $Proj "app\src\main\assets"
$SrcDir = Join-Path $Proj "app\src\main\java"
$Work = Join-Path $Proj "build"
$MinSdk = 26
$TargetSdk = 36

# Tools that exit 0 but still chatter: d8 in build-tools 36.0.0 only understands
# kotlin.Metadata up to 2.2.0, while the compiler here is 2.4.21, so it prints
# "malformed kotlin.Metadata" + a stack trace for every Kotlin class. Without
# minification that is harmless (the dex is valid and the app runs), but it buries
# the real output. Failures still print everything through the branch above.
$NoisePattern = '^(WARNING|warning:)|malformed kotlin\.Metadata|Should never be called|com\.android\.tools\.r8\.internal|^\s+at '

# ------------------------------------------------------------------ helpers
function Write-Step([string]$msg) {
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Quote-Arg([string]$s) {
    if ($s -match '[\s"]') { return '"' + ($s -replace '"', '\"') + '"' }
    return $s
}

# Runs an external tool with output captured to log files, so that tools which
# write progress to stderr do not trip PowerShell 5.1's NativeCommandError.
function Invoke-Tool {
    param(
        [Parameter(Mandatory)][string]$Exe,
        [string[]]$Arguments = @(),
        [Parameter(Mandatory)][string]$LogName,
        [switch]$EchoOnSuccess
    )
    $logOut = Join-Path $Work "$LogName.log"
    $logErr = Join-Path $Work "$LogName.err.log"
    $argList = ($Arguments | ForEach-Object { Quote-Arg $_ }) -join ' '

    if ($Exe -like "*.bat" -or $Exe -like "*.cmd") {
        $file = $env:ComSpec
        $argList = "/c " + (Quote-Arg $Exe) + " " + $argList
    } else {
        $file = $Exe
    }

    $p = Start-Process -FilePath $file -ArgumentList $argList -NoNewWindow -Wait -PassThru `
        -RedirectStandardOutput $logOut -RedirectStandardError $logErr
    if ($null -eq $p.ExitCode) { $code = 0 } else { $code = $p.ExitCode }
    if ($code -ne 0) {
        Write-Host "---- $LogName failed (exit $code) ----" -ForegroundColor Red
        foreach ($f in @($logOut, $logErr)) {
            if ((Test-Path $f) -and (Get-Item $f).Length -gt 0) {
                Get-Content $f | Select-Object -Last 40 | ForEach-Object { Write-Host $_ }
            }
        }
        throw "$LogName failed"
    }
    if ($EchoOnSuccess) {
        foreach ($f in @($logOut, $logErr)) {
            if ((Test-Path $f) -and (Get-Item $f).Length -gt 0) {
                Get-Content $f | Where-Object { $_ -notmatch $NoisePattern -and $_.Trim() -ne '' } |
                    Select-Object -Last 20 | ForEach-Object { Write-Host $_ }
            }
        }
    }
    return $code
}

# ------------------------------------------------------------------ sanity
foreach ($tool in @(
        @{ Name = "aapt2"; Path = (Join-Path $BT "aapt2.exe") },
        @{ Name = "d8"; Path = (Join-Path $BT "d8.bat") },
        @{ Name = "zipalign"; Path = (Join-Path $BT "zipalign.exe") },
        @{ Name = "apksigner"; Path = (Join-Path $BT "apksigner.bat") },
        @{ Name = "android.jar"; Path = $Platform },
        @{ Name = "kotlinc"; Path = $Kotlinc },
        @{ Name = "kotlin-stdlib.jar"; Path = $StdLib },
        @{ Name = "debug.keystore"; Path = $Keystore },
        @{ Name = "RapidOCR Android AAR"; Path = $OcrAar },
        @{ Name = "ZXing core barcode jar"; Path = $BarcodeJar })) {
    if (-not (Test-Path $tool.Path)) {
        throw "missing $($tool.Name): $($tool.Path)  (see README > Windows build)"
    }
}
if (-not (Get-Command javac -ErrorAction SilentlyContinue)) {
    if ($env:JAVA_HOME) { $env:Path = "$env:JAVA_HOME\bin;$env:Path" }
    if (-not (Get-Command javac -ErrorAction SilentlyContinue)) { throw "javac not found on PATH" }
}
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw "java not found on PATH" }

$versionName = "1.0"
$m = [regex]::Match((Get-Content -Raw -Encoding UTF8 $Manifest), 'android:versionName="([^"]+)"')
if ($m.Success) { $versionName = $m.Groups[1].Value }
$apkPath = if ($OutDir) { Join-Path $OutDir "KiokuIntake-$versionName.apk" } else { Join-Path $Proj "KiokuIntake-$versionName.apk" }

$started = Get-Date
Write-Host "KiokuIntake $versionName  (minSdk $MinSdk, targetSdk $TargetSdk)" -ForegroundColor Green
Write-Host "  kotlin : $KotlinHome"
Write-Host "  sdk    : $Sdk ($PlatformName / build-tools $BuildToolsVer)"

# ------------------------------------------------------------------ clean
Write-Step "clean"
if (Test-Path $Work) { Remove-Item -Recurse -Force $Work }
foreach ($d in @("res", "gen", "classes", "dex")) {
    New-Item -ItemType Directory -Force -Path (Join-Path $Work $d) | Out-Null
}

# OCR dependency: extract the Java classes, native ONNX/Paddle inference libraries
# and PaddleOCR models from the vendored RapidOCR Android AAR. No Gradle/AAR
# merger is needed; its tiny manifest only declares a minSdk and the Java API is
# compiled into our single classes.dex.
Write-Step "extract OCR AAR"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$ocrDir = Join-Path $Work "ocr-aar"
[System.IO.Compression.ZipFile]::ExtractToDirectory($OcrAar, $ocrDir)
$ocrJar = Join-Path $ocrDir "classes.jar"
$ocrJni = Join-Path $ocrDir "jni"
if (-not (Test-Path $ocrJar)) { throw "RapidOCR classes.jar missing" }
if (-not (Test-Path (Join-Path $ocrJni "x86_64\libRapidOcr.so"))) { throw "OCR x86_64 native libraries missing" }

# ------------------------------------------------------------------ resources
Write-Step "aapt2 compile"
$resZip = Join-Path $Work "res.zip"
Invoke-Tool -Exe (Join-Path $BT "aapt2.exe") -LogName "aapt2-compile" -Arguments @(
    "compile", "--dir", $ResDir, "-o", $resZip
) | Out-Null

Write-Step "aapt2 link"
$baseApk = Join-Path $Work "base.apk"
Invoke-Tool -Exe (Join-Path $BT "aapt2.exe") -LogName "aapt2-link" -Arguments @(
    "link", "-o", $baseApk,
    "-I", $Platform,
    "--manifest", $Manifest,
    "--java", (Join-Path $Work "gen"),
    "--min-sdk-version", "$MinSdk",
    "--target-sdk-version", "$TargetSdk",
    "--auto-add-overlay",
    $resZip
) | Out-Null

# ------------------------------------------------------------------ R.java
Write-Step "javac (R.java)"
$classesDir = Join-Path $Work "classes"
$rJava = Get-ChildItem -Recurse -Path (Join-Path $Work "gen") -Filter "R.java"
if (-not $rJava) { throw "aapt2 did not emit R.java" }
Invoke-Tool -Exe "javac" -LogName "javac" -Arguments (@(
        "-source", "17", "-target", "17", "-nowarn", "-encoding", "UTF-8",
        "-classpath", $Platform, "-d", $classesDir
    ) + @($rJava | ForEach-Object { $_.FullName })) -EchoOnSuccess | Out-Null

# ------------------------------------------------------------------ Kotlin
Write-Step "kotlinc"
# Pass paths relative to the project and run kotlinc there: with 60+ files the
# absolute D:\... paths push cmd.exe past its ~8K command-line limit.
$SharedSrcDir = Join-Path $Proj "shared\src"
if (-not (Test-Path $SharedSrcDir)) {
    throw "shared submodule missing: run git submodule update --init --recursive"
}
$ktFiles = Get-ChildItem -Recurse -Path $SrcDir, $SharedSrcDir -Filter "*.kt" |
    ForEach-Object { $_.FullName.Substring($Proj.Length + 1) }
Write-Host "  sources: $($ktFiles.Count) files"
Push-Location $Proj
try {
    Invoke-Tool -Exe $Kotlinc -LogName "kotlinc" -Arguments (@(
            "-jvm-target", "17", "-nowarn",
            "-classpath", "$Platform;$classesDir;$StdLib;$ocrJar;$BarcodeJar",
            "-d", $classesDir
        ) + $ktFiles) -EchoOnSuccess | Out-Null
} finally {
    Pop-Location
}

$mainClass = Join-Path $classesDir "com\kiokunominamo\intake\MainActivity.class"
if (-not (Test-Path $mainClass)) { throw "missing MainActivity.class - Kotlin compilation incomplete" }

# ------------------------------------------------------------------ dex
Write-Step "d8"
$dexDir = Join-Path $Work "dex"
$classFiles = Get-ChildItem -Recurse -Path $classesDir -Filter "*.class" | ForEach-Object { $_.FullName }
Write-Host "  classes: $($classFiles.Count)"

# Feed d8 a jar instead of loose class files: the Windows command line caps at 8191
# characters, and 70+ classes with long paths blow past it ("The command line is too
# long"). Entries use forward slashes so d8 reads the archive as a normal jar.
$classesJar = Join-Path $Work "classes.jar"
if (Test-Path $classesJar) { Remove-Item $classesJar -Force }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($classesJar, 'Create')
try {
    foreach ($f in (Get-ChildItem -Recurse -Path $classesDir -Filter "*.class")) {
        $rel = $f.FullName.Substring($classesDir.Length + 1).Replace('\', '/')
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $f.FullName, $rel, [System.IO.Compression.CompressionLevel]::Optimal)
    }
} finally {
    $zip.Dispose()
}

Invoke-Tool -Exe (Join-Path $BT "d8.bat") -LogName "d8" -Arguments @(
        "--release", "--min-api", "$MinSdk", "--lib", $Platform,
        "--output", $dexDir, $classesJar, $StdLib, $ocrJar, $BarcodeJar
    ) -EchoOnSuccess | Out-Null

# ------------------------------------------------------------------ package
Write-Step "package"
$unsignedApk = Join-Path $Work "app-unsigned.apk"
Copy-Item $baseApk $unsignedApk -Force
$dexFile = Join-Path $dexDir "classes.dex"
if (-not (Test-Path $dexFile)) { throw "d8 produced no classes.dex" }

Add-Type -AssemblyName System.IO.Compression.FileSystem
# Deflate (like `zip -u` in build.sh) keeps the APK around 750 KB. Storing the dex
# uncompressed would allow mmap'ing it on device but triples the file size, so the
# tradeoff is documented in README > Windows build.
$zip = [System.IO.Compression.ZipFile]::Open($unsignedApk, 'Update')
try {
    $existing = $zip.GetEntry("classes.dex")
    if ($existing) { $existing.Delete() }
    $entry = $zip.CreateEntry("classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
    $stream = $entry.Open()
    try {
        $bytes = [System.IO.File]::ReadAllBytes($dexFile)
        $stream.Write($bytes, 0, $bytes.Length)
    } finally { $stream.Dispose() }

    # Native OCR libraries: package as lib/<abi>/*.so so Android extracts them
    # normally (manifest extractNativeLibs=true). All ABIs from the AAR are kept.
    if (-not (Test-Path $ocrJni)) { throw "OCR native directory missing" }
    foreach ($lib in (Get-ChildItem -Recurse -Path $ocrJni -Filter "*.so")) {
        $rel = $lib.FullName.Substring($ocrJni.Length + 1).Replace('\', '/')
        $entryPath = "lib/$rel"
        $old = $zip.GetEntry($entryPath)
        if ($old) { $old.Delete() }
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $lib.FullName, $entryPath,
            [System.IO.Compression.CompressionLevel]::Optimal)
    }
    # PaddleOCR models + dictionary are assets at the root of the AAR. The native
    # AssetManager reads them directly; no copy-to-filesDir step is required.
    $ocrAssets = Join-Path $ocrDir "assets"
    if (-not (Test-Path (Join-Path $ocrAssets "ch_PP-OCRv3_det_infer.onnx"))) { throw "OCR model assets missing" }
    foreach ($asset in (Get-ChildItem -Recurse -Path $ocrAssets -File)) {
        $relAsset = $asset.FullName.Substring($ocrAssets.Length + 1).Replace('\', '/')
        $entryPath = "assets/$relAsset"
        $old = $zip.GetEntry($entryPath)
        if ($old) { $old.Delete() }
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $asset.FullName, $entryPath,
            [System.IO.Compression.CompressionLevel]::Optimal)
    }

    # Bundle assets manually with canonical forward-slash paths. aapt2.exe on
    # Windows emits backslashes for asset subdirectories, which AssetManager
    # cannot open them. Writing Zip entries ourselves keeps asset paths portable.
    if (Test-Path $AssetDir) {
        foreach ($asset in (Get-ChildItem -Recurse -Path $AssetDir -File)) {
            $relAsset = $asset.FullName.Substring($AssetDir.Length + 1).Replace('\', '/')
            if ($relAsset -eq ".gitkeep" -or $relAsset.EndsWith(".tmp")) { continue }
            $entryPath = "assets/$relAsset"
            $old = $zip.GetEntry($entryPath)
            if ($old) { $old.Delete() }
            [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip, $asset.FullName, $entryPath,
                [System.IO.Compression.CompressionLevel]::Optimal)
        }
    }
} finally { $zip.Dispose() }

$alignedApk = Join-Path $Work "app-aligned.apk"
Invoke-Tool -Exe (Join-Path $BT "zipalign.exe") -LogName "zipalign" -Arguments @(
    "-f", "-p", "4", $unsignedApk, $alignedApk
) | Out-Null

# ------------------------------------------------------------------ sign
Write-Step "sign"
if (Test-Path $apkPath) { Remove-Item -Force $apkPath }
if ($OutDir -and -not (Test-Path $OutDir)) { New-Item -ItemType Directory -Force -Path $OutDir | Out-Null }
Invoke-Tool -Exe (Join-Path $BT "apksigner.bat") -LogName "apksigner" -Arguments @(
    "sign",
    "--ks", $Keystore, "--ks-pass", "pass:android", "--key-pass", "pass:android",
    "--ks-key-alias", "androiddebugkey",
    "--min-sdk-version", "$MinSdk",
    "--out", $apkPath, $alignedApk
) -EchoOnSuccess | Out-Null

Invoke-Tool -Exe (Join-Path $BT "apksigner.bat") -LogName "apksigner-verify" -Arguments @(
    "verify", "--min-sdk-version", "$MinSdk", $apkPath
) -EchoOnSuccess | Out-Null

$sizeKb = [math]::Round((Get-Item $apkPath).Length / 1KB)
$elapsed = [math]::Round(((Get-Date) - $started).TotalSeconds, 1)
Write-Host "==> done: $apkPath (${sizeKb}K, ${elapsed}s)" -ForegroundColor Green

if (-not $KeepWork) { Remove-Item -Recurse -Force $Work }
return $apkPath
