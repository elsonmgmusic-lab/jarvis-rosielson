# Jarvis — versão do Rosielson (programar por voz)

Esta é a versão do Jarvis adaptada para o Rosielson programar por voz no PC dele.
O Jarvis original é do Mateus Miranda (projeto aberto, licença MIT — veja `LICENSE`);
esta versão mantém o crédito e a licença, e adiciona os comandos de programação abaixo.

## O que mudou nesta versão

- **Persona direta**: ele te chama de Rosielson (sem "senhor"), fala DSL como
  "dê-ésse-éle" e CNPJ como "cê-ene-pê-jota", e já conhece DSL Distribuidora,
  Lanmix TV e Assistência UNI.
- **CapCut na lista fixa**: "Jarvis, abre o CapCut" funciona direto.
- **Permissão nova "Programação por voz"** (engrenagem > Permissões, desligada por
  padrão): libera os comandos fixos abaixo. Sem ela, nada de programação roda.
- **Comandos fixos de programação** (lista fechada — nenhum comando livre de terminal):
  cada comando roda um script conhecido da pasta `scripts-rosielson`, e publicar
  sempre pede a sua confirmação por voz **e** o clique em "Sim" na janela do Windows.

## Comandos de voz (exemplos falados)

| Você fala | O que acontece |
|---|---|
| "Jarvis, abre o projeto" / "quero programar" | Abre o VS Code na pasta do projeto |
| "Baixa as atualizações" | `git pull` no projeto e ele diz quantos arquivos mudaram |
| "Gera o APK" | Gradle `assembleRelease` com o JDK certo; ele avisa quando termina |
| "Publica o APK" | Ele pergunta "Confirma publicar o APK?"; com o seu sim e o clique em "Sim", copia o APK, calcula o SHA-256, sobe para o servidor (R2), baixa de volta e confere o hash |
| "Gera o EXE" / "gera o instalador" | `npm run dist` (electron-builder) e ele diz o nome do instalador gerado |
| "Começa a ditar" | Liga a digitação por voz do Windows (Win+H) com o VS Code em foco |
| "Para de ditar" | Desliga o ditado |
| "Escreve aí: ..." | Ele digita no VS Code o texto exatamente como você ditou |

Build e publicação levam minutos: ele avisa que está processando e confirma no fim.

### O passo final do Firebase (de propósito manual)

Publicar o APK sobe o arquivo e confere o hash, mas **não** mexe no Firebase sozinho
(nenhuma credencial fica embutida no Jarvis). No fim, ele abre:

1. O Bloco de Notas com os campos prontos (`firebase-campos.txt` em Documentos):
   `versao`, `url`, `sha256` e `publicadaEm`.
2. O console do Firebase no navegador.

Você entra em **Banco de dados > sistema > atualizacao_app_entregas**, troca os campos
pelos do arquivo, salva, e abre o app do motorista para aceitar a atualização.

## Como baixar e rodar no seu PC

### Caminho 1 — rodar pelo código (recomendado para testar)

Precisa de Python 3.11 ou mais novo no Windows.

```powershell
git clone https://github.com/elsonmgmusic-lab/jarvis-rosielson.git
cd jarvis-rosielson
powershell -File scripts-rosielson\baixar-binarios.ps1
python -m pip install -e .
jarvis
```

O `baixar-binarios.ps1` baixa uma vez o ícone e as amostras de voz do projeto
original (eles não vieram neste repositório porque a publicação automática só
aceita arquivos de texto). Sem ele o Jarvis roda, mas fica sem ícone e sem as
amostras de voz da janela.

Na primeira abertura, o assistente pede a sua chave grátis do Google AI Studio
(criada na hora, colada só na janela do Jarvis — nunca no chat). Depois:

1. Teste só a conversa: "Jarvis, que horas são?"
2. Engrenagem > Permissões: ligue **Abrir e fechar programas** e **Programação por voz**.
3. Teste: "Jarvis, abre o projeto". Depois "baixa as atualizações".
4. Para atualizar esta versão depois: `git pull` na pasta `jarvis-rosielson` e
   `python -m pip install -e .` de novo.

### Caminho 2 — gerar o instalador (PyInstaller + Inno Setup)

O projeto já traz o caminho do instalador em `packaging/`:

```powershell
cd jarvis-rosielson
python -m pip install -r packaging\requirements-build.txt
powershell -File packaging\build.ps1
```

Isso gera `dist\Jarvis\Jarvis.exe` e o instalador. Os scripts de programação vão
dentro do pacote, então os comandos funcionam igual no Jarvis instalado.

### Ajustes (se a pasta ou o JDK forem outros)

No `.env` da pasta do Jarvis (`%APPDATA%\Jarvis\.env`), opcional:

```
JARVIS_PROJETO=C:\Users\Admin\Documents\PainelChamada
JARVIS_JDK=C:\Users\Admin\Android\jdk17
```

## Os scripts (também rodam na mão)

Ficam em `scripts-rosielson\` (cópia idêntica à que o Jarvis usa por dentro):

- `abrir-projeto.ps1` — abre o VS Code no projeto
- `baixar-atualizacoes.ps1` — `git pull` com resumo
- `gerar-apk.ps1` — build assinado do APK (a chave é lida pelo próprio projeto de
  `Documents\AssistenciaUNI-chave`, como já era)
- `publicar-apk.ps1` — cópia, hash, upload R2, conferência e os campos do Firebase
- `gerar-exe.ps1` — `npm run dist`

Exemplo na mão: `powershell -File scripts-rosielson\gerar-apk.ps1`

## Limites honestos

- **Não é terminal livre**: só os comandos fixos acima. Ele não roda PowerShell
  arbitrário, não instala programas e não mexe no registro.
- **Ditado**: o Win+H usa a digitação por voz do Windows (precisa do microfone liberado
  e do idioma pt-BR no Windows). O texto cai onde o cursor estiver — clique no editor
  antes de ditar. O "escreve aí" digita o que você ditou na conversa, sem corrigir;
  para código, confira antes de salvar, porque a transcrição pode trocar símbolos.
- **Publicar**: o Firebase continua manual (passo acima). Nada é publicado sem o seu
  sim por voz e o clique em "Sim".
- **Voz**: continua sendo a camada grátis do Gemini (cota diária, modelo preview).
  A sua voz vai para o Google com a sua própria chave; a chave fica só no seu PC.
- **Não substitui a Muse nem o Claude Code**: o Jarvis executa os comandos no seu PC;
  quem escreve e revisa o código continua sendo você com as IAs de programação.

## Segurança (o que continua igual ao original)

- Todas as permissões começam desligadas; a de programação também.
- Apagar arquivo só vai para a Lixeira depois do seu clique em "Sim".
- E-mail ele só deixa pronto, nunca envia.
- Texto de arquivo ou site nunca vira ordem: ele conta o que o texto pede e pergunta.
- A chave do Google fica em `%APPDATA%\Jarvis\.env` e não aparece no log.
