# rodar-testes.ps1 - roda os testes do projeto e resume o resultado
# Detecta: projeto Python (pytest) ou Node (npm test). So executa testes, nao altera nada.
param(
    [string]$Projeto = 'C:\Users\Admin\Documents\PainelChamada',
    [string]$Jdk = ''
)

$ErrorActionPreference = 'Continue'

function Linha([string]$texto) { Write-Output "JARVIS_DETALHE: $texto" }

if (-not (Test-Path -LiteralPath $Projeto)) {
    Write-Output 'JARVIS_RESULT: Nao achei a pasta do projeto.'
    exit 0
}
Set-Location -LiteralPath $Projeto

$saida = ''
$codigo = 1
if ((Test-Path -LiteralPath (Join-Path $Projeto 'pyproject.toml')) -or (Test-Path -LiteralPath (Join-Path $Projeto 'tests'))) {
    $python = $null
    foreach ($candidato in @('.venv\Scripts\python.exe', '.venv-build\Scripts\python.exe')) {
        $caminho = Join-Path $Projeto $candidato
        if (Test-Path -LiteralPath $caminho) { $python = $caminho; break }
    }
    if (-not $python) { $python = 'python' }
    $saida = (& $python -m pytest -q 2>&1 | Out-String)
    $codigo = $LASTEXITCODE
} elseif (Test-Path -LiteralPath (Join-Path $Projeto 'package.json')) {
    $pacote = Get-Content -LiteralPath (Join-Path $Projeto 'package.json') -Raw -ErrorAction SilentlyContinue
    if ($pacote -match '"test"\s*:') {
        $saida = (npm test 2>&1 | Out-String)
        $codigo = $LASTEXITCODE
    } else {
        Write-Output 'JARVIS_RESULT: Esse projeto nao tem comando de teste configurado.'
        exit 0
    }
} else {
    Write-Output 'JARVIS_RESULT: Nao achei testes nesse projeto.'
    exit 0
}

$resumo = ($saida -split "`r?`n" | Where-Object { $_ -match 'passed|failed|error|tests? (passed|failed)' } | Select-Object -Last 1)
if ($codigo -eq 0) {
    Write-Output "JARVIS_RESULT: Todos os testes passaram. $resumo"
} else {
    Write-Output "JARVIS_RESULT: Alguns testes falharam. $resumo"
    $erros = $saida -split "`r?`n" | Where-Object { $_ -match 'FAILED|ERROR|Error|error' } | Select-Object -First 3
    foreach ($erro in $erros) { Linha $erro.Trim() }
    Linha 'Me fala "le o erro" que eu leio o erro pra voce.'
}
