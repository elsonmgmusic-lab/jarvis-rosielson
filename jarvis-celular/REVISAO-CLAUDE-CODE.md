# Revisão do Mix do celular — análise para o Claude Code

Você é o Claude Code trabalhando no computador do Rosielson. Sua tarefa nesta rodada é **somente analisar** o código do Mix do celular e devolver um resumo priorizado. **Não altere código, não crie commits, não publique nada e não gere APK nesta rodada.** O Rosielson vai ler seu resumo, mandar para a Mix e depois decidir o que deve ser corrigido.

Se você abrir o repositório `jarvis-rosielson`, o projeto do celular fica em `jarvis-celular/`. Leia primeiro `jarvis-celular/CLAUDE.md`, `jarvis-celular/PENDENCIAS.md`, `jarvis-celular/CHANGELOG.md` e `jarvis-celular/README.md` para entender o mapa do projeto. Depois analise o código-fonte em `jarvis-celular/app/src/main/java/br/com/rosielson/jarvisvideo/`.

## Contexto

- Produto: **Mix do celular** (antes Jarvis Vídeo/Jarvis do celular), aplicativo Android pessoal do Rosielson.
- Aparelho de teste: **POCO M8 5G**.
- Versão em que os problemas foram relatados: **Mix 2.2.0**. Se o repositório já estiver em uma versão posterior, verifique se cada problema ainda existe no código atual, se foi corrigido parcialmente ou se a correção criou outro risco. Não assuma que está corrigido só porque existe uma função com nome parecido.
- Pacote Android: `br.com.rosielson.jarvisvideo` (o nome do pacote continua antigo para instalar por cima sem perder chaves/configurações).
- O aplicativo conversa por voz em tempo real com Gemini Live, tem personagem flutuante sobre outros aplicativos, lê/acompanha a tela com MediaProjection, aponta elementos da tela, edita vídeo no aparelho e se atualiza por releases do GitHub.
- Segurança importante: chaves do Gemini/GitHub são coladas **somente dentro do aplicativo** e ficam no aparelho. Nunca peça, imprima ou copie chaves, senhas ou tokens. Na análise, trate qualquer exposição de segredo como achado crítico, sem reproduzir o segredo.

## Problemas relatados no teste real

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

Verifique: consistência do rosto entre poses, tom de pele, cabelo/barba, proporções adultas (sem chibi/genérico), boca alinhada, transparência/recorte sem halo, ícone coerente, e se existe uma prévia lado a lado para aprovação do parecido. Como esta rodada é só análise, não gere imagens; apenas aponte o que está errado nos assets/código e o que uma regeneração precisa garantir.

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
2. **Tabela dos 7 problemas relatados** — para cada problema: `Confirmado no código? sim/não/parcial`, `Causa provável (arquivo + função/trecho)`, `Impacto`, `Correção sugerida (escopo, sem código)`, `Risco da correção`, `Teste que prova a correção`.
3. **Outros erros encontrados** — lista priorizada P0/P1/P2/P3, cada um com arquivo/trecho e impacto.
4. **Ordem sugerida de correção** — o que corrigir primeiro e por quê.
5. **Perguntas ou incertezas** — somente o que não dá para confirmar sem o aparelho ou sem uma decisão do Rosielson.

Regras da análise:
- Cite arquivos e funções/trechos reais; não invente linhas se não tiver certeza. Se citar linha, confira no arquivo atual.
- Separe fato de hipótese: “confirmado no código” é diferente de “provável pelo sintoma”.
- Não altere código nesta rodada. Não faça commit. Não gere APK. Se rodar algum teste existente, que seja somente leitura e diga qual foi o resultado.
- Não peça chaves, senhas ou tokens. Não copie segredos para o resumo.
- Se um problema já estiver corrigido no código atual, diga onde está a correção e qual teste no aparelho ainda falta para confirmar.
