# Changelog — Mix no celular

Todas as mudanças importantes do aplicativo do celular ficam registradas
aqui, em linguagem simples. O formato segue o
[Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e o projeto usa
[Versionamento Semântico](https://semver.org/lang/pt-BR/). Todas as versões
são de 13/12/2026, construídas a partir dos testes reais do Rosielson no
POCO M8 5G — cada versão corrige o que o teste anterior mostrou.

## [2.1.8] — 2026-12-13

### Mudado
- **O Jarvis virou Mix.** Nome do aplicativo "Mix", ícone com o
  personagem, textos e falas atualizados e palavra de ativação "Mix"
  ("Jarvis" continua aceito como apelido). Mesmo pacote e mesma
  assinatura: instala por cima mantendo chaves e configurações. O
  repositório continua `jarvis-rosielson`.
- **O personagem virou o centro visual:** o avatar de desenvolvedor do
  Rosielson em pé (recorte com fundo transparente) substitui a esfera na
  tela principal e no modo flutuante, com a mesma boca, gestos e estados
  nos dois lugares. A esfera continua disponível ("volta pra bolinha") e
  como reserva se a imagem faltar.

### Adicionado
- **Boca que fala de verdade:** abre e fecha conforme a amplitude do
  áudio de saída (PCM real na Live e na voz do Gemini; envelope do texto
  com pausas na voz do celular), olhando para ele.
- **Gestos dos braços:** explicando no ritmo das frases, apontando,
  polegar quando confirma ("pronto!", "deu certo"), mão no queixo
  pensando e comemoração curta.
- **Andar e apontar na tela:** ao explicar a tela, o personagem anda até
  cada ponto explicado (o Gemini devolve as coordenadas de cada passo),
  para ao lado sem cobrir o elemento, o marcador luminoso fica sobre o
  ponto enquanto aquela parte é falada, e no fim ele volta para onde
  estava.
- **Entrada com estilo:** estalo de dedos + pulo em arco com quique ao
  ativar o modo flutuante e ao pousar depois de arrastar; pulo inverso ao
  voltar para o aplicativo. Sons discretos desligáveis por voz ("sem sons
  de efeito").
- **Tamanho por voz:** "fica menor" / "fica maior" ajustam o personagem;
  botões equivalentes nas Configurações.

## [2.1.7] — 2026-12-13

### Corrigido
- **A bolinha sumia ao ativar o modo flutuante.** Causas: com o serviço já
  rodando, ligar o flutuante só mudava uma configuração e ninguém mandava
  montar a janela; uma falha ao adicionar a janela deixava a referência
  viva e bloqueava novas tentativas; e a confirmação "estou no modo
  flutuante" usava "serviço rodando" como se fosse "bolinha visível".
- **Vigia da bolinha:** enquanto o modo flutuante estiver ativo e o Jarvis
  ligado, uma verificação periódica garante a janela na tela — monta se
  falta, remonta se o sistema removeu, reposiciona se saiu da tela
  (rotação), e sobrevive a trocar de aplicativo e bloquear/desbloquear.
- **Confirmação só com prova:** ele só sai do aplicativo e fala "estou no
  modo flutuante" depois de confirmar que a bolinha está visível de
  verdade; se ela não aparecer, ele fica no aplicativo e diz o motivo.
  O diagnóstico registra permissão, montagem, posição e remontagens.

## [2.1.6] — 2026-12-13

### Corrigido
- **Conversa em tempo real tipo ligação:** microfone contínuo em blocos de
  32 ms, interrupção com corte local imediato (referência de eco aprendida
  do aparelho), ganho que acorda com a voz dele e latência registrada turno
  a turno. Interromper 5× seguidas tem que parar na hora nas 5.
- **Transcrevia mas não respondia:** vigia de turno força a resposta em
  ~6 s e reconecta dizendo "voltei" se a sessão morrer.
- **Bolinha dormindo em outros aplicativos:** o serviço de microfone segue
  o Jarvis ligado (não o estado transitório da conexão) e não morre ao
  trocar de aplicativo.
- **Captura de tela inteira:** diálogo já em "Tela inteira", sem escolher
  aplicativo; consentimento novo por leitura, quadro preto aguarda o
  próximo, erro com código e nova tentativa.

## [2.1.5] — 2026-12-13

### Adicionado
- "Permitir tudo": fluxo guiado por voz que conduz todas as permissões em
  sequência, pulando as já concedidas.
- "Copia esse texto": copia texto da tela para a área de transferência
  (senha/código/cartão nunca; dado pessoal só com o "sim").
- "Entra no modo flutuante" ativa a bolinha e sai do aplicativo na hora;
  "sim" por voz abre direto o diálogo de leitura de tela.

### Corrigido
- Transcrição fixada em português (nada de chinês/espanhol).
- Pausa falsa: "deixa eu te perguntar uma coisa" não pausa mais — pausa
  exige contexto de outra pessoa.
- Configuração por voz sempre aplicada (a função estava roteada para o
  executor errado).
- Volume sem estouro na troca de modo (rampa + teto de pico); cota 429
  avisa uma vez por episódio.

## [2.1.4] — 2026-12-13

### Adicionado
- **Bolinha flutuante**: esfera dourada sobre outros aplicativos, com
  serviço em primeiro plano mantendo microfone e sessão vivos fora do app.
- Botão de ligar no topo (esfera acende/apaga) e configurações por voz
  ("ativa o modo flutuante", "aumenta sua voz", "troca sua voz pra Charon").
- **Olhar a tela por voz**: "traduz isso pra mim", "o que significa isso
  aqui?" — captura só sob comando, imagem nunca salva, tela sensível pede
  confirmação.

### Corrigido
- Saudação duplicada ao ligar (uma fonte só; fila única de fala).
- Voz muito baixa: alto-falante principal com ganho reforçado e controle
  de volume (padrão Alto), eco continua contido.

## [2.1.3] — 2026-12-13

### Adicionado
- **Conversa de verdade**: persona que conhece o Rosielson (DSL, Lanmix,
  Assistência UNI), empatia, perguntas de qualquer assunto, pedido
  impossível → "quer que eu mande esse pedido pra Muse agora?".
- Todos os comandos por intenção, com variações coloquiais e pedidos
  compostos; nada de "não sei esse comando".
- Pausa por intenção ("tô falando com outra pessoa aqui" → quieto até
  "Jarvis, voltei") e tela enxuta com um botão só de ligar.

### Corrigido
- Ele conversava consigo mesmo (eco da própria voz): cancelamento de eco
  com referência certa + filtro por conteúdo.
- Microfone baixo demais (ganho até 28×, aviso "chega mais perto"),
  modelo Vosk que não abria (integridade + re-download), cota 429 com
  cache de voz, reconexão automática quando a rede volta.

## [2.1.2] — 2026-12-13

### Corrigido
- **Fim do ciclo "conectando":** a saudação era enviada da thread principal
  (`NetworkOnMainThreadException`), o socket fechava e o app reconectava no
  mesmo modelo para sempre. Envio 100% fora da thread principal, teto total
  de 45 s, queda rápida avança a escada de modelos, vigia de tela e queda
  garantida para a conversa por voz.
- Apertar-para-falar com escuta local Vosk; 429 com espera crescente.

## [2.1.1] — 2026-12-13

### Corrigido
- "Conectando..." infinito: leitura do WebSocket com prazos (15 s por
  modelo), escada de modelos da API atual e queda automática para conversa
  por texto + voz do PC com o motivo real.
- "Escutei sua voz, mas não peguei o que você disse": escuta local Vosk PT,
  fonte de microfone certa, ganho adaptativo, medidor e transcrição ao
  vivo na tela.

## [2.1.0] — 2026-12-13

### Adicionado
- Conversa em tempo real com interrupção (barge-in): microfone aberto
  também enquanto ele fala; falar por cima para a fala dele.
- Conversa natural sem chave ("oi", "bora fazer um serviço", horas) e
  diagnóstico de conexão honesto (rede/chave/cota/servidor com etapa e
  código; botão "Testar a voz (rede, chave e voz)").

### Corrigido
- Falso "sem internet": faltava a permissão `ACCESS_NETWORK_STATE` e a
  leitura de rede transformava qualquer falha em "a internet caiu".
- "Que horas são?" não respondia (microfone desligado durante a fala,
  grafia "Javes" não aceita, função de horas faltando na Live).

## [2.0.0] — 2026-12-13

### Adicionado
- **Jarvis completo no celular**: conversa Gemini Live + funções de todas
  as áreas, até 3 chaves com rodízio automático, "manda pra Muse",
  GitHub ("o que mudou no projeto?"), rotina (apps, busca, lembretes),
  arquivos e tela, editor de vídeo mantido, auto-atualização pelas
  releases. Nome "Jarvis" e ícone do PC.
- "Você tá me ouvindo?" responde "Tô ouvindo sim, Rosielson. Pode falar."
  em todos os caminhos; nenhuma resposta é só "não entendi".

## [1.5.0] — 2026-12-13

### Adicionado
- Conversa de verdade via Gemini Live com chamadas de função para a
  edição de vídeo; confirmação travada no aplicativo (só edita com o
  "sim" dele); transcrições na tela; as 8 vozes do PC com botão de teste
  (Charon é a grave, parecida com a do filme).

## [1.4.0] — 2026-12-13

### Corrigido
- Ele não ouvia nada: fala sem o nome era ignorada em silêncio, erros do
  reconhecedor reiniciavam sem aviso e reconhecedor morto não era
  detectado. Agora: "Estou ouvindo, pode falar", texto ao vivo
  "Ouvindo: ...", "Não entendi, pode repetir?", vigia do reconhecedor e
  diagnóstico de escuta no registro de erros.
- Voz explícita: a tela mostra "Voz atual: ..." e o motivo quando não é a
  voz do PC; salvar a chave testa e confirma falando.

## [1.3.0] — 2026-12-13

### Adicionado
- A voz do PC (Charon, via chave gratuita do Google AI Studio colada só
  dentro do app) e visual novo no tema do Jarvis (Aurora).

### Corrigido
- Textos dos botões cortados: altura automática, rótulos curtos e visual
  caprichado com estados visíveis.

## [1.2.1] — 2026-12-13

### Corrigido
- Crash na abertura: faltava a biblioteca `smart-exception-common` no APK
  (o app nem abria). Abertura à prova de crash com tela de erro amigável e
  registro de erros copiável.

## [1.2.0] — 2026-12-13

### Adicionado
- A esfera dourada animada do PC (meridianos, bandas giroscópicas, olho
  central), reagindo à voz e ao estado da conversa.

## [1.1.0] — 2026-12-13

### Adicionado
- Modo conversa contínua: liga o microfone uma vez e conversa sem apertar
  botão a cada comando, com palavra de ativação "Jarvis", confirmação
  sim/não por voz e modo não perturbe.

## [1.0.0] — 2026-12-13

### Adicionado
- Jarvis Vídeo: editor de vídeo por voz, tudo local no celular — tirar
  pausas, cortes por tempo falado, melhorar o áudio, legenda karaokê
  branca→amarela com Vosk PT, duas etapas (edita → aprova → legenda),
  resultado em `Movies/JarvisVideo`, original nunca sobrescrito.
