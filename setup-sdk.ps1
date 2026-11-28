# FLOWSTATE - Install Android SDK command-line tools (Windows PowerShell)
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File D:\AI\jumptool\setup-sdk.ps1

$ErrorActionPreference = "Stop"
$SdkRoot = "D:\Android\sdk"
$CmdlineZip = Join-Path $env:TEMP "commandlinetools-win.zip"
$CmdlineUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
$Proj = "D:\AI\jumptool"

Write-Host "==> SDK root: $SdkRoot"
New-Item -ItemType Directory -Force -Path (Join-Path $SdkRoot "cmdline-tools") | Out-Null

function Get-SdkManager {
    $path = Join-Path $SdkRoot "cmdline-tools\latest\bin\sdkmanager.bat"
    if (Test-Path $path) { return $path }

    Write-Host "==> Downloading command-line tools..."
    Write-Host "    $CmdlineUrl"
    Invoke-WebRequest -Uri $CmdlineUrl -OutFile $CmdlineZip -UseBasicParsing

    Write-Host "==> Extracting..."
    $extract = Join-Path $env:TEMP "android-cmdline-extract"
    if (Test-Path $extract) { Remove-Item -Recurse -Force $extract }
    Expand-Archive -Path $CmdlineZip -DestinationPath $extract -Force

    $candidate = $null
    if (Test-Path (Join-Path $extract "cmdline-tools\bin\sdkmanager.bat")) {
        $candidate = Join-Path $extract "cmdline-tools"
    } elseif (Test-Path (Join-Path $extract "bin\sdkmanager.bat")) {
        $candidate = $extract
    } else {
        $found = Get-ChildItem -Path $extract -Filter "sdkmanager.bat" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($null -ne $found) {
            $candidate = $found.Directory.Parent.FullName
        }
    }
    if ($null -eq $candidate) {
        throw "sdkmanager.bat not found after extract"
    }

    $dest = Join-Path $SdkRoot "cmdline-tools\latest"
    if (Test-Path $dest) { Remove-Item -Recurse -Force $dest }
    New-Item -ItemType Directory -Force -Path (Join-Path $SdkRoot "cmdline-tools") | Out-Null
    Move-Item -Path $candidate -Destination $dest
    return (Join-Path $dest "bin\sdkmanager.bat")
}

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw "java not found. Install JDK 17+ and add to PATH."
}

$sdkmanager = Get-SdkManager
$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot
Write-Host "==> sdkmanager: $sdkmanager"

# Pre-accept licenses (no interactive --licenses; avoids hang)
$licensesDir = Join-Path $SdkRoot "licenses"
New-Item -ItemType Directory -Force -Path $licensesDir | Out-Null
$licenseMap = @{
    "android-sdk-license"         = "24333f8a63b6825ea9c5514f83c2829b004d1fee"
    "android-sdk-preview-license" = "84831b9409646a918e30573bab4c9c91346d8abd"
    "google-gdk-license"          = "33b6a2b64607f11b759f320ef9dff4ae5c47d97a"
    "android-googletv-license"    = "601085b94cd77f0b54ff86406957099ebe79c4d6"
    "android-sdk-arm-dbt-license" = "859f317696f67ef3d7f30a50a5560e7834b43992"
    "mips-android-sysimage-license" = "e9acab5b5fbb560a72cfaecce8946896ff6aab9d"
}
foreach ($name in $licenseMap.Keys) {
    $file = Join-Path $licensesDir $name
    # license files use hash lines with leading spaces sometimes; write plain hash
    Set-Content -Path $file -Value $licenseMap[$name] -Encoding ASCII
}
Write-Host "==> licenses pre-accepted in $licensesDir"

$packages = @(
    "platform-tools",
    "platforms;android-35",
    "build-tools;35.0.0"
)
foreach ($pkg in $packages) {
    Write-Host "==> install $pkg"
    # No stdout redirect (avoids buffer deadlock); show live output
    $p = Start-Process -FilePath $sdkmanager -ArgumentList @("--sdk_root=$SdkRoot", $pkg) -Wait -PassThru -NoNewWindow
    Write-Host "    exit=$($p.ExitCode)"
}

$platformOk = Test-Path (Join-Path $SdkRoot "platforms\android-35")
$btOk = Test-Path (Join-Path $SdkRoot "build-tools\35.0.0")
$ptOk = Test-Path (Join-Path $SdkRoot "platform-tools\adb.exe")
Write-Host "==> check platforms=$platformOk build-tools=$btOk platform-tools=$ptOk"
if (-not $platformOk) {
    throw "platforms;android-35 missing after install"
}

$lpPath = Join-Path $Proj "local.properties"
$lpBody = "sdk.dir=D:\\Android\\sdk`n"
[System.IO.File]::WriteAllText($lpPath, $lpBody, (New-Object System.Text.ASCIIEncoding))
Write-Host "==> wrote $lpPath"
Write-Host "==> DONE. Next: cd D:\AI\jumptool"
Write-Host "    .\gradlew.bat assembleDebug"
