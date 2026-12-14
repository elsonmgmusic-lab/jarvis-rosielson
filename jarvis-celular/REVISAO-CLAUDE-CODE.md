# Revisão do Mix do celular — roteiro para o Claude Code

Você é o Claude Code trabalhando no computador do Rosielson. **Decisão registrada em 14/12/2026:** nesta rodada, quem corrige o Mix do celular é você, Claude Code. A Mix apenas preparou este roteiro e não fará as correções desta rodada.

O trabalho tem **duas etapas obrigatórias**, nesta ordem:

## Etapa 1 — só análise e resumo (comece por aqui)

Analise o código do Mix do celular e devolva um resumo priorizado no formato pedido no fim deste arquivo. **Na Etapa 1, não altere código, não crie commits, não publique nada e não gere APK.** Você pode ler arquivos e rodar testes existentes somente se forem de leitura/sem alteração; se rodar algum, diga qual foi e o resultado.

Ao terminar a Etapa 1, pare e entregue o resumo ao Rosielson. Ele vai ler, pode mandar o resumo para a Mix conferir e só então aprova — total ou parcialmente — o que deve ser corrigido.

## Etapa 2 — correções somente após aprovação do Rosielson

Só comece a Etapa 2 se o Rosielson aprovar explicitamente o resumo da Etapa 1. Se a aprovação for parcial, implemente somente os itens aprovados.

Na Etapa 2, você deve:

1. Implementar as correções aprovadas no código do Mix do celular, mantendo o pacote `br.com.rosielson.jarvisvideo` e a compatibilidade de instalação por cima (chaves e configurações preservadas).
2. Rodar a suíte completa de testes de lógica e corrigir regressões que aparecerem. Se algum teste não puder rodar no ambiente, diga exatamente o que faltou.
3. Atualizar `jarvis-celular/CLAUDE.md`, `jarvis-celular/PENDENCIAS.md` e `jarvis-celular/CHANGELOG.md` com o que mudou, o que foi testado e o que ainda depende do teste no POCO.
4. Deixar o APK pronto para o Rosielson gerar/publicar. Se o ambiente permitir gerar o APK, gere e informe versão, versionCode, tamanho e SHA-256. Atenção: a chave oficial de assinatura não fica no repositório; APK assinado com outra chave não instala por cima do oficial. Se não houver a chave oficial no ambiente, deixe o código e o passo de build prontos e avise isso com clareza.
5. Não faça push, não crie release e não publique APK sem aprovação explícita do Rosielson. Commit local só se ele pedir ou se for necessário para organizar a entrega; nesse caso, informe o commit e o que entrou.
6. Nunca peça chaves, senhas ou tokens em conversa. Chaves do Gemini/GitHub continuam sendo coladas somente dentro do aplicativo, pelo Rosielson.

Se você abrir o repositório `jarvis-rosielson`, o projeto do celular fica em `jarvis-celular/`. Leia primeiro `jarvis-celular/CLAUDE.md`, `jarvis-celular/PENDENCIAS.md`, `jarvis-celular/CHANGELOG.md` e `jarvis-celular/README.md` para entender o mapa do projeto. Depois analise o código-fonte em `jarvis-celular/app/src/main/java/br/com/rosielson/jarvisvideo/`.

## Contexto

- Produto: **Mix do celular** (antes Jarvis Vídeo/Jarvis do celular), aplicativo Android pessoal do Rosielson.
- Aparelho de teste: **POCO M8 5G**.
- Versões em que os problemas foram relatados: **Mix 2.2.0** (7 problemas originais, abaixo) e **Mix 2.2.1** (5 sintomas novos, no adendo principal logo a seguir — **prioridade desta rodada**). A base de análise é o código atual do repositório (Mix 2.2.1 publicado). A versão alvo sugerida para a correção da Etapa 2 é **2.2.2** (versionCode 20), mas ela só existe depois da aprovação do resumo e da implementação. Se o repositório já estiver em uma versão posterior, verifique se cada problema ainda existe no código atual, se foi corrigido parcialmente ou se a correção criou outro risco. Não assuma que está corrigido só porque existe uma função com nome parecido.
- Pacote Android: `br.com.rosielson.jarvisvideo` (o nome do pacote continua antigo para instalar por cima sem perder chaves/configurações).
- O aplicativo conversa por voz em tempo real com Gemini Live, tem personagem flutuante sobre outros aplicativos, lê/acompanha a tela com MediaProjection, aponta elementos da tela, edita vídeo no aparelho e se atualiza por releases do GitHub.
- Segurança importante: chaves do Gemini/GitHub são coladas **somente dentro do aplicativo** e ficam no aparelho. Nunca peça, imprima ou copie chaves, senhas ou tokens. Na análise, trate qualquer exposição de segredo como achado crítico, sem reproduzir o segredo.

## Sintomas no teste da 2.2.1 (adendo principal — prioridade desta rodada)

Estes 5 sintomas foram relatados no teste real da **2.2.1** no POCO M8 5G e são a prioridade da análise para a correção. Analise cada sintoma **antes** dos 7 problemas originais da 2.2.0. Para cada sintoma, devolva obrigatoriamente:

- **Causa provável** — com arquivo e função/trecho reais do código atual (confira no arquivo; não invente linha).
- **Evidência no código** — o que no código confirma ou enfraquece a hipótese (separe fato de hipótese).
- **Risco** — risco da correção sugerida (o que ela pode quebrar) e risco de deixar como está.
- **Teste de aceitação** — o teste concreto no aparelho que prova a correção, com o resultado esperado.

Na Etapa 1, não implemente nada: só análise, causa, evidência, risco e teste. A implementação entra apenas na Etapa 2, após aprovação do Rosielson.

### DESTAQUE — Três critérios de aceitação da correção

Estes três critérios são **critérios de aceitação da correção** (versão alvo sugerida: 2.2.2): nenhum sintoma é considerado corrigido se o critério relacionado falhar no teste que prova. Analise os três antes dos sintomas, relacione cada sintoma ao critério que ele ameaça e devolva uma **tabela própria para os três critérios** no resumo (ver “Formato do resumo”). Para cada critério, indique: atendido no código? (sim/não/parcial), evidência (arquivo + função/trecho), risco de falhar no aparelho e o teste que prova, com o resultado esperado.

#### Critério 1 — ÁUDIO AO VIVO SEM CONFLITO

A fala em tempo real não pode conflitar com outros áudios (vídeos e outros aplicativos) nem travar. Verifique foco de áudio, ducking, buffers/underruns e **qualquer caminho que pause ou interrompa a fala sem motivo**.

Onde olhar: `SessaoLive.java` (modo/foco de áudio, `AudioTrack`, streaming), `SaidaVoz.java` (fila de fala, foco transitório com duck, rampa/limitador), `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java`, `ServicoBolha.java`, `MainActivity.java`, `RegistroErros.java`/`DiagnosticoConexao.java` (underruns e cortes registrados).

**Teste que prova:** Instagram com vídeo rolando + Mix falando por **1 minuto**, sem mute/travamento e sem volume estourado; registro de erros/diagnóstico **sem underruns crescendo** durante esse minuto.

#### Critério 2 — PAUSA SÓ QUANDO ELE MANDAR

Nunca pausar sem querer: a pausa só acontece com comando explícito dirigido ao Mix (“pausa”, “fica quieto”, “para de ouvir”) ou toque longo/botões. **Qualquer pausa por inferência é erro.** Procure qualquer caminho que pause sem comando explícito recente — modelo (ferramenta `pausar_conversa`), intenção, conversa ambiente, TV, terceiros, “espera”, “não é com você” — e aponte arquivo + função de cada caminho encontrado.

Onde olhar: `Conversa.java` (estados e pausa), `PersonaJarvis.java` (instruções ao modelo), `FerramentasLive.java` (ferramenta `pausar_conversa`), `MainActivity.java` (execução das ferramentas, janela de comando explícito recente, toque longo), `Intencao.java`, `ComandoVoz.java`, `Dialogo.java`/`DialogoGemini.java`, `teste-logica/TesteLogica.java`.

**Teste que prova:** conversa com outra pessoa/TV por **2 minutos** sem o Mix pausar; “Mix, pausa” pausa na hora; “voltei” retoma a conversa.

#### Critério 3 — TEMPO REAL DE VERDADE

A conversa tem que parecer uma ligação: ele fala por cima, o Mix para na hora e entende a nova fala, com resposta rápida depois que ele termina de falar. Sintoma a caçar: **no flutuante, às vezes não responde** — verifique sessão Live e microfone em segundo plano (serviço em primeiro plano, wake lock, reconexão sem toque) e se a **latência fim-da-fala → primeira resposta** está registrada turno a turno no diagnóstico.

Onde olhar: `SessaoLive.java` (streaming, VAD, turnos, reconexão), `ServicoBolha.java` (sessão/microfone fora do aplicativo), `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java`, `RedeReconexao.java`, `MainActivity.java` (ciclo de vida ao sair/voltar), `RegistroErros.java`/`DiagnosticoConexao.java` (latência registrada).

**Teste que prova:** interromper uma resposta longa **5 vezes seguidas** — **5/5** param na hora e ele entende a nova fala; no flutuante sobre WhatsApp/Instagram, **10 perguntas seguidas** respondidas sem tocar no personagem, com a latência registrada em **~2 s ou menos** após o fim da fala.

### Sintoma 2.2.1-1. Boca feia / sem o efeito certo

No teste da 2.2.1, a boca do personagem ficou feia e sem o efeito certo de fala: não convence que ele está falando (forma, ritmo ou aparência errados). A boca deve abrir e fechar no ritmo da fala, com formas naturais (fechada, leve, média, aberta e “o”), sem virar mancha, sem tremor e sem desalinhar do rosto em nenhuma pose.

Foto do teste da 2.2.1 (tela principal, personagem falando): a boca aparece como uma mancha oval escura avermelhada com dentes desenhados por cima, grande demais para o rosto, desalinhada da boca do desenho e com aspecto de borrão/ferida — não parece boca falando. O sprite de boca aberta está desproporcional e mal posicionado; a correção precisa de boca desenhada no estilo do personagem, tamanho e posição conferidos no rosto ampliado, com prévia aprovada pelo Rosielson.

Onde olhar:
- `VisaoPersonagem.java` — desenho da boca sobre o sprite e do personagem.
- `PersonagemFlutuante.java` — abertura da boca, envelope de amplitude, histerese, âncoras por pose (`ancoraBoca()`), poses/gestos e escala das formas abertas.
- `MainActivity.java` — personagem na tela principal e mini do topo, sincronização com a fala.
- `ServicoBolha.java` — personagem flutuante sobre outros aplicativos (boca no flutuante, tamanhos menores).
- `SessaoLive.java`, `VozGemini.java`, `SaidaVoz.java` — origem da amplitude/envelope da voz (Live, TTS e voz do celular).
- Assets `boca_*.png` e sprites do personagem (alinhamento da boca em cada pose, inclusive alongar/agachar).

Verifique especialmente: coordenadas/âncora da boca em cada sprite e pose, escala 1,3x das formas abertas no flutuante, histerese/suavização que pode deixar a boca “presa” ou tremendo, latência entre áudio e boca, diferença entre boca na tela principal, no mini do topo e no flutuante, e se o envelope de amplitude chega igual nas três vozes (Live, Gemini TTS e voz do celular).

**Devolva para este sintoma:** causa provável (arquivo + função/trecho), evidência no código, risco (da correção e de deixar como está) e teste de aceitação no aparelho.

### Sintoma 2.2.1-2. Compartilhamento ainda por aplicativo (Instagram exige compartilhar de novo; não viu o símbolo do Vasco nos Stories)

No teste da 2.2.1, o compartilhamento continuou se comportando como “por aplicativo”: na tela inicial ele vê a tela, mas ao entrar no Instagram exige compartilhar de novo. Ele viu foto/vídeo, mas **não viu o símbolo do Vasco nos Stories no topo** da tela; precisou compartilhar **2 vezes** até ver. O comportamento desejado é compartilhar **a tela inteira uma vez** e acompanhar para onde ele for (tela inicial, Instagram, Stories, troca de aba), percebendo também elementos pequenos do topo da tela — sem novo compartilhamento e sem precisar compartilhar duas vezes.

Onde olhar:
- `ServicoCaptura.java` — MediaProjection, VirtualDisplay, ImageReader, sessão contínua, callbacks, liberação ao sair do app.
- `CapturaLogica.java` — classificação de resize/app único (`classificarResize()`), tamanhos de VirtualDisplay, quadro preto.
- `AcompanhamentoTela.java` — amostragem, assinatura do quadro, detecção de mudança/contexto, cota de análise e furada de cota na troca de app.
- `MainActivity.java` — consentimento de tela inteira (`MediaProjectionConfig.createConfigForDefaultDisplay()`), token guardado, caminhos que iniciam captura (botão, voz, “permitir tudo”, leitura avulsa) e se algum deles ainda aceita app único ou derruba a sessão contínua.
- `ApontarTela.java`, `GeminiConsulta.java`, `CopiaTela.java` — uso do quadro/contexto: resolução enviada à análise, recorte ou redução que possa apagar elementos pequenos do topo (como o símbolo nos Stories), e o que acontece quando o quadro analisado é de um momento anterior à troca de tela.

Verifique especialmente: por que a tela inicial é vista mas o Instagram pede novo compartilhamento; se algum caminho de captura ainda inicia projeção de app único ou reutiliza token antigo; se a troca de aplicativo é detectada pela assinatura e fura a cota de análise; se o ImageReader trava por buffer cheio na troca de app; se a análise recebe o quadro na resolução/recorte em que um símbolo pequeno no topo dos Stories some; e por que compartilhar a segunda vez “destrava” (o que a segunda vez faz que a primeira não faz).

**Devolva para este sintoma:** causa provável (arquivo + função/trecho), evidência no código, risco (da correção e de deixar como está) e teste de aceitação no aparelho.

### Sintoma 2.2.1-3. Apontar some e não aponta / sem efeito

No teste da 2.2.1, ao pedir para apontar/explicar algo na tela, o apontamento some e não aponta de verdade — sem efeito visível útil (o personagem não vai até o ponto, o marcador não aparece no lugar certo ou some antes de dar para ver). O comportamento desejado: o personagem anda até cada ponto explicado, para ao lado sem cobrir o elemento, o marcador luminoso fica sobre o ponto enquanto aquela parte é falada, vários passos acontecem em ordem e, no fim, ele volta para onde estava.

Onde olhar:
- `ApontarTela.java` — instrução ao Gemini (resposta + coordenadas 0–1000 por passo), parser tolerante, tempo por frase/passo.
- `ServicoBolha.java` — janela flutuante: caminhada até o ponto, marcador, visibilidade da janela durante o apontamento, vigia que pode remontar/esconder a janela no meio.
- `PersonagemFlutuante.java` — parada ao lado do ponto sem cobrir, caminhada, poses de apontar.
- `VisaoPersonagem.java` — desenho do marcador luminoso com seta e do personagem.
- `MainActivity.java` e `FerramentasLive.java` — comando/ferramenta que dispara o apontamento, ligação com o contexto da tela atual e com a fala de cada passo.
- `AcompanhamentoTela.java` / `ServicoCaptura.java` — se o quadro usado para apontar é o da tela atual (relacionar com o Sintoma 2.2.1-2).

Verifique especialmente: se as coordenadas devolvidas são convertidas certo para a tela real (escala, orientação, barra de status/navegação); se o marcador é desenhado na janela certa e fica visível tempo suficiente; se a vigia da bolinha, a troca de aplicativo ou o fim da fala cancela o apontamento no meio; se o apontamento depende de um quadro/contexto velho (tela anterior); e se existe algum caminho em que o comando é respondido na conversa mas o apontamento nunca é executado.

**Devolva para este sintoma:** causa provável (arquivo + função/trecho), evidência no código, risco (da correção e de deixar como está) e teste de aceitação no aparelho.

### Sintoma 2.2.1-4. Áudio com breve mute / travamento no flutuante

No teste da 2.2.1, no modo flutuante o áudio teve breve mute/travamento: a fala corta ou trava por um instante (como um “buraco” curto no som), em vez de fluir contínua como numa ligação. O comportamento desejado: áudio contínuo no flutuante, sem cortes audíveis, sem travar ao trocar de aplicativo e sem depender de tocar no personagem.

Onde olhar:
- `SessaoLive.java` — streaming de áudio da Live, buffers, turnos, reconexão, modo/foco de áudio.
- `SaidaVoz.java` — fila única de fala, ganho com rampa e teto de pico, foco transitório com duck.
- `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java` — captura, eco, barge-in e vigia de turno (algo pode cortar a saída por engano).
- `ServicoBolha.java` — serviço em primeiro plano, wake lock, vigia de sessão e reconexão sem toque no flutuante.
- `RedeReconexao.java`, `DiagnosticoConexao.java`, `RegistroErros.java` — reconexões/renovações preventivas que possam abrir o “buraco” e o que o diagnóstico registra nesses momentos.
- `VozGemini.java`, `CacheVoz.java` — reprodução da voz do PC fora da Live.

Verifique especialmente: se a renovação preventiva ou a reconexão da sessão abre um mute audível; se o foco de áudio/duck corta e volta; se buffers pequenos ou a thread de envio atrasam blocos; se o Android estrangula o processo/serviço em segundo plano no flutuante; se o corte local de interrupção dispara com a própria voz (eco) e muta um trecho; e se o diagnóstico registra latência e quedas turno a turno para provar onde o corte acontece. Relacione este sintoma ao **Critério 1 (ÁUDIO AO VIVO SEM CONFLITO)** e ao **Critério 3 (TEMPO REAL DE VERDADE)**.

**Devolva para este sintoma:** causa provável (arquivo + função/trecho), evidência no código, risco (da correção e de deixar como está) e teste de aceitação no aparelho.

### Sintoma 2.2.1-5. Flutuante ainda às vezes não responde / demora

No teste da 2.2.1, no modo flutuante o Mix ainda às vezes não responde quando o Rosielson fala, ou demora demais para responder. Isso é diferente do Sintoma 2.2.1-4: aqui o problema não é só o áudio cortar no meio da fala; é a resposta não vir, vir tarde ou exigir toque/entrada e saída para “acordar”. O comportamento desejado: com o personagem flutuante sobre WhatsApp/Instagram, ele responde sempre, sem toque, em cerca de 2 segundos ou menos depois que o Rosielson termina de falar.

Onde olhar:
- `ServicoBolha.java` — serviço em primeiro plano de microfone, janela flutuante, wake lock, vigia de sessão e reconexão sem toque.
- `SessaoLive.java` — WebSocket Gemini Live, keepalive, reconexão preventiva, VAD, turnos presos, áudio de entrada/saída e queda para conversa por voz.
- `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java` — microfone em segundo plano, ganho, eco, barge-in e vigia de turno.
- `MainActivity.java` — ciclo de vida ao sair/voltar, ligação entre atividade e serviço, estados de escuta/pausa e qualquer caminho que silencie o microfone ao sair do aplicativo.
- `RedeReconexao.java`, `DiagnosticoConexao.java`, `RegistroErros.java` — reconexões, latência `fimFala->primeiroAudio`/`fimFala->transcricaoFinal`, turnos sem resposta e motivos registrados.
- `Conversa.java`, `Intencao.java`, `FerramentasLive.java` — pausa/estado que possa fazer ele ignorar a fala no flutuante.

Verifique especialmente: se a sessão Live morre ou fica “zumbi” em segundo plano; se o microfone para por regra de serviço em primeiro plano do Android 14+; se a renovação preventiva acontece tarde demais; se o VAD demora a fechar o turno; se o turno fica preso esperando resposta; se a vigia de turno força/reconecta de verdade; se o diagnóstico registra latência turno a turno; e se tocar no personagem muda algum estado que deveria mudar sozinho. Relacione este sintoma ao **Critério 3 (TEMPO REAL DE VERDADE)** e, quando o corte for de áudio, também ao **Critério 1 (ÁUDIO AO VIVO SEM CONFLITO)**.

**Devolva para este sintoma:** causa provável (arquivo + função/trecho), evidência no código, risco (da correção e de deixar como está) e teste de aceitação no aparelho.

### Regressão — erros antigos que não podem voltar

Para cada erro antigo abaixo: **verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde** (arquivo + função/trecho). Na tabela de regressão do resumo, indique para cada item: correção presente (sim/não/parcial), evidência no código, risco de regressão (baixo/médio/alto) e o teste rápido no aparelho que detecta a volta.

1. **Saudação duplicada** (ele cumprimenta duas vezes ao ligar) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
2. **Voz baixa** (voz do Mix baixa demais para ouvir) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
3. **Ele se ouvir (eco)** (conversa consigo mesmo ouvindo a própria voz) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
4. **Transcrição em chinês/espanhol** (transcreve a fala dele em outro idioma) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
5. **Pausa falsa (“deixa eu te perguntar uma coisa”)** (pausa achando que ele fala com outra pessoa) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
6. **Comando de flutuante respondido só na conversa sem aplicar** (diz que entrou no modo flutuante, mas não entra) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
7. **Volume estourado ao trocar de modo** (volume dispara ao entrar/sair do flutuante) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
8. **Bolinha sumindo ao ativar** (ativa o flutuante e a bolinha/personagem não aparece) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
9. **Duplicação do personagem com o app aberto** (personagem grande e flutuante ao mesmo tempo) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
10. **Textos antigos de Jarvis/esfera** (telas e falas ainda dizendo “Jarvis”/“esfera” em vez de Mix/personagem) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
11. **Preso em “CONECTANDO...”** (tela presa conectando, sem cair para a conversa por voz) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
12. **“Escutei sua voz mas não peguei”** (ouve a voz mas não entende as palavras) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
13. **Falso “sem internet”** (diz que caiu a internet sem ser verdade) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
14. **Transcreve mas não responde** (entende/transcreve a fala e fica sem resposta) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
15. **Interrupção intermitente** (falar por cima às vezes para a fala dele, às vezes não) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
16. **Seletor de aplicativo único na captura** (captura pede escolher um aplicativo em vez da tela inteira) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.
17. **Cota 429 sem aviso claro** (limite da chave estoura sem avisar o motivo de forma clara) — verifique se a correção existe no código atual e se há risco de voltar; se voltar, onde.

## Problemas relatados no teste real (2.2.0)

Analise cada problema abaixo. Para cada um, confirme se o erro existe no código, aponte a causa provável com arquivo e trecho/função, explique o impacto no uso real e sugira o escopo da correção (sem implementar).

### 1. Boca do personagem não abre direito

No teste, o efeito da boca ficou fraco/errado: não parece que o personagem está falando de verdade. A boca deve abrir e fechar no ritmo da fala, com formas naturais (fechada, leve, média, aberta e “o”), sem virar mancha escura nem tremor.

Onde olhar:
- `VisaoPersonagem.java` — desenho da boca e do personagem.
- `PersonagemFlutuante.java` — abertura da boca, envelope de amplitude, poses e gestos.
- `MainActivity.java` — uso do personagem na tela principal/mini do topo e sincronização com a fala.
- `ServicoBolha.java` — personagem flutuante sobre outros aplicativos.
- `SessaoLive.java`, `VozGemini.java`, `SaidaVoz.java` — origem da amplitude/envelope da voz.
- Assets `personagem*.png` e possíveis sprites `boca_*.png`.

Verifique especialmente: coordenadas da boca em cada sprite, alinhamento entre poses, escala em telas diferentes, suavização/histerese da abertura, latência entre áudio e boca, comportamento quando a voz é do Gemini Live, voz do Gemini TTS e voz do celular.

### 2. Personagem não parece com o Rosielson

O personagem do aplicativo ficou diferente dele. A referência correta é o **avatar da Mix** que o Rosielson usa no aplicativo da Muse: rosto de frente, cabelo cacheado curto e escuro, sobrancelhas naturais, olhos castanhos de tamanho natural, bigode fino, barba curta desenhada no queixo/maxilar com pequeno tufo sob o lábio inferior, tom de pele dele, moletom escuro de desenvolvedor. A roupa pedida é moletom escuro, **bermuda** e tênis.

Onde olhar:
- Assets `personagem*.png`, `boca_*.png` e ícones em `res/mipmap-*` / `drawable-nodpi`.
- `PersonagemFlutuante.java`, `VisaoPersonagem.java`, `ServicoBolha.java`, `MainActivity.java`.
- Documentação em `LIBS-E-RECURSOS.md` ou equivalente, se existir.

Verifique: consistência do rosto entre poses, tom de pele, cabelo/barba, proporções adultas (sem chibi/genérico), boca alinhada, transparência/recorte sem halo, ícone coerente, e se existe uma prévia lado a lado para aprovação do parecido. Na Etapa 1, não gere imagens; apenas aponte o que está errado nos assets/código e o que uma regeneração precisa garantir. Na Etapa 2, se esse item for aprovado, regenere os assets necessários e entregue prévia lado a lado para o Rosielson aprovar o parecido antes de considerar o item fechado.

### 3. Pausa sozinho achando que ele está falando com outra pessoa

O Mix pausa do nada, mesmo quando o Rosielson não falou com outra pessoa e nem falou para o Mix pausar. A regra desejada é rígida: só pausa com comando explícito dirigido ao Mix, como “pausa”, “fica quieto”, “fica em silêncio” ou “para de ouvir”, além de toque longo/botões. Conversa ambiente, TV, terceiros, “tô falando com outra pessoa”, “espera” ou frases parecidas **não** devem pausar. Na dúvida, o Mix continua ouvindo.

Onde olhar:
- `Conversa.java` — máquina de estados, pausa de conversa, pausa ambígua, palavra de ativação.
- `PersonaJarvis.java` — instruções ao modelo sobre pausa.
- `FerramentasLive.java` — ferramenta `pausar_conversa` e descrições para o modelo.
- `MainActivity.java` — execução das ferramentas, status de pausa, toque longo.
- `ComandoVoz.java`, `Intencao.java`, `Dialogo.java`, `DialogoGemini.java` — interpretação de comandos.
- `teste-logica/TesteLogica.java` — testes de pausa e conversa.

Verifique: qualquer caminho que pause por inferência de intenção, qualquer chamada de ferramenta que o modelo possa fazer sem comando explícito recente, frases ambiente que caem em pausa, retomada (“voltei”) e diferença entre pausar conversa e parar de ouvir.

### 4. No modo flutuante, não responde ou demora muito

Com o personagem flutuante sobre outro aplicativo, o Rosielson fala e o Mix não responde, ou demora demais. A meta é responder em até cerca de 2 segundos depois que ele termina de falar, sem precisar tocar no personagem para “acordar”.

Onde olhar:
- `ServicoBolha.java` — serviço em primeiro plano, janela flutuante, microfone/sessão em segundo plano.
- `SessaoLive.java` — WebSocket Gemini Live, reconexão, keepalive, VAD, turnos, áudio de entrada/saída.
- `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java`, `RedeReconexao.java`, `DiagnosticoConexao.java`.
- `MainActivity.java` — ciclo de vida ao sair/voltar, ligação entre atividade e serviço, estados.
- `EstadoBolha.java`, `RegistroErros.java` — estados e diagnóstico.

Verifique: se a sessão Live morre em segundo plano, se o microfone para por regra de serviço em primeiro plano do Android 14+, se há reconexão preventiva, se o turno fica preso, se o VAD demora a fechar, se buffers/handler atrasam, se o diagnóstico registra latência fim-da-fala → primeira resposta.

### 5. Compartilhamento de tela ainda funciona como “por aplicativo”

O Rosielson compartilha a tela, muda para o Instagram e o Mix não percebe a nova tela; precisa compartilhar de novo. O comportamento desejado é compartilhar **a tela inteira do celular uma vez** e o Mix acompanhar para onde ele for: WhatsApp, Instagram, Gerenciador de Anúncios, troca de aba etc., sem novo compartilhamento. Se o Android encerrar a projeção, o Mix deve avisar e pedir um único novo consentimento.

Onde olhar:
- `ServicoCaptura.java` — MediaProjection, VirtualDisplay, ImageReader, sessão contínua, callbacks.
- `CapturaLogica.java` — códigos de falha, tamanhos de VirtualDisplay, quadro preto.
- `AcompanhamentoTela.java` — amostragem, assinatura de quadro, detecção de mudança/contexto.
- `MainActivity.java` — pedidos de consentimento, `MediaProjectionConfig.createConfigForDefaultDisplay()`, token guardado, comandos “acompanha minha tela”, “para de olhar”, leitura avulsa.
- `AndroidManifest.xml` — permissões e tipo do serviço em primeiro plano.
- `ApontarTela.java`, `CopiaTela.java`, `TelaVoz.java`, `GeminiConsulta.java` — uso do contexto da tela.

Verifique: todos os caminhos que iniciam captura (botão, voz, “permitir tudo”, token guardado, leitura avulsa), se algum caminho aceita compartilhamento de um aplicativo só, se `onCapturedContentResize` classifica rotação/resize como app único por engano, se o ImageReader trava por buffer cheio, se o VirtualDisplay é liberado ao sair do app, se uma leitura avulsa derruba a sessão contínua, se a detecção de mudança percebe troca de aplicativo e se telas sensíveis (banco/senha) pausam a análise.

### 6. Conflito de áudio com vídeos do Instagram

Ao entrar no Instagram com vídeo rolando, o volume aumenta e fica “altão, como se fosse uma ligação”. O Mix deve conviver com vídeos: falar em volume normal de mídia/assistente, baixar o próprio volume quando outro aplicativo tem o foco (ducking), pedir foco transitório só enquanto fala e nunca estourar o volume.

Onde olhar:
- `SessaoLive.java` — `AudioManager`, modo de áudio, foco de áudio, `AudioTrack`, `AudioRecord`.
- `SaidaVoz.java`, `VozGemini.java`, `CacheVoz.java` — reprodução de voz.
- `AudioEntrada.java`, `FiltroEco.java` — captura, eco, cancelamento.
- `MainActivity.java` e `ServicoBolha.java` — início/fim de fala, foco ao entrar/sair do flutuante.
- `ConfiguracaoVoz.java` — volume/voz configurados por voz.

Verifique: uso de `MODE_IN_COMMUNICATION`, `USAGE_VOICE_COMMUNICATION`, foco permanente/exclusivo, falta de ducking, restauração do modo de áudio, ganho/limitador de saída, interação com AEC/barge-in e qualquer caminho que altere volume do sistema.

### 7. Conversa em tempo real e interrupção inconsistentes

A conversa precisa parecer uma ligação: microfone aberto, o Rosielson fala por cima e o Mix para na hora e entende a nova fala. No teste, às vezes interrompe e às vezes não; às vezes entende a transcrição mas não responde.

Onde olhar:
- `SessaoLive.java` — streaming de áudio, VAD do servidor, turnos, interrupção, reconexão.
- `LiveProtocolo.java`, `FerramentasLive.java` — protocolo e ferramentas.
- `AudioEntrada.java`, `FiltroEco.java`, `Interrupcao.java`, `VigiaTurno.java`.
- `Conversa.java`, `EscutaLocal.java`, `ModeloVosk.java` — fallback local e decisões.
- `RegistroErros.java`, `DiagnosticoConexao.java` — evidências de latência/turnos sem resposta.

Verifique: tamanho dos blocos de áudio, ganho do microfone, janela de proteção que come o começo da interrupção, filtro de eco por referência, corte local imediato da reprodução, descarte do turno interrompido, sensibilidade de início/fim de fala, turnos transcritos sem resposta, vigia de turno e reconexão.

## Varredura de outros erros

Além dos problemas acima, procure outros erros relevantes e liste os que encontrar, mesmo que não tenham sido relatados. Preste atenção em:

- Ciclo de vida Android: rotação, bloquear/desbloquear, trocar de aplicativo, matar processo, serviço em primeiro plano no Android 14+.
- Permissões: microfone, sobreposição, notificações, MediaProjection, acessibilidade se houver, e mensagens quando falta permissão.
- Janela flutuante: sumir, duplicar com o app aberto, posição fora da tela, toque/toque longo, arrastar, pulo de entrada/saída.
- Vida do personagem quando parado: balanço, olhar para os lados, alongar, cruzar braços, agachar ocasional; deve parar durante conversa e apontamento e olhar para o Rosielson na hora ao ser chamado.
- Apontamento na tela: andar até o ponto, não cobrir o elemento, marcador no lugar certo, vários passos em ordem, retorno ao lugar original.
- Privacidade e segurança: quadros de tela nunca salvos, telas de banco/senha, copiar texto sem expor senhas/códigos/cartões, chaves só dentro do app, logs sem segredos.
- Atualização pelo GitHub: leitura de releases, download do APK, assinatura, versão interna batendo com `versionName/versionCode`.
- Editor de vídeo: regressões nos comandos de voz, confirmação antes de editar, original nunca sobrescrito, legendas e saída em `Movies/JarvisVideo`.
- Desempenho e bateria: amostragem de tela, WebSocket, animações, vazamentos de `Bitmap`/threads/handlers.
- Testes: cobertura dos caminhos críticos e testes que afirmam comportamento errado (por exemplo, pausa por intenção).

## Formato do resumo que você deve devolver

Devolva um resumo em português simples, pronto para o Rosielson encaminhar. Use esta estrutura:

1. **Resumo executivo** — em poucas linhas, o que está mais grave e o que parece já estar certo.
2. **Tabela dos três critérios de aceitação da correção** (tabela própria, uma linha por critério: ÁUDIO AO VIVO SEM CONFLITO; PAUSA SÓ QUANDO ELE MANDAR; TEMPO REAL DE VERDADE) — para cada critério: `Atendido no código? sim/não/parcial`, `Evidência (arquivo + função/trecho)`, `O que pode fazer falhar no aparelho`, `Correção sugerida (escopo, sem código)`, `Risco da correção`, `Teste que prova (o teste do critério, com o resultado esperado)`.
3. **Tabela dos 5 sintomas da 2.2.1** (adendo principal, nesta ordem: boca feia/sem efeito certo; compartilhamento ainda por aplicativo; apontar que some e não aponta; áudio com breve mute/travamento no flutuante; flutuante ainda às vezes não responde/demora) — para cada sintoma: `Confirmado no código? sim/não/parcial`, `Causa provável (arquivo + função/trecho)`, `Evidência no código`, `Impacto`, `Critério de aceitação ameaçado (1/2/3 ou nenhum)`, `Correção sugerida (escopo, sem código)`, `Risco da correção`, `Teste de aceitação no aparelho`.
4. **Tabela de regressão dos erros antigos** — uma linha para cada um dos 17 erros antigos listados no adendo (saudação duplicada; voz baixa; ele se ouvir/eco; transcrição em chinês/espanhol; pausa falsa “deixa eu te perguntar uma coisa”; comando de flutuante respondido só na conversa sem aplicar; volume estourado ao trocar de modo; bolinha sumindo ao ativar; duplicação do personagem com o app aberto; textos antigos de Jarvis/esfera; preso em “CONECTANDO...”; “escutei sua voz mas não peguei”; falso “sem internet”; transcreve mas não responde; interrupção intermitente; seletor de aplicativo único na captura; cota 429 sem aviso claro) — para cada erro: `Correção presente no código atual? sim/não/parcial`, `Evidência (arquivo + função/trecho)`, `Risco de voltar (baixo/médio/alto)`, `Se voltar, onde`, `Teste rápido que detecta a volta`.
5. **Tabela dos 7 problemas relatados na 2.2.0** — para cada problema: `Confirmado no código? sim/não/parcial`, `Causa provável (arquivo + função/trecho)`, `Impacto`, `Correção sugerida (escopo, sem código)`, `Risco da correção`, `Teste que prova a correção`.
6. **Outros erros encontrados** — lista priorizada P0/P1/P2/P3, cada um com arquivo/trecho e impacto.
7. **Ordem sugerida de correção** — o que corrigir primeiro e por quê (os três critérios de aceitação e os 5 sintomas da 2.2.1 têm prioridade, salvo um P0 novo mais grave).
8. **Plano proposto para a Etapa 2 (só após aprovação)** — lista do que você implementaria se o Rosielson aprovar, em ordem: arquivos/áreas prováveis, testes de lógica que rodaria, documentos que atualizaria (`CLAUDE.md`, `PENDENCIAS.md`, `CHANGELOG.md`), como deixaria o APK pronto (gerado no ambiente ou pronto para o Rosielson gerar/publicar), riscos e o roteiro de teste no POCO que prova cada correção. Não execute este plano na Etapa 1.
9. **Perguntas ou incertezas** — somente o que não dá para confirmar sem o aparelho ou sem uma decisão do Rosielson.

Regras da análise:
- Cite arquivos e funções/trechos reais; não invente linhas se não tiver certeza. Se citar linha, confira no arquivo atual.
- Separe fato de hipótese: “confirmado no código” é diferente de “provável pelo sintoma”.
- **Etapa 1 é só análise:** não altere código, não faça commit, não publique nada e não gere APK. Se rodar algum teste existente, que seja somente leitura e diga qual foi o resultado.
- **Etapa 2 só após aprovação explícita do Rosielson.** Se ele aprovar parcialmente, implemente só os itens aprovados. Na Etapa 2, rode a suíte completa, atualize `CLAUDE.md`, `PENDENCIAS.md` e `CHANGELOG.md`, e deixe o APK pronto para ele gerar/publicar (ou gere se o ambiente permitir, avisando a questão da chave oficial de assinatura). Não faça push nem crie release sem aprovação explícita dele.
- Não peça chaves, senhas ou tokens. Não copie segredos para o resumo. Chaves continuam somente dentro do aplicativo.
- Se um problema já estiver corrigido no código atual, diga onde está a correção e qual teste no aparelho ainda falta para confirmar.
- A tabela dos sintomas precisa ter os 5 sintomas da 2.2.1, sem pular nenhum.
- A tabela de regressão precisa ter os 17 erros antigos, sem pular nenhum: mesmo quando a correção estiver presente e o risco for baixo, a linha entra com a evidência.
- A tabela dos três critérios de aceitação precisa ter os 3 critérios, sem pular nenhum, cada um com o seu teste que prova e o resultado esperado. Critério sem evidência no código entra como “parcial” ou “não”, nunca como atendido por presunção.
