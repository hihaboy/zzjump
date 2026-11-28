# FLOWSTATE bootstrap: gradle wrapper + optional Android SDK
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File D:\AI\jumptool\bootstrap.ps1

$ErrorActionPreference = "Stop"
$Root = "D:\AI\jumptool"
$WrapperDir = Join-Path $Root "gradle\wrapper"
New-Item -ItemType Directory -Force -Path $WrapperDir | Out-Null

# 1) gradle-wrapper.properties
$propsTarget = Join-Path $WrapperDir "gradle-wrapper.properties"
$propsSrcTxt = Join-Path $WrapperDir "gradle-wrapper.properties.txt"
if (Test-Path $propsSrcTxt) {
    Copy-Item -Force $propsSrcTxt $propsTarget
} else {
    $props = @(
        "distributionBase=GRADLE_USER_HOME",
        "distributionPath=wrapper/dists",
        "distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip",
        "networkTimeout=10000",
        "validateDistributionUrl=true",
        "zipStoreBase=GRADLE_USER_HOME",
        "zipStorePath=wrapper/dists"
    ) -join "`n"
    [System.IO.File]::WriteAllText($propsTarget, $props + "`n", (New-Object System.Text.ASCIIEncoding))
}
Write-Host "[ok] gradle-wrapper.properties"

# 2) gradle-wrapper.jar
$jar = Join-Path $WrapperDir "gradle-wrapper.jar"
if (-not (Test-Path $jar) -or ((Get-Item $jar).Length -lt 10000)) {
    $urls = @(
        "https://raw.githubusercontent.com/gradle/gradle/v8.9.0/gradle/wrapper/gradle-wrapper.jar",
        "https://github.com/gradle/gradle/raw/v8.9.0/gradle/wrapper/gradle-wrapper.jar"
    )
    $ok = $false
    foreach ($u in $urls) {
        try {
            Write-Host "download wrapper jar: $u"
            Invoke-WebRequest -Uri $u -OutFile $jar -UseBasicParsing
            if ((Get-Item $jar).Length -gt 10000) {
                $ok = $true
                break
            }
        } catch {
            Write-Host "  fail: $_"
        }
    }
    if (-not $ok) {
        $zip = Join-Path $env:TEMP "gradle-8.9-bin.zip"
        $url = "https://services.gradle.org/distributions/gradle-8.9-bin.zip"
        if (-not (Test-Path $zip)) {
            Write-Host "download gradle-8.9-bin.zip ..."
            Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing
        }
        $extract = Join-Path $env:TEMP "gradle-8.9-extract"
        if (Test-Path $extract) { Remove-Item -Recurse -Force $extract }
        Expand-Archive -Path $zip -DestinationPath $extract -Force
        $gradleBat = Get-ChildItem -Path $extract -Filter "gradle.bat" -Recurse | Select-Object -First 1
        if ($null -eq $gradleBat) { throw "gradle.bat not found in distribution" }
        Push-Location $Root
        try {
            & $gradleBat.FullName wrapper --gradle-version 8.9
        } finally {
            Pop-Location
        }
    }
}
if (-not (Test-Path $jar)) {
    throw "gradle-wrapper.jar missing"
}
Write-Host "[ok] gradle-wrapper.jar size=$((Get-Item $jar).Length)"

# 3) Android SDK
$SdkRoot = "D:\Android\sdk"
$needSdk = -not (Test-Path (Join-Path $SdkRoot "platforms\android-35"))
if ($needSdk) {
    Write-Host "SDK incomplete, installing to $SdkRoot ..."
    $setup = Join-Path $Root "setup-sdk.ps1"
    & powershell -NoProfile -ExecutionPolicy Bypass -File $setup
    if (-not (Test-Path (Join-Path $SdkRoot "platforms\android-35"))) {
        throw "setup-sdk.ps1 failed: platforms/android-35 still missing"
    }
} else {
    Write-Host "[ok] SDK present: $SdkRoot"
}

# 4) local.properties
$lpPath = Join-Path $Root "local.properties"
$lpBody = "sdk.dir=D:\\Android\\sdk`n"
[System.IO.File]::WriteAllText($lpPath, $lpBody, (New-Object System.Text.ASCIIEncoding))
Write-Host "[ok] local.properties"

Write-Host ""
Write-Host "Next:"
Write-Host "  cd $Root"
Write-Host "  .\gradlew.bat assembleDebug"
