param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
Push-Location $project
try {
    if (!$SkipBuild) {
        & mvn -B -ntp '-Dmaven.repo.local=.m2' package
        if ($LASTEXITCODE -ne 0) { throw 'A compilação falhou.' }
    }
    $jar = (Resolve-Path -LiteralPath 'target/DZ KnooB.jar').Path
    $fixture = Join-Path $project ('target/clean-code-tests-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory $fixture | Out-Null
    Push-Location $fixture
    try {
        $checks = @('--test', '--security-test', '--request-metrics-test', '--rate-limit-test', '--recovery-security-test', '--offline-test', '--work-mode-test', '--profiles-test', '--routing-test', '--mouse-test', '--update-test', '--session-verify')
        foreach ($check in $checks) {
            $output = @(& java -jar $jar $check 2>&1)
            $exitCode = $LASTEXITCODE
            $output | Set-Content -LiteralPath ($check.TrimStart('-') + '.log') -Encoding UTF8
            if ($exitCode -ne 0 -or ($output -join "`n") -match '(?m)^(java\.[\w.]+Exception|Exception in thread)|AssertionError') {
                $output | Write-Output
                throw "Falha no teste $check."
            }
            Write-Output "PASS $check"
        }
    } finally { Pop-Location }
    Write-Output "Registros dos testes: $fixture"
} finally { Pop-Location }