$ErrorActionPreference = 'Stop'
$work = $PSScriptRoot
$repoRoot = Split-Path $work -Parent

# Android SDK: set LEPAO_SDK, ANDROID_HOME or ANDROID_SDK_ROOT.
$sdkPath = $env:LEPAO_SDK
if (-not $sdkPath) { $sdkPath = $env:ANDROID_HOME }
if (-not $sdkPath) { $sdkPath = $env:ANDROID_SDK_ROOT }
if (-not $sdkPath -or -not (Test-Path -LiteralPath $sdkPath)) { throw 'Android SDK not found. Set LEPAO_SDK or ANDROID_HOME.' }

$btRoot = Join-Path $sdkPath 'build-tools'
$bt = Join-Path $btRoot '34.0.0'
if (-not (Test-Path -LiteralPath $bt)) {
    $cand = Get-ChildItem -LiteralPath $btRoot -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $cand) { throw 'build-tools not found in Android SDK.' }
    $bt = $cand.FullName
}

$platformRoot = Join-Path $sdkPath 'platforms'
$androidJar = Join-Path $platformRoot 'android-34\android.jar'
if (-not (Test-Path -LiteralPath $androidJar)) {
    $cand = Get-ChildItem -LiteralPath $platformRoot -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $cand) { throw 'android platform not found in Android SDK.' }
    $androidJar = Join-Path $cand.FullName 'android.jar'
}

# JDK 17: set LEPAO_JDK or JAVA_HOME.
$jdk = $env:LEPAO_JDK
if (-not $jdk) { $jdk = $env:JAVA_HOME }
if (-not $jdk -or -not (Test-Path -LiteralPath (Join-Path $jdk 'bin\javac.exe'))) { throw 'JDK not found. Set LEPAO_JDK or JAVA_HOME.' }

# Python 3 (stdlib only): set LEPAO_PYTHON or put python on PATH.
$py = $env:LEPAO_PYTHON
if (-not $py) { $py = 'python' }

$env:JAVA_HOME = $jdk
$env:PATH = (Join-Path $jdk 'bin') + ';' + $bt + ';' + $env:PATH

# WeChat AppID/AppSecret: repo-root config.json (copy config.example.json) or env WX_APPID/WX_APPSECRET.
$wxAppId = $env:WX_APPID
$wxAppSecret = $env:WX_APPSECRET
$cfgCandidates = @()
if ($env:LEPAO_CONFIG) { $cfgCandidates += $env:LEPAO_CONFIG }
$cfgCandidates += (Join-Path $repoRoot 'config.json')
foreach ($cfgPath in $cfgCandidates) {
    if (-not $cfgPath -or -not (Test-Path -LiteralPath $cfgPath)) { continue }
    $cfg = Get-Content -LiteralPath $cfgPath -Raw -Encoding UTF8 | ConvertFrom-Json
    if (-not [string]::IsNullOrWhiteSpace($cfg.wxAppId)) { $wxAppId = [string]$cfg.wxAppId }
    if (-not [string]::IsNullOrWhiteSpace($cfg.wxAppSecret)) { $wxAppSecret = [string]$cfg.wxAppSecret }
}
if ([string]::IsNullOrWhiteSpace($wxAppId) -or [string]::IsNullOrWhiteSpace($wxAppSecret)) {
    throw 'WeChat AppID/AppSecret missing. Copy config.example.json to config.json and fill it, or set WX_APPID/WX_APPSECRET.'
}

$build = Join-Path $work 'build'
$classes = Join-Path $work 'classes'
$dexout = Join-Path $work 'dexout'
$gen = Join-Path $work 'gen'
foreach ($d in @($build, $classes, $dexout, $gen)) {
    if (Test-Path -LiteralPath $d) { Remove-Item -LiteralPath $d -Recurse -Force }
    New-Item -ItemType Directory -Path $d | Out-Null
}

# Generate Config.java from the local config; never commit it.
$cfgDir = Join-Path $gen 'com\rain\lepao\officiallogin'
New-Item -ItemType Directory -Force -Path $cfgDir | Out-Null
$idEsc = $wxAppId.Replace('\', '\\').Replace('"', '\"')
$secretEsc = $wxAppSecret.Replace('\', '\\').Replace('"', '\"')
$cfgText = @"
package com.rain.lepao.officiallogin;

final class Config {
    static final String WX_APPID = "$idEsc";
    static final String WX_APPSECRET = "$secretEsc";
}
"@
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText((Join-Path $cfgDir 'Config.java'), $cfgText, $utf8NoBom)

Write-Host '== aapt2 compile'
& "$bt\aapt2.exe" compile --dir (Join-Path $work 'res') -o (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '== aapt2 link'
& "$bt\aapt2.exe" link -o (Join-Path $build 'base.apk') -I $androidJar --manifest (Join-Path $work 'src\AndroidManifest.xml') (Join-Path $build 'res.zip') --java $gen --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '== javac'
$srcFiles = @()
$srcFiles += Get-ChildItem -Path (Join-Path $work 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$srcFiles += Get-ChildItem -Path $gen -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath $androidJar -d $classes @srcFiles
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '== d8'
& "$jdk\bin\jar.exe" cf (Join-Path $build 'classes.jar') -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
& "$bt\d8.bat" --release --min-api 24 --lib $androidJar --output $dexout (Join-Path $build 'classes.jar')
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '== merge dex'
& $py (Join-Path $work 'add_dex.py') (Join-Path $build 'base.apk') (Join-Path $dexout 'classes.dex') (Join-Path $build 'unsigned.apk')
if ($LASTEXITCODE -ne 0) { throw 'merge dex failed' }

Write-Host '== zipalign'
& "$bt\zipalign.exe" -f -p 4 (Join-Path $build 'unsigned.apk') (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '== keystore'
$ks = $env:LEPAO_KEYSTORE
if (-not $ks) { $ks = Join-Path $work 'keystore.jks' }
if (-not (Test-Path -LiteralPath $ks)) {
    Write-Host 'No keystore found, generating a new one (alias lepao, password android)...'
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -storepass android -keypass android -alias lepao -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=LePao Helper'
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}

Write-Host '== sign'
$outDir = Join-Path $repoRoot 'download'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$apk = Join-Path $outDir 'lepao-official-login-helper.apk'
if (Test-Path -LiteralPath $apk) { Remove-Item -LiteralPath $apk -Force }
& "$bt\apksigner.bat" sign --ks $ks --ks-key-alias lepao --ks-pass pass:android --key-pass pass:android --out $apk (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

Write-Host '== verify'
& "$bt\apksigner.bat" verify --verbose $apk
if ($LASTEXITCODE -ne 0) { throw 'verify failed' }

Get-Item -LiteralPath $apk | Select-Object FullName, Length
Get-FileHash -LiteralPath $apk -Algorithm SHA256
