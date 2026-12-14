# Pendências — Mix no celular

> Lista viva do que falta fazer ou testar no aplicativo do celular. Ao
> concluir um item, mova-o para **Concluídas** com a data e o resultado. Este
> arquivo anda junto com o mapa (`CLAUDE.md`) e o `CHANGELOG.md` desta
> pasta: mudou o projeto, atualize os três.

## A fazer

### 1. Confirmar a 2.2.1 no POCO (correções do teste da 2.2.0)
- [ ] Compartilhamento persistente: compartilhar uma vez → WhatsApp →
  Instagram → Gerenciador de Anúncios, sem novo compartilhamento, com o
  contexto acompanhando as trocas de app.
- [ ] Latência real no flutuante (meta ~2 s após terminar de falar) —
  conferir `fimFala->primeiroAudio` no diagnóstico.
- [ ] Áudio no Instagram com vídeo: volume normal, sem efeito de
  ligação; duck/rampa ao falar por cima.
- [ ] Boca por sprites visível no flutuante e alinhada em
  alongar/agachar; personagem parecido com o avatar da Mix (bermuda +
  tênis) aprovado pelo Rosielson.
- [ ] Espera natural: gestos espaçados, agachar raro, retorno imediato
  ao chamar “Mix”; nada de gestos durante conversa/apontamento.
- [ ] Pausa só explícita: ambiente/TV/terceiros não pausam; “pausa”,
  “fica quieto” e “para de ouvir” funcionam.

### 2. Revisão do Claude Code aguardando resumo do Rosielson
- Roteiro em `REVISAO-CLAUDE-CODE.md`; ele vai colar no Claude Code,
  receber o resumo e decidir o que corrigir. Nesta rodada o Claude
  Code só analisa, sem alterar código.

### 3. Criar a release v2.2.1 no GitHub (auto-atualização)
- Publicar o APK `mix-2.2.1.apk` como release `v2.2.1` com as notas
  prontas para o botão “verificar atualização” encontrar a versão.
  A integração do GitHub lê releases, mas não cria release nem anexa
  APK; é o passo manual de 1 minuto do Rosielson.

### 3. Colar as 3 chaves do Assistência UNI no aplicativo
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

### 4. Publicar a correção de duas etapas do editor de vídeo do PC
- **O que falta:** a decisão do Rosielson sobre publicar no GitHub a
  correção do editor de vídeo do Jarvis do PC ("edita sem legenda" não pode
  legendar; "agora coloca a legenda" tem que achar o vídeo já editado). A
  correção está pronta e testada com a Mix desde 13/12.
- **Como concluir:** ele aprova, a Mix publica no repositório e ele testa
  no PC com o roteiro de duas etapas.

### 5. Tornar o repositório privado (decisão dele)
- **O que falta:** o Rosielson queria o repositório privado (Settings →
  Danger Zone → Change visibility → Private).
- **Atenção:** com o repositório privado, a auto-atualização do celular
  baixa pela API usando o token do GitHub salvo no aplicativo — funciona,
  mas o token precisa estar colado. Sem token, a atualização só encontra
  versão com o repositório público.

## Em andamento

_Nada em andamento no momento._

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
