# Bibliotecas e recursos binários

O snapshot de texto usado para publicar neste repositório só aceita
arquivos UTF-8 — bibliotecas `.aar`/`.jar`, ícones PNG e a fonte da legenda
não entram por esse caminho. Este arquivo registra o que o build usa, de
onde veio e o SHA-256 de cada binário, para o build ser reproduzível.

## Bibliotecas de terceiros (`libs/`, fora do Git)

O `build-apk.sh` espera esta estrutura (extraída dos `.aar`):

```
libs/
  ffmpeg-kit/classes.jar + jni/arm64-v8a/*.so
  vosk/classes.jar + jni/arm64-v8a/*.so
  jna/classes.jar + jni/arm64-v8a/*.so
  smart-exception.jar
  smart-exception-common.jar
```

| Arquivo | O que é | SHA-256 |
|---|---|---|
| `ffmpeg-kit-full.aar` | FFmpeg Kit (edição de vídeo/áudio no aparelho) | `f50eaa55a87bcff5e7620331cafe8bdce77fa94292e26c344fe0806f1367e1df` |
| `vosk-android.aar` | Vosk (reconhecimento de voz local, legenda e escuta reserva) | `e3b82bb877753569f5e5f007807e4bc6165c34ba04e772d1df93552af0d27ffa` |
| `jna.aar` | JNA (dependência do Vosk) | `81a8b9afc65f9d6b205338c25908af8de0ff8411a00985104c9d83fffdfab380` |
| `smart-exception.jar` | smart-exception (dependência do FFmpeg Kit) | `5b96aaa5f191dedbef72fb0c38f1a2b01807920afc0d92a75a2acd6e0cc7703c` |
| `smart-exception-common.jar` | smart-exception-common (sem ele o app quebra na abertura — correção 1.2.1) | `1cad0fb4dfa01755a014331b5ed199281d2c3fab5aca5c9d7abd0b41d0ec3f7b` |

As cópias usadas nos builds oficiais ficam guardadas com a Mix. O modelo de
voz Vosk PT (32 MB) não vai no APK: o aplicativo baixa na primeira
utilização e confere a integridade antes de abrir.

## Recursos binários do aplicativo

| Arquivo | O que é | SHA-256 |
|---|---|---|
| `app/src/main/assets/fonte-legenda.ttf` | Fonte das legendas queimadas no vídeo | `5c1247acef7f2b8522a31742c76d6adcb5569bacc0be7ceaa4dc39dd252ce895` |
| `app/src/main/assets/personagem.png` | Personagem desenhado (avatar 3D) em pé, fundo transparente (580×866; gerado do avatar do Rosielson, fundo verde removido, alinhado pela boca) | `0c76db7bd173f7dd8ef83b77e5ccfe1549698a1fa66ecaf950cbcc9f8a9f90a3` |
| `app/src/main/assets/personagem_apontar.png` | Sprite apontando (braço estendido para a direita) | `1c5e2123a056c1145fc915f031bcacfe2e04de3f822ef837580a451643a18eaa` |
| `app/src/main/assets/personagem_apontar_esq.png` | Sprite apontando espelhado (para a esquerda) | `78a59a81225439af76175e09100fd18791b02e1c3c9d51f32beb621b2fa233f7` |
| `app/src/main/assets/personagem_explicar.png` | Sprite gesticulando (explicando) | `60ab34e9abc5712fcfd25cdacc0fd2835ba9f74c988933c997db39fbae32b18f` |
| `app/src/main/assets/personagem_positivo.png` | Sprite com polegar para cima ("pronto!") | `e01d10b62a3f98eb6a2051152d956d2bf7baa38843222efb82bc76618804816d` |
| `app/src/main/res/mipmap-*/ic_launcher.png` + `drawable-nodpi/ic_launcher_foreground.png` | Ícone com o personagem desenhado (cabeça/ombros sobre fundo escuro com anel ciano) | xxxhdpi `bd5f6fc8dca0b8bcf36e027dd58999bf3e1921340e7a3a4780573abce861c9d9` · foreground `8b6d2d7091f340d3664c671cd27e550f60845f4dfabfdde6b2804bd0c2cbb63c` |
| `app/src/main/res/raw/estalo.wav` | Som discreto do estalo de dedos (entrada no modo flutuante) | `29d97eeb0b727c538e1794cc6b40009552354062ff1c30f1d6044e161079bfc7` |
| `app/src/main/res/raw/pulo.wav` | Som discreto do pulo/pouso do personagem | `af1a6fe03d5dde86d6368b4b46579bb3c5638dd91fe384b26d051f5e4d4d88d4` |
| `app/src/main/res/mipmap-mdpi/ic_launcher.png` | Ícone do Mix (personagem) | ver xxxhdpi (mesma arte, tamanhos gerados) |
| `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` | Ícone do Mix (personagem) | `982d795383b5dfe638bfe3568224251bb8f9206fc7b3094dbc9ed0a2481ca0a3` |
| `app/src/main/res/drawable-nodpi/ic_launcher_foreground.png` | Frente do ícone adaptativo (personagem) | `1367980f168aa7b2be602c1da7fb9511ae81cef9a36e990130f15b3ad7bb8e26` |

## Chave de assinatura

A chave que assina os APKs oficiais **não fica neste repositório** (nem a
senha). Ela fica guardada com a Mix; o certificado público é
`198f480bd12a093922354806baf7857749d25735a84e5dd2abb3f6d75d9ba6ce`
(CN=Rosielson). APK compilado com outra chave não instala por cima do
oficial — por isso as releases oficiais saem dos builds da Mix.
