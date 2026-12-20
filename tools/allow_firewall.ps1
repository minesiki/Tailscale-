$ErrorActionPreference = 'Stop'

$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host '请右键单击此脚本，选择“以管理员身份运行”。'
    exit 1
}

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$app = Join-Path $root 'dist\TailscaleTransfer\TailscaleTransfer.exe'
$ruleName = 'Tailscale 互传 (TCP 8123)'
if (-not (Test-Path -LiteralPath $app)) {
    Write-Host "找不到 Windows 应用: $app"
    Write-Host '请先运行 tools\build_windows.ps1 生成它。'
    exit 1
}

$existing = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
if ($existing) {
    Write-Host "防火墙规则已存在: $ruleName"
    exit 0
}

New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Action Allow `
    -Protocol TCP -LocalPort 8123 -Profile Any -Program $app `
    -Description 'Allow TailscaleTransfer file sharing on TCP 8123; the app itself only accepts Tailscale peers with the access code.' | Out-Null
Write-Host "已添加入站规则: $ruleName"
Write-Host "允许程序: $app"
Write-Host "允许端口: TCP 8123"
