param([switch]$Check)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
Push-Location $project
try {
    $formatterVersion = '1.37.0'
    $formatter = Join-Path $project ".m2/com/google/googlejavaformat/google-java-format/$formatterVersion/google-java-format-$formatterVersion-all-deps.jar"
    if (!(Test-Path -LiteralPath $formatter)) {
        & mvn -B -ntp '-Dmaven.repo.local=.m2' dependency:get "-Dartifact=com.google.googlejavaformat:google-java-format:${formatterVersion}:jar:all-deps" '-Dtransitive=false'
        if ($LASTEXITCODE -ne 0) { throw 'Não foi possível obter o formatador.' }
    }
    $sources = @(Get-ChildItem src/main/java -Recurse -File -Filter '*.java'; Get-ChildItem packaging -File -Filter '*.java') | ForEach-Object FullName
    if (!$Check) {
        $tools = Join-Path $project 'target/code-tools'
        New-Item -ItemType Directory -Force $tools | Out-Null
        & javac -encoding UTF-8 -d $tools packaging/Add-Control-Braces.java
        if ($LASTEXITCODE -ne 0) { throw 'Não foi possível compilar a ferramenta de blocos.' }
        & java -cp $tools AddControlBraces @sources
        if ($LASTEXITCODE -ne 0) { throw 'Não foi possível organizar os blocos de controle.' }
    }
    $options = @('--aosp', '--skip-reflowing-long-strings')
    if ($Check) { $options += @('--dry-run', '--set-exit-if-changed') } else { $options += '--replace' }
    for ($index = 0; $index -lt $sources.Count; $index += 20) {
        $batch = @($sources | Select-Object -Skip $index -First 20)
        & java -jar $formatter @options @batch
        if ($LASTEXITCODE -ne 0) { throw 'Há arquivos fora do padrão ou ocorreu erro de formatação.' }
    }
    Write-Output "Java: $($sources.Count) arquivos verificados."
} finally { Pop-Location }