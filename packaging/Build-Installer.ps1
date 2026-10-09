param([string]$JdkPath,[string]$WixPath)
$ErrorActionPreference='Stop'
$projectRoot=[System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $PSScriptRoot 'tools/temurin21') -Directory | Select-Object -First 1).FullName}
if(!$WixPath){$WixPath=Join-Path $PSScriptRoot 'tools/wix314'}
if(!(Test-Path -LiteralPath (Join-Path $JdkPath 'bin/jpackage.exe'))){throw 'Informe o caminho de um JDK Eclipse Temurin 21.'}
if(!(Test-Path -LiteralPath (Join-Path $WixPath 'candle.exe'))){throw 'Informe o caminho do WiX 3.14.'}
$buildId=[Guid]::NewGuid().ToString('N')
$stage=Join-Path $PSScriptRoot ('staging/'+$buildId)
$runtime=Join-Path $PSScriptRoot ('runtime/'+$buildId)
$imageOutput=Join-Path $PSScriptRoot ('app-image/'+$buildId)
$output=Join-Path $projectRoot ('dist/'+$buildId)
New-Item -ItemType Directory -Force $stage,$imageOutput,$output | Out-Null
# Lista explícita: nunca copiar config/, logs/, código ou credenciais do desenvolvedor.
Copy-Item -LiteralPath (Join-Path $projectRoot 'target/DZ KnooB.jar') -Destination $stage
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'PRIVACIDADE.txt'),(Join-Path $PSScriptRoot 'LEIA-ME.txt'),(Join-Path $PSScriptRoot 'THIRD-PARTY-NOTICES.txt'),(Join-Path $PSScriptRoot 'THIRD-PARTY-LICENSES.txt') -Destination $stage
$modules='java.base,java.compiler,java.desktop,java.net.http,java.prefs,java.sql,jdk.httpserver,jdk.crypto.ec,jdk.unsupported'
& (Join-Path $JdkPath 'bin/jlink.exe') --add-modules $modules --strip-debug --no-header-files --no-man-pages --compress=2 --output $runtime
if($LASTEXITCODE -ne 0){throw 'Falha ao montar o Java incluído.'}
$publicClientId=''
$localConfig=Join-Path $projectRoot 'config/spotify.properties'
if(Test-Path -LiteralPath $localConfig){foreach($line in Get-Content -LiteralPath $localConfig){if($line -match '^client_id=([a-fA-F0-9]{32})$'){$publicClientId=$Matches[1]}}}
$options=@('--type','app-image','--name','DZ KnooB','--app-version','1.4.10','--vendor','DZ','--description','Controle local do computador e Spotify Premium - beta privada','--input',$stage,'--main-jar','DZ KnooB.jar','--main-class','pessoal.spotify.Main','--runtime-image',$runtime,'--dest',$imageOutput,'--icon',(Join-Path $PSScriptRoot 'DZ KnooB.ico'),'--java-options','-Dknoob.installed=true','--java-options','-Dfile.encoding=UTF-8')
# Client ID OAuth é público; refresh/access token e segredo Google nunca são incluídos.
if($publicClientId){$options+=@('--java-options',('-Dknoob.spotifyClientId='+$publicClientId))}
& (Join-Path $JdkPath 'bin/jpackage.exe') @options
if($LASTEXITCODE -ne 0){throw 'Falha ao montar o aplicativo.'}
$appImage=Join-Path $imageOutput 'DZ KnooB'
$env:PATH=$WixPath+';'+$env:PATH
& (Join-Path $JdkPath 'bin/jpackage.exe') --type exe --name 'DZ KnooB' --app-version 1.4.10 --vendor DZ --app-image $appImage --dest $output --win-per-user-install --win-menu --win-menu-group 'DZ KnooB' --win-shortcut --win-upgrade-uuid 'c218fbcd-a8e5-49f3-9db6-720c646c653c' --license-file (Join-Path $PSScriptRoot 'LEIA-ME.txt')
if($LASTEXITCODE -ne 0){throw 'Falha ao criar o instalador.'}
$installer=Get-ChildItem $output -Filter '*.exe' | Select-Object -First 1
if(!$installer){throw 'Instalador não encontrado.'}
$hash=(Get-FileHash -LiteralPath $installer.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
$manifest=[ordered]@{version='1.4.10-beta';file=$installer.Name;sha256=$hash;bytes=$installer.Length;signature=(Get-AuthenticodeSignature -LiteralPath $installer.FullName).Status.ToString();platform='Windows 10 (2004+) e Windows 11 x64';audience='private-beta';runtime='Eclipse Temurin 21';appImage=$appImage;installer=$installer.FullName}
$manifest | ConvertTo-Json | Set-Content -Encoding utf8 (Join-Path $output 'release.json')
($hash+'  '+$installer.Name) | Set-Content -Encoding ascii (Join-Path $output 'SHA256SUMS.txt')
Write-Output ($manifest | ConvertTo-Json -Compress)


