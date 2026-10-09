param(
    [Parameter(Mandatory=$true)][string]$AppImage,
    [string]$IdentityFile,
    [string]$MakeAppx
)
$ErrorActionPreference='Stop'
$source=(Resolve-Path -LiteralPath $AppImage).Path
foreach($name in @('app','runtime','DZ KnooB.exe')){if(!(Test-Path -LiteralPath (Join-Path $source $name))){throw "App-image incompleto: $name"}}
foreach($item in Get-ChildItem -LiteralPath $source){if($item.Name -notin @('app','runtime','DZ KnooB.exe')){throw "Arquivo inesperado na imagem: $($item.Name)"}}
$project=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$output=Join-Path $project ('dist/store/'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $output | Out-Null
$app=Join-Path $output 'App'
New-Item -ItemType Directory -Path $app | Out-Null
foreach($name in @('app','runtime','DZ KnooB.exe')){Copy-Item -LiteralPath (Join-Path $source $name) -Destination $app -Recurse}
$config=Join-Path $app 'app/DZ KnooB.cfg'
$text=[IO.File]::ReadAllText($config)
if($text -notmatch '\[JavaOptions\]'){throw 'Launcher sem opções Java'}
if($text -notmatch '(?m)^java-options=-Dknoob.store=true\s*$'){$text=$text.Replace('[JavaOptions]',"[JavaOptions]`r`njava-options=-Dknoob.store=true")}
if($text -notmatch 'java-options=-Dknoob.installed=true'){throw 'Launcher não usa dados por usuário'}
[IO.File]::WriteAllText($config,$text,[Text.UTF8Encoding]::new($false))
if($text -notmatch 'jpackage.app-version=([0-9]+\.[0-9]+\.[0-9]+)'){throw 'Versão do launcher ausente'}
$version=$Matches[1]+'.0'
Add-Type -AssemblyName System.Drawing
$assets=Join-Path $output 'Assets'
New-Item -ItemType Directory -Path $assets | Out-Null
$icon=[Drawing.Icon]::new((Join-Path $PSScriptRoot 'DZ KnooB.ico'))
$bitmap=$icon.ToBitmap()
try{foreach($size in @(44,50,150)){
    $image=[Drawing.Bitmap]::new($size,$size);$graphics=[Drawing.Graphics]::FromImage($image)
    try{$graphics.Clear([Drawing.Color]::Transparent);$graphics.InterpolationMode=[Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic;$graphics.DrawImage($bitmap,0,0,$size,$size);$image.Save((Join-Path $assets ('Logo'+$size+'.png')),[Drawing.Imaging.ImageFormat]::Png)}finally{$graphics.Dispose();$image.Dispose()}
}}finally{$bitmap.Dispose();$icon.Dispose()}
if(!$IdentityFile){Write-Output ([ordered]@{state='prepared-needs-identity';folder=$output;version=$version;storeUpdates=$true}|ConvertTo-Json -Compress);return}
$identity=Get-Content -LiteralPath $IdentityFile -Raw | ConvertFrom-Json
if($identity.Name -notmatch '^[A-Za-z0-9.-]{3,50}$' -or $identity.Publisher -notmatch '^CN=.+' -or [string]::IsNullOrWhiteSpace($identity.PublisherDisplayName)){throw 'Informe os três campos reais de identidade do Partner Center'}
$name=[Security.SecurityElement]::Escape([string]$identity.Name)
$publisher=[Security.SecurityElement]::Escape([string]$identity.Publisher)
$display=[Security.SecurityElement]::Escape([string]$identity.PublisherDisplayName)
$manifest=@"
<?xml version="1.0" encoding="utf-8"?>
<Package xmlns="http://schemas.microsoft.com/appx/manifest/foundation/windows10" xmlns:uap="http://schemas.microsoft.com/appx/manifest/uap/windows10" xmlns:uap10="http://schemas.microsoft.com/appx/manifest/uap/windows10/10" xmlns:rescap="http://schemas.microsoft.com/appx/manifest/foundation/windows10/restrictedcapabilities" IgnorableNamespaces="uap uap10 rescap">
 <Identity Name="$name" Publisher="$publisher" Version="$version" ProcessorArchitecture="x64" />
 <Properties><DisplayName>DZ KnooB</DisplayName><PublisherDisplayName>$display</PublisherDisplayName><Description>Controle de áudio e reprodução no Windows</Description><Logo>Assets\Logo50.png</Logo></Properties>
 <Resources><Resource Language="pt-BR" /></Resources>
 <Dependencies><TargetDeviceFamily Name="Windows.Desktop" MinVersion="10.0.19041.0" MaxVersionTested="10.0.26100.0" /></Dependencies>
 <Applications><Application Id="DZKnooB" Executable="App\DZ KnooB.exe" uap10:RuntimeBehavior="packagedClassicApp" uap10:TrustLevel="mediumIL"><uap:VisualElements DisplayName="DZ KnooB" Description="Controle de áudio e reprodução no Windows" Square150x150Logo="Assets\Logo150.png" Square44x44Logo="Assets\Logo44.png" BackgroundColor="transparent" /></Application></Applications>
 <Capabilities><rescap:Capability Name="runFullTrust" /></Capabilities>
</Package>
"@
[xml]$validated=$manifest
[IO.File]::WriteAllText((Join-Path $output 'AppxManifest.xml'),$manifest,[Text.UTF8Encoding]::new($false))
if(!$MakeAppx){$sdk=Join-Path ${env:ProgramFiles(x86)} 'Windows Kits/10/bin';if(Test-Path -LiteralPath $sdk){$MakeAppx=(Get-ChildItem -LiteralPath $sdk -Directory | Sort-Object Name -Descending | ForEach-Object {Join-Path $_.FullName 'x64/makeappx.exe'} | Where-Object {Test-Path -LiteralPath $_} | Select-Object -First 1)}}
if(!$MakeAppx -or !(Test-Path -LiteralPath $MakeAppx)){throw "Arquivos preparados em $output. Instale o Windows SDK para gerar e validar o MSIX."}
$package=Join-Path (Split-Path $output -Parent) ('DZ-KnooB-'+$version+'-'+(Split-Path $output -Leaf)+'.msix')
& $MakeAppx pack /d $output /p $package
if($LASTEXITCODE -ne 0){throw 'MakeAppx rejeitou o pacote'}
Write-Output ([ordered]@{state='unsigned-needs-certification';folder=$output;package=$package;version=$version}|ConvertTo-Json -Compress)
