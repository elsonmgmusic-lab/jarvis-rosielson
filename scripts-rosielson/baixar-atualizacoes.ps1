# Baixa as atualizacoes do projeto do GitHub (git pull) e resume o que mudou.
# Uso manual: powershell -File baixar-atualizacoes.ps1 [-Projeto "C:\caminho"]
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

if (-not (Test-Path -LiteralPath $Projeto)) {
    Write-Output "JARVIS_RESULT: Nao encontrei a pasta do projeto neste computador."
    exit 1
}

Set-Location -LiteralPath $Projeto

$antes = (git rev-parse HEAD 2>$null)
if ($LASTEXITCODE -ne 0) {
    Write-Output "JARVIS_RESULT: Essa pasta nao parece ser o projeto do GitHub."
    exit 1
}

$saida = git pull --ff-only 2>&1
if ($LASTEXITCODE -ne 0) {
    $detalhe = ($saida | Select-Object -Last 1)
    Write-Output "JARVIS_DETALHE: $detalhe"
    Write-Output "JARVIS_RESULT: Nao consegui baixar as atualizacoes. Pode haver alteracao local sem salvar no Git. Confira a tela."
    exit 1
}

$depois = (git rev-parse HEAD)
if ($antes -eq $depois) {
    Write-Output "JARVIS_RESULT: Ja estava tudo atualizado, nada novo para baixar."
    exit 0
}

$arquivos = @(git diff --name-only $antes $depois)
$total = $arquivos.Count
if ($total -eq 1) {
    Write-Output "JARVIS_RESULT: Atualizacoes baixadas: 1 arquivo mudou."
} else {
    Write-Output "JARVIS_RESULT: Atualizacoes baixadas: $total arquivos mudaram."
}
exit 0
