$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$gradle = Join-Path $root 'tools\gradle\gradle-8.7\bin\gradle.bat'
if (-not (Test-Path -LiteralPath $gradle)) {
    $gradle = Join-Path $root 'gradlew.bat'
}
if (-not (Test-Path -LiteralPath $gradle)) {
    throw '找不到 Gradle。请保留 tools\gradle\gradle-8.7 或先生成 Gradle Wrapper。'
}

Push-Location $root
try {
    & $gradle ':desktop:installDist' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Gradle 构建失败，退出码 $LASTEXITCODE" }

    $jpackage = Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
    if (-not (Test-Path -LiteralPath $jpackage)) {
        $jpackage = 'C:\Program Files\Java\jdk-21\bin\jpackage.exe'
    }
    if (-not (Test-Path -LiteralPath $jpackage)) { throw '找不到 jpackage.exe，请安装 JDK 21 并设置 JAVA_HOME。' }

    $dist = Join-Path $root 'dist'
    $appDir = Join-Path $dist 'TailscaleTransfer'
    $versionedAppDir = Join-Path $dist 'TailscaleTransfer-1.3.3'
    $stagingRoot = Join-Path $dist '.staging'
    New-Item -ItemType Directory -Force -Path $dist | Out-Null
    if (Test-Path -LiteralPath $stagingRoot) { Remove-Item -LiteralPath $stagingRoot -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $stagingRoot | Out-Null
    $inputDir = Join-Path $root 'desktop\build\install\desktop\lib'
    & $jpackage --type app-image --name TailscaleTransfer --app-version 1.3.3 `
        --input $inputDir --main-jar 'TailscaleTransfer-1.3.3.jar' `
        --main-class 'com.tailtransfer.desktop.Main' `
        --icon (Join-Path $root 'tools\icon.ico') `
        --dest $stagingRoot --java-options '-Dfile.encoding=UTF-8'
    if ($LASTEXITCODE -ne 0) { throw "jpackage 失败，退出码 $LASTEXITCODE" }
    $stagedApp = Join-Path $stagingRoot 'TailscaleTransfer'
    if (-not (Test-Path -LiteralPath (Join-Path $stagedApp 'TailscaleTransfer.exe'))) {
        throw "jpackage 输出不完整: $stagedApp"
    }

    $zip = Join-Path $dist 'Tailscale互传-Windows-1.3.3.zip'
    if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
    Compress-Archive -Path $stagedApp -DestinationPath $zip -Force

    $finalAppDir = $null
    $running = Get-Process TailscaleTransfer -ErrorAction SilentlyContinue
    if (-not $running) {
        $backup = Join-Path $dist ('TailscaleTransfer.backup-' + (Get-Date -Format 'yyyyMMddHHmmss'))
        try {
            if (Test-Path -LiteralPath $appDir) {
                Move-Item -LiteralPath $appDir -Destination $backup -ErrorAction Stop
            }
            Move-Item -LiteralPath $stagedApp -Destination $appDir -ErrorAction Stop
            if (Test-Path -LiteralPath $backup) {
                Remove-Item -LiteralPath $backup -Recurse -Force -ErrorAction SilentlyContinue
            }
            $finalAppDir = $appDir
        } catch {
            if (-not (Test-Path -LiteralPath $appDir) -and (Test-Path -LiteralPath $backup)) {
                try { Move-Item -LiteralPath $backup -Destination $appDir -ErrorAction Stop } catch { }
            }
        }
    }
    if (-not $finalAppDir) {
        if (Test-Path -LiteralPath $versionedAppDir) {
            Remove-Item -LiteralPath $versionedAppDir -Recurse -Force -ErrorAction SilentlyContinue
        }
        Move-Item -LiteralPath $stagedApp -Destination $versionedAppDir -ErrorAction Stop
        $finalAppDir = $versionedAppDir
        Write-Warning '旧版应用正在运行或文件被占用，未能覆盖 dist\TailscaleTransfer；新版本目录已改为版本化目录。请先关闭旧应用再解压压缩包。'
    }
    if (Test-Path -LiteralPath $stagingRoot) {
        Remove-Item -LiteralPath $stagingRoot -Recurse -Force -ErrorAction SilentlyContinue
    }
    Write-Host "Windows 应用已生成: $finalAppDir\TailscaleTransfer.exe"
    Write-Host "压缩包已生成: $zip"
} finally {
    Pop-Location
}
