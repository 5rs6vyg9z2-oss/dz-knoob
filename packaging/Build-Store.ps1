param([string]$JdkRoot = $env:JAVA_HOME, [string]$MakeAppx, [switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (!$JdkRoot -or !(Test-Path -LiteralPath (Join-Path $JdkRoot 'bin/jpackage.exe'))) { throw 'Informe -JdkRoot com um JDK que contenha jpackage.exe.' }
Push-Location $project
try {
    if (!$SkipBuild) {
        & mvn -B -ntp '-Dmaven.repo.local=.m2' package
        if ($LASTEXITCODE -ne 0) { throw 'Falha na compilação.' }
    }
    [xml]$pom = Get-Content -LiteralPath 'pom.xml' -Raw
    $version = [string]$pom.project.version
    if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Versão inválida para a Store.' }
    $folder = Join-Path $project ('dist/store-candidate-' + $version + '-' + [Guid]::NewGuid().ToString('N'))
    $inputFolder = Join-Path $folder 'input'
    New-Item -ItemType Directory $inputFolder | Out-Null
    Copy-Item -LiteralPath 'target/DZ KnooB.jar' -Destination $inputFolder
    $arguments = @('--type','app-image','--name','DZ KnooB','--app-version',$version,'--input',$inputFolder,'--main-jar','DZ KnooB.jar','--main-class','pessoal.spotify.Main','--dest',$folder,'--icon',(Join-Path $PSScriptRoot 'DZ KnooB.ico'),'--java-options','-Dknoob.installed=true','--java-options','-Dknoob.store=true')
    $runtime = Join-Path $project 'packaging/runtime'
    if (Test-Path -LiteralPath (Join-Path $runtime 'bin/java.exe')) { $arguments += @('--runtime-image',$runtime) }
    & (Join-Path $JdkRoot 'bin/jpackage.exe') @arguments
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao criar imagem do aplicativo.' }
    if (!$MakeAppx) {
        $MakeAppx = Get-ChildItem (Join-Path $PSScriptRoot 'tools/sdk-buildtools/bin') -Filter makeappx.exe -Recurse | Where-Object {$_.FullName -match '\\x64\\'} | Select-Object -First 1 -ExpandProperty FullName
    }
    & (Join-Path $PSScriptRoot 'Prepare-Store.ps1') -AppImage (Join-Path $folder 'DZ KnooB') -IdentityFile (Join-Path $PSScriptRoot 'store-identity.json') -MakeAppx $MakeAppx
} finally { Pop-Location }