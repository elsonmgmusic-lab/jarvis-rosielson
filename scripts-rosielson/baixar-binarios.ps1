# Baixa os arquivos binarios (icone e amostras de voz) do projeto original do Jarvis.
# Eles nao vieram neste repositorio porque a publicacao automatica so aceita texto.
# Rode uma vez depois de clonar: powershell -File scripts-rosielson\baixar-binarios.ps1
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

$raiz = Split-Path -Parent $PSScriptRoot
$commit = "17ba2c4631de22796b9acfe55b02613bc072dd2e"
$base = "https://raw.githubusercontent.com/mateusmirandaia/jarvis/$commit"

$arquivos = @(
    "src/jarvis/ui/jarvis.ico",
    "src/jarvis/ui/amostras/Aoede.wav",
    "src/jarvis/ui/amostras/Charon.wav",
    "src/jarvis/ui/amostras/Fenrir.wav",
    "src/jarvis/ui/amostras/Kore.wav",
    "src/jarvis/ui/amostras/Leda.wav",
    "src/jarvis/ui/amostras/Orus.wav",
    "src/jarvis/ui/amostras/Puck.wav",
    "src/jarvis/ui/amostras/Zephyr.wav",
    "src/jarvis/avisos/elevenlabs_Charon.wav",
    "src/jarvis/avisos/internet_Aoede.wav",
    "src/jarvis/avisos/internet_Charon.wav",
    "src/jarvis/avisos/internet_Fenrir.wav",
    "src/jarvis/avisos/internet_Kore.wav",
    "src/jarvis/avisos/internet_Leda.wav",
    "src/jarvis/avisos/internet_Orus.wav",
    "src/jarvis/avisos/internet_Puck.wav",
    "src/jarvis/avisos/internet_Zephyr.wav"
)

$falhas = 0
foreach ($relativo in $arquivos) {
    $destino = Join-Path $raiz ($relativo -replace "/", "\")
    $pasta = Split-Path -Parent $destino
    if (-not (Test-Path -LiteralPath $pasta)) {
        New-Item -ItemType Directory -Path $pasta -Force | Out-Null
    }
    try {
        Invoke-WebRequest -Uri "$base/$relativo" -OutFile $destino -UseBasicParsing
        Write-Output "OK: $relativo"
    } catch {
        $falhas++
        Write-Output "FALHOU: $relativo"
    }
}

if ($falhas -gt 0) {
    Write-Output "JARVIS_RESULT: $falhas arquivo(s) nao baixaram. Confira a internet e rode de novo."
    exit 1
}
Write-Output "JARVIS_RESULT: Icone e vozes baixados do projeto original. Tudo pronto."
exit 0
