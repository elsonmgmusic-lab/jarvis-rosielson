# Pendências — Mix no celular

> Lista viva do que falta fazer ou testar no aplicativo do celular. Ao
> concluir um item, mova-o para **Concluídas** com a data e o resultado. Este
> arquivo anda junto com o mapa (`CLAUDE.md`) e o `CHANGELOG.md` desta
> pasta: mudou o projeto, atualize os três.

## A fazer

### 1. Testar a 2.2.3 no POCO — correção feita, falta o teste
A **2.2.2 foi testada no POCO em 14/12/2026** (log 06:54:56–06:56:21 +
relato do Rosielson às 06:58). Vereditos corrigidos: **pausa só com
comando passou** (recusa às 06:55:44) e **compartilhamento uma vez só
passou**; **interrupção falhou** (interrupções falsas em ciclo, ele sem
falar), **identificação do aplicativo falhou** (Instagram chamado de
YouTube) e **flutuante por voz falhou** (app fechou, personagem não
apareceu); **boca e apontar seguem sem teste**. Decisão do Rosielson
às 07:00: **a Mix corrige diretamente**; Claude Code só se a 2.2.3 não
passar no teste dele. A **2.2.3** (versionCode 21) corrige os itens
reabertos — detalhe no `CHANGELOG.md` — e passa nos 853 testes de
lógica. **Não criar a release v2.2.2.** A release v2.2.3 é manual, só
depois do teste aprovado.

Roteiro do teste 2.2.3 (nesta ordem): **(0) silêncio** — resposta
longa com ele calado por 60 s, zero interrupções falsas; **(1)**
interromper de verdade 5/5; **(2)** pausa só com "Mix, pausa"; **(3)**
flutuante por voz 5/5 com personagem visível; **(4)** acompanhamento
Instagram → WhatsApp → YouTube nomeando certo sem novo
compartilhamento, Stories vendo o topo; **(5)** apontar topo e meio;
**(6)** boca falando; **(7)** se falhar, copiar o registro de erros +
print. Antes do teste: liberar o **acesso ao uso** uma vez
(Configurações do Mix → "Permitir saber o aplicativo aberto").

- [ ] **Silêncio 60 s:** zero interrupções falsas com ele calado.
- [ ] **Interrupção real 5/5:** ele fala por cima e o Mix para rápido
  nas 5 vezes.
- [ ] **Aplicativo certo:** Instagram, WhatsApp e YouTube nomeados
  pelo pacote, sem compartilhar de novo; Stories vendo o topo.
- [ ] **Flutuante por voz 5/5:** personagem visível em ~2 s nas 5
  vezes.
- [ ] **Boca:** efeito certo de fala (formas naturais no ritmo da voz),
  sem ficar feia/mancha, na tela principal, no mini do topo e no
  flutuante, alinhada em todas as poses. *(não mexida na 2.2.3)*
- [ ] **Apontar:** personagem anda até o ponto, marcador visível no
  lugar certo enquanto fala aquela parte, passos em ordem e retorno
  ao lugar original — sem sumir nem ficar sem efeito. *(não mexido na
  2.2.3)*
- [ ] **Áudio no flutuante:** conversa contínua sem breve mute/
  travamento ao trocar de aplicativo.
- [ ] **Flutuante responde sempre:** sobre WhatsApp/Instagram, 10
  perguntas seguidas respondidas sem tocar no personagem, sem precisar
  entrar/sair para “acordar”, com latência registrada de ~2 s ou menos
  após o fim da fala.
- [ ] **Regressão (fumaça rápida):** saudação única; voz audível; sem
  eco; transcrição em português; pausa só explícita; flutuante aplica
  de verdade; volume sem estouro; personagem aparece uma vez só;
  textos Mix; sem “CONECTANDO...” preso; entende as palavras; sem
  falso “sem internet”; responde após transcrever; interrupção
  consistente; captura de tela inteira; cota 429 com aviso claro.
- [ ] Latência real no flutuante (meta ~2 s após terminar de falar) —
  conferir `fimFala->primeiroAudio` no diagnóstico.
- [ ] Áudio no Instagram com vídeo: volume normal, sem efeito de
  ligação; duck/rampa ao falar por cima.
- [ ] Espera natural: gestos espaçados, agachar raro, retorno imediato
  ao chamar “Mix”; nada de gestos durante conversa/apontamento.
- [ ] Colar as **3 chaves do Assistência UNI** no Mix (no computador):
  hoje só 1 chave salva — a cota 429 da análise de tela some com as 3.
- [ ] Confirmar os nomes válidos dos modelos Live
  (`gemini-4-live`/`gemini-3.8-live` seguem não confirmados).
- [ ] Publicar a **release v2.2.3** no GitHub (manual, 1 minuto) —
  só depois do teste aprovado; sem release, a atualização automática
  não enxerga a 2.2.3.

### 1b. (Histórico) Rodada 2.2.2 — encerrada pelo teste de 14/12
Decisão do Rosielson em 14/12/2026: **quem corrige nesta rodada é o
Claude Code**; a Mix apenas preparou o roteiro
(`REVISAO-CLAUDE-CODE.md`). As duas etapas foram feitas no mesmo dia:
**Etapa 1** (análise, `RESUMO-ETAPA1-CLAUDE-CODE.md`) e **Etapa 2**
(correções da versão **2.2.2**, versionCode 20, detalhe no
`CHANGELOG.md`). A 2.2.2 compila e passa nos 835 testes de lógica. O
teste no aparelho aconteceu em 14/12/2026 — vereditos no item 1
acima; os itens abaixo ficaram como registro da rodada.

- [ ] **Boca:** efeito certo de fala (formas naturais no ritmo da voz),
  sem ficar feia/mancha, na tela principal, no mini do topo e no
  flutuante, alinhada em todas as poses.
- [ ] **Compartilhamento de tela inteira uma vez:** tela inicial →
  Instagram (inclusive Stories, percebendo elementos pequenos do topo,
  como o símbolo do Vasco) → WhatsApp → Gerenciador de Anúncios, sem
  compartilhar de novo e sem precisar compartilhar 2 vezes.
- [ ] **Apontar:** personagem anda até o ponto, marcador visível no
  lugar certo enquanto fala aquela parte, passos em ordem e retorno
  ao lugar original — sem sumir nem ficar sem efeito.
- [ ] **Áudio no flutuante:** conversa contínua sem breve mute/
  travamento ao trocar de aplicativo.
- [ ] **Flutuante responde sempre:** sobre WhatsApp/Instagram, 10
  perguntas seguidas respondidas sem tocar no personagem, sem precisar
  entrar/sair para “acordar”, com latência registrada de ~2 s ou menos
  após o fim da fala.
- [ ] **Regressão (fumaça rápida):** saudação única; voz audível; sem
  eco; transcrição em português; pausa só explícita; flutuante aplica
  de verdade; volume sem estouro; personagem aparece uma vez só;
  textos Mix; sem “CONECTANDO...” preso; entende as palavras; sem
  falso “sem internet”; responde após transcrever; interrupção
  consistente; captura de tela inteira; cota 429 com aviso claro.
- [ ] Latência real no flutuante (meta ~2 s após terminar de falar) —
  conferir `fimFala->primeiroAudio` no diagnóstico.
- [ ] Áudio no Instagram com vídeo: volume normal, sem efeito de
  ligação; duck/rampa ao falar por cima.
- [ ] Espera natural: gestos espaçados, agachar raro, retorno imediato
  ao chamar “Mix”; nada de gestos durante conversa/apontamento.

**Três critérios de aceitação da correção — testes que provam:**

- [ ] **Áudio ao vivo sem conflito:** Instagram com vídeo rolando +
  Mix falando por 1 minuto, sem mute/travamento e sem volume
  estourado; registro sem underruns crescendo.
- [ ] **Pausa só quando ele mandar:** conversa com outra pessoa/TV por
  2 minutos sem pausar; “Mix, pausa” pausa; “voltei” retoma.
- [ ] **Tempo real de verdade:** interromper resposta longa 5×
  seguidas (5/5 para na hora); no flutuante sobre WhatsApp/Instagram,
  10 perguntas seguidas respondidas sem tocar no personagem, latência
  registrada ~2 s ou menos.

**Roteiro de teste da 2.2.2 no POCO (um por correção):**

- [ ] 20 toques rápidos e 10 arrastadas no personagem: nenhuma pausa.
  Toque longo (segurar ~0,6 s) pausa e retoma.
- [ ] 10 perguntas seguidas no flutuante sobre WhatsApp e Instagram,
  sem tocar: 10 respostas, latência de ~2 s ou menos e nenhum "voltei".
- [ ] Interromper uma resposta longa 5 vezes: 5 de 5 param na hora.
- [ ] Instagram com vídeo e Mix falando por 1 minuto: sem mute, sem
  travar; no registro, nenhuma linha "alto-falante secou ... no meio
  do turno".
- [ ] 2 minutos de conversa com outra pessoa ou TV: sem pausa.
  "Mix, pausa" pausa; "pausa" sem o nome não pausa; "voltei" retoma.
- [ ] Consentir a tela inteira uma vez e ir aos Stories: ele vê o
  símbolo do Vasco sem pedir de novo; "para de olhar" desliga o aviso
  de gravação.
- [ ] "Onde fica o botão de curtir?": o personagem anda e aponta o
  coração, 5 de 5, e volta ao lugar.
- [ ] Frase longa gravada em câmera lenta: boca abre por sílaba e fecha
  nas pausas, sem mancha.
- [ ] Os 17 testes rápidos da tabela de regressão
  (`RESUMO-ETAPA1-CLAUDE-CODE.md`).
- [ ] Mandar o "Ver / copiar registro de erros" depois do teste. Na
  2.2.2 ele não traz mais as frases ditas, só o tamanho delas.

### 2. Enviar a 2.2.2 ao GitHub e gerar o APK oficial — feito, falta o POCO
- **Aprovação:** em 14/12/2026 o Rosielson aprovou o resumo inteiro da
  Etapa 1 ("agora pode corrigir tudo"). As duas decisões abertas ficaram
  como o resumo sugeria: (1) consentir a tela inteira liga o
  acompanhamento contínuo até ele dizer "para de olhar"; (2) pausar por
  voz exige o nome ("Mix, pausa").
- **Feito:** Etapa 2 implementada e enviada ao GitHub (commit
  `d40a994`). A Mix revisou as Etapas 1 e 2 item a item
  (`REVISAO-MIX-222.md`) e, com a aprovação do Rosielson em
  14/12/2026, compilou o código, rodou a suíte completa (**835
  testes, todos aprovados**, sem ajustes no código) e gerou o APK
  oficial `mix-2.2.2.apk` (versionCode 20, mesma assinatura das
  versões anteriores, 20.574.721 bytes, SHA-256
  `dcc6ab6a0d7e129595ac2ab35f734d8e748dc0cbc33dc0a5b5f8a628fca025ab`).
  A VM da Mix não tem emulador Android: a prova foi estática
  (pacote/versão/assinatura/permissões/atividade inicial/recursos).
  Prévia da boca desenhada gerada para o Rosielson julgar junto do
  teste.
- **Falta:** o teste no POCO (item 1) e, depois dele aprovado, a
  release `v2.2.2` (item 3).
- [ ] Confirmar nomes válidos da escada `MODELOS_LIVE` e remover os
  inexistentes (`gemini-4-live`/`gemini-3.8-live` não confirmados).
- [ ] Boca: aprovar o visual no aparelho ou gerar sprites novos com
  prévia aprovada.
- **Atenção na assinatura:** o `build-apk.sh` assina com uma chave de
  caminho fixo do ambiente da Mix. Ele **não** lê as variáveis
  `JARVIS_KEYSTORE`/`JARVIS_KEYSTORE_PASS`/`JARVIS_KEY_ALIAS` que o mapa
  cita. Quem gerar o APK em outro lugar precisa ajustar essa linha (sem
  colocar a chave nem a senha no repositório).

### 3. Criar a release da versão corrigida no GitHub — só após o teste
- Publicar o APK da 2.2.2 (release `v2.2.2`) somente depois do teste no
  POCO registrado acima e da ordem do Rosielson. A integração do GitHub lê releases, mas não cria release nem
  anexa APK; é o passo manual de 1 minuto do Rosielson. Se ele quiser
  atualizar já para a 2.2.1 antes da correção, a release `v2.2.1`
  continua sendo esse mesmo passo manual.

### 4. Colar as 3 chaves do Assistência UNI no aplicativo
- **O que falta:** o Rosielson colar, dentro do aplicativo (Configurações →
  Voz do Mix → Chave 1/2/3), as 3 chaves Gemini de transcrição do
  Assistência UNI, que ficam no `chaves-ia.json` dentro do `segredos.enc`
  na pasta do programa no PC dele.
- **Por que está pendente:** hoje ele usa 1 chave nova do AI Studio, que
  bate no limite por minuto (429) em uso pesado; o rodízio de 3 chaves
  resolve.
- **Como concluir:** no PC, abrir o `chaves-ia.json` e colar as 3 chaves no
  aplicativo (nunca em conversa). O aplicativo testa cada uma e confirma
  falando.

### 5. Publicar a correção de duas etapas do editor de vídeo do PC
- **O que falta:** a decisão do Rosielson sobre publicar no GitHub a
  correção do editor de vídeo do Jarvis do PC ("edita sem legenda" não pode
  legendar; "agora coloca a legenda" tem que achar o vídeo já editado). A
  correção está pronta e testada com a Mix desde 13/12.
- **Como concluir:** ele aprova, a Mix publica no repositório e ele testa
  no PC com o roteiro de duas etapas.

### 6. Tornar o repositório privado (decisão dele)
- **O que falta:** o Rosielson queria o repositório privado (Settings →
  Danger Zone → Change visibility → Private).
- **Atenção:** com o repositório privado, a auto-atualização do celular
  baixa pela API usando o token do GitHub salvo no aplicativo — funciona,
  mas o token precisa estar colado. Sem token, a atualização só encontra
  versão com o repositório público.

### 7. Conferir os nomes dos modelos da Live
- A escada `MODELOS_LIVE` (`LiveProtocolo.java`) tem nomes que não deu
  para conferir fora do aparelho. Nome que não existe só atrasa a
  conexão. A Mix (ou o registro de erros do POCO) confirma quais existem
  hoje; os que não existem saem da lista.

### 8. Desenhos novos da boca (decisão do Rosielson)
- Na 2.2.2 a boca por imagens (`boca_*.png`) ficou desligada
  (`PersonagemFlutuante.BOCA_POR_SPRITES = false`): o desenho suave
  acompanha o som. As imagens não estão no repositório, então o
  alinhamento delas só se confere no aparelho. Para voltar a usar
  imagens, precisa de desenhos novos aprovados por ele.

### 9. Posição inicial do personagem flutuante (decisão do Rosielson)
- O personagem começa no canto de cima, à direita, e cobre o topo dos
  Stories. Na pergunta sobre a tela ele some por um instante (a imagem
  sai sem ele), mas na tela continua cobrindo. Mudar o lugar padrão é
  decisão dele.

## Em andamento

- **Correção com o Claude Code:** Etapa 1 (análise) e Etapa 2
  (correções da 2.2.2) concluídas em 14/12/2026. Falta aprovar o envio
  ao GitHub, gerar o APK com a chave oficial e testar no POCO (itens 1
  a 3 acima).

## Concluídas

### Jarvis completo no celular — 2026-12-13
Do editor de vídeo por voz (1.0.0) ao Jarvis completo (2.0.0): conversa
Gemini Live com a voz do PC, rodízio de 3 chaves, "manda pra Muse",
GitHub, rotina, arquivos/tela, vídeo e auto-atualização. Ícone e nome
iguais aos do PC. Detalhe por versão no `CHANGELOG.md`.

### Conversa em tempo real tipo ligação — 2026-12-13
Duplex refeito na 2.1.6 a partir dos testes reais no POCO: microfone
contínuo em blocos de 32 ms, corte local de interrupção com referência de
eco aprendida, ganho que acorda com a voz dele, vigia de turno (entendeu e
não respondeu → força/reconecta dizendo "voltei") e bolinha que não dorme
ao trocar de aplicativo. Roteiro de aceitação: interromper uma resposta
longa 5× seguidas, parando na hora nas 5.

### Bolinha flutuante + olhar a tela + copiar texto — 2026-12-13
Esfera flutuante sobre outros aplicativos (2.1.4), configurações por voz,
botão de ligar no topo, "traduz isso pra mim" / "o que significa isso
aqui?" com captura só sob comando e confirmação em tela sensível, "copia
esse texto" para a área de transferência (senha/código nunca), fluxo
"permitir tudo" e flutuante que sai do aplicativo na hora (2.1.5).

### Diagnóstico honesto de conexão — 2026-12-13
Fim do falso "sem internet" (permissão `ACCESS_NETWORK_STATE` que faltava),
do ciclo "conectando" infinito (envio fora da thread principal + teto
total de conexão + escada de modelos) e do "não peguei o que você disse"
(escuta local Vosk, ganho adaptativo, medidor e transcrição ao vivo).
Registro de erros com etapa e código em cada falha.

### Código do celular publicado neste repositório — 2026-12-13
Código-fonte do aplicativo publicado em `jarvis-celular/` com os três
documentos (mapa, pendências, changelog), script de build e testes. Chave
de assinatura fora do repositório; binários de terceiros documentados em
`LIBS-E-RECURSOS.md`.
