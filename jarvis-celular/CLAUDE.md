# Mapa do projeto — Mix no celular (Android)

> **Leia este arquivo primeiro** para mexer no aplicativo do celular. Ele é o
> mapa do projeto `jarvis-celular/`: qualquer IA (Muse, Claude Code ou
> outra) que ler este documento entende o aplicativo inteiro sem caçar
> arquivo por arquivo. Depois de qualquer mudança no código, atualize este
> mapa, o `PENDENCIAS.md` e o `CHANGELOG.md` desta pasta — e, se a mudança
> afetar o repositório como um todo, também os três documentos da raiz.

## 1. O que é este projeto

O **Mix no celular** é o aplicativo Android do assistente do Rosielson
(pacote `br.com.rosielson.jarvisvideo`, nome na tela inicial: **Mix**).
Nasceu como editor de vídeo por voz (1.0.0, "Jarvis Vídeo"), virou o
assistente completo no celular e na 2.1.8 mudou de identidade: o Jarvis
virou **Mix** — o personagem do Rosielson (avatar de desenvolvedor em pé)
é o centro visual do app e do modo flutuante. O repositório continua
`jarvis-rosielson` (renomear o repo não foi pedido; o pacote também não
mudou, para instalar por cima mantendo chaves e configurações). A palavra
de ativação é "Mix"; "Jarvis" continua aceito como apelido.

**Versão atual publicada: 2.2.1** (versionCode 19). A correção a partir
do teste da 2.2.1 está com o Claude Code, em duas etapas (análise e,
após aprovação do Rosielson, implementação); a versão alvo sugerida é
**2.2.2** (versionCode 20), ainda sem teste no aparelho registrado.
Android 10+ (minSdk 29), só arm64-v8a (aparelho de teste: POCO M8 5G).

**Relação com o projeto do PC:** são dois projetos irmãos neste repositório.
O PC (raiz) é Python/Windows; o celular (esta pasta) é Java/Android. Eles
compartilham persona, vozes (Charon e as outras 7 do PC), comandos por
intenção e o fluxo "aprende isso" (quem implementa é a Muse/Claude Code
pelo GitHub; o Jarvis recebe pela auto-atualização). Mudança de comportamento
que vale para os dois deve ser espelhada nos dois mapas.

**Documentos irmãos desta pasta:**

- `PENDENCIAS.md` — o que falta fazer/testar no celular.
- `CHANGELOG.md` — histórico de versões 1.0.0 → 2.2.1 (a entrada da versão corrigida entra na Etapa 2).
- `README.md` — o que o aplicativo faz e como compilar.
- `LIBS-E-RECURSOS.md` — bibliotecas e binários fora do snapshot de texto.
- `REVISAO-CLAUDE-CODE.md` — roteiro em duas etapas para o Claude Code: Etapa 1 só análise e resumo; Etapa 2 correções somente após aprovação do Rosielson.
- `RESUMO-ETAPA1-CLAUDE-CODE.md` — resumo da Etapa 1 entregue pelo Claude Code em 14/12/2026 (aguardando aprovação do Rosielson).

## Revisão em andamento

**Decisão do Rosielson (14/12/2026): quem corrige nesta rodada é o
Claude Code.** A Mix apenas preparou o roteiro e não fará as correções
desta rodada. O roteiro completo está em
[`REVISAO-CLAUDE-CODE.md`](REVISAO-CLAUDE-CODE.md) — leia esse arquivo
antes de qualquer trabalho de correção.

- **Etapa 1 — só análise:** o Claude Code analisa o código e devolve um
  resumo priorizado. Nesta etapa, não altera código, não cria commit,
  não publica nada e não gera APK.
- **Etapa 2 — correções após aprovação:** só depois que o Rosielson
  aprovar o resumo (total ou parcialmente), o Claude Code implementa os
  itens aprovados, roda a suíte completa, atualiza `CLAUDE.md`,
  `PENDENCIAS.md` e `CHANGELOG.md`, e deixa o APK pronto para o
  Rosielson gerar/publicar (ou gera se o ambiente permitir, avisando a
  questão da chave oficial de assinatura). Push e release só com
  aprovação explícita dele. Chaves nunca são pedidas em conversa.
- A análise cobre, como prioridade, os **três critérios de aceitação da
  correção** (áudio ao vivo sem conflito; pausa só quando ele mandar;
  tempo real de verdade — cada um com o teste que prova), os **5
  sintomas do teste da 2.2.1** (boca feia/sem efeito certo;
  compartilhamento ainda por aplicativo, incluindo não ver o símbolo
  do Vasco nos Stories; apontar que some e não aponta; áudio com breve
  mute/travamento no flutuante; flutuante ainda às vezes não
  responde/demora), a **lista de regressão** dos 17 erros antigos e os
  7 problemas originais do teste da 2.2.0.
- **Etapa 1 concluída em 14/12/2026:** o resumo está em
  [`RESUMO-ETAPA1-CLAUDE-CODE.md`](RESUMO-ETAPA1-CLAUDE-CODE.md). Achado
  mais grave (P0, confirmado no código): o toque longo do personagem
  flutuante nunca é cancelado, e um toque rápido pode pausar e desligar
  a Live. Etapa 2 aguardando aprovação.
- O **resumo volta pelo Rosielson**: ele lê o resumo do Claude Code, pode
  mandar para a Mix conferir e só então aprova o que corrigir. Nenhuma
  correção começa antes dessa aprovação.
- A versão alvo sugerida é **2.2.2** (versionCode 20). Não trate nenhum
  item da revisão como testado no aparelho até o resultado ser
  registrado no `PENDENCIAS.md`.

## 2. Mapa de arquivos

### Estrutura

| Caminho | O que é |
|---|---|
| `app/src/main/AndroidManifest.xml` | Permissões, atividade, serviços (bolinha, captura) e provedor de arquivos. |
| `app/src/main/java/br/com/rosielson/jarvisvideo/` | Todo o código Java (sem AndroidX; só o framework + libs). |
| `app/src/main/res/` | Recursos XML (estilos, fundos, ícone adaptativo). Ícones PNG e a fonte da legenda são binários — ver `LIBS-E-RECURSOS.md`. |
| `build-apk.sh` | Build manual assinado (aapt2 → javac → d8 → zipalign → apksigner). |
| `teste-logica/TesteLogica.java` | Suíte de testes da lógica pura (roda na VM, sem aparelho). |
| `libs/` (fora do Git) | ffmpeg-kit, Vosk, JNA, smart-exception — ver `LIBS-E-RECURSOS.md`. |

### Código — por área

**Tela e conversa**

| Arquivo | Papel |
|---|---|
| `MainActivity.java` | A tela única e a orquestração: personagem no centro e mini no botão do topo, conversa, Live, vídeo, configurações, permissões, atualização, boca/gestos/apontamento. É o arquivo grande (~7 mil linhas) — lógica nova e testável vai para classes puras, não para cá. |
| `Conversa.java` | Máquina de estados da conversa contínua (ligado/pausado/falando), janela de 45 s, confirmações sim/não. |
| `Dialogo.java` / `DialogoGemini.java` | Respostas locais (sem chave) e conversa por texto do Gemini com memória da sessão. |
| `PersonaJarvis.java` | A persona: conhece Rosielson/DSL/Lanmix/Assistência UNI, DSL e CNPJ letra por letra, empatia, perguntas de qualquer assunto, pedido impossível → oferece "manda pra Muse". |
| `Intencao.java` | Classificador de intenção com sinônimos coloquiais (todos os comandos por intenção, pedidos compostos, sugestão quando ambíguo). |
| `ComandoVoz.java` / `ComandoGeral.java` | Parser de comandos de vídeo e comandos gerais (apps, busca, lembretes, arquivos). |
| `ConfiguracaoVoz.java` | Configurações por voz: bolinha, volume, voz, não perturbe; decisão pura `acaoBolha`. |
| `OrbView.java` / `OrbAnimacao.java` | A esfera dourada animada (mesma geometria do PC) e seus estados visuais. |
| `TelaVoz.java` | Textos de estado da voz/inteligência mostrados na tela. |

**Live (conversa em tempo real)**

| Arquivo | Papel |
|---|---|
| `SessaoLive.java` | Sessão Gemini Live (WebSocket): escada de modelos, teto total de conexão, queda para conversa por voz, reconexão, duplex com corte local de interrupção. |
| `LiveProtocolo.java` | Protocolo da Live: setup, quadros, transcrições, chamadas de função. |
| `FerramentasLive.java` | Declarações e roteamento das funções que o modelo chama (vídeo, tela, configuração, lembretes...). |
| `EnviadorQuadros.java` | Fila única de envio do WebSocket fora da thread principal (a causa raiz do ciclo "conectando" da 2.1.1). |
| `AudioEntrada.java` | Captura do microfone: fonte, ganho adaptativo, blocos de 32 ms, medidor de nível. |
| `FiltroEco.java` | Anti-eco: referência do áudio reproduzido + filtro por conteúdo (ele não conversa consigo mesmo). |
| `Interrupcao.java` | Detector local de barge-in com referência de eco aprendida. |
| `VigiaTurno.java` | Vigia de turno: transcreveu e não respondeu em ~6 s → força o fim do turno; +6 s reconecta dizendo "voltei". |
| `IdiomaTranscricao.java` | Trava de idioma pt-BR: transcrição em outro idioma vira ruído, não decisão. |
| `SaidaVoz.java` | Saída de voz: fila única (nunca duas falas sobrepostas), ganho com rampa e teto de pico, volumes. |
| `VozGemini.java` / `RodizioChaves.java` / `CacheVoz.java` | Voz do PC via Gemini TTS, rodízio de até 3 chaves, cache de frases repetidas. |
| `DiagnosticoConexao.java` | Diagnóstico honesto de rede/chave/cota/servidor (nunca "sem internet" sem prova). |
| `RedeReconexao.java` | Reconexão automática quando a rede volta. |
| `EscutaLocal.java` / `ModeloVosk.java` | Escuta local com Vosk PT (reserva e apertar-para-falar), download/integridade do modelo de 32 MB. |

**Vídeo (tudo local no aparelho)**

| Arquivo | Papel |
|---|---|
| `Editor.java` | Edição com ffmpeg-kit: pausas, cortes, áudio, prévia, duas etapas, resultado em `Movies/JarvisVideo`, original nunca sobrescrito. |
| `Silencio.java` / `Tempos.java` | Detecção de pausas (margem de 0,15 s, nunca corta fala) e tempos falados ("1 minuto e 20"). |
| `Legenda.java` / `VozLegenda.java` | Legenda karaokê branca→amarela (Vosk PT local), queimada no vídeo. |

**Bolinha, tela e sistema**

| Arquivo | Papel |
|---|---|
| `ServicoBolha.java` | Serviço em primeiro plano (microfone) + janela flutuante (personagem ou bolinha) + **vigia** (monta/remonta/reposiciona; confirmação só com janela visível) + animações do personagem (boca, gestos, caminhada até o ponto, marcador, pulos e sons). |
| `PersonagemFlutuante.java` | Lógica pura do personagem desenhado (2.1.9): tamanho por voz, parada ao lado do ponto sem cobrir, caminhada, boca refinada (ponto medido, zona morta, abertura suave), poses/sprites por gesto, arco do pulo/quique. |
| `AcompanhamentoTela.java` | Tela em tempo real (2.2.0): comandos (ligar/guiado/parar), assinatura local do quadro e detecção de mudança, contexto atual (app/tela/elementos), frase de adaptação do modo guiado, pausa em tela sensível. |
| `ApontarTela.java` | Apontar na tela (2.1.8): instrução JSON ao Gemini (resposta + coordenadas 0–1000 por passo), parser tolerante, tempo por frase. |
| `VisaoPersonagem.java` | Desenhos do personagem: boca animada sobre o recorte, braços gesticulando, marcador luminoso com seta. |
| `EstadoBolha.java` | Estado da bolinha + lógica pura da vigia (`acaoVigia`) + ponte Activity↔Serviço (sincronia e `janelaVisivel`). |
| `ServicoCaptura.java` / `CapturaLogica.java` | Captura de tela sob comando (MediaProjection, tela inteira), token, quadro preto, retry. |
| `CopiaTela.java` | Copiar texto da tela para a área de transferência (senha/código nunca). |
| `PermissoesFluxo.java` | Fluxo guiado "permitir tudo" (microfone → notificações → bolinha → tela). |
| `Lembretes.java` / `LembreteReceiver.java` | Lembretes por voz com notificação. |
| `GitHubCliente.java` | GitHub: "o que mudou", releases e auto-atualização (com/sem token). |
| `GeminiConsulta.java` / `LeituraArquivo.java` / `PdfPaginas.java` | Busca/clima/notícias com resumo falado; leitura de PDF/texto/imagem. |
| `RegistroErros.java` | Registro de erros e diagnóstico no aparelho ("Ver / copiar registro de erros") — é o que o Rosielson manda quando algo falha. |
| `ProvedorArquivos.java` | Entrega o APK baixado ao instalador na auto-atualização. |
| `JsonMini.java` | JSON mínimo sem dependência. |

## 3. Como compilar, testar e publicar

**Compilar** (JDK 17 + Android SDK build-tools 34.0.0):

```bash
bash build-apk.sh   # gera build-manual/jarvis-<versão>.apk assinado
```

- Versão e versionCode ficam no `build-apk.sh` (aapt2 `--version-code`/
  `--version-name`) — suba os dois juntos a cada versão.
- A chave de assinatura **nunca** entra no repositório. Builds oficiais usam
  a chave guardada com a Mix (certificado `198f480b…a6ce`); o script aceita
  `JARVIS_KEYSTORE`/`JARVIS_KEYSTORE_PASS`/`JARVIS_KEY_ALIAS` para outra
  chave (APK com outra chave não instala por cima do oficial).
- As libs de terceiros ficam em `libs/` (fora do Git) — ver
  `LIBS-E-RECURSOS.md`.

**Testar:**

```bash
# lógica pura na VM (sem aparelho)
javac -cp <android.jar>:<libs> -d classes @fontes.txt   # fontes + TesteLogica.java
java -cp classes TesteLogica                            # TODOS OS TESTES PASSARAM
```

A suíte inteira roda antes de publicar qualquer mudança. Microfone, Live
real, permissões e bolinha só testam de verdade no POCO do Rosielson — o
roteiro de aceitação de cada versão fica no relatório de build da Mix e o
resultado entra no `PENDENCIAS.md`.

**Publicar versão nova:**

1. Subir versão/versionCode no `build-apk.sh`, rodar a suíte, gerar o APK e
   conferir assinatura (mesmo certificado) e tamanho/SHA-256.
2. Criar a release `vX.Y.Z` neste repositório com o APK anexado e notas
   curtas em português do que mudou. O aplicativo encontra a atualização
   pelo botão "verificar atualização" / comando "se atualiza".
3. Atualizar `CHANGELOG.md` (nova seção da versão), `PENDENCIAS.md`
   (resultado do teste) e este mapa, se algo estrutural mudou.

> A integração do GitHub usada pela Mix lê releases mas não cria release
> nem anexa arquivo; a criação da release é um passo manual de 1 minuto
> (Releases → Draft a new release → tag `vX.Y.Z` → anexar o APK), salvo se
> um token fino de escrita for guardado pelo fluxo seguro.

## 4. Regras de segurança (inegociáveis)

1. **Chaves só dentro do aplicativo.** Chaves do Google (até 3, com rodízio)
   e token do GitHub são colados pelo Rosielson dentro do app e guardados
   cifrados no aparelho (Android Keystore). Nunca em conversa, nunca no
   código, nunca no APK, nunca neste repositório.
2. **Confirmação antes de agir para fora.** Editar vídeo, enviar pedido à
   Muse, compartilhar, copiar dado pessoal da tela e atualizar o app pedem
   confirmação (voz "sim" e/ou toque). O Jarvis **nunca** posta em rede
   social, nunca envia mensagem e nunca aprova permissão pelo Rosielson —
   ele abre a tela certa do sistema e quem toca é o Rosielson.
3. **Tela só sob comando.** Captura acontece só quando ele pede ("lê a
   tela", "traduz isso", "copia esse texto"), com o "sim" dele; a imagem
   fica só em memória e nunca é salva. Tela sensível (banco/senha) avisa
   antes; senha, código de verificação e cartão **nunca** são copiados
   nem falados.
4. **Microfone honesto.** Com a bolinha visível o microfone fica aberto e a
   notificação diz isso. Desligar o Jarvis fecha o microfone e some com a
   bolinha. Pausa ("falando com outra pessoa") ignora a conversa alheia e
   só escuta o "Jarvis, voltei".
5. **Nunca fingir.** Confirmação falada só com o fato confirmado: modo
   flutuante só com a bolinha visível de verdade; erro de rede/chave/cota
   é dito com o motivo real; comando que ele ainda não sabe vira oferta de
   aprender ("manda pra Muse"), nunca invenção.
6. **Original do vídeo intocado.** Toda edição gera arquivo novo em
   `Movies/JarvisVideo`; o vídeo de entrada nunca é sobrescrito.

## 5. Como uma IA deve trabalhar neste projeto

1. **Leia este mapa e o `PENDENCIAS.md` primeiro.** O relatório de build
   detalhado (causas, correções e roteiros de teste de cada versão) fica com
   a Mix; o resumo por versão está no `CHANGELOG.md`.
2. **Lógica nova vai para classe pura** (sem Android) com teste em
   `TesteLogica.java` — é assim que a suíte roda na VM sem aparelho.
   `MainActivity` orquestra; não engorde a lógica dentro dela.
3. **Rode a suíte inteira antes de publicar** e confira o APK (versão,
   assinatura v3, mesmo certificado, instala por cima).
4. **Atualize os três documentos a cada versão**: este mapa (se mudou a
   estrutura), `PENDENCIAS.md` (resultado do teste no aparelho) e
   `CHANGELOG.md` (o que mudou, em linguagem simples).
5. **Seja honesto sobre limites**: duplex, eco, microfone e permissões só
   se confirmam no POCO do Rosielson. O que não foi testado lá, diga que
   não foi — e peça o registro de erros do app, que traz etapa e código.
6. **Publique neste repositório** (`elsonmgmusic-lab/jarvis-rosielson`),
   pasta `jarvis-celular/`. Binários (libs, ícones, fonte) não entram no
   snapshot de texto da integração — documente em `LIBS-E-RECURSOS.md`.

## 6. Pendências conhecidas

Resumo — a lista viva fica no `PENDENCIAS.md`:

- **Correção com o Claude Code aguardando análise/aprovação** a partir
  dos 5 sintomas do teste da 2.2.1; roteiro em duas etapas em
  `REVISAO-CLAUDE-CODE.md`, resumo voltando pelo Rosielson, e teste da
  versão corrigida no POCO pendente.
- Teste da 2.1.7 no POCO (bolinha aparece ao ativar e sobrevive a trocar
  de aplicativo).
- Criar a release da versão corrigida após a Etapa 2 e o teste no POCO
  (passo manual de 1 minuto) para a auto-atualização encontrar a
  versão. A release `v2.2.1` continua sendo manual se ele quiser
  atualizar já para a 2.2.1.
- Colar as 3 chaves do Assistência UNI no app (rodízio acaba com o limite
  por minuto da chave única).
- Publicar a correção de duas etapas do editor de vídeo do PC (decisão
  pendente do Rosielson desde 13/12).


## 2.2.1 — correções do teste real da 2.2.0

- **Pausa só com comando explícito:** `Conversa.querPausarExplicito()` aceita apenas ordens claras (“pausa”, “fica quieto”, “fica em silêncio”, “fica calado”) com nome chamado ou janela aberta; “para de ouvir” desliga a escuta. Conversa ambiente, TV, terceiros, “espera” e “não é com você” não pausam. A ferramenta `pausar_conversa` só é honrada com comando explícito recente (janela de 10 s em `MainActivity`).
- **Sessão quente no flutuante:** sair do app nunca silencia o microfone com o Mix ligado; `ServicoBolha` mantém serviço em primeiro plano com wake lock e vigia de sessão que cobra reconexão sem toque. `RedeReconexao` renova preventivamente em janela segura; `SessaoLive` registra latência `fimFala->primeiroAudio` e `fimFala->transcricaoFinal` (meta ~2 s).
- **Tela sempre inteira:** acompanhamento sempre pede consentimento novo com `MediaProjectionConfig.createConfigForDefaultDisplay()` no Android 14+; token guardado não inicia acompanhamento. `CapturaLogica.classificarResize()` só classifica app único com evidência consistente; rotação recria o leitor sem novo consentimento; leitura avulsa reutiliza a sessão viva; troca de app é detectada por assinatura e fura a cota de análise.
- **Áudio sem modo de ligação:** saída `USAGE_ASSISTANT`/`CONTENT_TYPE_SPEECH`, foco transitório com duck só durante a fala, limitador suave e nenhum aumento de volume do sistema. AEC/filtro de eco mantêm o barge-in.
- **Personagem 2.2.1:** sprites regenerados do avatar da Mix da captura (bermuda + tênis), boca por sprites `boca_*.png` com histerese e escala 1,3x nas formas abertas; âncoras por pose em `PersonagemFlutuante.ancoraBoca()`. `EsperaPersonagem` gera gestos naturais de espera (olhar, postura, cruzar braços, alongar, agachar raro/pouso), cancelados na hora por conversa, chamada ou apontamento.
