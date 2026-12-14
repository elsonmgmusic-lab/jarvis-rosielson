# Pendências — Jarvis do Rosielson

> Lista viva do que falta fazer ou testar neste projeto. Ao concluir um item,
> mova-o para **Concluídas** com a data. Ao surgir algo novo, registre em
> **A fazer**. Este arquivo anda junto com o mapa (`CLAUDE.md`) e o
> `CHANGELOG.md`: mudou o projeto, atualize os três.

## A fazer

### 0. Celular (Mix): testar a 2.2.1, criar a release v2.2.1 e aguardar a revisão do Claude Code
- **O que falta:** o teste real da 2.1.8 no POCO (personagem que anda,
  aponta, gesticula e fala mexendo a boca; entrada com pulo; palavra de
  ativação "Mix"), as correções da 2.2.1 (pausa explícita, flutuante quente, tela inteira persistente, áudio sem modo de ligação, personagem/boca/espera), a criação da release `v2.2.1` com o APK anexado e o resumo da revisão do Claude Code (`jarvis-celular/REVISAO-CLAUDE-CODE.md`) para a
  auto-atualização do aplicativo. Detalhe e roteiro em
  `jarvis-celular/PENDENCIAS.md` (itens 1 a 3 de lá).
- **Por que está pendente:** a publicação do código do celular nesta
  pasta `jarvis-celular/` foi concluída em 2026-12-13; o teste no aparelho
  e a release (passo manual de 1 minuto, a integração não cria release)
  são do Rosielson.

### 1. Testar voz e ditado Win+H no Windows do Rosielson
- **O que falta:** o primeiro teste real no PC dele — conversa por voz,
  "abre o projeto", "baixa as atualizações" e o ditado ("começa a ditar" /
  "escreve aí").
- **Por que está pendente:** na nuvem só rodaram a lógica e os testes
  automatizados (1016 testes). Microfone, Win+H e PowerShell só testam de
  verdade no Windows dele.
- **Como concluir:** ele baixa o repositório, roda o
  `scripts-rosielson\baixar-binarios.ps1`, instala com
  `python -m pip install -e .`, abre o `jarvis` e segue o "Primeiro teste"
  do `CLAUDE.md` (seção 5). Resultado do teste registrado aqui.

### 2. Testar no PC: auto-atualização, "chamar a Muse", "aprende isso", editor de vídeo local e TOP 5
- **O que falta:** o teste real no Windows do Rosielson dos fluxos novos —
  "se atualiza" (GitHub e pasta local, fechar/reabrir), "chama a Muse"
  (abrir o site, focar e enviar a mensagem ditada), comando inexistente →
  "aprende isso" → pedido enviado à Muse, "edita esse vídeo" (editor local:
  pausas, legenda, prévia) → resultado aberto, "lê o que tá na tela", ditado em
  janela de conversa, "o que mudou"/"roda os testes", um lembrete e o
  "não perturbe".
- **Por que está pendente:** tudo foi implementado e coberto por testes
  automatizados, mas voz, foco do navegador, digitação no chat e o
  fechar/reabrir só testam de verdade no PC dele.
- **Como concluir:** ele baixa as atualizações (`git pull`), roda o Jarvis e
  testa um fluxo por vez, na ordem: conversa → "chama a Muse" → pedir um
  comando que não existe e confirmar o "aprende isso" → "se atualiza" →
  "edita esse vídeo" com um vídeo curto → "lê o que tá na tela" → ditado no
  Instagram → "roda os testes" → lembrete de 1 minuto → "não perturbe" e
  "volta a ouvir". Resultado registrado aqui.

### 3. Arquivo de workflow de testes fora do repositório
- **O que falta:** `.github/workflows/testes.yml` (automação de testes do
  GitHub Actions) não está no repositório.
- **Por que está pendente:** a integração do GitHub usada na publicação não
  envia arquivos de workflow (foi o que travou a primeira publicação; sem
  esse arquivo, os 132 demais entraram).
- **Como concluir:** adicionar o arquivo pela interface do GitHub, se um dia
  quiser CI. Não é necessário para usar o Jarvis.

## Em andamento

_Nada em andamento no momento._

## Concluídas

### Comando "se atualiza" (auto-atualização) — 2026-12-13
Implementado: `dev_self_update` + `atualizar-jarvis.ps1`/`reiniciar-jarvis.ps1`.
Cobre novidade do GitHub e mudança local na pasta, testa antes, gera a versão
nova quando instalado, só reinicia com o sim por voz e anuncia os comandos
aprendidos ao reabrir. Pendente só o teste no PC (item 2 de "A fazer").

### Comando "chamar a Muse" — 2026-12-13
Implementado: `dev_call_claude` abre a página da Muse, foca o navegador e
digita/envia a mensagem ditada. O login continua sendo do Rosielson, uma vez
na janela do site. Pendente só o teste no PC (item 2 de "A fazer").

### Fluxo "aprende isso" (comando novo) — 2026-12-13
Implementado: comando inexistente é dito com clareza (sem inventar ação),
oferece comandos parecidos, registra em `pedidos-nao-atendidos.txt` e, com a
confirmação, salva a especificação em `pedidos-de-comando/` e manda o pedido
à Muse pelo chat. Quem implementa é a Muse/Claude Code pelo GitHub; o
Jarvis recebe pelo "se atualiza". Pendente só o teste no PC (item 2).

### Editor de vídeo local + "manda pra Muse melhorar" — 2026-12-13
Implementado: edição básica no PC com ffmpeg/Whisper (`dev_edit_video`,
`dev_video_remove_pauses`, `dev_video_cut`, `dev_video_join`,
`dev_video_subtitles`, `dev_video_improve_audio`, `dev_video_preview`) e o
caminho pesado opcional pela Muse (`dev_video_send_claude`/`dev_video_status`).
Limites documentados: legenda em CPU leva minutos; primeira vez baixa o modelo;
áudio local inferior ao estúdio. Pendente só o teste no PC (item 2).

### TOP 5 da revisão de ideias — 2026-12-13
Implementado: visão de tela "lê o que tá na tela" (`read_screen`, só sob pedido,
janela sensível pede clique), ditado em qualquer janela (`dev_type_here`/
`dev_dictate_here`, conversa pede confirmação, nunca envia), "o que mudou no
projeto?"/"roda os testes"/"lê o erro" (`dev_project_changes`/`dev_run_tests`/
`dev_read_last_error`), lembretes por voz (`set_reminder` e afins) e palavra de
ativação com modo não perturbe (`set_do_not_disturb`/`set_wake_word`, indicador
visual na janela). Pendente só o teste no PC (item 2).
