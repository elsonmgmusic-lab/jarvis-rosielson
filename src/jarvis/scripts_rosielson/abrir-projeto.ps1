# Abre o VS Code na pasta do projeto do Rosielson.
# Uso manual: powershell -File abrir-projeto.ps1 [-Projeto "C:\caminho"] [-Jdk "C:\jdk"]
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

if (-not (Test-Path -LiteralPath $Projeto)) {
    Write-Output "JARVIS_RESULT: Nao encontrei a pasta do projeto neste computador."
    exit 1
}

$code = Get-Command code -ErrorAction SilentlyContinue
if (-not $code) {
    Write-Output "JARVIS_RESULT: Nao encontrei o VS Code neste computador."
    exit 1
}

& code $Projeto
Write-Output "JARVIS_RESULT: VS Code aberto no projeto."
exit 0
