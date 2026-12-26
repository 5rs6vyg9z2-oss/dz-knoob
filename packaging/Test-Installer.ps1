param([Parameter(Mandatory=$true)][string]$Installer)
$ErrorActionPreference = 'Stop'
$Installer = (Resolve-Path -LiteralPath $Installer).Path
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$registration = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{F30AB8E7-36EB-47C5-9D94-C89892159E79}_is1'
if (Test-Path -LiteralPath $registration) { throw 'Execute este teste em um usuário sem a instalação Inno Setup existente.' }
$fixture = Join-Path $project ('target/installer-test-' + [guid]::NewGuid().ToString('N'))
$destination = Join-Path $fixture 'Aplicativo de teste'
New-Item -ItemType Directory -Path $fixture | Out-Null
$data = Join-Path $env:LOCALAPPDATA 'DZ KnooB/config'
function DataFingerprint {
    if (Test-Path -LiteralPath $data) {
        # Lock, request counters and transient files change while the real app runs.
        @(Get-ChildItem -LiteralPath $data -File -Recurse | Where-Object { $_.Name -notmatch '^(instance\.lock|open\.request|request-metrics\.properties|\.knoob-.*\.tmp)$' } | Sort-Object FullName | ForEach-Object {
            $_.FullName + ':' + (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash
        }) -join "`n"
    }
}
function Install([string]$Log) {
    $process = Start-Process -FilePath $Installer -ArgumentList @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART','/NOICONS','/TASKS=""',('/DIR="' + $destination + '"'),('/LOG="' + $Log + '"')) -WindowStyle Hidden -Wait -PassThru
    if ($process.ExitCode -ne 0) { throw "Instalação falhou: $($process.ExitCode). Log: $Log" }
    $text = Get-Content -LiteralPath $Log -Raw
    if ($text -notmatch 'Administrative install mode: No') { throw 'O instalador não confirmou modo sem administrador.' }
    $installedJar = Join-Path $destination 'app/DZ KnooB.jar'
    if ((Get-FileHash -LiteralPath $installedJar).Hash -ne (Get-FileHash -LiteralPath (Join-Path $project 'target/DZ KnooB.jar')).Hash) { throw 'JAR instalado divergente.' }
    if (!(Test-Path -LiteralPath (Join-Path $destination 'runtime/bin/java.exe'))) { throw 'Java embutido ausente.' }
}
$before = DataFingerprint
Install (Join-Path $fixture 'install.log')
$marker = Join-Path $destination 'arquivo-do-usuario.txt'
'Preservar arquivo que não pertence ao instalador' | Set-Content -LiteralPath $marker
Install (Join-Path $fixture 'upgrade.log')
if (!(Test-Path -LiteralPath $marker)) { throw 'Atualização removeu arquivo do usuário.' }
$uninstall = Join-Path $destination 'unins000.exe'
$process = Start-Process -FilePath $uninstall -ArgumentList @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART',('/LOG="' + (Join-Path $fixture 'uninstall.log') + '"')) -WindowStyle Hidden -Wait -PassThru
if ($process.ExitCode -ne 0) { throw "Desinstalação falhou: $($process.ExitCode)" }
if (Test-Path -LiteralPath (Join-Path $destination 'DZ KnooB.exe')) { throw 'Executável não removido.' }
if (!(Test-Path -LiteralPath $marker)) { throw 'Desinstalação removeu arquivo que não pertence ao instalador.' }
if ((DataFingerprint) -ne $before) { throw 'Dados reais do aplicativo foram alterados.' }
if (Test-Path -LiteralPath $registration) { throw 'Registro de desinstalação de teste permaneceu.' }
'INSTALLER_OK: instalação e atualização sem administrador, Java incluído, JAR idêntico e desinstalação preservando dados.'
"Logs: $fixture"
