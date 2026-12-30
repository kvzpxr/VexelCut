param(
    [switch]$Release,
    [switch]$Clean,
    [switch]$Install,
    [switch]$NoOpen,
    [switch]$AutoSetupSdk
)

$ErrorActionPreference = "Stop"

$ProjectDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "   VexelCut VS Code APK Builder" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "Project: $ProjectDir"

# 1. Detect Java (prefer bundled JBR or JDK 17/21)
$JavaCandidates = @(
    $env:JAVA_HOME,
    "C:\Program Files\Android\Android Studio\jbr",
    "C:\Program Files\Android\Android Studio\jre"
) | Where-Object { $_ -and (Test-Path (Join-Path $_ "bin\java.exe")) }
$JavaCandidates = @($JavaCandidates)

if ($JavaCandidates.Count -gt 0) {
    $env:JAVA_HOME = $JavaCandidates[0]
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    Write-Host "[OK] JAVA_HOME = $env:JAVA_HOME" -ForegroundColor Green
} else {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if ($javaCmd) {
        Write-Host "[OK] Using system java: $($javaCmd.Source)" -ForegroundColor Green
    } else {
        Write-Host "[ERROR] Java (JDK 17/21) not found." -ForegroundColor Red
        Write-Host "Install OpenJDK 21 with: winget install Microsoft.OpenJDK.21" -ForegroundColor Yellow
        exit 1
    }
}

# 2. Detect Android SDK (or auto-install via Google Command Line Tools — no Android Studio needed!)
$SdkCandidates = @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA "Android\Sdk"),
    "C:\Android\Sdk",
    "C:\Android\android-sdk"
) | Where-Object { $_ -and (Test-Path (Join-Path $_ "platforms\android-35")) }
$SdkCandidates = @($SdkCandidates)

$SdkDir = $null
if ($SdkCandidates.Count -gt 0) {
    $SdkDir = $SdkCandidates[0]
    Write-Host "[OK] Android SDK = $SdkDir" -ForegroundColor Green
} else {
    $DefaultSdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    if ($AutoSetupSdk) {
        Write-Host "[INFO] Android SDK Platform 35 not found. Running automatic command-line setup..." -ForegroundColor Yellow
        & (Join-Path $ProjectDir "setup_sdk.ps1") -SdkRoot $DefaultSdk
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        $SdkDir = $DefaultSdk
    } else {
        Write-Host "[ERROR] Android SDK Platform 35 not found." -ForegroundColor Red
        Write-Host "Run '.\setup_sdk.ps1' (or run VS Code task 'Setup Android SDK (No Android Studio)') once to install it automatically." -ForegroundColor Yellow
        Write-Host "Or run: .\build_apk.ps1 -AutoSetupSdk" -ForegroundColor Yellow
        exit 1
    }
}

$env:ANDROID_HOME = $SdkDir
$env:ANDROID_SDK_ROOT = $SdkDir

# 3. Mirror locally when running from a UNC network share
$BuildDir = $ProjectDir
$IsUnc = $ProjectDir.StartsWith("\\")
if ($IsUnc) {
    $BuildDir = Join-Path $env:LOCALAPPDATA "VexelCutBuild"
    Write-Host "[INFO] Network path detected. Syncing source to local cache: $BuildDir" -ForegroundColor Yellow
    New-Item -ItemType Directory -Force -Path $BuildDir | Out-Null
    $null = robocopy $ProjectDir $BuildDir /MIR /XD ".gradle" "build" "output" ".idea" ".vscode" /XF "*.apk" /NFL /NDL /NJH /NJS /NC /NS
    if ($LASTEXITCODE -ge 8) {
        Write-Host "[ERROR] Failed to copy project files locally (robocopy code $LASTEXITCODE)." -ForegroundColor Red
        exit 1
    }
}

# 4. Write local.properties with sdk.dir
$EscapedSdk = $SdkDir -replace "\\", "\\"
$EscapedSdk = $EscapedSdk -replace ":", "\:"
"sdk.dir=$EscapedSdk" | Set-Content -Path (Join-Path $BuildDir "local.properties") -Encoding ASCII
Write-Host "[OK] Updated local.properties" -ForegroundColor Green

# 5. Locate or bootstrap Gradle 8.9
$GradleCmd = $null
$GradlewBat = Join-Path $BuildDir "gradlew.bat"
$GradlewJar = Join-Path $BuildDir "gradle\wrapper\gradle-wrapper.jar"

if ((Test-Path $GradlewBat) -and (Test-Path $GradlewJar)) {
    $GradleCmd = $GradlewBat
    Write-Host "[OK] Using Gradle Wrapper" -ForegroundColor Green
} elseif (Get-Command gradle -ErrorAction SilentlyContinue) {
    $GradleCmd = (Get-Command gradle).Source
    Write-Host "[OK] Using installed Gradle: $GradleCmd" -ForegroundColor Green
} else {
    $GradleVersion = "8.9"
    $GradleHome = Join-Path $env:LOCALAPPDATA "VexelCutGradle\gradle-$GradleVersion"
    $GradleBin = Join-Path $GradleHome "bin\gradle.bat"
    if (-not (Test-Path $GradleBin)) {
        Write-Host "[INFO] Downloading Gradle $GradleVersion (fast download, one-time setup)..." -ForegroundColor Yellow
        $ZipDir = Join-Path $env:LOCALAPPDATA "VexelCutGradle"
        $ZipPath = Join-Path $ZipDir "gradle-$GradleVersion-bin.zip"
        $GradleUrl = "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
        New-Item -ItemType Directory -Force -Path $ZipDir | Out-Null
        $ProgressPreference = "SilentlyContinue"
        $curlExe = Get-Command curl.exe -ErrorAction SilentlyContinue
        if ($curlExe) {
            & $curlExe.Source -L --fail --progress-bar -o $ZipPath $GradleUrl
            if ($LASTEXITCODE -ne 0) {
                [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
                Invoke-WebRequest -Uri $GradleUrl -OutFile $ZipPath -UseBasicParsing
            }
        } else {
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Invoke-WebRequest -Uri $GradleUrl -OutFile $ZipPath -UseBasicParsing
        }
        Write-Host "[INFO] Extracting Gradle $GradleVersion..." -ForegroundColor Yellow
        Expand-Archive -Path $ZipPath -DestinationPath $ZipDir -Force
        Remove-Item $ZipPath -Force -ErrorAction SilentlyContinue
    }
    $GradleCmd = $GradleBin
    Write-Host "[OK] Using Gradle $GradleVersion" -ForegroundColor Green
}

# 6. Build the APK
$Tasks = @()
if ($Clean) { $Tasks += "clean" }
$Tasks += if ($Release) { "assembleRelease" } else { "assembleDebug" }

Write-Host ""
Write-Host "[BUILD] Running gradle $($Tasks -join ' ') ..." -ForegroundColor Cyan

Push-Location $BuildDir
try {
    & $GradleCmd @Tasks --stacktrace
    $GradleExit = $LASTEXITCODE
} finally {
    Pop-Location
}

if ($GradleExit -ne 0) {
    Write-Host ""
    Write-Host "[ERROR] Build failed with exit code $GradleExit." -ForegroundColor Red
    exit $GradleExit
}

# 7. Copy resulting APK into project's output/ folder
$Variant = if ($Release) { "release" } else { "debug" }
$ApkSearchDir = Join-Path $BuildDir "app\build\outputs\apk\$Variant"
$ApkFile = Get-ChildItem -Path $ApkSearchDir -Filter "*.apk" -ErrorAction SilentlyContinue | Select-Object -First 1

if (-not $ApkFile) {
    Write-Host "[ERROR] Build succeeded, but no APK was found in $ApkSearchDir." -ForegroundColor Red
    exit 1
}

$OutputDir = Join-Path $ProjectDir "output"
New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$DestApk = Join-Path $OutputDir "VexelCut-$Variant.apk"
Copy-Item -Path $ApkFile.FullName -Destination $DestApk -Force

Write-Host ""
Write-Host "========================================" -ForegroundColor Green
Write-Host "   APK BUILD SUCCESSFUL!" -ForegroundColor Green
Write-Host "   Saved to: $DestApk" -ForegroundColor Green
Write-Host "========================================" -ForegroundColor Green

# 8. Optional: Install directly on USB-connected Android device
if ($Install) {
    $AdbExe = Join-Path $SdkDir "platform-tools\adb.exe"
    if (Test-Path $AdbExe) {
        Write-Host "[INFO] Installing APK on connected device via adb..." -ForegroundColor Cyan
        & $AdbExe install -r $DestApk
        if ($LASTEXITCODE -eq 0) {
            Write-Host "[OK] Installed on device!" -ForegroundColor Green
            & $AdbExe shell am start -n "com.vexelcut.editor/.MainActivity"
        } else {
            Write-Host "[WARN] adb install failed. Make sure USB Debugging is enabled." -ForegroundColor Yellow
        }
    } else {
        Write-Host "[WARN] adb.exe not found in $SdkDir\platform-tools." -ForegroundColor Yellow
    }
}

if (-not $NoOpen) {
    Start-Process explorer.exe -ArgumentList "`"$OutputDir`""
}
