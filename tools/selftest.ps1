$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$gradle = Join-Path $root 'tools\gradle\gradle-8.7\bin\gradle.bat'
if (-not (Test-Path -LiteralPath $gradle)) { $gradle = Join-Path $root 'gradlew.bat' }

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Push-Location $root
try {
    & $gradle ':desktop:selftest' '--console=plain'
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
