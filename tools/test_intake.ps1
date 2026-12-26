# Compile and run the pure-Kotlin intake domain assertions (no Gradle, no device).
#
#   .\tools\test_intake.ps1
#
# The Kioku toolchain's kotlinc builds IntakeDomain.kt + SeedFoods.kt + tools/IntakeTest.kt
# into an executable jar in TEMP, then java runs it. Native stderr is redirected to files
# because Windows PowerShell 5.1 treats stderr output as a NativeCommandError.

[CmdletBinding()]
param(
    [string]$Toolchain = $(if ($env:KIOKU_TOOLCHAIN) { $env:KIOKU_TOOLCHAIN } else { "C:\ProgramData\kioku-ledger-toolchain" })
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$kotlinc = Join-Path $Toolchain "kotlin\kotlinc\bin\kotlinc.bat"
$stdlib = Join-Path $Toolchain "kotlin\kotlinc\lib\kotlin-stdlib.jar"
$out = Join-Path $env:TEMP "kioku-intake-test.jar"
$log = Join-Path $env:TEMP "intake-test-kotlinc.log"
$err = Join-Path $env:TEMP "intake-test-kotlinc.err.log"
$runOut = Join-Path $env:TEMP "intake-test.out.log"
$runErr = Join-Path $env:TEMP "intake-test.err.log"

if (-not (Test-Path $kotlinc)) { throw "kotlinc not found: $kotlinc" }
if (-not (Test-Path $stdlib)) { throw "kotlin-stdlib not found: $stdlib" }

$sources = @(
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\IntakeDomain.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\SeedFoods.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\L.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\AiImport.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\Backup.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\intake\Trends.kt"),
    (Join-Path $root "tools\IntakeTest.kt")
)
foreach ($s in $sources) { if (-not (Test-Path $s)) { throw "missing source: $s" } }
foreach ($f in @($out, $log, $err, $runOut, $runErr)) { if (Test-Path $f) { Remove-Item $f -Force } }

Write-Host "==> kotlinc ($($sources.Count) files)" -ForegroundColor Cyan
$compilerArgs = '/c ""' + $kotlinc + '" -nowarn -include-runtime -classpath "' + $stdlib + '" -d "' + $out + '" "' + ($sources -join '" "') + '""'
$compiler = Start-Process -FilePath $env:ComSpec -ArgumentList $compilerArgs -Wait -PassThru -NoNewWindow -RedirectStandardOutput $log -RedirectStandardError $err
if ($compiler.ExitCode -ne 0 -or -not (Test-Path $out)) {
    Get-Content $log, $err -ErrorAction SilentlyContinue | Select-Object -Last 40 | Out-Host
    Write-Host "kotlinc failed" -ForegroundColor Red
    exit 1
}

Write-Host "==> run" -ForegroundColor Cyan
$run = Start-Process -FilePath "java" -ArgumentList @("-Dfile.encoding=UTF-8", "-jar", $out) -Wait -PassThru -NoNewWindow -RedirectStandardOutput $runOut -RedirectStandardError $runErr
Get-Content $runOut -ErrorAction SilentlyContinue | Out-Host
$runErrLines = @(Get-Content $runErr -ErrorAction SilentlyContinue)
if ($runErrLines.Count -gt 0) { $runErrLines | Select-Object -Last 12 | Out-Host }

if ($run.ExitCode -ne 0) {
    Write-Host "intake tests failed (exit $($run.ExitCode))" -ForegroundColor Red
} else {
    Write-Host "intake tests passed" -ForegroundColor Green
}
exit $run.ExitCode
