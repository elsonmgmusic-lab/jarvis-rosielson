# Gera o APK assinado do app do motorista (Gradle assembleRelease).
# A assinatura sai sozinha: o build.gradle le a chave de Documents\AssistenciaUNI-chave.
# Uso manual: powershell -File gerar-apk.ps1 [-Projeto "C:\caminho"] [-Jdk "C:\jdk"]
param(
    [string]$Projeto = "C:\Users\Admin\Documents\PainelChamada",
    [string]$Jdk = "C:\Users\Admin\Android\jdk17"
)

$app = Join-Path $Projeto "app-motorista-android"
if (-not (Test-Path -LiteralPath $app)) {
    Write-Output "JARVIS_RESULT: Nao encontrei a pasta do aplicativo neste computador."
    exit 1
}
if (-not (Test-Path -LiteralPath (Join-Path $Jdk "bin\java.exe"))) {
    Write-Output "JARVIS_RESULT: Nao encontrei o Java na pasta configurada. Confira o caminho do JDK."
    exit 1
}

$env:JAVA_HOME = $Jdk
Set-Location -LiteralPath $app

& .\gradlew.bat assembleRelease
if ($LASTEXITCODE -ne 0) {
    Write-Output "JARVIS_RESULT: O APK nao foi gerado, o Gradle parou com erro. Confira a tela para ver o motivo."
    exit 1
}

$apk = Join-Path $app "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path -LiteralPath $apk)) {
    Write-Output "JARVIS_RESULT: O Gradle terminou, mas nao achei o arquivo do APK gerado."
    exit 1
}

$versao = ""
$linha = Select-String -Path (Join-Path $app "app\build.gradle") -Pattern "versionName\s+'([^']+)'" | Select-Object -First 1
if ($linha) { $versao = $linha.Matches[0].Groups[1].Value }

if ($versao) {
    Write-Output "JARVIS_RESULT: APK versao $versao gerado e assinado, pronto para publicar."
} else {
    Write-Output "JARVIS_RESULT: APK gerado e assinado, pronto para publicar."
}
exit 0
