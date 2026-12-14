# Revisão do Mix 2.2.1 — Etapa 1 (análise)

14/12/2026 · Resumo da **Etapa 1** do roteiro [`REVISAO-CLAUDE-CODE.md`](REVISAO-CLAUDE-CODE.md), feito pelo Claude Code para o Rosielson.

> Somente análise: nenhum código foi alterado e nenhum APK foi gerado. A **Etapa 2** (correções) só começa com a aprovação explícita do Rosielson, total ou parcial.

## Resumo executivo

Nenhum dos 3 critérios de aceitação está totalmente atendido no código da 2.2.1. Quatro defeitos explicam a maior parte dos 5 sintomas. A suíte de lógica passa inteira (794 testes OK), mas ela não testa toque, áudio nem rede de verdade.

O que está mais grave:

1. **Toque no personagem pode pausar a conversa sozinho (confirmado no código).** Em `ServicoBolha.ToqueBolha`, o "toque longo" é agendado para 480 ms e nunca é cancelado quando o dedo sai. Um toque rápido pode virar pausa, e a pausa (`MainActivity.pausarLive`) desconecta a Live.
2. **A vigia de turno manda um "fim de fala" que o servidor pode recusar (provável).** `SessaoLive.lacoVigia` envia `activityEnd` com a detecção automática de fala ligada. Pela documentação da API, isso só vale com ela desligada. Pode fechar a sessão e gerar o "voltei, Rosielson".
3. **O eco da própria voz interrompe o Mix (provável).** O ganho do microfone vai até 40x e o detector de interrupção não aprende o eco quando ele passa do limiar. Resultado: a fala é cortada e até 2,5 s de áudio são descartados, o "mute breve".
4. **O foco de áudio é solto e pedido de novo a cada pausa de 0,25 s na fala (provável).** O vídeo do Instagram sobe e desce o volume. Um Reel novo que pede o foco apaga a fala que estava na fila.

Também pesam: a leitura de tela avulsa tira uma foto 5 s depois do consentimento e encerra a captura, por isso ele pede para compartilhar de novo; e a boca recebe um só nível de som por pedaço de áudio, por isso fica aberta ou estourada.

O que já parece certo: a ferramenta de pausa só vale com comando explícito recente (10 s) e a persona proíbe pausar por intenção; a cota 429 tem aviso claro; o "conectando" tem teto de 45 s; "sem internet" só é dito com rede ausente de verdade; o volume do sistema só muda por comando.

"Confirmado" quer dizer visto no código. "Provável" quer dizer que o código permite e bate com o sintoma, mas só o registro de erros do POCO prova.

## Os 3 critérios de aceitação

Os três estão parciais: a base existe, mas há caminhos no código que fazem cada um falhar no aparelho.

| Critério | Atendido no código? | Evidência (arquivo + função) | O que pode fazer falhar no aparelho | Correção sugerida (sem código) | Risco da correção | Teste que prova (resultado esperado) |
| --- | --- | --- | --- | --- | --- | --- |
| 1. Áudio ao vivo sem conflito | Parcial | `SessaoLive.lacoReproducao`: com a fila vazia por cerca de 250 ms, chama `soltarFocoFala()` e pede o foco de novo no próximo pedaço. Buffer do `AudioTrack` de cerca de 100 ms (`Math.max(minimo,4800)`). `SaidaVoz.PoliticaFoco`: perda definitiva vira PARAR (`interromperReproducao`, que faz flush); perda transitória vira SEGURAR, sem prazo máximo. O código não conta underruns (nenhuma chamada a `getUnderrunCount`). | O volume do vídeo sobe e desce várias vezes na mesma resposta. Um Reel novo pede foco e a fala some. Um atraso de rede acima de 100 ms vira engasgo. O eco dispara uma interrupção falsa e descarta até 2,5 s de fala. | Segurar o foco durante o turno inteiro e soltar só no fim do turno do servidor. Juntar cerca de 300 ms de áudio antes de começar a tocar. Na perda de foco, pausar e retomar em vez de apagar, com prazo máximo para SEGURAR. Contar underruns no registro. Corrigir o falso corte por eco (critério 3). | O buffer soma cerca de 0,3 s antes da primeira palavra. O vídeo fica baixo durante a resposta inteira, não só enquanto ele fala. | Instagram com vídeo rolando e Mix falando por 1 minuto: sem mute, sem travar, sem volume estourado. No registro, o contador de underruns não sobe durante esse minuto. |
| 2. Pausa só quando ele mandar | Parcial | A ferramenta `pausar_conversa` só vale com comando explícito nos últimos 10 s (`JANELA_COMANDO_EXPLICITO_MS`), e `PersonaJarvis` proíbe pausar por intenção: isso está certo. Mas `ServicoBolha.ToqueBolha` agenda o toque longo em 480 ms e nunca cancela, o que chega em `EstadoBolha.aoPedirPausa`, `alternarPausa` e `pausarLive`. `MainActivity.detectarPausaLive` usa `Conversa.querPausarExplicito`, que aceita "pausa" ou "fica quieto" sem o nome dentro da janela de 45 s. | Um toque rápido ou uma arrastada no personagem pausa e desliga a Live. A TV ou outra pessoa dizendo "pausa" ou "fica quieto" logo depois de uma conversa pausa o Mix. | Cancelar o toque longo quando o dedo sai ou arrasta, sem ler o evento já descartado. Exigir o nome para pausar por voz ("Mix, pausa"). Quando a ferramenta for recusada, avisar o modelo para ele não dizer "vou ficar quieto". | Quem dizia só "pausa" depois de conversar com o Mix vai precisar dizer o nome. | 2 minutos de conversa com outra pessoa ou TV, sem pausar. 20 toques rápidos e 10 arrastadas no personagem, sem pausar. Toque longo pausa. "Mix, pausa" pausa na hora e "voltei" retoma. |
| 3. Tempo real de verdade | Parcial | Duplex com corte local (`Interrupcao.Detector`) e detecção de fala do servidor. `ServicoBolha` com serviço em primeiro plano, wake lock e vigia de sessão. `VigiaTurno`: força o fim do turno em 2 s e reconecta em 5 s, e abre turno só pelo nível de som (`FALA_POR_NIVEL` 400 ms; `nivelMic > 0.10` medido depois do ganho de até 40x). `SessaoLive.lacoVigia` envia `activityEnd` com a detecção automática ligada. A latência fim da fala até o primeiro áudio já é medida. | O barulho do vídeo, amplificado, abre um turno falso. A vigia força o fim do turno, o servidor pode recusar, a sessão cai e o Mix volta dizendo "voltei". O toque que pausa (critério 2) deixa o Mix surdo até tocar de novo. | Vigia só age quando há transcrição real da fala dele, não só nível de som. Não enviar `activityEnd` com a detecção automática ligada. Medir o nível antes do ganho. Reconexão da vigia sem falar "voltei". | Um turno realmente preso demora um pouco mais para destravar. | Interromper uma resposta longa 5 vezes seguidas: 5 de 5 param na hora e ele entende a nova fala. No flutuante sobre WhatsApp e Instagram, 10 perguntas seguidas sem tocar no personagem, com latência registrada de cerca de 2 s ou menos. |

## Os 5 sintomas do teste da 2.2.1

Todos os 5 têm causa visível no código. O sintoma 5 tem uma causa confirmada (o toque); os outros têm causas prováveis que o registro de erros do POCO precisa confirmar.

| Sintoma | Confirmado no código? | Causa provável | Evidência no código | Impacto | Critério ameaçado | Correção sugerida (sem código) | Risco | Teste de aceitação (resultado esperado) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1. Boca feia / sem o efeito certo | Sim: a lógica foi conferida no código, e a foto do teste descrita no roteiro (boca grande demais, desalinhada, com aspecto de mancha) bate com a escala de 1,3x sobre a boca do corpo | A boca da Live recebe um só nível de som por pedaço de áudio, medido depois do ganho de volume. Ela satura e fica aberta ou em "O" o pedaço inteiro. A boca desenhada é ampliada 1,3x por cima da boca do corpo. | `SessaoLive.lacoReproducao` chama `aoNivelSaida(nivelPcm(amplificado))` uma vez por pedaço, antes de `trilha.write`. `nivelPcm` = RMS x 3. Volume ALTO (padrão) = 2,6x. `PersonagemFlutuante.aberturaBoca`: alvo (amp − 0,07) x 2. `escalaBoca` 1,15 e 1,30 em volta da âncora (`BOCA_X` 0,508, `BOCA_Y` 0,153). As outras vozes usam envelopes de 50 ms (`envelopePcm`, `envelopeTexto`). | A boca não acompanha as sílabas e parece mancha ou estourada. As três vozes mexem a boca de jeitos diferentes. | Nenhum (visual) | Calcular o envelope a cada 30 a 50 ms, antes do ganho, no ritmo do que está tocando de fato. Usar o mesmo envelope nas três vozes. Refazer as imagens de boca no estilo do personagem, com tamanho e posição conferidos no rosto ampliado e prévia aprovada pelo Rosielson antes de ir para o APK. | Baixo para o áudio. O alinhamento só se confere vendo no aparelho. | Frase longa no app e no flutuante: a boca abre e fecha por sílaba, fecha nas pausas, sem mancha nem salto. Gravar a tela e conferir em câmera lenta. |
| 2. Compartilhamento ainda por aplicativo; não viu o símbolo do Vasco nos Stories | Parcial | A leitura avulsa pede consentimento, tira uma foto 5 s depois e encerra a captura. Ao ir para o Instagram não há mais captura, e ele pede de novo. Com o acompanhamento ligado, a resposta usa o último quadro guardado, que pode ser da tela anterior. O próprio personagem fica no canto superior direito e aparece na captura. | `MainActivity.abrirDialogoCapturaTela` e `capturarTelaComPermissao`. `ServicoCaptura.capturarAgora` entrega primeiro `jpegDoCache()`. Posição padrão do personagem: canto superior direito, 160 dp do topo. Tamanho da captura vem das medidas do serviço (`getDisplayMetrics`). Quadro do acompanhamento reduzido a 960 px. O seletor de app único deve estar resolvido (`createConfigForDefaultDisplay`). | Ele compartilha duas vezes. O Mix descreve a tela anterior. Ícones pequenos do topo ficam cobertos ou somem na redução. | 3 | Um consentimento de tela inteira vira sessão contínua até ele mandar parar (decisão dele, ver Perguntas). Pedir quadro novo na hora em vez do guardado. Tirar o personagem do quadro ou do canto dos Stories durante a leitura. Medir a tela real. Enviar 1280 px para a análise. | Sessão contínua gasta mais bateria e mantém o aviso de gravação do Android ligado. | Consentir uma vez no app, abrir os Stories e perguntar o que tem no topo: ele cita o símbolo do Vasco sem pedir de novo. Trocar para o WhatsApp e perguntar: ele descreve o WhatsApp. |
| 3. Apontar some e não aponta | Parcial | Se a janela flutuante não está montada (app na frente por causa do consentimento), o apontamento é descartado. Os pontos esperam o próximo início de fala, que liga e desliga junto com o foco. As coordenadas podem vir de um quadro velho. O mapeamento ignora a barra de status. Um toque cancela. | `ServicoBolha.iniciarApontamento` retorna se `!bolhaMontada`. `MainActivity.analisarTelaConfirmada` guarda em `pendenteApontamento`, disparado no próximo `aoEstadoFala(true)`. `passoApontamento`: `px = ponto.x * widthPixels`, janela sem `FLAG_LAYOUT_IN_SCREEN`. `ApontarTela.duracaoFraseMs`: 1100 + 58 ms por letra, sem relação com o áudio. | O personagem não anda até o ponto, o marcador cai fora do lugar ou some antes de ele terminar de falar. | 3 | Guardar o apontamento até a janela estar visível. Disparar quando a fala daquele trecho começa de fato. Usar quadro novo. Mapear com as medidas reais da tela, contando a barra de status. Não cancelar por toque acidental. | Médio: mexe na animação e na vigia da janela flutuante. | No Instagram: "Mix, onde fica o botão de curtir?". O personagem anda até o coração, o marcador fica sobre ele até o fim da frase e o personagem volta. 5 de 5 vezes. |
| 4. Áudio com mute breve no flutuante | Parcial: vários caminhos confirmados; qual deles acontece só o registro mostra | Quatro caminhos: (a) o eco da própria voz dispara o corte local, que apaga a fila e descarta até 2,5 s; (b) o foco é solto e pedido de novo a cada 250 ms sem áudio; (c) o buffer de 100 ms não segura atraso de rede; (d) a vigia força o fim do turno ou reconecta. | `SessaoLive.lacoMic`: `detector.usuarioFalando()` com nível depois do ganho de até 40x. `Interrupcao.aprender` só aprende abaixo do limiar (0,14). Corte: `filaAudio.clear()`, `interromperReproducao()`, `JanelaDescarte` 2500 ms. Foco e buffer: ver o critério 1. | Buracos de 0,2 a 2,5 s no meio da fala. | 1 e 3 | As correções dos critérios 1 e 3. Registrar cada corte com o motivo (eco, foco, rede ou vigia). | Corte menos sensível ao eco pode atrasar a interrupção de verdade; o teste de 5 interrupções cobre isso. | O teste do critério 1, com o registro mostrando zero cortes sem motivo dele. |
| 5. Flutuante ainda às vezes não responde / demora | Sim para o toque; provável para a vigia | Um toque rápido no personagem vira toque longo, que pausa e desliga a Live. A vigia manda `activityEnd` com a detecção automática ligada; se o servidor recusar, a sessão cai e só volta pela reconexão. Barulho do vídeo amplificado abre turnos falsos. | `ServicoBolha.ToqueBolha`: `postDelayed(..., 480)` sem cancelamento no `ACTION_UP` nem no `ACTION_MOVE`, lendo um `MotionEvent` já descartado. `MainActivity.pausarLive` desconecta e marca `jarvisLigadoPeloUsuario=false`. `SessaoLive.lacoVigia` e `LiveProtocolo.montarActivityEnd`. Vigia do serviço: reconexão depois de 15 s sem conexão. | Ele precisa tocar no personagem para o Mix voltar, ou espera vários segundos e ouve "voltei". | 2 e 3 | Corrigir o toque longo (P0). Vigia sem `activityEnd` e só com transcrição real. Registrar o motivo de cada pausa e reconexão. | Baixo para o toque. Médio para a vigia. | O teste do critério 3 (10 perguntas sem tocar) e 20 toques rápidos sem pausar. |

## Regressão: os 17 erros antigos

As 17 correções antigas continuam no código. Três têm risco real de voltar: eco (3), transcreve mas não responde (14) e interrupção intermitente (15), todos ligados aos defeitos do resumo.

| # | Erro antigo | Correção presente? | Evidência no código | Risco de voltar | Onde voltaria | Teste rápido |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Saudação duplicada | Sim | `SaidaVoz.Abertura`: uma saudação por ligação. | Baixo | A vigia de turno reconecta e o Mix diz "voltei, Rosielson" a cada reconexão, o que soa parecido. | Ligar o Mix 3 vezes: uma saudação por vez. |
| 2 | Voz baixa | Sim | `SaidaVoz`: volumes BAIXO 1,0, NORMAL 1,7, ALTO 2,6 (padrão), com teto de pico 0,89. | Baixo | Depende do volume de mídia do celular; o Mix não sobe o volume do sistema sozinho. | Volume de mídia em 50%: a voz é ouvida a 1 m do celular. |
| 3 | Ele se ouvir (eco) | Sim, em partes | `FiltroEco.fatorEnvio` (0,30 enquanto o Mix fala), AEC/NS/AGC do aparelho, `Interrupcao` com referência de eco. | Médio a alto | A 2.2.1 tirou o modo de ligação; o AEC pode ficar sem referência. O ganho de até 40x amplifica o eco, e `Interrupcao.aprender` não aprende eco acima do limiar. | Mix fala 1 minuto no alto-falante, sem ninguém falar: ele não se interrompe e não responde a si mesmo. |
| 4 | Transcrição em chinês/espanhol | Sim | `IdiomaTranscricao` trata outro idioma como ruído; o setup completo pede pt-BR. | Baixo | O setup mínimo (reserva, quando o completo falha) vai sem o idioma. | 10 frases em português: todas transcritas em português. |
| 5 | Pausa falsa ("deixa eu te perguntar uma coisa") | Sim | `Conversa.querPausarExplicito` só aceita ordem clara; a ferramenta exige comando explícito nos últimos 10 s. | Médio | Toque que vira toque longo (`ServicoBolha.ToqueBolha`) e "pausa" sem o nome dentro da janela de 45 s. | Dizer "deixa eu te perguntar uma coisa" e "espera": o Mix não pausa. |
| 6 | Comando de flutuante respondido sem aplicar | Sim | `ConfiguracaoVoz.acaoBolha` e `confirmacaoBolha`; a confirmação só é falada com `EstadoBolha.janelaVisivel()` verdadeiro. | Baixo | Nenhum caminho novo encontrado. | "Mix, ativa o modo flutuante": o personagem aparece antes de ele confirmar. |
| 7 | Volume estourado ao trocar de modo | Sim | Rampa de ganho e teto de pico em `SaidaVoz`; o volume do sistema só muda por comando de voz (`MainActivity.volume`). | Baixo | Nenhum caminho novo encontrado. | Entrar e sair do flutuante 5 vezes falando: o volume não salta. |
| 8 | Bolinha sumindo ao ativar | Sim | Vigia de `ServicoBolha` a cada 1,5 s monta, remonta ou reposiciona a janela. | Baixo | O teste da 2.1.7 no POCO ainda está pendente no `PENDENCIAS.md`. | Ativar o flutuante e trocar de app 5 vezes: o personagem continua visível. |
| 9 | Personagem duplicado com o app aberto | Sim, em partes | `MainActivity.onPause` inicia o flutuante quando o Mix está ligado. | Médio (provável) | O diálogo de consentimento de tela pausa o app sem escondê-lo: o personagem grande e o flutuante aparecem juntos. | Pedir "lê a tela" com o app aberto: só um personagem na tela durante o diálogo. |
| 10 | Textos antigos de Jarvis/esfera | Sim, em partes | Nenhuma fala ou tela encontrada com "Jarvis" ou "esfera". | Baixo | A notificação ainda diz "Microfone aberto enquanto a bolinha estiver visível", mesmo no modo personagem. | Abrir a notificação no modo personagem: o texto fala do Mix, não da bolinha. |
| 11 | Preso em "CONECTANDO..." | Sim | Teto total de 45 s em `LiveProtocolo`, vigia de 50 s e queda para conversa por voz em `SessaoLive`. | Baixo | Nomes de modelo que não existem na escada (`MODELOS_LIVE`) gastam tempo a cada tentativa. | Ligar com a rede fraca: em até 45 s ele conecta ou cai para a conversa por voz. |
| 12 | "Escutei sua voz mas não peguei" | Sim | `AudioEntrada`: ganho adaptativo e fonte de voz; `EscutaLocal` trata o caso. | Baixo a médio | Comentários contraditórios sobre a fonte do microfone em `SessaoLive` (um diz VOICE\_COMMUNICATION primeiro, outro VOICE\_RECOGNITION). | Falar baixo a 1 m: a frase é entendida. |
| 13 | Falso "sem internet" | Sim | `DiagnosticoConexao.podeAfirmarSemInternet`: só com rede ausente de fato. | Baixo | Nenhum caminho novo encontrado. | Com Wi-Fi ligado e chave inválida: ele fala da chave, não da internet. |
| 14 | Transcreve mas não responde | Sim, mas com defeito | `VigiaTurno` força o fim do turno em 2 s e reconecta em 5 s. | Alto | `SessaoLive.lacoVigia` manda `activityEnd` com a detecção automática ligada, o que o servidor pode recusar. O teste de lógica só confere o texto do JSON, não se o servidor aceita. | 10 perguntas seguidas: 10 respostas, sem "voltei" no meio. |
| 15 | Interrupção intermitente | Sim, em partes | `Interrupcao.Detector` (limiar 0,14, sustentação 140 ms, pausa de 600 ms entre cortes) e detecção de fala do servidor. | Médio a alto | O nível usado vem depois do ganho, e o detector não aprende eco forte: ora corta por eco, ora não corta por ele. | Interromper 5 vezes seguidas: 5 de 5 param na hora. |
| 16 | Seletor de app único na captura | Sim | `MediaProjectionConfig.createConfigForDefaultDisplay()` no Android 14+; `CapturaLogica.classificarResize` com tolerância de 2%. | Baixo | Nenhum caminho novo encontrado. | "Lê a tela": o Android pede só a tela inteira. |
| 17 | Cota 429 sem aviso claro | Sim | `MainActivity.cairParaReserva` com mensagem clara e novas tentativas em 30, 60 e 120 s. | Baixo | Nenhum caminho novo encontrado. | Estourar a cota de uma chave: ele diz que o limite acabou e usa a reserva. |

## Os 7 problemas do teste da 2.2.0

A 2.2.1 atacou os 7, mas 6 continuam parciais: o problema mudou de forma e reapareceu nos sintomas da 2.2.1. O problema 2 depende das imagens, que não estão no repositório.

| # | Problema da 2.2.0 | Confirmado no código? | Causa provável (arquivo + função) | Impacto | Correção sugerida (sem código) | Risco | Teste que prova |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Boca do personagem não abre direito | Parcial | A 2.2.1 trocou por imagens de boca com histerese, mas o nível continua um por pedaço de áudio (`SessaoLive.lacoReproducao`, `aoNivelSaida`). Virou o sintoma 1 da 2.2.1. | Boca fora do ritmo da fala | A do sintoma 1: envelope de 30 a 50 ms, antes do ganho, igual nas três vozes. | Baixo | O do sintoma 1. |
| 2 | Personagem não parece com o Rosielson | Não dá para confirmar | As imagens `personagem*.png` e `boca_*.png` ficam fora do Git (`LIBS-E-RECURSOS.md`). A 2.2.1 refez as imagens a partir do avatar da captura. | Identidade visual | Se ele não aprovar no aparelho, refazer as imagens a partir de uma foto dele. É trabalho de arte, não de código. | Baixo | Ele olha o personagem no app e no flutuante e aprova. |
| 3 | Pausa sozinho achando que ele fala com outra pessoa | Parcial | A pausa por intenção foi removida (`Conversa.querPausarExplicito`, `PersonaJarvis`, janela de 10 s). Restam o toque que vira toque longo (`ServicoBolha.ToqueBolha`) e "pausa" sem o nome na janela de 45 s. | Mix para de ouvir sem ordem | As do critério 2. | Baixo | O do critério 2. |
| 4 | No flutuante, não responde ou demora | Parcial | Serviço em primeiro plano, wake lock e vigia de sessão estão presentes. Restam o toque que pausa, o `activityEnd` da vigia e o turno aberto só por nível de som. Virou o sintoma 5. | Conversa no flutuante falha | As do sintoma 5. | Médio | O do critério 3. |
| 5 | Compartilhamento ainda "por aplicativo" | Parcial | O seletor de app único foi resolvido (`createConfigForDefaultDisplay`). Restam a leitura avulsa que encerra a captura em 5 s (`capturarTelaComPermissao`) e o quadro guardado (`ServicoCaptura.jpegDoCache`). Virou o sintoma 2. | Pedir de novo, descrição de tela velha | As do sintoma 2. | Médio | O do sintoma 2. |
| 6 | Conflito de áudio com vídeos do Instagram | Parcial | Saída `USAGE_ASSISTANT` com abaixar o vídeo e sem modo de ligação. Restam o foco solto a cada 250 ms sem áudio, a fala apagada na perda de foco e o eco. | Volume do vídeo sobe e desce; fala cortada | As do critério 1. | Médio | O do critério 1. |
| 7 | Tempo real e interrupção inconsistentes | Parcial | Duplex com corte local e detecção de fala do servidor estão presentes. Restam o nível medido depois do ganho de 40x e o detector que não aprende eco forte (`Interrupcao.aprender`). | Ora corta por eco, ora não corta quando ele fala | As do critério 3. | Médio | O do critério 3. |

## Outros erros encontrados (P0 a P3)

Há 1 erro P0 (o toque que pausa) e 4 P1, todos já descritos acima. Os P2 e P3 são achados novos, fora dos sintomas relatados. P0 quebra o uso; P1 causa um sintoma relatado; P2 causa falha ocasional ou risco de privacidade; P3 é acabamento.

| Prioridade | Achado | Onde (arquivo + função) | Impacto | Fato ou hipótese |
| --- | --- | --- | --- | --- |
| P0 | Toque longo nunca cancelado e lendo um evento de toque já descartado | `ServicoBolha.ToqueBolha`, `ACTION_DOWN` com `postDelayed(..., 480)` | Um toque rápido pausa e desliga a Live | Fato |
| P1 | `activityEnd` enviado com a detecção automática de fala ligada | `SessaoLive.lacoVigia`, `LiveProtocolo.montarActivityEnd` | Servidor pode recusar e fechar a sessão | Hipótese forte (pela documentação da API) |
| P1 | Corte falso por eco | `SessaoLive.lacoMic` (nível depois do ganho), `Interrupcao.aprender` | Fala cortada e até 2,5 s descartados | Hipótese forte |
| P1 | Foco solto a cada 250 ms sem áudio e fala apagada na perda de foco | `SessaoLive.lacoReproducao`, `SaidaVoz.PoliticaFoco` | Conflito com o vídeo, fala cortada | Fato (o efeito no POCO é hipótese) |
| P1 | Leitura avulsa encerra em 5 s; resposta com quadro guardado | `MainActivity.capturarTelaComPermissao`, `ServicoCaptura.capturarAgora` | Compartilhar duas vezes, tela velha | Fato |
| P2 | Marcadores `entregue` e `liberado` nunca voltam ao início dentro do mesmo serviço | `ServicoCaptura` | Uma segunda captura pode ser ignorada | Hipótese, a conferir |
| P2 | Apontamento descartado sem janela e sem contar a barra de status | `ServicoBolha.iniciarApontamento`, `passoApontamento` | Marcador some ou cai fora do lugar | Fato |
| P2 | O registro de erros guarda transcrições do que ele fala | `RegistroErros` | Quando ele manda o registro para alguém, vai junto o que ele disse | Fato |
| P2 | Nomes de modelo na escada que podem não existir ("gemini-4-live", "gemini-3.8-live") | `LiveProtocolo.MODELOS_LIVE` | Cada nome inválido atrasa a conexão | Hipótese: não dá para conferir sem rede e chave |
| P2 | Sem contador de underruns, embora o teste do critério 1 dependa dele | `SessaoLive` (nenhuma chamada a `getUnderrunCount`) | O critério 1 não tem como ser provado pelo registro | Fato |
| P2 | Na 1ª tentativa a chave vai no endereço da conexão; o comentário diz o contrário | `SessaoLive.handshake` (`tentativa==0`) | É um formato aceito pela API e vai cifrado; o risco é o endereço ser gravado em algum registro. Nenhuma chave foi encontrada no repositório. | Fato (sem exposição encontrada) |
| P3 | Comentários contraditórios sobre a fonte do microfone | `SessaoLive`, perto das linhas 1266 e 1287 | Confunde quem corrigir o microfone | Fato |
| P3 | Teste "activityEnd fecha o turno" só confere o texto do JSON | `teste-logica/TesteLogica.java` | Teste verde que não prova o comportamento | Fato |
| P3 | Setup mínimo (reserva) sem idioma pt-BR | `LiveProtocolo` | Pode voltar a transcrição em outro idioma na reserva | Fato |
| P3 | Notificação ainda fala em "bolinha"; posição padrão cobre o topo dos Stories | `ServicoBolha` | Acabamento | Fato |
| P3 | A chave oficial de assinatura não está neste PC | `build-apk.sh` (caminho da máquina da Mix) | APK gerado aqui não instala por cima do oficial | Fato |

## Ordem sugerida de correção

Primeiro o que faz o Mix parar de responder, depois o áudio, depois a tela e por último o visual. Cada passo depende do anterior estar estável.

1. **Toque longo (P0).** É a correção mais simples, com o menor risco, e tira uma causa certa dos sintomas 5 e do critério 2.
2. **Registro com motivo.** Gravar o motivo de cada pausa, corte, reconexão e underrun. Sem isso, os testes do POCO não mostram qual causa sobrou.
3. **Vigia de turno.** Parar de enviar `activityEnd` com a detecção automática ligada, agir só com transcrição real e reconectar sem dizer "voltei". Ataca os sintomas 5 e 4 e o critério 3.
4. **Eco e corte falso.** Medir o nível antes do ganho, limitar o ganho enquanto o Mix fala e deixar o detector aprender eco forte. Ataca o sintoma 4 e os critérios 1 e 3.
5. **Foco e buffer de áudio.** Segurar o foco durante o turno, juntar cerca de 300 ms antes de tocar e pausar em vez de apagar na perda de foco. Fecha o critério 1.
6. **Pausa por voz com o nome.** Exigir "Mix, pausa", se ele aprovar (ver Perguntas). Fecha o critério 2.
7. **Tela contínua e quadro novo.** Depende da decisão dele sobre a sessão contínua. Ataca o sintoma 2.
8. **Apontar.** Usa o quadro novo do passo 7 e o foco estável do passo 5. Ataca o sintoma 3.
9. **Boca.** Envelope de 30 a 50 ms igual nas três vozes. Por último porque não afeta a conversa.
10. **Acabamento (P2 e P3).** Transcrições fora do registro, setup mínimo com pt-BR, texto da notificação, comentários e o teste do `activityEnd`.

## Plano da Etapa 2 (só depois da aprovação)

Se o Rosielson aprovar, a Etapa 2 segue a ordem acima, só com os itens aprovados, e entrega a versão 2.2.2 (versionCode 20) pronta para teste no POCO.

1. **Código, por área.** Toque: `ServicoBolha`, `EstadoBolha`. Vigia e eco: `SessaoLive`, `VigiaTurno`, `Interrupcao`, `AudioEntrada`, `LiveProtocolo`. Foco e buffer: `SessaoLive`, `SaidaVoz`. Pausa: `Conversa`, `MainActivity`. Tela e apontar: `ServicoCaptura`, `MainActivity`, `ServicoBolha`, `ApontarTela`. Boca: `PersonagemFlutuante`, `MainActivity`. Registro: `RegistroErros`.
2. **Lógica nova em classes puras**, com teste em `teste-logica/TesteLogica.java`, como manda o mapa: decisão de toque longo, quando a vigia pode agir, envelope da boca, política de foco com prazo.
3. **Suíte completa** antes de entregar. Hoje: 794 OK. Testes que afirmam comportamento errado (como o do `activityEnd`) são corrigidos, não apagados.
4. **Documentos.** Atualizar `jarvis-celular/CLAUDE.md`, `PENDENCIAS.md` e `CHANGELOG.md` com o que mudou, o que foi testado e o que depende do POCO.
5. **APK.** Subir versão e versionCode no `build-apk.sh`. Este PC tem JDK 17 e o SDK, mas não a chave oficial: um APK gerado aqui serve só para conferir que compila e não instala por cima do oficial. A entrega fica pronta para gerar com a chave oficial. Sem push, sem release e sem publicar sem ordem explícita.
6. **Roteiro de teste no POCO**, um por correção:
   1. 20 toques rápidos e 10 arrastadas no personagem: nenhuma pausa. Toque longo pausa.
   2. 10 perguntas seguidas no flutuante sobre WhatsApp e Instagram, sem tocar: 10 respostas, latência de cerca de 2 s ou menos e nenhum "voltei".
   3. Interromper uma resposta longa 5 vezes: 5 de 5 param na hora.
   4. Instagram com vídeo e Mix falando por 1 minuto: sem mute, sem travar, underruns parados no registro.
   5. 2 minutos de conversa com outra pessoa ou TV: sem pausa. "Mix, pausa" pausa e "voltei" retoma.
   6. Consentir a tela uma vez e ir aos Stories: ele vê o símbolo do Vasco sem pedir de novo.
   7. "Onde fica o botão de curtir?": o personagem aponta o coração, 5 de 5.
   8. Frase longa gravada em câmera lenta: boca por sílaba, fechada nas pausas.
   9. Os 17 testes rápidos da tabela de regressão.
7. **Riscos da Etapa 2.** O buffer maior soma cerca de 0,3 s antes da primeira palavra. O corte por eco menos sensível pode atrasar a interrupção de verdade. A sessão de tela contínua gasta mais bateria. Nada disso se confirma sem o POCO.

## Perguntas e incertezas

São 6 pontos que só o aparelho ou uma decisão do Rosielson resolvem.

1. **Registro de erros do POCO.** Depois de um teste com os sintomas, mandar o "Ver / copiar registro de erros" do app. Ele confirma se o servidor recusa o `activityEnd`, se há cortes por eco e se houve pausa por toque. Atenção: o registro traz frases ditas por ele; vale olhar antes de mandar. Nenhuma chave deve ser colada junto.
2. **Tela contínua.** Um consentimento de tela inteira deve virar acompanhamento contínuo até ele dizer "para de olhar"? Resolve o "compartilhar de novo", mas gasta mais bateria e deixa o aviso de gravação do Android ligado.
3. **Pausa com o nome.** Pausar por voz passa a exigir o nome ("Mix, pausa", "Mix, fica quieto")? Hoje "pausa" sozinho vale por 45 s depois de uma conversa.
4. **Imagens do personagem.** `personagem*.png` e `boca_*.png` não estão no repositório. Sem elas, o alinhamento da boca e a semelhança com o Rosielson só se conferem no aparelho.
5. **Chave oficial de assinatura.** Ela está com a Mix e não neste PC. Quem gera o APK final da 2.2.2: a Mix, ou o Rosielson com a chave colocada por ele?
6. **Nomes dos modelos.** A escada `MODELOS_LIVE` tem nomes que não dá para conferir daqui ("gemini-4-live", "gemini-3.8-live"). A Mix pode confirmar quais existem hoje, para tirar os que só atrasam a conexão.
