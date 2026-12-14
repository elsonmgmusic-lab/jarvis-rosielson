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

## Recursos do personagem 2.2.1 (binários fora do snapshot)

Sprites gerados a partir do avatar da Mix da captura (referência em `personagem-221/ref-avatar-mix.png` no workspace da Mix), canvas 580×866 transparente, bermuda + tênis. O snapshot de texto não carrega PNG; os hashes abaixo identificam os binários usados no APK 2.2.1.

| Arquivo | SHA-256 |
|---|---|
| `app/src/main/assets/personagem.png` | `5480ef183b457d5bae95f02b025ef0e4418b3a2ac2656d3bbe3ab387e0ce3647` |
| `app/src/main/assets/personagem_agachar.png` | `9fae21fc6f7a549978e434e815a469d45897731336cce055d4e6a1792df9a4b7` |
| `app/src/main/assets/personagem_alongar.png` | `e23458f955c6ea2d5ada6d5a1fbf5c494980dbc8e91d2a494b3915d51620ffe3` |
| `app/src/main/assets/personagem_apontar.png` | `5636af4be383258dfa77746f056f94c5c4b4e7679bcff490c92bd46c7136e9e5` |
| `app/src/main/assets/personagem_apontar_esq.png` | `ee8b3f5c8ca0c33ac0a39a104c388669d6e9484e2813813e223ac8a4bc155ada` |
| `app/src/main/assets/personagem_espera_cruzar.png` | `f5224db6bd5843e9ebb3db57eaca126b23f961b67bd59fabcad37a6a3d7340ce` |
| `app/src/main/assets/personagem_explicar.png` | `49f2d5c4aa7f6ecb6a4d8c752d044cd15919ed498b47ac9264a206b5bc8a3a28` |
| `app/src/main/assets/personagem_positivo.png` | `74b55bfb1874a01205cf5760db78b304595139f8e51d57ec43a9bb5f6e17dfb2` |
| `app/src/main/assets/boca_aberta.png` | `8c465aac1c474000c25a1366f0333b45b29c3e0bee02524e2221d60657ce1fb9` |
| `app/src/main/assets/boca_agachar_aberta.png` | `b24b471fc6b6bb63b09f207bfe85f79a0f873cfd6c67b28a19f5bae3b8b3979d` |
| `app/src/main/assets/boca_agachar_fechada.png` | `303a62f41f1077f437fe579c677f24287ae2b398d724ac87854ac65dd06680ea` |
| `app/src/main/assets/boca_agachar_leve.png` | `2cddd49a98d60b19eef580bea7ff5fbbd725c02cb87557a93a283478becec0c9` |
| `app/src/main/assets/boca_agachar_media.png` | `92b37cba4548c363bd8eaa81bf6b4cdc42a644e98f15a4cee7df28caf414c35c` |
| `app/src/main/assets/boca_agachar_o.png` | `6ce76fdf128d8e7dbf979c05e98351f1686d7a14145f7644c86fd103c1b15086` |
| `app/src/main/assets/boca_alongar_aberta.png` | `680a9f21931762c549e2f23ef8d5d4cc6ba70b8c10d8876376441000e1ae91e5` |
| `app/src/main/assets/boca_alongar_fechada.png` | `303a62f41f1077f437fe579c677f24287ae2b398d724ac87854ac65dd06680ea` |
| `app/src/main/assets/boca_alongar_leve.png` | `4cde95c319da63c0905904d463c416d09dae329ca76b9dcc8296e44a5dc888f2` |
| `app/src/main/assets/boca_alongar_media.png` | `b2b2ce18389dcd146f3b26b6dd5b652ea28e226f4dbcaad996aeca3079395fd7` |
| `app/src/main/assets/boca_alongar_o.png` | `728da1caeeee10b3ab67486108c1e2633303c4abc27d49d7367178ebbf1d9fa2` |
| `app/src/main/assets/boca_fechada.png` | `303a62f41f1077f437fe579c677f24287ae2b398d724ac87854ac65dd06680ea` |
| `app/src/main/assets/boca_leve.png` | `d61362dcfc8b5a760612130aaa9187d625ccd0c9052460f39ad10b531be45fe3` |
| `app/src/main/assets/boca_media.png` | `43fc1261c7d29560bf335f090dbacca3791944ee337ff4df00ef32cc021c05ca` |
| `app/src/main/assets/boca_o.png` | `f9606a383ac1d6ec2610081877b57c6873726298111a9a55bec0aff37ebb67a3` |
| `app/src/main/res/drawable-nodpi/ic_launcher_foreground.png` | `1d23f2e8c2886187672b641599ada80f4d1313790ab1fd1801a03488269e4f84` |
| `app/src/main/res/mipmap-hdpi/ic_launcher.png` | `39076fb635b71bc1400c1a4b5376b5d439e63b12a25b283088913934c9b96cb5` |
| `app/src/main/res/mipmap-mdpi/ic_launcher.png` | `35674da3fe3efbbe757474253c9254c72feea65fce3d17b6cf4e3d9251e74236` |
| `app/src/main/res/mipmap-xhdpi/ic_launcher.png` | `34d4c7317fac9d6db2b68afc2dcfab4d577cbaa476158ddcaf861e22e4c77d97` |
| `app/src/main/res/mipmap-xxhdpi/ic_launcher.png` | `5f18e23874d4bab14faee7cea722ef0c2399d2f00f8840ae57fefc10f4cd2e2a` |
| `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` | `98218209c227bba899d74ea5715bc7b67481a9224c85bf6aa409afee7f3723ff` |

Metadados de alinhamento da boca: `personagem-221/metadados.json` no workspace da Mix; constantes no código: `BOCA_X=0.508`, `BOCA_Y=0.153`, `BOCA_LARGURA=0.066`, `PROPORCAO=580/866`.
