# Gera o instalador EXE do programa Assistencia UNI (npm run dist = electron-builder).
# Uso manual: powershell -File gerar-exe.ps1 [-Projeto "C:\caminho"]
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

if (-not (Test-Path -LiteralPath (Join-Path $Projeto "package.json"))) {
    Write-Output "JARVIS_RESULT: Nao encontrei o programa nesta pasta do projeto."
    exit 1
}

Set-Location -LiteralPath $Projeto
& npm.cmd run dist
if ($LASTEXITCODE -ne 0) {
    Write-Output "JARVIS_RESULT: O EXE nao foi gerado, a geracao parou com erro. Confira a tela para ver o motivo."
    exit 1
}

$instalador = Get-ChildItem -Path (Join-Path $Projeto "dist") -Filter "assistencia-setup-*.exe" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $instalador) {
    Write-Output "JARVIS_RESULT: A geracao terminou, mas nao achei o instalador na pasta dist."
    exit 1
}

Write-Output "JARVIS_RESULT: Instalador $($instalador.Name) gerado na pasta dist do projeto."
exit 0
