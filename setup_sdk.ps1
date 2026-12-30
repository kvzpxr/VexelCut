param(
    [string]$SdkRoot = (Join-Path $env:LOCALAPPDATA "Android\Sdk")
)

$ErrorActionPreference = "Stop"

Write-Host "========================================" -ForegroundColor Cyan
Write-Host "   Android SDK Command-Line Setup" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "Target SDK folder: $SdkRoot"

# Ensure JAVA_HOME is set (prefer Android Studio bundled JBR if present, or system Java)
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    $jbr = "C:\Program Files\Android\Android Studio\jbr"
    if (Test-Path (Join-Path $jbr "bin\java.exe")) {
        $env:JAVA_HOME = $jbr
        $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    }
}

$javaExe = Get-Command java -ErrorAction SilentlyContinue
if (-not $javaExe) {
    Write-Host "[ERROR] Java (JDK 17 or 21) is required." -ForegroundColor Red
    Write-Host "Install Microsoft Build of OpenJDK 17/21 (winget install Microsoft.OpenJDK.21) and re-run." -ForegroundColor Yellow
    exit 1
}

Write-Host "[OK] Using Java: $($javaExe.Source)" -ForegroundColor Green

$CmdlineLatest = Join-Path $SdkRoot "cmdline-tools\latest"
$SdkManager = Join-Path $CmdlineLatest "bin\sdkmanager.bat"

# 1. Download Android Command Line Tools if not installed yet
if (-not (Test-Path $SdkManager)) {
    Write-Host "[INFO] Downloading Google Android Command Line Tools (fast download)..." -ForegroundColor Yellow
    $TempZip = Join-Path $env:TEMP "android-cmdline-tools.zip"
    $TempExtract = Join-Path $env:TEMP "android-cmdline-extract"
    $DownloadUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"

    $ProgressPreference = "SilentlyContinue"
    $curlExe = Get-Command curl.exe -ErrorAction SilentlyContinue
    if ($curlExe) {
        & $curlExe.Source -L --fail --progress-bar -o $TempZip $DownloadUrl
        if ($LASTEXITCODE -ne 0) {
            Write-Host "[WARN] curl download failed, falling back to PowerShell download..." -ForegroundColor Yellow
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Invoke-WebRequest -Uri $DownloadUrl -OutFile $TempZip -UseBasicParsing
        }
    } else {
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        Invoke-WebRequest -Uri $DownloadUrl -OutFile $TempZip -UseBasicParsing
    }

    if (Test-Path $TempExtract) {
        Remove-Item $TempExtract -Recurse -Force
    }
    Write-Host "[INFO] Extracting Command Line Tools..." -ForegroundColor Yellow
    Expand-Archive -Path $TempZip -DestinationPath $TempExtract -Force

    New-Item -ItemType Directory -Force -Path (Join-Path $SdkRoot "cmdline-tools") | Out-Null
    if (Test-Path $CmdlineLatest) {
        Remove-Item $CmdlineLatest -Recurse -Force
    }
    Move-Item -Path (Join-Path $TempExtract "cmdline-tools") -Destination $CmdlineLatest

    Remove-Item $TempZip -Force -ErrorAction SilentlyContinue
    Remove-Item $TempExtract -Recurse -Force -ErrorAction SilentlyContinue
    Write-Host "[OK] Command Line Tools installed to $CmdlineLatest" -ForegroundColor Green
} else {
    Write-Host "[OK] Command Line Tools already installed." -ForegroundColor Green
}

$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot

# 2. Accept SDK licenses automatically
Write-Host "[INFO] Accepting Android SDK licenses..." -ForegroundColor Yellow
$yesInput = ("y`n" * 30)
$yesInput | & $SdkManager --licenses | Out-Null

# 3. Install required SDK packages for VexelCut (API 35)
Write-Host "[INFO] Installing platform-tools, Android SDK Platform 35, and Build-Tools 35.0.0..." -ForegroundColor Yellow
& $SdkManager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERROR] sdkmanager failed with exit code $LASTEXITCODE" -ForegroundColor Red
    exit $LASTEXITCODE
}

Write-Host ""
Write-Host "[OK] Android SDK is ready at: $SdkRoot" -ForegroundColor Green
Write-Host "You can now build the APK directly from VS Code (Ctrl+Shift+B)!" -ForegroundColor Cyan
