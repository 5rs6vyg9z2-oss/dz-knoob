param([string]$InnoCompiler = (Join-Path $PSScriptRoot 'tools/inno6/ISCC.exe'))
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$fixture = Join-Path $project ('target/shortcut-migration-test-' + [guid]::NewGuid().ToString('N'))
$links = Join-Path $fixture 'atalhos'
$backup = Join-Path $fixture 'backup'
$app = Join-Path $fixture 'app'
New-Item -ItemType Directory -Path $links,$app | Out-Null
Set-Content -LiteralPath (Join-Path $app 'DZ KnooB.exe') -Value 'fixture, nao executar'
$shell = New-Object -ComObject WScript.Shell
function NewLink($Name, $Target, $Arguments = '') {
    $path = Join-Path $links "$Name.lnk"
    $link = $shell.CreateShortcut($path)
    $link.TargetPath = $Target
    $link.Arguments = $Arguments
    $link.WorkingDirectory = Join-Path $fixture 'pasta-antiga'
    $link.Save()
    $path
}
$legacyExe = Join-Path $env:LOCALAPPDATA 'DZ KnooB/DZ KnooB.exe'
$legacyJar = Join-Path $env:LOCALAPPDATA 'DZ KnooB (local)/DZ KnooB.jar'
$migrated = @(
    (NewLink 'DZ KnooB antigo' $legacyExe),
    (NewLink 'DZ KnooB Java antigo' 'C:\Java-removido\bin\javaw.exe' ('-jar "' + $legacyJar + '"'))
)
$untouched = @(
    (NewLink 'Outro aplicativo' 'C:\Outro\app.exe'),
    (NewLink 'DZ KnooB nome parecido' 'C:\Outro\DZ KnooB.exe'),
    (NewLink 'DZ KnooB argumentos especiais' $legacyExe '--security-test'),
    (NewLink 'DZ KnooB Java argumentos especiais' 'C:\Java-removido\bin\javaw.exe' ('-jar "' + $legacyJar + '" --outro'))
)
$before = @{}
foreach ($path in @($migrated) + @($untouched)) { $before[$path] = (Get-FileHash -LiteralPath $path).Hash }
$include = Join-Path $PSScriptRoot 'Shortcut-Migration.iss'
$includeLine = if (Test-Path -LiteralPath $include) { '#include "' + $include + '"' } else { '; versão atual: nenhuma migração de atalhos' }
$harness = @"
#define ShortcutMigrationTestRoot "$links"
#define ShortcutMigrationBackupRoot "$backup"
[Setup]
AppName=DZ KnooB teste de atalhos
AppVersion=1.0
DefaultDirName=$app
DisableDirPage=yes
PrivilegesRequired=lowest
Uninstallable=no
CreateUninstallRegKey=no
OutputDir=$fixture
OutputBaseFilename=shortcut-test
SetupLogging=yes
$includeLine
"@
$harnessPath = Join-Path $fixture 'test.iss'
$harness | Set-Content -LiteralPath $harnessPath -Encoding utf8BOM
& $InnoCompiler /Q $harnessPath
if ($LASTEXITCODE -ne 0) { throw 'Falha ao compilar teste do instalador.' }
$setup = Join-Path $fixture 'shortcut-test.exe'
function RunMigration($Name) {
    $process = Start-Process -FilePath $setup -ArgumentList @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART',('/LOG="' + (Join-Path $fixture "$Name.log") + '"')) -WindowStyle Hidden -Wait -PassThru
    if ($process.ExitCode -ne 0) { throw "Migração retornou $($process.ExitCode)" }
}
RunMigration 'first'
foreach ($path in $migrated) {
    $link = $shell.CreateShortcut($path)
    if ($link.TargetPath -ne (Join-Path $app 'DZ KnooB.exe') -or $link.Arguments -ne '' -or $link.WorkingDirectory -ne $app) { throw "Atalho antigo não migrado: $path" }
}
foreach ($path in $untouched) {
    if ((Get-FileHash -LiteralPath $path).Hash -ne $before[$path]) { throw 'Atalho desconhecido ou com argumentos especiais foi alterado.' }
}
$copies = @(Get-ChildItem -LiteralPath $backup -Filter '*.lnk' -Recurse)
if ($copies.Count -ne 2) { throw 'Os dois atalhos antigos precisam de backup.' }
foreach ($path in $migrated) {
    if (!@($copies | Where-Object { (Get-FileHash -LiteralPath $_.FullName).Hash -eq $before[$path] }).Count) { throw 'Backup não corresponde ao atalho original.' }
}
RunMigration 'second'
if (@(Get-ChildItem -LiteralPath $backup -Filter '*.lnk' -Recurse).Count -ne 2) { throw 'Reinstalação repetiu a migração sem necessidade.' }
'SHORTCUT_MIGRATION_OK: EXE antigo e Java externo migrados; backups idênticos; desconhecidos preservados; reinstalação idempotente.'
"Logs: $fixture"
