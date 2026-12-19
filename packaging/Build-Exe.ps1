param([string]$JdkRoot, [string]$WixRoot)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (!$JdkRoot) { $JdkRoot = (Get-ChildItem (Join-Path $PSScriptRoot 'tools/temurin21') -Directory | Select-Object -First 1).FullName }
if (!$WixRoot) { $WixRoot = Join-Path $PSScriptRoot 'tools/wix314' }
foreach ($file in @((Join-Path $JdkRoot 'bin/jpackage.exe'), (Join-Path $WixRoot 'candle.exe'))) {
    if (!(Test-Path -LiteralPath $file)) { throw "Ferramenta ausente: $file" }
}
Push-Location $project
$previousPath = $env:PATH
try {
    [xml]$pom = Get-Content -LiteralPath 'pom.xml' -Raw
    $version = [string]$pom.project.version
    if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Versão inválida.' }
    $build = Join-Path $project ('dist/exe-' + $version + '-' + [guid]::NewGuid().ToString('N'))
    $inputFolder = Join-Path $build 'input'
    $runtime = Join-Path $build 'runtime'
    $output = Join-Path $build 'download'
    New-Item -ItemType Directory $inputFolder, $output | Out-Null
    # Lista explícita: não copiar contas, configurações nem logs do computador.
    Copy-Item -LiteralPath 'target/DZ KnooB.jar','packaging/PRIVACIDADE.txt','packaging/THIRD-PARTY-NOTICES.txt','packaging/THIRD-PARTY-LICENSES.txt' -Destination $inputFolder
    & (Join-Path $JdkRoot 'bin/jlink.exe') --add-modules 'java.base,java.compiler,java.desktop,java.net.http,java.prefs,java.sql,jdk.httpserver,jdk.crypto.ec,jdk.unsupported' --strip-debug --no-header-files --no-man-pages --compress=2 --output $runtime
    if ($LASTEXITCODE -ne 0) { throw 'Falha no runtime.' }
    & (Join-Path $JdkRoot 'bin/jpackage.exe') --type app-image --name 'DZ KnooB' --app-version $version --vendor DZ --input $inputFolder --main-jar 'DZ KnooB.jar' --main-class pessoal.spotify.Main --runtime-image $runtime --dest (Join-Path $build 'image') --icon 'DZ KnooB.ico' --java-options '-Dknoob.installed=true' --java-options '-Dfile.encoding=UTF-8'
    if ($LASTEXITCODE -ne 0) { throw 'Falha no executável.' }
    $env:PATH = $WixRoot + ';' + $previousPath
    & (Join-Path $JdkRoot 'bin/jpackage.exe') --type exe --name 'DZ KnooB' --app-version $version --vendor DZ --app-image (Join-Path $build 'image/DZ KnooB') --dest $output --win-per-user-install --win-menu --win-menu-group 'DZ KnooB' --win-shortcut --win-upgrade-uuid 'c218fbcd-a8e5-49f3-9db6-720c646c653c'
    if ($LASTEXITCODE -ne 0) { throw 'Falha no instalador.' }
    $installer = Join-Path $output ("DZ-KnooB-Setup-$version.exe")
    Move-Item -LiteralPath (Join-Path $output "DZ KnooB-$version.exe") -Destination $installer
    $hash = (Get-FileHash -LiteralPath $installer -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  $([IO.Path]::GetFileName($installer))" | Set-Content -LiteralPath (Join-Path $output 'SHA256SUMS.txt') -Encoding ascii
    @{version=$version;installer=$installer;sha256=$hash;image=(Join-Path $build 'image/DZ KnooB')} | ConvertTo-Json -Compress
} finally {
    $env:PATH = $previousPath
    Pop-Location
}
