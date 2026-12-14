# Pendências — Mix no celular

> Lista viva do que falta fazer ou testar no aplicativo do celular. Ao
> concluir um item, mova-o para **Concluídas** com a data e o resultado. Este
> arquivo anda junto com o mapa (`CLAUDE.md`) e o `CHANGELOG.md` desta
> pasta: mudou o projeto, atualize os três.

## A fazer

### 1. Correção com o Claude Code — aguardando análise e aprovação
Decisão do Rosielson em 14/12/2026: **quem corrige nesta rodada é o
Claude Code**; a Mix apenas preparou o roteiro
(`REVISAO-CLAUDE-CODE.md`) e não alterou o código do aplicativo nesta
rodada. O fluxo é em duas etapas: **Etapa 1** só análise e resumo;
**Etapa 2** correções somente após o Rosielson aprovar o resumo. A
versão alvo sugerida é **2.2.2** (versionCode 20). **Nenhum item abaixo
foi testado no aparelho ainda** — o resultado entra aqui depois do
teste no POCO M8 5G.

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

### 2. Etapa 1 — resumo entregue, aguardando aprovação do Rosielson
- **Resumo entregue em 14/12/2026:**
  [`RESUMO-ETAPA1-CLAUDE-CODE.md`](RESUMO-ETAPA1-CLAUDE-CODE.md) (3
  critérios, 5 sintomas, 17 regressões, 7 problemas da 2.2.0, erros
  P0–P3, ordem, plano da Etapa 2 e 6 perguntas). Suíte de lógica rodada
  só para leitura: 794 OK. Nenhum código alterado. Falta o Rosielson
  (ou a Mix, a pedido dele) conferir e aprovar o que corrigir, e
  responder às perguntas (tela contínua, pausa com o nome, assinatura).
- Roteiro em `REVISAO-CLAUDE-CODE.md`, com o adendo principal
  “Sintomas no teste da 2.2.1” (destaque dos três critérios de
  aceitação + 5 sintomas + lista de regressão dos 17 erros antigos).
  O Rosielson cola o roteiro no Claude Code e recebe o resumo (tabela
  dos três critérios + tabela dos 5 sintomas + tabela de regressão +
  tabela dos 7 problemas da 2.2.0 + plano proposto para a Etapa 2).
  Na Etapa 1 o Claude Code só analisa, sem alterar código, sem commit
  e sem APK; o resumo volta pelo Rosielson.
- **Etapa 2 (só após aprovação):** com o resumo aprovado pelo
  Rosielson (total ou parcialmente), o Claude Code implementa os itens
  aprovados, roda a suíte completa, atualiza `CLAUDE.md`,
  `PENDENCIAS.md` e `CHANGELOG.md`, e deixa o APK pronto para o
  Rosielson gerar/publicar (ou gera se o ambiente permitir, avisando a
  questão da chave oficial de assinatura). Push e release só com
  aprovação explícita dele. Chaves nunca em conversa.

### 3. Criar a release da versão corrigida no GitHub — só após Etapa 2 e teste
- Publicar o APK da versão corrigida (alvo sugerido: release `v2.2.2`)
  somente depois das correções da Etapa 2 e do teste no POCO registrado
  acima. A integração do GitHub lê releases, mas não cria release nem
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

## Em andamento

- **Correção com o Claude Code:** Etapa 1 (só análise) concluída em
  14/12/2026; resumo em `RESUMO-ETAPA1-CLAUDE-CODE.md`, aguardando a
  aprovação do Rosielson.
  Etapa 2 (implementação) só começa após a aprovação dele. Teste da
  versão corrigida no aparelho pendente.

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
