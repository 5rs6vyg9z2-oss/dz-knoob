$ErrorActionPreference='Stop'
$ProgressPreference='SilentlyContinue'
[Console]::InputEncoding=New-Object System.Text.UTF8Encoding($false)
[Console]::OutputEncoding=New-Object System.Text.UTF8Encoding($false)
Add-Type -AssemblyName System.Runtime.WindowsRuntime
[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime] | Out-Null
$script:asTask=[System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {$_.Name -eq 'AsTask' -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'} | Select-Object -First 1
function Await-Operation($operation,$resultType){$task=$script:asTask.MakeGenericMethod($resultType).Invoke($null,@($operation));if(!$task.Wait(5000)){throw 'O player demorou a responder.'};return $task.Result}
$manager=Await-Operation ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$known=@{}
function Get-Key($session){$pointer=[System.Runtime.InteropServices.Marshal]::GetIUnknownForObject($session);try{return $pointer.ToInt64().ToString('X')}finally{[void][System.Runtime.InteropServices.Marshal]::Release($pointer)}}
function Get-Sessions { $present=@{}; $result=@(); foreach($session in $manager.GetSessions()){$key=Get-Key $session;$present[$key]=$true;if(!$known.ContainsKey($key)){$known[$key]=@{token=[Guid]::NewGuid().ToString('N');session=$session}};$result+=@{key=$key;token=$known[$key].token;session=$session}};foreach($key in @($known.Keys)){if(!$present.ContainsKey($key)){$known.Remove($key)}};return $result }
function Limit-Text($text,$max){$value=[string]$text;if($value.Length -gt $max){return $value.Substring(0,$max)};return $value}
while($null -ne ($line=[Console]::ReadLine())){
 try{
  if($line.Length -gt 4096){throw 'Pedido excessivo.'};$request=$line | ConvertFrom-Json
  if($request.op -notin @('list','toggle','next','previous')){throw 'Ação não permitida.'}
  $sessions=@(Get-Sessions)
  if($request.op -eq 'list'){
   $items=@();foreach($entry in $sessions){$session=$entry.session;$info=$session.GetPlaybackInfo();$controls=$info.Controls;$title='';$artist='';try{$p=Await-Operation ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties]);$title=Limit-Text $p.Title 512;$artist=Limit-Text $p.Artist 256}catch{}
    $items+=@{key=$entry.token;app=(Limit-Text $session.SourceAppUserModelId 512);title=$title;artist=$artist;playing=($info.PlaybackStatus.ToString() -eq 'Playing');toggle=($controls.IsPauseEnabled -or $controls.IsPlayEnabled);next=$controls.IsNextEnabled;previous=$controls.IsPreviousEnabled}
   };$response=@{ok=$true;sessions=@($items)}
  }else{
   if([string]$request.key -notmatch '^[a-f0-9]{32}$'){throw 'Identificador inválido.'};$matches=@($sessions | Where-Object {$_.token -ceq $request.key});if($matches.Count -ne 1){throw 'O player foi fechado. Atualize a lista.'};$session=$matches[0].session;$controls=$session.GetPlaybackInfo().Controls
   switch($request.op){'toggle'{if(!$controls.IsPauseEnabled -and !$controls.IsPlayEnabled){throw 'Este player não permite pausar ou retomar pelo Windows.'};$operation=$session.TryTogglePlayPauseAsync()};'next'{if(!$controls.IsNextEnabled){throw 'Este player não permite próxima faixa.'};$operation=$session.TrySkipNextAsync()};'previous'{if(!$controls.IsPreviousEnabled){throw 'Este player não permite faixa anterior.'};$operation=$session.TrySkipPreviousAsync()}}
   $accepted=Await-Operation $operation ([bool]);if(!$accepted){throw 'O player recusou o comando.'};$response=@{ok=$true}
  }
 }catch{$response=@{ok=$false;error=(Limit-Text $_.Exception.Message 512)}}
 [Console]::WriteLine(($response | ConvertTo-Json -Compress -Depth 6));[Console]::Out.Flush()
}
