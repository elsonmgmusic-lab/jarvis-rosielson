package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Protocolo da sessão Gemini Live (BidiGenerateContent por WebSocket),
 * em lógica pura: monta as mensagens do cliente e interpreta as do servidor.
 *
 * Mesma configuração do Mix do PC: modelo Live do PC, voz Charon (ou a
 * escolhida), persona do PC adaptada, ferramentas com comportamento
 * não-bloqueante, transcrições ligadas e compressão de contexto.
 */
public final class LiveProtocolo {

    private LiveProtocolo() {}

    /** Modelo Live do Mix do PC (config.py: live_model). */
    public static final String MODELO_PRINCIPAL = "gemini-3.1-flash-live-preview";
    /**
     * Reserva caso o modelo principal não esteja disponível na conta.
     * Nome da Gemini Developer API (AI Studio); o nome "gemini-live-2.5-flash-native-audio"
     * é da Vertex AI e não existe neste endpoint.
     */
    public static final String MODELO_RESERVA = "gemini-2.5-flash-native-audio-preview-12-2025";

    /**
     * Escada de modelos Live da Gemini Developer API, na ordem de tentativa.
     * A disponibilidade varia por conta/região e modelos preview são aposentados,
     * então a sessão tenta um por um até um aceitar a abertura E se manter.
     * O preview-12-2025 fica por último: há relato público dele fechando a
     * sessão com 1011 no meio do turno em alta taxa, enquanto o 09-2025
     * responde limpo com o mesmo payload.
     */
    public static final String[] MODELOS_LIVE = {
            "gemini-3.1-flash-live-preview",
            "gemini-4-live",
            "gemini-3.8-live",
            "gemini-2.5-flash-native-audio-preview-09-2025",
            "gemini-2.5-flash-native-audio-preview-12-2025",
    };

    /**
     * Teto TOTAL de conexão: somando handshake, setups, modelos e repetições.
     * Esgotado o teto, a sessão desiste da Live e o aplicativo cai para a
     * conversa por texto + voz do PC. É proibido reiniciar a escada em ciclo.
     */
    public static final long TETO_TOTAL_CONEXAO_MS = 45_000;
    /** Sessão que viveu pelo menos isto é estável: reconecta no mesmo modelo. */
    public static final long SESSAO_ESTAVEL_MS = 30_000;
    /** Teto de tentativas de abertura dentro do teto total. */
    public static final int MAX_TENTATIVAS_CONEXAO = 10;
    /** Quantas esperas automáticas por cota (429) antes de só o botão tentar. */
    public static final int MAX_ESPERAS_COTA = 3;

    /** Espera crescente após 429 (limite por minuto): 30 s, 60 s, 120 s. */
    public static long esperaCotaMs(int esperaNumero) {
        if (esperaNumero <= 1) return 30_000;
        if (esperaNumero == 2) return 60_000;
        return 120_000;
    }

    /** True quando a sessão ficou aberta tempo bastante para ser considerada estável. */
    public static boolean sessaoEstavel(long duracaoSessaoMs) {
        return duracaoSessaoMs >= SESSAO_ESTAVEL_MS;
    }

    /**
     * O prazo de abertura venceu? Quadros de ping/controle NÃO estendem o
     * prazo: só o setupComplete encerra a espera. (Antes, o prazo só era
     * conferido quando nenhum quadro chegava; pings do servidor adiavam o
     * timeout para sempre.)
     */
    public static boolean prazoSetupExpirado(boolean setupPronto, long agoraMs, long limiteMs) {
        return !setupPronto && agoraMs > limiteMs;
    }

    /** O que fazer depois de uma falha de abertura da sessão Live. */
    public enum PassoEscada {
        /** Recusou o formato: tentar o mesmo modelo com o setup mínimo. */
        MESMO_MODELO_SETUP_MINIMO,
        /** Tentar o próximo modelo da escada. */
        PROXIMO_MODELO,
        /** Escada inteira recusada: cair para a conversa por texto + voz. */
        ESGOTADA,
        /** Não avançar a escada (sessão já estava aberta, ou falha da chave). */
        NAO_AVANCA
    }

    /**
     * Decide o próximo passo após uma falha da sessão Live, com teto total.
     *
     * Correção do ciclo "conectando" (teste real 13/12 22:02): antes, uma
     * sessão que confirmava a abertura e caía segundos depois nunca avançava
     * a escada (setupPronto bloqueava) e o contador da tela zerava a cada
     * abertura — reconexão infinita no mesmo modelo. Agora quem manda é a
     * DURAÇÃO da sessão: queda rápida (instável) avança a escada mesmo com
     * setup confirmado; só sessão estável (30 s+) reconecta no mesmo modelo.
     * E o teto total (45 s / 10 tentativas) esgota a escada em qualquer caso:
     * esgotada, o aplicativo cai para a conversa por texto + voz do PC e só
     * tenta a Live de novo quando o Rosielson tocar em "Tentar conectar".
     */
    public static PassoEscada decidirAposFalha(DiagnosticoConexao.Tipo tipo,
                                               long duracaoSessaoMs,
                                               boolean jaTentouSetupMinimo,
                                               int indiceModelo,
                                               long decorridoTotalMs,
                                               int tentativas) {
        if (tipo == null) return PassoEscada.NAO_AVANCA;
        // Sessão estável que caiu (ex.: goAway após minutos): reconecta no
        // mesmo modelo; o teto total recomeça a partir daí.
        if (sessaoEstavel(duracaoSessaoMs)) return PassoEscada.NAO_AVANCA;
        // Teto total: nada de ciclo infinito, nem com a escada no começo.
        if (decorridoTotalMs >= TETO_TOTAL_CONEXAO_MS || tentativas >= MAX_TENTATIVAS_CONEXAO) {
            return PassoEscada.ESGOTADA;
        }
        switch (tipo) {
            case CHAVE_RECUSADA:
            case COTA:
            case SEM_REDE_CONFIRMADO:
            case REDE_NAO_CONFIRMADA:
                // Chave/cota quem resolve é o rodízio; sem rede, espera o
                // teto total decidir (a reserva local assume ao esgotar).
                return PassoEscada.NAO_AVANCA;
            case PEDIDO_INVALIDO:
                if (!jaTentouSetupMinimo) return PassoEscada.MESMO_MODELO_SETUP_MINIMO;
                return indiceModelo + 1 < MODELOS_LIVE.length
                        ? PassoEscada.PROXIMO_MODELO : PassoEscada.ESGOTADA;
            case MODELO_INDISPONIVEL:
            case TEMPO_ESGOTADO:
            case SERVIDOR:
            case CONEXAO:
            case DNS:
            case TLS:
            case RESPOSTA_INVALIDA:
            case DESCONHECIDO:
            case ENVIO_LOCAL:
                // ENVIO_LOCAL (ex.: NetworkOnMainThreadException) nunca
                // reconecta no mesmo modelo: avança a escada e o teto total
                // garante a queda para a conversa por voz.
                return indiceModelo + 1 < MODELOS_LIVE.length
                        ? PassoEscada.PROXIMO_MODELO : PassoEscada.ESGOTADA;
            default:
                return PassoEscada.NAO_AVANCA;
        }
    }

    /**
     * Compatibilidade: setup confirmado e sessão longa = estável (não avança);
     * sem setup = instável (avança). A decisão real usa decidirAposFalha.
     */
    public static PassoEscada proximoPassoEscada(DiagnosticoConexao.Tipo tipo, boolean setupPronto,
                                                 boolean jaTentouSetupMinimo, int indiceModelo) {
        return decidirAposFalha(tipo, setupPronto ? SESSAO_ESTAVEL_MS : 0,
                jaTentouSetupMinimo, indiceModelo, 0, 1);
    }

    public static final String ENDERECO =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";

    public static final int TAXA_ENTRADA = 16000;  // microfone -> modelo
    public static final int TAXA_SAIDA = 24000;    // modelo -> alto-falante

    // ---------- mensagens do cliente ----------

    /** Primeira mensagem da sessão: modelo, voz, persona, ferramentas e transcrições. */
    public static String montarSetup(String modelo, String voz, String persona, String handleRetomada) {
        return montarSetup(modelo, voz, persona, handleRetomada, true);
    }

    /**
     * Setup da sessão. O completo leva ferramentas, detecção de atividade
     * sensível (barge-in igual ao PC), compressão de contexto e retomada.
     *
     * O mínimo é mínimo de verdade: só modelo + áudio (voz) + persona +
     * transcrições. Sem ferramentas, sem compressão, sem retomada, sem
     * realtimeInputConfig. É o degrau de diagnóstico: se o completo for
     * recusado (campo ou declaração não aceitos naquele modelo), o mínimo
     * tem que conectar e conversar; as funções voltam no modelo seguinte.
     */
    public static String montarSetup(String modelo, String voz, String persona, String handleRetomada,
                                     boolean completo) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"setup\":{");
        sb.append("\"model\":\"models/").append(JsonMini.escapar(modelo)).append("\",");
        sb.append("\"generationConfig\":{\"responseModalities\":[\"AUDIO\"],")
                .append("\"speechConfig\":{\"languageCode\":\"").append(IdiomaTranscricao.IDIOMA)
                .append("\",\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":\"")
                .append(JsonMini.escapar(VozGemini.vozSegura(voz))).append("\"}}}},");
        String instrucao = persona == null ? "" : persona;
        if (!completo) {
            // 2.2.2: o setup mínimo vai sem languageCodes (degrau de
            // diagnóstico), então o idioma é reforçado pela instrução.
            instrucao += " [Modo simples desta sessão: você não tem funções agora; "
                    + "converse e responda com o que sabe, em frases curtas. "
                    + "Fale e entenda sempre em português do Brasil.]";
        }
        sb.append("\"systemInstruction\":{\"parts\":[{\"text\":\"")
                .append(JsonMini.escapar(instrucao)).append("\"}]},");
        if (completo) {
            sb.append("\"tools\":[{\"functionDeclarations\":").append(FerramentasLive.declaracoesJson()).append("}],");
            // VAD para duplex tipo ligação (2.1.6; silêncio menor na
            // 2.2.1 para a resposta sair em ~2 s): início de fala em
            // sensibilidade alta (o turno dele abre na hora, inclusive
            // interrompendo), fim de fala equilibrado (sensibilidade
            // baixa + 650 ms de silêncio) para não cortar ele no meio
            // de uma frase com pausa, e prefixo de 300 ms para o
            // começo da fala não se perder. Turno que mesmo assim não
            // fechar é forçado pela vigia (activityEnd) em ~2 s.
            sb.append("\"realtimeInputConfig\":{\"automaticActivityDetection\":{")
                    .append("\"startOfSpeechSensitivity\":\"START_SENSITIVITY_HIGH\",")
                    .append("\"endOfSpeechSensitivity\":\"END_SENSITIVITY_LOW\",")
                    .append("\"prefixPaddingMs\":300,\"silenceDurationMs\":650}},");
        }
        // Idioma fixado em pt-BR nas transcrições (2.1.5): sem isso, o
        // modelo transcreveu turnos em chinês/espanhol no teste real.
        // No setup mínimo as transcrições vão sem o campo de idioma:
        // é o degrau de diagnóstico se algum modelo recusar o campo.
        if (completo) {
            sb.append("\"inputAudioTranscription\":{\"languageCodes\":[\"")
                    .append(IdiomaTranscricao.IDIOMA)
                    .append("\"]},\"outputAudioTranscription\":{\"languageCodes\":[\"")
                    .append(IdiomaTranscricao.IDIOMA).append("\"]}");
        } else {
            sb.append("\"inputAudioTranscription\":{},\"outputAudioTranscription\":{}");
        }
        if (completo) {
            sb.append(",\"contextWindowCompression\":{\"triggerTokens\":25000,")
                    .append("\"slidingWindow\":{\"targetTokens\":12500}}");
            if (handleRetomada != null && !handleRetomada.isEmpty()) {
                sb.append(",\"sessionResumption\":{\"handle\":\"")
                        .append(JsonMini.escapar(handleRetomada)).append("\"}");
            } else {
                sb.append(",\"sessionResumption\":{}");
            }
        }
        sb.append("}}");
        return sb.toString();
    }

    /** Áudio do microfone em tempo real (PCM 16 kHz, 16 bits, mono, em base64). */
    public static String montarAudioEntrada(String base64Pcm) {
        return "{\"realtimeInput\":{\"audio\":{\"data\":\"" + base64Pcm
                + "\",\"mimeType\":\"audio/pcm;rate=" + TAXA_ENTRADA + "\"}}}";
    }

    /**
     * Força o fim do turno dele (vigia de turno, 2.1.6): quando ele já
     * falou, parou, e o VAD do servidor não fechou o turno, este sinal
     * manda o servidor fechar e responder em vez de deixar ele no vácuo.
     */
    public static String montarActivityEnd() {
        return "{\"realtimeInput\":{\"activityEnd\":{}}}";
    }

    /**
     * Fim do áudio do microfone (2.2.2), para fechar o turno dele quando
     * o VAD do servidor não fechou.
     *
     * O activityEnd acima só vale com a detecção automática DESLIGADA —
     * e a sessão completa usa a automática, então o sinal era ignorado
     * (ou recusado) e a vigia "forçava" um turno que nunca fechava. O
     * audioStreamEnd é aceito com a detecção automática ligada: avisa
     * que o microfone parou, o servidor descarrega o que tinha e fecha
     * o turno. Depois dele a SessaoLive manda ~900 ms de silêncio para
     * o VAD ver o fim da fala com certeza.
     */
    public static String montarFimAudio() {
        return "{\"realtimeInput\":{\"audioStreamEnd\":true}}";
    }

    /** Texto avulso para o modelo (avisos internos: edição pronta, cancelamento na tela...). */
    public static String montarTextoCliente(String texto) {
        return "{\"clientContent\":{\"turns\":[{\"role\":\"user\",\"parts\":[{\"text\":\""
                + JsonMini.escapar(texto) + "\"}]}],\"turnComplete\":true}}";
    }

    /** Resposta de uma chamada de função, devolvida ao modelo comentar. */
    public static String montarRespostaFerramenta(String id, String nome, String resultado) {
        return "{\"toolResponse\":{\"functionResponses\":[{\"id\":\"" + JsonMini.escapar(id == null ? "" : id)
                + "\",\"name\":\"" + JsonMini.escapar(nome)
                + "\",\"response\":{\"result\":\"" + JsonMini.escapar(resultado) + "\"}"
                + ",\"scheduling\":\"WHEN_IDLE\"}]}}";
    }

    // ---------- mensagens do servidor ----------

    public enum TipoEvento {
        SETUP_PRONTO, AUDIO, TRANSCRICAO_ENTRADA, TRANSCRICAO_SAIDA,
        FIM_DE_TURNO, INTERROMPIDO, CHAMADA_FERRAMENTA, CANCELAR_CHAMADAS,
        VAI_DESCONECTAR, RETOMADA, ERRO_SERVIDOR, OUTRO
    }

    public static final class Chamada {
        public String id = "";
        public String nome = "";
        public Map<String, Object> args;
    }

    public static final class Evento {
        public TipoEvento tipo = TipoEvento.OUTRO;
        public byte[] audioPcm;                 // AUDIO: PCM 24 kHz pronto para tocar
        public String texto = "";               // transcrições
        public List<Chamada> chamadas;          // CHAMADA_FERRAMENTA
        public List<String> idsCancelados;      // CANCELAR_CHAMADAS
        public String handleRetomada = "";      // RETOMADA
        public boolean geracaoCompleta = false; // junto do FIM_DE_TURNO
    }

    /** Interpreta uma mensagem do servidor; uma mensagem pode gerar vários eventos. */
    public static List<Evento> interpretarServidor(String json) {
        List<Evento> eventos = new ArrayList<>();
        Map<String, Object> raiz;
        try {
            raiz = JsonMini.lerObjeto(json);
        } catch (Exception e) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.OUTRO;
            eventos.add(ev);
            return eventos;
        }

        if (raiz.containsKey("setupComplete")) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.SETUP_PRONTO;
            eventos.add(ev);
        }

        Map<String, Object> erro = JsonMini.campoMapa(raiz, "error");
        if (erro != null) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.ERRO_SERVIDOR;
            StringBuilder sb = new StringBuilder();
            Object codigo = erro.get("code");
            if (codigo != null) sb.append("HTTP ").append(codigo).append(' ');
            String status = JsonMini.campoTexto(erro, "status");
            if (status != null) sb.append("status=").append(status).append(' ');
            String mensagem = JsonMini.campoTexto(erro, "message");
            if (mensagem != null) sb.append("message=").append(mensagem);
            ev.texto = sb.toString().trim();
            eventos.add(ev);
        }

        Map<String, Object> retomada = JsonMini.campoMapa(raiz, "sessionResumptionUpdate");
        if (retomada != null) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.RETOMADA;
            String handle = JsonMini.campoTexto(retomada, "newHandle");
            if (handle == null) handle = JsonMini.campoTexto(retomada, "handle");
            ev.handleRetomada = handle == null ? "" : handle;
            eventos.add(ev);
        }

        if (raiz.containsKey("goAway")) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.VAI_DESCONECTAR;
            eventos.add(ev);
        }

        Map<String, Object> chamada = JsonMini.campoMapa(raiz, "toolCall");
        if (chamada != null) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.CHAMADA_FERRAMENTA;
            ev.chamadas = new ArrayList<>();
            List<Object> lista = JsonMini.campoLista(chamada, "functionCalls");
            if (lista != null) {
                for (Object item : lista) {
                    Map<String, Object> fc = JsonMini.mapa(item);
                    if (fc == null) continue;
                    Chamada c = new Chamada();
                    String id = JsonMini.campoTexto(fc, "id");
                    String nome = JsonMini.campoTexto(fc, "name");
                    c.id = id == null ? "" : id;
                    c.nome = nome == null ? "" : nome;
                    c.args = JsonMini.campoMapa(fc, "args");
                    ev.chamadas.add(c);
                }
            }
            eventos.add(ev);
        }

        Map<String, Object> cancelamento = JsonMini.campoMapa(raiz, "toolCallCancellation");
        if (cancelamento != null) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.CANCELAR_CHAMADAS;
            ev.idsCancelados = new ArrayList<>();
            List<Object> ids = JsonMini.campoLista(cancelamento, "ids");
            if (ids != null) {
                for (Object id : ids) if (id instanceof String) ev.idsCancelados.add((String) id);
            }
            eventos.add(ev);
        }

        Map<String, Object> conteudo = JsonMini.campoMapa(raiz, "serverContent");
        if (conteudo != null) {
            Map<String, Object> transcricaoEntrada = JsonMini.campoMapa(conteudo, "inputTranscription");
            if (transcricaoEntrada != null) {
                String texto = JsonMini.campoTexto(transcricaoEntrada, "text");
                if (texto != null && !texto.isEmpty()) {
                    Evento ev = new Evento();
                    ev.tipo = TipoEvento.TRANSCRICAO_ENTRADA;
                    ev.texto = texto;
                    eventos.add(ev);
                }
            }
            Map<String, Object> transcricaoSaida = JsonMini.campoMapa(conteudo, "outputTranscription");
            if (transcricaoSaida != null) {
                String texto = JsonMini.campoTexto(transcricaoSaida, "text");
                if (texto != null && !texto.isEmpty()) {
                    Evento ev = new Evento();
                    ev.tipo = TipoEvento.TRANSCRICAO_SAIDA;
                    ev.texto = texto;
                    eventos.add(ev);
                }
            }
            Map<String, Object> turno = JsonMini.campoMapa(conteudo, "modelTurn");
            if (turno != null) {
                List<Object> partes = JsonMini.campoLista(turno, "parts");
                if (partes != null) {
                    for (Object parte : partes) {
                        Map<String, Object> p = JsonMini.mapa(parte);
                        if (p == null) continue;
                        Map<String, Object> dados = JsonMini.campoMapa(p, "inlineData");
                        if (dados == null) dados = JsonMini.campoMapa(p, "inline_data");
                        if (dados != null) {
                            String b64 = JsonMini.campoTexto(dados, "data");
                            if (b64 != null && !b64.isEmpty()) {
                                try {
                                    Evento ev = new Evento();
                                    ev.tipo = TipoEvento.AUDIO;
                                    ev.audioPcm = java.util.Base64.getDecoder().decode(b64);
                                    eventos.add(ev);
                                } catch (IllegalArgumentException ignored) {}
                            }
                        }
                    }
                }
            }
            if (JsonMini.campoBool(conteudo, "interrupted", false)) {
                Evento ev = new Evento();
                ev.tipo = TipoEvento.INTERROMPIDO;
                eventos.add(ev);
            }
            if (JsonMini.campoBool(conteudo, "turnComplete", false)) {
                Evento ev = new Evento();
                ev.tipo = TipoEvento.FIM_DE_TURNO;
                ev.geracaoCompleta = JsonMini.campoBool(conteudo, "generationComplete", false);
                eventos.add(ev);
            }
        }

        if (eventos.isEmpty()) {
            Evento ev = new Evento();
            ev.tipo = TipoEvento.OUTRO;
            eventos.add(ev);
        }
        return eventos;
    }

    /** Nível do áudio PCM 16 bits (0..1), para a esfera reagir à voz real. */
    public static double nivelPcm(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return 0;
        double soma = 0;
        int amostras = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            double v = amostra / 32768.0;
            soma += v * v;
        }
        double rms = Math.sqrt(soma / amostras);
        double nivel = rms * 3.0; // voz normal fica perto de 0.3 de RMS
        return nivel < 0 ? 0 : (nivel > 1 ? 1 : nivel);
    }
}
