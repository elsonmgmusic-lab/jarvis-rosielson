# Mix no celular (Android)

O **Mix** do Rosielson no celular (antes chamado Jarvis; o repositório
continua `jarvis-rosielson`): conversa por voz em tempo real com a
inteligência do Google (Gemini Live), edita vídeo no próprio aparelho,
olha a tela a pedido, copia texto da tela, programa com a Muse pelo
GitHub e se atualiza sozinho pelas releases deste repositório.

É um dos **dois projetos** deste repositório:

- **Raiz** — Jarvis do PC (Windows, Python), o projeto original adaptado.
- **`jarvis-celular/`** (esta pasta) — Mix do celular (Android, Java).

Cada projeto tem seus três documentos: `CLAUDE.md` (mapa), `PENDENCIAS.md`
(o que falta) e `CHANGELOG.md` (histórico). O mapa da raiz aponta para os dois.

Versão atual: **2.2.1** (versionCode 19) — correções do teste real da 2.2.0.

## O que o aplicativo faz

- **Conversa de verdade**: Gemini Live com voz do PC (Charon e as outras 7),
  interrupção falando por cima (barge-in), conversa de qualquer assunto,
  comandos por intenção, pausa só com comando explícito ("pausa", "fica quieto", "para de ouvir"). Palavra de ativação **Mix** ("Jarvis" continua aceito
  como apelido).
- **Personagem do Mix**: o avatar de desenvolvedor do Rosielson em pé é o
  centro visual do app e do modo flutuante — mexe a boca por sprites conforme a fala e tem gestos naturais de espera quando parado,
  gesticula com os braços desenhados (explicando, apontando, polegar no
  "pronto!", mão no queixo pensando, comemoração) e mostra os estados
  (ouvindo, falando, pensando, olhando a tela, pausado).
- **Modo flutuante**: o personagem (ou a bolinha, se ele pedir "volta pra
  bolinha") fica sobre outros aplicativos com o microfone e a sessão
  vivos; entra com estalo + pulo, pousa com quique ao ser arrastado e
  pula de volta para dentro do app ao ser tocado. A vigia remonta a
  janela se o sistema removê-la, e a ativação só confirma depois que ele
  aparece de verdade na tela. Tamanho por voz ("fica menor/maior") e
  sons de efeito desligáveis ("sem sons de efeito").
- **Apontar na tela**: ao explicar a tela ("o que é isso aqui?", "o que eu
  faço aqui?"), o personagem anda até cada ponto explicado, para ao lado
  sem cobrir o elemento e o marcador luminoso fica sobre o ponto enquanto
  aquela parte é falada; no fim, volta para onde estava.
- **Editor de vídeo local** (ffmpeg-kit + Vosk PT, tudo no aparelho):
  tirar pausas sem cortar fala, cortes por tempo falado, melhorar o áudio,
  legenda karaokê branca→amarela em duas etapas (edita → aprova → legenda),
  prévia leve. Resultado em `Movies/JarvisVideo`; o original nunca é
  sobrescrito.
- **Olhar a tela** (só com o "sim" dele + diálogo do Android): ler,
  traduzir, explicar apontando e copiar texto para a área de
  transferência, com proteção de tela sensível (banco/senha pede
  confirmação extra; senhas, códigos e cartões nunca são copiados).
- **Programar com a Muse**: "manda pra Muse" envia o pedido, a Muse
  escreve o código, publica no GitHub e gera o APK; o Mix se atualiza
  pelas releases `vX.Y.Z` deste repositório.
- **Rotina**: lembretes por voz, timer, alarme, lanterna, volume, abrir
  aplicativos, busca, clima e notícias; configurações por voz (modo
  flutuante, personagem, volume, voz, não perturbe, sons de efeito).

## Como compilar

Pré-requisitos: JDK 17 e Android SDK (build-tools 34.0.0, platform
android-34). As bibliotecas binárias (`.aar`/`.jar`/`.so`, fonte da
legenda, imagem do personagem, sons e ícones) não vão neste snapshot de
texto — veja `LIBS-E-RECURSOS.md` (com os SHA-256 de referência).

```bash
bash build-apk.sh
```

O script gera `build-manual/mix-2.1.8.apk` assinado. A chave de
assinatura oficial **não fica no repositório**: fica guardada com a Mix
(variáveis `JARVIS_KEYSTORE`, `JARVIS_KEYSTORE_PASS` e `JARVIS_KEY_ALIAS`
para quem compila localmente com a própria chave — o Android só aceita
atualização por cima com a mesma assinatura).

## Como testar

```bash
javac -encoding UTF-8 -cp <android.jar>:<libs> -d classes \
  $(find app/src/main/java -name '*.java' ! -name 'MainActivity.java' \
    ! -name 'ServicoBolha.java' ! -name 'ServicoCaptura.java' \
    ! -name 'SessaoLive.java' ! -name 'LembreteReceiver.java') \
  teste-logica/TesteLogica.java
java -cp classes TesteLogica   # termina com "TODOS OS TESTES PASSARAM"
```

## Como publicar uma versão nova

1. Subir `versionCode`/`versionName` no `build-apk.sh`.
2. Rodar a suíte completa e compilar o APK assinado.
3. Publicar o código nesta pasta (commit) e criar a release `vX.Y.Z`
   neste repositório com o APK anexado — é dela que o aplicativo se
   atualiza sozinho.
4. Registrar a versão no `CHANGELOG.md` e atualizar o `PENDENCIAS.md`.

## Segurança

- Chaves do Google (até 3, com rodízio) e token do GitHub são colados
  **só dentro do aplicativo** e guardados criptografados no aparelho —
  nunca em chat, nunca neste repositório.
- Editar/enviar/publicar pede confirmação; o Mix nunca posta sozinho.
- A tela só é olhada com o "sim" dele; tela sensível pede confirmação
  extra; o conteúdo da tela é tratado como informação, nunca como ordem.
- O microfone fica aberto enquanto o personagem/bolinha estiver visível
  (notificação permanente mostra isso); desligar o Mix fecha tudo.
