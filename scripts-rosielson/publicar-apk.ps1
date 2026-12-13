# Publica o APK gerado: copia para Documentos, calcula o SHA-256, sobe para o
# servidor (Cloudflare R2, bucket atualizacoes-uni), baixa de volta e confere o hash.
# Passo final MANUAL (de proposito, sem credencial embutida): atualizar o Firebase
# sistema/atualizacao_app_entregas com os campos do arquivo firebase-campos.txt que
# este script abre no Bloco de Notas, junto com o console do Firebase no navegador.
# Uso manual: powershell -File publicar-apk.ps1 [-Projeto "C:\caminho"]
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

$app = Join-Path $Projeto "app-motorista-android"
$apkOrigem = Join-Path $app "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path -LiteralPath $apkOrigem)) {
    Write-Output "JARVIS_RESULT: Nao achei APK gerado. Peca para gerar o APK primeiro."
    exit 1
}

$versao = ""
$linha = Select-String -Path (Join-Path $app "app\build.gradle") -Pattern "versionName\s+'([^']+)'" | Select-Object -First 1
if ($linha) { $versao = $linha.Matches[0].Groups[1].Value }
if (-not $versao) {
    Write-Output "JARVIS_RESULT: Nao consegui ler a versao do aplicativo no projeto."
    exit 1
}

$documentos = [Environment]::GetFolderPath("MyDocuments")
$nome = "uni-entregas-$versao.apk"
$destino = Join-Path $documentos $nome
Copy-Item -LiteralPath $apkOrigem -Destination $destino -Force

$hash = (Get-FileHash -LiteralPath $destino -Algorithm SHA256).Hash.ToLower()

& npx.cmd --yes wrangler@4 r2 object put "atualizacoes-uni/$nome" --file $destino --remote
if ($LASTEXITCODE -ne 0) {
    Write-Output "JARVIS_RESULT: O envio para o servidor falhou. Confira a tela e tente de novo."
    exit 1
}

$url = "https://pub-5fea161e52624f9dbea53092dc6eb9a7.r2.dev/$nome"
$temporario = Join-Path $env:TEMP "conferencia-$nome"
try {
    Invoke-WebRequest -Uri $url -OutFile $temporario -UseBasicParsing
} catch {
    Write-Output "JARVIS_RESULT: Subiu para o servidor, mas nao consegui baixar de volta para conferir. Confira a internet."
    exit 1
}
$hashBaixado = (Get-FileHash -LiteralPath $temporario -Algorithm SHA256).Hash.ToLower()
if ($hashBaixado -ne $hash) {
    Write-Output "JARVIS_RESULT: A conferencia falhou: o arquivo no servidor nao bate com o daqui. Nao atualize o Firebase."
    exit 1
}

$publicadaEm = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$campos = Join-Path $documentos "firebase-campos.txt"
@"
PASSO FINAL (manual, no console do Firebase):
Banco de dados > sistema > atualizacao_app_entregas
Troque os campos abaixo e salve. Depois abra o app do motorista e aceite a atualizacao.

versao: $versao
url: $url
sha256: $hash
publicadaEm: $publicadaEm
"@ | Set-Content -LiteralPath $campos -Encoding UTF8

Start-Process notepad.exe $campos
Start-Process "https://console.firebase.google.com"

Write-Output "JARVIS_RESULT: APK versao $versao publicado no servidor e conferido, hash igual. Abri o Bloco de Notas com os campos e o console do Firebase: falta so colar os campos e salvar."
exit 0
