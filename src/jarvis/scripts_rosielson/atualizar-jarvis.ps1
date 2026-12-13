# Auto-atualizacao do Jarvis: baixa do GitHub e/ou usa o codigo mais novo da pasta,
# testa, gera a versao nova (quando instalado) e marca se precisa reiniciar.
# Dois caminhos de novidade:
#   1) o GitHub tinha commits novos (git pull trouxe mudanca);
#   2) os arquivos da pasta mudaram localmente (VS Code/Claude Code) desde a ultima
#      atualizacao registrada em .jarvis-estado.json.
# Sem novidade nenhuma: "ja estou atualizado". Falha em qualquer etapa: mantem a
# versao atual rodando (nunca reinicia com codigo quebrado).
# Uso manual: powershell -File atualizar-jarvis.ps1 [-PastaJarvis "C:\caminho"] [-Modo fonte|instalado]
param(
    [string]$PastaJarvis = "",
    [string]$Modo = "fonte",
    [string]$PythonExe = "python",
    [string]$Projeto = "",
    [string]$Jdk = ""
)

$ErrorActionPreference = "Continue"

function Resultado([string]$texto) { Write-Output "JARVIS_RESULT: $texto" }
function Detalhe([string]$texto) { Write-Output "JARVIS_DETALHE: $texto" }

if (-not $PastaJarvis) { $PastaJarvis = Split-Path -Parent $PSScriptRoot }
if (-not (Test-Path -LiteralPath (Join-Path $PastaJarvis "pyproject.toml"))) {
    Resultado "Nao encontrei a pasta do codigo do Jarvis neste computador."
    Write-Output "JARVIS_REINICIAR: nao"
    exit 1
}
Set-Location -LiteralPath $PastaJarvis

$arquivoEstado = Join-Path $PastaJarvis ".jarvis-estado.json"

function Hash-Codigo {
    $arquivos = @()
    $arquivos += Get-ChildItem -Path (Join-Path $PastaJarvis "src") -Recurse -Filter *.py -File -ErrorAction SilentlyContinue
    foreach ($extra in @("pyproject.toml", "requirements.txt")) {
        $caminho = Join-Path $PastaJarvis $extra
        if (Test-Path -LiteralPath $caminho) { $arquivos += Get-Item -LiteralPath $caminho }
    }
    $arquivos += Get-ChildItem -Path (Join-Path $PastaJarvis "scripts-rosielson") -Filter *.ps1 -File -ErrorAction SilentlyContinue
    $linhas = foreach ($arquivo in ($arquivos | Sort-Object FullName)) {
        $relativo = $arquivo.FullName.Substring($PastaJarvis.Length)
        $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $arquivo.FullName).Hash
        "$relativo=$hash"
    }
    $texto = ($linhas -join "`n")
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($texto)
    $sha = [System.Security.Cryptography.SHA256]::Create()
    return ([System.BitConverter]::ToString($sha.ComputeHash($bytes))).Replace("-", "").ToLower()
}

function Ler-Estado {
    if (Test-Path -LiteralPath $arquivoEstado) {
        try { return (Get-Content -LiteralPath $arquivoEstado -Raw | ConvertFrom-Json) } catch { return $null }
    }
    return $null
}

function Salvar-Estado([string]$hash, [string]$commit) {
    $estado = @{ hash = $hash; commit = $commit; atualizadoEm = (Get-Date).ToString("o") }
    ($estado | ConvertTo-Json) | Out-File -LiteralPath $arquivoEstado -Encoding utf8
}

$estadoAnterior = Ler-Estado
$hashAntes = Hash-Codigo
$commitAntes = (git rev-parse HEAD 2>$null)
if ($LASTEXITCODE -ne 0) { $commitAntes = "" }

# --- caminho 1: novidade no GitHub -------------------------------------------
$veioDoGithub = $false
$pullFalhou = $false
if ($commitAntes) {
    Detalhe "baixando do GitHub"
    $saidaPull = git pull --ff-only 2>&1
    if ($LASTEXITCODE -eq 0) {
        $commitDepois = (git rev-parse HEAD)
        if ($commitDepois -ne $commitAntes) { $veioDoGithub = $true }
    } else {
        $pullFalhou = $true
        Detalhe "o GitHub nao baixou agora"
    }
}

# --- caminho 2: novidade local na pasta --------------------------------------
$hashDepois = Hash-Codigo
$veioLocal = $false
if ($estadoAnterior -and $estadoAnterior.hash -and ($estadoAnterior.hash -ne $hashDepois) -and (-not $veioDoGithub)) {
    $veioLocal = $true
}
# Sem estado anterior (primeira vez): registra o estado e considera atualizado,
# a menos que o pull tenha trazido algo.
if (-not $estadoAnterior -and -not $veioDoGithub) {
    Salvar-Estado $hashDepois $commitAntes
    Resultado "Ja estou atualizado, Rosielson. Nada novo no GitHub nem na pasta."
    Write-Output "JARVIS_REINICIAR: nao"
    exit 0
}

if (-not $veioDoGithub -and -not $veioLocal) {
    if ($pullFalhou) {
        Resultado "Nao consegui baixar do GitHub agora e a pasta nao tem nada novo. Continuo na versao atual."
    } else {
        Resultado "Ja estou atualizado, Rosielson. Nada novo no GitHub nem na pasta."
    }
    Write-Output "JARVIS_REINICIAR: nao"
    exit 0
}

if ($veioDoGithub) { Detalhe "novidade vinda do GitHub" }
if ($veioLocal) { Detalhe "novidade feita aqui na pasta" }
if ($pullFalhou -and $veioLocal) { Detalhe "o GitHub nao baixou, vou usar o codigo da pasta" }

# --- dependencias (so se requirements mudou) ---------------------------------
$mudouRequirements = $false
if ($veioDoGithub) {
    $diff = @(git diff --name-only $commitAntes HEAD 2>$null)
    if ($diff -contains "requirements.txt" -or $diff -contains "pyproject.toml") { $mudouRequirements = $true }
}
if ($Modo -eq "fonte") {
    if ($mudouRequirements) {
        Detalhe "atualizando dependencias"
        & $PythonExe -m pip install -e . --quiet
        if ($LASTEXITCODE -ne 0) {
            Resultado "A atualizacao parou na instalacao das dependencias. Continuo na versao atual."
            Write-Output "JARVIS_REINICIAR: nao"
            exit 1
        }
    }
    # --- testes rapidos: codigo novo so entra se passar -----------------------
    Detalhe "rodando os testes"
    & $PythonExe -m pytest tests/test_dev_tools.py -q
    if ($LASTEXITCODE -ne 0) {
        Resultado "O codigo novo nao passou nos testes, entao nao vou reiniciar. Continuo na versao atual."
        Write-Output "JARVIS_REINICIAR: nao"
        exit 1
    }
    Salvar-Estado $hashDepois (git rev-parse HEAD 2>$null)
    Resultado "Atualizacao pronta. Vou fechar e abrir ja na versao nova."
    Write-Output "JARVIS_REINICIAR: sim"
    exit 0
}

# --- modo instalado: gera a versao nova --------------------------------------
Detalhe "testando o codigo novo"
$venvBuild = Join-Path $PastaJarvis ".venv-build\Scripts\python.exe"
$pyTeste = if (Test-Path -LiteralPath $venvBuild) { $venvBuild } else { $PythonExe }
& $pyTeste -m pytest tests/test_dev_tools.py -q
if ($LASTEXITCODE -ne 0) {
    Resultado "O codigo novo nao passou nos testes, entao nao vou reiniciar. Continuo na versao atual."
    Write-Output "JARVIS_REINICIAR: nao"
    exit 1
}

Detalhe "gerando a versao nova, isso leva alguns minutos"
$build = Join-Path $PastaJarvis "packaging\build.ps1"
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File $build
$buildOk = ($LASTEXITCODE -eq 0)
$versao = ""
$linhaVersao = Select-String -Path (Join-Path $PastaJarvis "pyproject.toml") -Pattern '^\s*version\s*=\s*"([^"]+)"' | Select-Object -First 1
if ($linhaVersao) { $versao = $linhaVersao.Matches[0].Groups[1].Value }
$instalador = Join-Path $PastaJarvis "dist\Jarvis-Setup-$versao.exe"
$novoExe = Join-Path $PastaJarvis "dist\Jarvis\Jarvis.exe"

if (-not $buildOk) {
    # Sem Inno Setup o build completo falha depois do PyInstaller: tenta so o executavel.
    Detalhe "tentando gerar so o executavel"
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $build -SoExecutavel
    $buildOk = ($LASTEXITCODE -eq 0)
}

if (-not $buildOk -or -not (Test-Path -LiteralPath $novoExe)) {
    Resultado "Nao consegui gerar a versao nova. Continuo na versao atual, sem reiniciar."
    Write-Output "JARVIS_REINICIAR: nao"
    exit 1
}

Salvar-Estado $hashDepois (git rev-parse HEAD 2>$null)
if (Test-Path -LiteralPath $instalador) {
    Write-Output "JARVIS_INSTALADOR: $instalador"
    Resultado "Versao nova gerada com instalador. Vou fechar, instalar e abrir ja atualizado."
} else {
    Write-Output "JARVIS_NOVO_EXE: $novoExe"
    Resultado "Versao nova gerada. Vou fechar e abrir ja na versao nova."
}
Write-Output "JARVIS_REINICIAR: sim"
exit 0
