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
| "Se atualiza" | Ele se atualiza sozinho (veja abaixo) |
| "Chama a Muse" | Abre a página da Muse no navegador, pronta pra você falar |
| "Manda pra Muse que ..." | Ele escreve a mensagem no chat da Muse e envia |
| "Aprende isso" | Pede um comando novo (veja abaixo) |
| "Edita esse vídeo" | Manda o vídeo pra Muse editar (veja abaixo) |
| "E o vídeo?" | Ele confere se o vídeo editado já voltou |

Build e publicação levam minutos: ele avisa que está processando e confirma no fim.

### "Jarvis, se atualiza" — ele se atualiza sozinho

Falando **"Jarvis, se atualiza"**, ele verifica os dois caminhos de novidade:

1. **GitHub**: baixa as mudanças que a Muse publicou (`git pull` na pasta dele).
2. **Pasta local**: arquivos alterados pelo VS Code/Claude Code desde a última
   atualização.

Havendo novidade em qualquer um dos dois, ele testa o código novo, gera a versão
nova (quando roda pelo instalador) e pergunta: "Posso fechar e abrir já atualizado?".
Com o seu sim, ele fecha e reabre sozinho na versão nova — sem abrir VS Code e sem
pedir nada ao Claude Code. Se não houver nada novo, ele responde "já estou
atualizado". Se qualquer etapa falhar (download, teste ou geração), ele continua na
versão atual e diz o que não deu certo: você nunca fica sem Jarvis.

Quando a atualização traz um comando novo, ao reabrir ele anuncia: "Aprendi um
comando novo: ..." e já dá pra usar.

### Comando que ele não sabe — e o "aprende isso"

Se você pedir algo que ele não sabe fazer, ele **não inventa**: diz que esse comando
ainda não existe, oferece comandos parecidos que ele sabe, anota o pedido no arquivo
`pedidos-nao-atendidos.txt` (na pasta de dados dele) e pergunta se você quer que o
comando seja criado.

Se você confirmar ("aprende isso"), ele fala "Deixa comigo, vou aprender isso",
pergunta o que o comando deve fazer, salva a especificação em `pedidos-de-comando/`
e manda o pedido pra Muse no chat. Quem cria e testa o comando é a Muse (ou o
Claude Code), pelo GitHub — o Jarvis nunca escreve código sozinho, pra não se
quebrar. Quando o comando novo é publicado, basta falar **"se atualiza"**: ele
recebe, reinicia e anuncia o que aprendeu.

### "Edita esse vídeo" — editor local, no seu PC

A edição básica roda **no seu PC, sem depender da Muse nem do Kaggle**:

1. Coloque o vídeo na pasta de entrada (Documentos, Videos-DSL, entrada).
2. Fale o que quer: "tira as pausas", "corta de 10 a 20 segundos", "junta os
   vídeos", "coloca legenda", "melhora o áudio", "gera a prévia pro WhatsApp" —
   ou "edita esse vídeo" para fazer tudo de uma vez.
3. Ele edita, coloca o resultado na pasta **prontos** (o original nunca é
   apagado) e abre o vídeo para você assistir, falando o que foi feito.

A legenda é automática e branca com a palavra amarela acompanhando a fala, do
seu padrão. Limites honestos: na primeira vez ele baixa o modelo de legenda
(demora um pouco); em vídeo longo a legenda leva minutos; o áudio local melhora
o básico, mas a voz de estúdio continua sendo da Muse.

**Melhoria pesada (opcional):** "Jarvis, manda pra Muse melhorar" envia o vídeo
para a Muse fazer voz de estúdio e imagem com IA. Ele abre a conversa, você
anexa o vídeo com um clique e a edição leva minutos na fila. Pergunte "e o
vídeo?" que ele confere e abre o resultado quando voltar.

## "Lê o que tá na tela"

Fale "Jarvis, o que tá escrito aí?" que ele tira uma foto da tela **só naquele
momento** (nunca em segundo plano), lê e resume falando: comentários, erro do
programa, resposta da Muse. Se a janela aberta for de senha ou banco, ele pede
a sua confirmação com um clique antes de olhar. A foto vai para o Google (o
mesmo lugar da voz) e não fica salva no PC.

## Ditado em qualquer janela

"Jarvis, escreve aí: ..." digita na janela que estiver aberta — Instagram,
WhatsApp, navegador, VS Code. Em janela de conversa ele primeiro fala em qual
janela vai digitar e pergunta "posso digitar?". Ele **nunca aperta enviar**:
o envio continua sendo o seu clique.

## Projeto por voz, lembretes e escuta

- "O que mudou no projeto?" — ele fala os arquivos alterados e se tem commit
  novo esperando no GitHub. "Roda os testes" — roda os testes e fala se passou;
  se falhar, "lê o erro" lê o problema para você.
- "Me lembra amanhã às 9 de postar o story" — lembrete falado na hora marcada.
  "Quais lembretes eu tenho?" lista; "cancela o lembrete do story" cancela.
  Lembrete é só aviso: ele nunca executa a ação por você.
- Ele só executa comando quando você chama **"Jarvis"** (ou logo depois de
  chamar, na mesma conversa) — a TV falando sozinha não vira comando. "Não
  perturbe" suspende os comandos; "Jarvis, volta a ouvir" reativa. A janela
  mostra o estado: "esperando você chamar" ou "não perturbe".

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
