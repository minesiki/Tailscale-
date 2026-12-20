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
    & $gradle ':androidApp:assembleRelease' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Android 构建失败，退出码 $LASTEXITCODE" }

    $source = Join-Path $root 'androidApp\build\outputs\apk\release\androidApp-release.apk'
    if (-not (Test-Path -LiteralPath $source)) {
        throw "找不到 APK: $source"
    }
    $dist = Join-Path $root 'dist'
    New-Item -ItemType Directory -Force -Path $dist | Out-Null
    $target = Join-Path $dist 'Tailscale互传-Android-1.3.3.apk'
    Copy-Item -LiteralPath $source -Destination $target -Force
    Write-Host "Android APK 已生成: $target"
} finally {
    Pop-Location
}
