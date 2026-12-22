$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$sdk  = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$bt   = Join-Path $sdk 'build-tools\36.0.0'
$jar  = Join-Path $sdk 'platforms\android-34\android.jar'
$keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
$out  = Join-Path $root 'build'

function Run($exe, $argList) {
    & $exe @argList
    if ($LASTEXITCODE -ne 0) { throw "Failed: $exe (exit $LASTEXITCODE)" }
}

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force "$out\classes", "$out\dex" | Out-Null

# 1. resources
Run "$bt\aapt2.exe" @('compile', '--dir', "$root\res", '-o', "$out\res.zip")
Run "$bt\aapt2.exe" @('link', '-o', "$out\base.apk", '-I', $jar, '--manifest', "$root\AndroidManifest.xml",
    '--min-sdk-version', '29', '--target-sdk-version', '33', '--version-code', '1', '--version-name', '1.0',
    '-R', "$out\res.zip")

# 2. compile java
$src = Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
Run 'javac' (@('-encoding', 'UTF-8', '-source', '8', '-target', '8', '-Xlint:-options', '-bootclasspath', $jar, '-d', "$out\classes") + $src)

# 3. dex
$classes = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
Run "$bt\d8.bat" (@('--lib', $jar, '--min-api', '29', '--output', "$out\dex") + $classes)

# 4. add classes.dex to the apk
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\base.apk", 'Update')
[void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", 'classes.dex')
$zip.Dispose()

# 5. align + sign (debug key, created once)
$ks = Join-Path $root 'debug.keystore'
if (-not (Test-Path $ks)) {
    Run $keytool @('-genkeypair', '-keystore', $ks, '-storepass', 'android', '-keypass', 'android', '-alias', 'debug',
        '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=PhoneSummary Debug')
}
Run "$bt\zipalign.exe" @('-f', '-p', '4', "$out\base.apk", "$out\aligned.apk")
Run "$bt\apksigner.bat" @('sign', '--ks', $ks, '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
    '--out', "$root\PhoneSummary.apk", "$out\aligned.apk")

Write-Host "Built: $root\PhoneSummary.apk"
