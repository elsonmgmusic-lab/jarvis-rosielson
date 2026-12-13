# Reiniciador do Jarvis: roda desacoplado, espera o Jarvis atual fechar, instala a
# versao nova (quando ha instalador) e abre o Jarvis atualizado.
# Quem chama e o proprio Jarvis (dev_self_update), nunca a fala direto.
param(
    [int]$PidAntigo = 0,
    [string]$PastaJarvis = "",
    [string]$PythonExe = "python",
    [string]$NovoExe = "",
    [string]$Instalador = "",
    [string]$ExeInstalado = ""
)

$ErrorActionPreference = "Continue"
if (-not $PastaJarvis) { $PastaJarvis = Split-Path -Parent $PSScriptRoot }
$log = Join-Path $PastaJarvis "reiniciar-jarvis.log"
function Registrar([string]$texto) {
    "$(Get-Date -Format o) $texto" | Out-File -LiteralPath $log -Append -Encoding utf8
}

Registrar "reiniciador iniciado (pid antigo: $PidAntigo)"

# Espera o Jarvis atual fechar (maximo 2 minutos) para nao travar arquivos.
if ($PidAntigo -gt 0) {
    $limite = (Get-Date).AddSeconds(120)
    while ((Get-Date) -lt $limite) {
        if (-not (Get-Process -Id $PidAntigo -ErrorAction SilentlyContinue)) { break }
        Start-Sleep -Milliseconds 500
    }
    Registrar "processo antigo encerrado ou tempo esgotado"
}

# Instalador novo: instala em silencio e abre o Jarvis instalado.
if ($Instalador -and (Test-Path -LiteralPath $Instalador)) {
    Registrar "instalando $Instalador"
    $proc = Start-Process -FilePath $Instalador -ArgumentList "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART" -Wait -PassThru
    Registrar "instalador terminou com codigo $($proc.ExitCode)"
    if ($ExeInstalado -and (Test-Path -LiteralPath $ExeInstalado)) {
        Start-Process -FilePath $ExeInstalado
        Registrar "Jarvis instalado aberto: $ExeInstalado"
        exit 0
    }
}

# Executavel novo gerado (sem instalador): abre direto dele.
if ($NovoExe -and (Test-Path -LiteralPath $NovoExe)) {
    Start-Process -FilePath $NovoExe
    Registrar "Jarvis novo aberto: $NovoExe"
    exit 0
}

# Codigo-fonte: abre de novo pelo Python, na pasta do Jarvis.
Registrar "abrindo pelo codigo-fonte com $PythonExe"
Start-Process -FilePath $PythonExe -ArgumentList "-m", "jarvis" -WorkingDirectory $PastaJarvis
Registrar "Jarvis reaberto pelo codigo-fonte"
exit 0
