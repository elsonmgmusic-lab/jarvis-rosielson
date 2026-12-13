# Pendências — Jarvis do Rosielson

> Lista viva do que falta fazer ou testar neste projeto. Ao concluir um item,
> mova-o para **Concluídas** com a data. Ao surgir algo novo, registre em
> **A fazer**. Este arquivo anda junto com o mapa (`CLAUDE.md`) e o
> `CHANGELOG.md`: mudou o projeto, atualize os três.

## A fazer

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

### 2. Comando "chamar a Muse" (abrir o site da Muse e ditar)
- **O que falta:** implementar o comando de voz que abre o site da Muse no
  PC e permite ditar a mensagem para ela (a Muse lê resumos em voz alta via
  Jarvis; código não é lido).
- **Por que está pendente:** foi combinado em conversa, mas ainda não foi
  construído. Hoje o Jarvis dita no VS Code; falar com a Muse pelo site
  ainda é manual.
- **Como concluir:** novo comando fixo seguindo o padrão da seção 6 do
  `CLAUDE.md` (script/ferramenta fixa, permissão, frase na persona, teste),
  sem terminal livre e sem o Jarvis ver a senha do login (o login é feito
  pelo Rosielson na janela do site).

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

_Nada registrado ainda. Itens concluídos entram aqui com a data._
