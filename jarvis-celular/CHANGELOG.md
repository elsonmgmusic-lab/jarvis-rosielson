# Changelog — Mix no celular

Todas as mudanças importantes do aplicativo do celular ficam registradas
aqui, em linguagem simples. O formato segue o
[Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e o projeto usa
[Versionamento Semântico](https://semver.org/lang/pt-BR/). Todas as versões
são de 13/12/2026, construídas a partir dos testes reais do Rosielson no
POCO M8 5G — cada versão corrige o que o teste anterior mostrou.

## [2.2.3] — 2026-12-14

Correção feita pela Mix a partir do teste real da 2.2.2 no POCO
(14/12/2026, log 06:54:56–06:56:21 + relato do Rosielson às 06:58).
Compila e passa nos 853 testes de lógica (835 anteriores + 18 novos).
**Ainda não foi testada no POCO M8 5G.** Escopo congelado: só os itens
que o teste reabriu; boca e apontar não foram mexidos (seguem sem
teste no aparelho).

### O que o teste da 2.2.2 mostrou (vereditos corrigidos)
- **Pausa só com comando: passou** no aparelho (recusa registrada às
  06:55:44) e o **compartilhamento foi pedido uma vez só: passou**.
- **Interrupção: falhou** — ele não falou nada e o Mix se interrompeu
  sozinho em ciclo, respondendo ao eco da própria voz.
- **Aplicativo: falhou** — ele abriu o Instagram e o Mix disse YouTube.
- **Flutuante por voz: falhou** — o app fechou e o personagem não
  apareceu; sair manualmente funcionou.
- **Boca e apontar: sem teste** no aparelho.

### Corrigido
- **Eco da própria voz não interrompe mais:** a confirmação local agora
  exige fala *forte* sustentada por 250 ms acima do eco esperado com a
  voz já abafada (antes bastava o nível ficar acima do eco por 450 ms,
  e o eco abafado se sustentava). Durante a suspeita, o áudio enviado
  ao servidor vai atenuado (30%), para o servidor não "confirmar" o
  eco como fala dele. Fragmentos curtos e picotados da própria fala
  são reconhecidos como eco comparando com os últimos ~800 caracteres
  ditos (atravessa a virada de turno), e cada eco confirmado ensina o
  detector. O ganho do microfone tem teto novo (24x; 20x enquanto o
  Mix fala) e a atenuação do eco não desce mais ao piso otimista de
  0,03. Trocar a fonte do microfone reaprende o eco do zero.
- **Aplicativo certo sem adivinhar:** o Mix agora sabe o aplicativo em
  primeiro plano pelo pacote do sistema (acesso ao uso, liberado uma
  vez nas Configurações do Mix). Com o pacote conhecido, o nome vem do
  sistema e a análise de imagem só descreve a tela. Sem pacote, o
  modelo é proibido de chutar o nome. Contexto vazio não apaga mais
  um contexto bom.
- **Flutuante por comando de voz:** o comando da Live agora é aplicado
  na thread da tela. Antes, a animação do pulo rodava numa thread sem
  Looper, quebrava, e a saída para o flutuante nunca acontecia (o app
  fechava sem personagem). A saída também não depende mais da
  animação: cancelar o pulo não cancela a saída, e a espera pelo
  personagem subiu para 5 s, religando o serviço se ele cair.
- **Cota 429 na análise de tela:** após um 429, a análise espera de
  forma progressiva (1 min dobrando até 5 min) em vez de tentar a
  cada mudança de quadro, e avisa uma vez falando ("a cota da chave
  acabou") em vez de só registrar a exceção.
- **Fonte do microfone lembrada:** a sessão começa na fonte que
  transcreveu bem da última vez (no teste, VOICE_RECOGNITION) e guarda
  a nova quando ela transcreve de verdade.
- **Medidor de voz honesto:** o nível do turno é medido também depois
  do ganho; turno com transcrição não marca mais `nivelVoz=0.000`.

## [2.2.2] — 2026-12-14

Correção feita pelo Claude Code a partir do teste real da 2.2.1 (Etapa 2
da revisão, aprovada pelo Rosielson em 14/12/2026). Compila e passa nos
835 testes de lógica. **Ainda não foi testada no POCO M8 5G.**

### Corrigido
- **Toque no personagem não pausa mais:** toque rápido ou arrastar nunca
  pausa nem desliga a conversa. Só o toque longo (segurar uns 0,6 s
  parado) pausa ou retoma. Era o achado mais grave da Etapa 1.
- **Flutuante responde sem precisar "acordar":** a vigia de turno só
  abre turno quando chega transcrição da fala dele (barulho sozinho não
  conta) e percebe o fim da fala mais cedo. Para forçar a resposta usa
  o comando certo do protocolo (`audioStreamEnd` + 0,9 s de silêncio);
  o `activityEnd` de antes era recusado pelo servidor. Se precisar
  reconectar, reconecta em silêncio e reenvia a última fala dele — sem
  dizer "voltei".
- **Interrupção sem corte falso por eco:** quando o detector desconfia
  que ouviu a própria voz, primeiro abaixa a voz do Mix. Só corta se a
  voz do Rosielson continuar por 0,45 s. Se não continuar em 0,9 s, o
  volume volta e o detector aprende com o alarme falso. O ganho do
  microfone não aprende enquanto o Mix fala.
- **Áudio sem mute nem travada ao trocar de aplicativo:** perder o foco
  de áudio no meio da fala só abaixa a voz e pede o foco de novo (antes
  parava). A saída tem buffer maior (200 ms) e uma pré-carga curta para
  não "secar". O fim da fala é medido pelo que tocou de verdade.
- **Boca no ritmo da voz:** a boca segue o som que está tocando naquele
  instante (não o que entrou na fila), abre mais (até 55% da altura) e
  usa o desenho suave. Os desenhos de boca por imagem ficam desligados
  até novos desenhos serem aprovados.
- **Tela inteira uma vez só:** consentir a tela inteira já liga o
  acompanhamento contínuo até ele dizer "para de olhar". A sessão de
  captura reinicia direito quando o serviço é reaproveitado e usa o
  tamanho real da tela.
- **Detalhe pequeno na tela (ex.: símbolo do Vasco nos Stories):** ao
  perguntar, o personagem some por um instante, o Mix pega uma imagem
  nova (não a de segundos atrás) e manda em 1280 px, com mais
  qualidade.
- **Apontar não some:** se a janela do personagem ainda não estiver
  pronta, o apontamento espera até 8 s em vez de se perder. O marcador
  é corrigido para o ponto exato da tela, os pontos saem quando ele
  começa a falar a resposta certa e um arrasto de leve não cancela.
- **Personagem não aparece nem pula** enquanto a janela de permissão
  da tela está aberta.

### Mudado
- **Pausa por voz exige o nome:** "Mix, pausa", "Mix, fica quieto".
  "Pausa" sozinho não pausa mais. Se o modelo tentar pausar sem a ordem,
  ele é avisado para não dizer que vai ficar quieto.
- **Privacidade no registro de erros:** o registro não guarda mais as
  frases ditas, só o tamanho (ex.: "[6 palavras, 26 caracteres]").
- **Idioma:** a instrução "fale e entenda sempre em português do Brasil"
  entra também no setup mínimo da Live.
- **Textos honestos da notificação:** "Microfone aberto enquanto o Mix
  estiver ligado" e "Aviso enquanto o Mix vê ou lê a sua tela".
- Versão 2.2.2 (versionCode 20) no `build-apk.sh` e no aplicativo.

### Riscos conhecidos (conferir no POCO)
- A pré-carga da voz soma até uns 0,3 s antes da primeira palavra.
- Na dúvida entre eco e voz dele, a interrupção pode levar até uns
  0,45 s a mais.
- O acompanhamento contínuo gasta mais bateria e mantém o aviso de
  gravação de tela do Android ligado até "para de olhar".

### Revisão da Mix (14/12/2026)
- A Mix revisou os commits da Etapa 1 (`324e41d`) e da Etapa 2
  (`d40a994`) item a item contra os sintomas do teste da 2.2.1 e a
  lista de regressão dos 17 erros antigos. Relatório completo:
  `REVISAO-MIX-222.md` nesta pasta.
- Confirmados no código: toque longo sem pausa acidental
  (`GestoToque`), vigia por transcrição com `audioStreamEnd`, pausa
  por voz só com o nome, foco por turno + buffer de 200 ms +
  underruns registrados, tela inteira contínua com quadro novo em
  1280 px, apontamento com espera de até 8 s e marcador corrigido,
  registro de erros sem transcrições (`Privacidade`).
- Parciais (só o POCO confirma): boca desenhada por código (sprites
  desligados; prévia gerada pela Mix para julgamento antes do
  teste), interrupção em dois tempos (pode somar ~0,45 s na dúvida),
  nível do detector ainda pós-ganho.
- Com a aprovação do Rosielson, a Mix compilou o código da 2.2.2,
  rodou a suíte completa (**835 testes, todos aprovados**, sem
  nenhum ajuste no código) e gerou o APK oficial
  `mix-2.2.2.apk` (versionCode 20, mesma assinatura das versões
  anteriores, 20.574.721 bytes, SHA-256
  `dcc6ab6a0d7e129595ac2ab35f734d8e748dc0cbc33dc0a5b5f8a628fca025ab`).
  A VM não tem emulador Android, então a prova foi estática
  (pacote, versão, assinatura, permissões, atividade inicial,
  recursos e bibliotecas conferidos) — a abertura e o comportamento
  só o teste no POCO confirma.
- Pendente: teste no POCO; release `v2.2.2` (passo manual do
  Rosielson); confirmar nomes da escada `MODELOS_LIVE`.

## [2.2.1] — 2026-12-14

### Corrigido
- **Pausa só com comando explícito:** o Mix não pausa mais “do nada” por
  inferência de conversa com outra pessoa. Conversa ambiente, TV,
  terceiros, “espera” e “não é com você” não pausam; só pausam ordens
  claras (“pausa”, “fica quieto”, “fica em silêncio”) e “para de ouvir”
  desliga a escuta. Na dúvida, ele continua ouvindo.
- **Flutuante responde:** sair do aplicativo não silencia mais o
  microfone; o serviço em primeiro plano mantém a sessão Live quente,
  renova preventivamente em janela segura e reconecta sem toque no
  personagem. A latência de cada resposta (fim da fala → primeiro
  áudio) fica registrada no diagnóstico, com meta de ~2 s.
- **Compartilhamento sempre de tela inteira:** o acompanhamento pede
  consentimento novo de tela inteira (token guardado não inicia
  acompanhamento), percebe troca de aplicativo pelo conteúdo, mantém a
  projeção ao girar a tela e reutiliza a sessão viva nas leituras
  avulsas. Se o Android encerrar a projeção, avisa e pede um único
  novo consentimento.
- **Áudio sem conflito com vídeos:** sai o modo de ligação permanente;
  a voz usa saída de assistente/mídia, pede foco com duck só enquanto
  fala, abaixa a própria voz com rampa quando outro áudio tem
  prioridade e mantém limitador suave.

### Mudado
- **Personagem parecido com o Rosielson:** sprites regenerados a partir
  do avatar da Mix da captura, com moletom escuro, bermuda e tênis.
- **Boca por sprites:** fechada/leve/média/aberta/“o”, com histerese,
  variantes para alongar/agachar e escala de visibilidade no
  flutuante.
- **Vida quando parado:** gestos naturais de espera (olhar para os
  lados, ajeitar a postura, cruzar os braços, alongar e agachar
  raramente/ao pousar), cancelados na hora ao ser chamado e pausados
  durante conversa e apontamento.

## [2.2.0] — 2026-12-14

### Adicionado
- **Compartilhamento de tela em tempo real:** ele compartilha uma vez
  (tela inteira) e o Mix acompanha continuamente para onde ele for —
  trocar de aplicativo ou de aba não pede compartilhamento de novo.
  A detecção de mudança é local (assinatura do quadro comparada no
  aparelho, amostragem a cada ~2,5 s); só mudança relevante vai ao
  Gemini para atualizar o contexto (aplicativo, tela, elementos).
  Quadros nunca são salvos. Indicador "vendo sua tela" no personagem
  enquanto ativo.
- **Consciência de contexto:** o Mix sabe onde ele está e responde da
  tela atual ("o que eu faço aqui?") sem pedir foto de novo; `ler_tela`
  e copiar texto usam o quadro atual da sessão viva.
- **Modo guiado:** "me acompanha aqui" liga o acompanhamento guiando —
  comenta as trocas de tela ("você saiu do WhatsApp; agora você está
  no Gerenciador de Anúncios") e se adapta. Fora do guiado, não fala
  sozinho a cada troca. Comandos: "acompanha minha tela" / "olha
  minha tela" liga; "para de olhar" encerra na hora.
- **Tela sensível pausa a análise** e avisa (regra mantida); se o
  Android encerrar a projeção, o Mix avisa falando e pede o
  consentimento de novo uma vez. Função `acompanhar_tela` na Live.

## [2.1.9] — 2026-12-14

### Mudado
- **Personagem desenhado:** o recorte de foto realista saiu; entrou o
  personagem no estilo avatar 3D desenhado (mesmo rosto e roupa de
  desenvolvedor do avatar da Mix), em pé e de frente — centro do
  aplicativo, mini do topo, flutuante e ícone. Sprites por gesto
  alinhados pela boca: braços de verdade do desenho (explicando no
  ritmo das frases, apontando para os dois lados, polegar no
  "pronto!", comemoração com pulo).
- **Boca refinada:** menor, no ponto exato da boca (medido sobre o
  sprite final), tom natural sem borrão, abertura proporcional à
  fala com fechamento suave; parado/ouvindo fica a boca do desenho.
  O mini do topo ganhou a mesma boca animada.
- **Textos da identidade Mix:** "CONVERSA COM O MIX", "Toque no
  personagem no topo para ligar", "VOZ DO MIX", "ATUALIZAÇÃO DO MIX"
  e falas de confirmação sem "Jarvis"/"esfera" ("Jarvis" continua
  aceito como apelido da palavra de ativação). `VERSAO_ATUAL`
  corrigida (estava 2.1.6 na 2.1.8).

### Corrigido
- **Duplicação do personagem:** com o aplicativo na frente, o
  flutuante não aparece mais (antes ficavam o grande e o flutuante
  juntos). O flutuante só aparece fora do app: ao sair, o personagem
  da tela estala e pula para fora e o flutuante pousa na outra tela;
  ao voltar, ele pula de volta e o flutuante some. Nunca dois
  personagens ao mesmo tempo. O pulo acontece na saída real do app
  (inclusive pelo botão home/troca de aplicativo).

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
