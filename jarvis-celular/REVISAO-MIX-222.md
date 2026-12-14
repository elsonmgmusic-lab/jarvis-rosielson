# Revisão da Mix sobre o trabalho do Claude Code — Mix 2.2.2

14/12/2026 · Revisão feita pela Mix sobre os commits do Claude Code no repositório `elsonmgmusic-lab/jarvis-rosielson`, pasta `jarvis-celular/`.

## O que o Claude Code subiu

- `324e41d` — Etapa 1: `RESUMO-ETAPA1-CLAUDE-CODE.md` (análise da 2.2.1, sem alterar código) + mapas atualizados. Suíte citada: 794 OK.
- `d40a994` — Etapa 2: **Mix 2.2.2 (versionCode 20)**, 23 arquivos, +1944/−359 linhas. Suíte citada: 835 OK. CHANGELOG/PENDENCIAS/CLAUDE atualizados por ele. Ainda não testada no POCO (ele registrou isso).

A Etapa 1 é de alta qualidade: achou causas reais que a Mix não tinha visto, principalmente o **toque longo nunca cancelado** (`ServicoBolha.ToqueBolha`: `postDelayed(480)` sem cancelamento no `ACTION_UP`/`ACTION_MOVE`, lendo `MotionEvent` reciclado) — um toque rápido pausava e desligava a Live. Isso explica boa parte do "flutuante não responde" e do "pausa sozinho".

## Verificação item a item (código da 2.2.2)

### 1. Boca feia — PARCIAL (lógica corrigida; visual depende do aparelho)
- Corrigido: boca segue o som **tocando** (cabeça de reprodução, `SessaoLive` `nivelTocando.nivelEm(cabeca)`), não o pedaço que entrou na fila; sprites de boca **desligados** (`PersonagemFlutuante.BOCA_POR_SPRITES = false`) — era o sprite 1,3x que virava a "mancha" da foto; escala 1,0 (teste `boca 2.2.2: todas as formas em escala 1,0 e sprites desligados`); boca desenhada com tons naturais, nasce da linha da boca, lábio inferior desce, língua só nas aberturas maiores (`VisaoPersonagem.BocaView`); abertura até 55%.
- Ressalva: a Etapa 1 recomendava refazer as imagens de boca com prévia aprovada pelo Rosielson; a Etapa 2 trocou para boca desenhada por código (oval com lábios). Pode ficar boa, mas **só o POCO confirma** — e não houve prévia aprovada. Se no aparelho continuar feia, o caminho é gerar sprites novos e aprovar a prévia antes.

### 2. Compartilhamento por aplicativo (Instagram/Stories) — CORRIGIDO no código
- Consentimento de tela inteira vira **acompanhamento contínuo** até "para de olhar" (`MainActivity` ~4481-4492: "consentimento da leitura virou compartilhamento contínuo").
- Pergunta usa **quadro novo em 1280 px** (`ServicoCaptura.LARGURA_MAXIMA = 1280`), não o cache velho; personagem some um instante para não cobrir o topo (`EstadoBolha.ocultarParaCaptura` + `restaurarAposCaptura`).
- Travas `entregue`/`liberado` agora resetam ao recriar o serviço (`ServicoCaptura` ~816-826) — era o P2 da Etapa 1.
- Token guardado continua recusado para acompanhamento (modo desconhecido) — correto.
- Falta: teste no POCO (Stories/Vasco) e conferir bateria/aviso de gravação com sessão contínua.

### 3. Apontar que some sem efeito — CORRIGIDO no código
- Apontamento **espera até 8 s** pela janela (`ServicoBolha.retentarApontamento`, retry a cada 300 ms) em vez de descartar.
- Marcador corrigido para posição de tela com barra de status (`corrigirMarcador`, `FLAG_LAYOUT_NO_LIMITS`).
- Toque durante o apontamento tratado pelo `GestoToque` (arrasto leve não cancela à toa; toque curto com `apontando` tem caminho próprio).
- Falta: teste 5/5 no POCO.

### 4. Áudio travando (mute breve) — CORRIGIDO no código (4 causas atacadas)
- **Corte falso por eco**: novo `Interrupcao.CorteSuave` — na dúvida **abafa** (volume 0,12), só corta com fala dele sustentada por 450 ms; sem confirmação em 900 ms restaura e **aprende o falso alarme** (`aprenderFalsoAlarme`). Ganho do microfone não aprende enquanto o Mix fala.
- **Foco**: foco por turno (`PoliticaFoco.deveSoltarFocoTurno`), perder o foco falando abaixa e repede (máx. 1×/2 s) em vez de apagar a fala.
- **Buffer**: ~200 ms com pré-carga/colchão de ~300 ms no início do turno; fim da fala medido pelo que tocou (`cabecaReproducao`).
- **Vigia**: não usa mais `activityEnd` com VAD automático; força com `audioStreamEnd` + silêncio.
- **Underruns**: agora contados (`getUnderrunCount`) e registrados por turno — o critério 1 vira provável pelo registro.
- Ressalva: interrupção de verdade pode levar até ~0,45 s a mais na dúvida (ele registrou o risco). Teste das 5 interrupções decide.

### 5. Flutuante não responde — CORRIGIDO no código (causa principal era o toque)
- Novo `GestoToque` (lógica pura, 90 linhas): toque longo só dispara com dedo ainda encostado, parado (deslocamento ≤ 12 dp) e ≥ 600 ms; soltar/arrastar/`ACTION_CANCEL` desarma. `ServicoBolha` usa o gesto guardado, nunca o evento reciclado.
- Vigia de turno só abre turno com **transcrição real** (nível sozinho não abre; teste `2.2.2 B: nível sustentado sem transcrição não abre turno`).
- Reconexão da vigia em silêncio, reenviando a última fala — sem o "voltei, Rosielson".
- Falta: 10 perguntas sem tocar no POCO + latência `fimFala->primeiroAudio` ≤ ~2 s.

### 6. Pausa só com comando explícito — CORRIGIDO
- Pausa por voz exige o nome: `Conversa.querPausarExplicito(f, tokens, chamouNome, janela)`; "pausa" sozinho não pausa (teste `pausa 2.2.2: sem o nome nada pausa`). Ferramenta `pausar_conversa` recusada sem comando com nome, e o modelo é avisado para não dizer que vai ficar quieto (`MainActivity` ~2933-2944).
- Toque: só toque longo pausa (item 5). "Para de ouvir" continua valendo sem o nome (privacidade) — correto.
- Registro grava o motivo da pausa.

### 7. Áudio ao vivo sem conflito — CORRIGIDO no código
- Sem modo de ligação permanente; saída de assistente/mídia, duck com rampa, foco por turno, buffer 200 ms + pré-carga, underruns registrados. Ver item 4.

### 8. Tempo real tipo ligação — PARCIAL (melhorou; prova é o aparelho)
- Duplex mantido; corte local agora em dois tempos (abafa → confirma 450 ms → corta), o que protege contra eco mas pode atrasar a interrupção real. Vigia por transcrição + `audioStreamEnd`. Latência continua registrada turno a turno.
- Ponto de atenção: o nível do detector continua **pós-ganho** (`Interrupcao.alimentar` documenta "pós-ganho, com eco cancelado"); a Etapa 1 sugeria medir antes do ganho. O `CorteSuave` + aprendizado de falso alarme compensam em parte, mas vale conferir no registro do POCO se há cortes por eco.

## Regressão — os 17 erros antigos

Verificados no código da 2.2.2 (a Etapa 1 já tinha confirmado as 17 correções presentes; a Etapa 2 tratou os riscos):

| # | Erro | Estado na 2.2.2 |
| --- | --- | --- |
| 1 | Saudação duplicada | OK — `SaidaVoz.Abertura` (uma por ligação); reconexão da vigia não fala mais "voltei" |
| 2 | Voz baixa | OK — volumes com teto de pico; sistema só muda por comando |
| 3 | Eco (se ouvir) | Melhorou — CorteSuave + aprender falso alarme + ganho não aprende falando; risco residual: AEC sem modo de ligação (conferir no POCO) |
| 4 | Transcrição outro idioma | OK — setup completo pt-BR; setup mínimo ganhou a instrução de pt-BR na persona (languageCodes continua fora no degrau mínimo, de propósito) |
| 5 | Pausa falsa | OK — nome exigido + toque corrigido |
| 6 | Flutuante sem aplicar | OK — confirmação só com janela visível |
| 7 | Volume estourado | OK — rampa + teto; foco por turno |
| 8 | Bolinha sumindo | OK — vigia de janela mantida |
| 9 | Personagem duplicado | OK — personagem oculto durante captura/diálogo (`ocultarParaCaptura`) |
| 10 | Textos Jarvis/esfera | OK — notificação agora: "Microfone aberto enquanto o Mix estiver ligado" |
| 11 | Preso em CONECTANDO | OK — teto 45 s; **ressalva**: escada ainda tem `gemini-4-live`/`gemini-3.8-live` (nomes não confirmados; podem gastar tempo a cada tentativa) |
| 12 | "Escutei mas não peguei" | OK — ganho por pico; comentários da fonte do mic ainda confusos (SessaoLive 1335 vs 1568) — só comentário |
| 13 | Falso sem internet | OK |
| 14 | Transcreve mas não responde | Corrigido — vigia por transcrição + audioStreamEnd |
| 15 | Interrupção intermitente | Melhorou — CorteSuave; risco: +0,45 s na dúvida (testar 5/5) |
| 16 | Seletor de app único | OK — createConfigForDefaultDisplay |
| 17 | Cota 429 sem aviso | OK |

Achados P2/P3 da Etapa 1 tratados: registro sem transcrições (`Privacidade.resumo` — só tamanho), underruns contados, travas de captura resetadas, teste do activityEnd corrigido (não apagado), notificação honesta, idioma no setup mínimo. **Não tratados**: nomes de modelo não confirmados na escada; comentários contraditórios da fonte do microfone (cosmético).

## O que falta / bloqueios desta revisão

1. **Testes e APK — feitos pela Mix em 14/12/2026** (ver seção
   "Compilação e APK oficial" abaixo): suíte conferida com 835
   testes aprovados e APK 2.2.2 gerado com a chave oficial, sem
   nenhum ajuste no código do Claude Code.
2. **Teste no POCO**: nenhum item foi testado no aparelho ainda (o próprio Claude Code registrou). Roteiro abaixo.
3. **Boca**: aprovar o visual no aparelho; se reprovar, gerar sprites novos com prévia aprovada.
4. **Release no GitHub**: continua manual (conector não cria release) — depois do teste aprovado, criar `v2.2.2` e anexar o APK.
5. **Modelos Live**: confirmar quais nomes da escada existem hoje e tirar os que só atrasam.

## Roteiro curto de teste no POCO (2.2.2)

1. 20 toques rápidos + 10 arrastadas no personagem: nenhuma pausa. Segurar ~0,6 s: pausa; segurar de novo: retoma.
2. Flutuante sobre WhatsApp/Instagram: 10 perguntas seguidas sem tocar — 10 respostas, sem "voltei".
3. Interromper resposta longa 5×: para na hora nas 5.
4. Instagram com vídeo + Mix falando 1 min: sem mute/travada; registro sem "alto-falante secou".
5. Conversar com outra pessoa/TV por 2 min: sem pausa. "Mix, pausa" pausa; "pausa" sozinho não; "voltei" retoma.
6. Consentir tela inteira 1× → Stories: ele vê o símbolo do Vasco sem pedir de novo. "Para de olhar" desliga.
7. "Onde fica o botão de curtir?": anda, aponta o coração, volta — 5/5.
8. Frase longa: boca por sílaba, fecha nas pausas, sem mancha (gravar a tela se der).
9. Se algo falhar: copiar o registro de erros (agora sem as frases ditas) e mandar com captura.

## Compilação e APK oficial (Mix, 14/12/2026)

Com a aprovação explícita do Rosielson ("pode compilar e gerar o APK
2.2.2"), a Mix sincronizou o código do commit `d40a994` no projeto
local, conferiu a versão em fonte única (`VERSAO_ATUAL = "2.2.2"` no
aplicativo e `--version-code 20 --version-name 2.2.2` no
`build-apk.sh`; a checagem de atualização só aceita versão maior que
a instalada) e:

- **Suíte completa rodada pela Mix: 835 testes, todos aprovados**
  ("TODOS OS TESTES PASSARAM"), conferindo o número citado pelo
  Claude Code. Nenhum ajuste foi necessário no código dele.
- **APK oficial gerado:** `mix-2.2.2.apk`, pacote
  `br.com.rosielson.jarvisvideo`, versionCode 20, versionName 2.2.2,
  assinatura v3 com o **mesmo certificado da 2.2.1** (instala por
  cima, preservando chaves e configurações), 20.574.721 bytes,
  SHA-256
  `dcc6ab6a0d7e129595ac2ab35f734d8e748dc0cbc33dc0a5b5f8a628fca025ab`.
- **Prova no ambiente limpo — limitação declarada:** a VM da Mix não
  tem emulador nem imagem de sistema Android, então não foi possível
  instalar e abrir o aplicativo aqui. As verificações estáticas
  possíveis foram feitas e passaram: pacote/versão (aapt badging),
  assinatura idêntica à 2.2.1 (apksigner), atividade inicial
  `MainActivity`, permissões declaradas, recursos do personagem e
  bibliotecas nativas arm64 presentes no APK, classes novas
  (`GestoToque`, `Privacidade`) no dex. Abertura, primeira execução
  e comportamento só o teste no POCO confirma.
- **Prévia da boca:** a Mix gerou uma imagem comparativa replicando o
  desenho da boca do código da 2.2.2 (sprites desligados; tons
  naturais, lábio inferior descendo, língua nas aberturas maiores)
  sobre o personagem, ao lado do avatar aprovado pelo Rosielson,
  para ele julgar o visual junto do teste no aparelho. Se reprovar,
  o caminho é gerar sprites novos com prévia aprovada antes.
- **O que só o POCO prova:** boca natural em movimento; interrupção
  5/5 sem atraso perceptível; Stories com o símbolo do Vasco sem
  compartilhar de novo; apontar 5/5 sem sumir; eco/AEC sem modo de
  ligação; nomes válidos da escada `MODELOS_LIVE`.
