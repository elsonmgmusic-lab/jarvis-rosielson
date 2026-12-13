# status-projeto.ps1 - "o que mudou no projeto?" (so leitura)
# Fala: arquivos alterados aqui, commits novos esperando no GitHub e a ultima mudanca.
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

$alterados = @(git status --porcelain 2>$null | Where-Object { $_ -and $_.Trim() })
git fetch --quiet 2>$null | Out-Null
$novos = 0
$contagem = git rev-list --count 'HEAD..@{u}' 2>$null
if ($contagem -match '^\d+$') { $novos = [int]$contagem }
$ultimo = git log -1 --format='%s' 2>$null

if ($alterados.Count -eq 0 -and $novos -eq 0) {
    Write-Output 'JARVIS_RESULT: Nada mudou no projeto. Esta tudo igual ao GitHub.'
    if ($ultimo) { Linha "Ultima mudanca: $ultimo" }
    exit 0
}

$partes = @()
if ($novos -gt 0) { $partes += "$novos commit(s) novo(s) no GitHub esperando baixar" }
if ($alterados.Count -gt 0) { $partes += "$($alterados.Count) arquivo(s) alterado(s) aqui no PC" }
Write-Output ("JARVIS_RESULT: " + ($partes -join ' e ') + '.')
foreach ($linha in $alterados | Select-Object -First 5) { Linha $linha.Trim() }
if ($ultimo) { Linha "Ultima mudanca: $ultimo" }
