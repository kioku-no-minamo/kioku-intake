# Compile and run the pure-Kotlin OCR parser assertions (no Gradle, no device).
#
#   .\tools\test_ocr_parser.ps1
#
# The Kioku toolchain's kotlinc builds OcrParser.kt + tools/OcrParserTest.kt into an
# executable jar in TEMP, then java runs it. Native stderr is redirected to files
# because Windows PowerShell 5.1 treats stderr output as a NativeCommandError.

[CmdletBinding()]
param(
    [string]$Toolchain = $(if ($env:KIOKU_TOOLCHAIN) { $env:KIOKU_TOOLCHAIN } else { "C:\ProgramData\kioku-ledger-toolchain" })
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$kotlinc = Join-Path $Toolchain "kotlin\kotlinc\bin\kotlinc.bat"
$stdlib = Join-Path $Toolchain "kotlin\kotlinc\lib\kotlin-stdlib.jar"
$out = Join-Path $env:TEMP "kioku-ocr-parser-test.jar"
$log = Join-Path $env:TEMP "ocr-parser-kotlinc.log"
$err = Join-Path $env:TEMP "ocr-parser-kotlinc.err.log"
$runOut = Join-Path $env:TEMP "ocr-parser-test.out.log"
$runErr = Join-Path $env:TEMP "ocr-parser-test.err.log"

if (-not (Test-Path $kotlinc)) { throw "kotlinc not found: $kotlinc" }
if (-not (Test-Path $stdlib)) { throw "kotlin-stdlib not found: $stdlib" }

$sources = @(
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\OcrParser.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\OcrConversions.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\RapidOcrRows.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\OcrResultPolicy.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\OcrLineRepair.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\OcrValueRecovery.kt"),
    (Join-Path $root "tools\OcrParserTest.kt")
)
foreach ($s in $sources) { if (-not (Test-Path $s)) { throw "missing source: $s" } }
foreach ($f in @($out, $log, $err, $runOut, $runErr)) { if (Test-Path $f) { Remove-Item $f -Force } }

Write-Host "==> kotlinc ($($sources.Count) files)" -ForegroundColor Cyan
$compilerArgs = '/c ""' + $kotlinc + '" -nowarn -include-runtime -classpath "' + $stdlib + '" -d "' + $out + '" "' + ($sources -join '" "') + '""'
$compiler = Start-Process -FilePath $env:ComSpec -ArgumentList $compilerArgs -Wait -PassThru -NoNewWindow -RedirectStandardOutput $log -RedirectStandardError $err
if ($compiler.ExitCode -ne 0 -or -not (Test-Path $out)) {
    Get-Content $log, $err -Encoding UTF8 -ErrorAction SilentlyContinue | Select-Object -Last 40 | Out-Host
    Write-Host "kotlinc failed" -ForegroundColor Red
    exit 1
}

Write-Host "==> run" -ForegroundColor Cyan
$run = Start-Process -FilePath "java" -ArgumentList @("-Dfile.encoding=UTF-8", "-jar", $out) -Wait -PassThru -NoNewWindow -RedirectStandardOutput $runOut -RedirectStandardError $runErr
Get-Content $runOut -Encoding UTF8 -ErrorAction SilentlyContinue | Out-Host
$runErrLines = @(Get-Content $runErr -Encoding UTF8 -ErrorAction SilentlyContinue)
if ($runErrLines.Count -gt 0) { $runErrLines | Select-Object -Last 12 | Out-Host }

if ($run.ExitCode -ne 0) {
    Write-Host "ocr parser tests failed (exit $($run.ExitCode))" -ForegroundColor Red
} else {
    Write-Host "ocr parser tests passed" -ForegroundColor Green
}
exit $run.ExitCode
