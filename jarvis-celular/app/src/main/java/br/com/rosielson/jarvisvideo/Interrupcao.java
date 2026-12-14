package br.com.rosielson.jarvisvideo;

/**
 * Detector de interrupção (barge-in) da sessão Live, em lógica pura —
 * redesenhado na 2.1.6 para duplex de verdade, como numa ligação:
 * enquanto o Mix fala, se ele começar a falar o Mix para NA HORA.
 *
 * O desenho antigo falhava intermitente ("às vezes vai, às vezes não"):
 * limiar fixo alto (0,30) + 280 ms de sustentação + janela de proteção
 * de 300 ms comendo o começo das interrupções, e o ganho do microfone
 * nem sempre acordava para voz baixa.
 *
 * Desenho novo — referência de eco:
 * - O áudio que o Mix está reproduzindo é a referência: o eco
 *   esperado no microfone é o nível de saída multiplicado por uma
 *   atenuação APRENDIDA no aparelho (razão mic/saída observada quando
 *   só o Mix fala). O AEC do Android já apaga a maior parte; a
 *   referência cobre o resíduo.
 * - Fala dele = nível do microfone acima do eco esperado por margem,
 *   sustentada por ~140 ms (blocos de 32 ms). Sem janela de proteção
 *   longa: só 40 ms de guarda no onset da frase (a referência sobe
 *   junto com a saída, então o eco do início já nasce previsto).
 * - O corte é local e imediato; o servidor confirma depois. A
 *   latência (ele começou a falar → Mix parou) é medida e
 *   registrada turno a turno (meta: abaixo de ~300 ms).
 */
public final class Interrupcao {

    private Interrupcao() {}

    /** Piso absoluto do microfone (0..1, nível pós-ganho) para contar como fala dele. */
    public static final double LIMIAR_MINIMO = 0.14;
    /** Tempo de fala sustentada acima do eco esperado para interromper. */
    public static final long SUSTENTACAO_MS = 140;
    /** Depois de interromper, espera antes de poder interromper de novo. */
    public static final long COOLDOWN_MS = 600;
    /** Margem sobre o eco esperado: fala dele passa disto com folga. */
    public static final double MARGEM_ECO = 1.7;
    /** Folga absoluta somada ao eco esperado no limiar. */
    public static final double FOLGA_ECO = 0.04;
    /** Atenuação inicial do eco (antes de aprender no aparelho). */
    public static final double ATENUACAO_INICIAL = 0.35;
    // 2.2.3: o piso era 0.03 — com o AEC da fonte VOICE_COMMUNICATION o
    // estimador aprendia "quase não há eco" e, ao trocar para
    // VOICE_RECOGNITION (eco bem mais forte), o limiar ficava baixo
    // demais e o eco da própria voz disparava interrupção em ciclo
    // (teste real 14/12 06:54). Piso mais alto + reaprender a cada
    // troca de fonte (ver reiniciarParaNovaFonte).
    public static final double ATENUACAO_MIN = 0.10;
    public static final double ATENUACAO_MAX = 0.85;
    /** Meta de latência da interrupção local (ele fala → Mix para). */
    public static final long META_LATENCIA_MS = 300;

    /**
     * Estimador do eco esperado: aprende quanto da saída do Mix
     * volta pelo microfone neste aparelho/volume. Só aprende quando o
     * microfone está abaixo do limiar de fala dele (só o Mix
     * falando) — fala dele de verdade não contamina a estimativa.
     */
    public static final class ReferenciaEco {
        private double atenuacao = ATENUACAO_INICIAL;
        private double ecoReferencia = 0;

        public void reiniciar() {
            atenuacao = ATENUACAO_INICIAL;
            ecoReferencia = 0;
        }

        /**
         * Eco esperado neste bloco, a partir do nível de saída atual.
         * A referência decai devagar: o eco chega atrasado e continua
         * um pouco depois que a saída cai.
         */
        public double ecoEsperado(double nivelSaida) {
            double instantaneo = Math.max(0, nivelSaida) * atenuacao;
            ecoReferencia = Math.max(instantaneo, ecoReferencia * 0.80);
            return ecoReferencia;
        }

        /** Limiar que a voz dele precisa passar para ser fala, não eco. */
        public double limiar(double nivelSaida) {
            return Math.max(LIMIAR_MINIMO, ecoEsperado(nivelSaida) * MARGEM_ECO + FOLGA_ECO);
        }

        /**
         * Aprende a atenuação com um bloco em que só o Mix fala
         * (microfone abaixo do limiar): a razão mic/saída observada
         * puxa a estimativa devagar para o valor real do aparelho.
         */
        public void aprender(double nivelMic, double nivelSaida) {
            if (nivelSaida < 0.15 || nivelMic < 0) return;
            double razao = nivelMic / nivelSaida;
            if (razao > ATENUACAO_MAX) razao = ATENUACAO_MAX;
            atenuacao += (razao - atenuacao) * 0.20;
            if (atenuacao < ATENUACAO_MIN) atenuacao = ATENUACAO_MIN;
            if (atenuacao > ATENUACAO_MAX) atenuacao = ATENUACAO_MAX;
        }

        /**
         * Troca de fonte do microfone (2.2.3): cada fonte tem um eco
         * diferente (VOICE_COMMUNICATION tem o AEC casado com a voz;
         * VOICE_RECOGNITION devolve bem mais eco). A atenuação aprendida
         * numa fonte NÃO vale para a outra — volta ao valor inicial e
         * reaprende em poucos blocos, em vez de carregar um 0.10
         * otimista que deixa o eco disparar interrupção falsa.
         */
        public void reiniciarParaNovaFonte() {
            atenuacao = ATENUACAO_INICIAL;
            ecoReferencia = 0;
        }

        /**
         * Falso alarme confirmado (2.2.2): a "fala dele" que disparou o
         * corte não se sustentou nem foi confirmada pelo servidor — era
         * eco forte. Antes o estimador só aprendia ABAIXO do limiar, então
         * eco acima do limiar nunca era aprendido e cortava a fala do Mix
         * de novo e de novo. Agora a atenuação sobe até a razão observada
         * (com folga), dentro do teto.
         */
        public void aprenderFalsoAlarme(double razaoObservada) {
            if (razaoObservada <= 0 || Double.isNaN(razaoObservada)) return;
            double alvo = Math.min(ATENUACAO_MAX, razaoObservada * 1.15);
            if (alvo > atenuacao) atenuacao = alvo;
        }

        public double atenuacao() { return atenuacao; }
        public double ecoReferencia() { return ecoReferencia; }
    }

    public static final class Detector {
        private final ReferenciaEco referencia = new ReferenciaEco();
        private long acimaDesdeMs = -1;
        private long ultimoDisparoMs = -10_000;
        private long ultimaLatenciaMs = -1;
        private boolean usuarioFalando = false;
        /** Maior razão mic/saída do episódio "acima do eco" atual (2.2.2). */
        private double razaoEpisodio = 0;
        private double razaoUltimoDisparo = 0;

        public void reiniciar() {
            referencia.reiniciar();
            acimaDesdeMs = -1;
            ultimoDisparoMs = -10_000;
            ultimaLatenciaMs = -1;
            usuarioFalando = false;
            razaoEpisodio = 0;
            razaoUltimoDisparo = 0;
        }

        /**
         * Razão mic/saída do episódio que disparou o último corte: é o
         * que o estimador aprende se o corte se revelar falso alarme.
         */
        public double razaoUltimoDisparo() { return razaoUltimoDisparo; }

        /** Ele está falando por cima agora (acima do eco esperado)? */
        public boolean usuarioFalando() { return usuarioFalando; }

        /** Quando a fala dele atual começou (-1 = não está falando por cima). */
        public long falaUsuarioDesdeMs() { return acimaDesdeMs; }

        /** Latência da última interrupção local (ele falou → corte), -1 se nenhuma. */
        public long ultimaLatenciaMs() { return ultimaLatenciaMs; }

        public ReferenciaEco referencia() { return referencia; }

        /**
         * Alimenta um bloco de áudio (~32 ms) e diz se é hora de cortar
         * a fala do Mix.
         *
         * @param nivelMic     nível do microfone (0..1), pós-ganho, com eco cancelado
         * @param nivelSaida   nível da voz do Mix tocando agora (0..1), pós-ganho
         * @param falando      o Mix está falando neste momento
         * @param agoraMs      relógio atual (ms)
         * @param inicioFalaMs quando a frase atual do Mix começou (-1 = desconhecido)
         */
        public boolean alimentar(double nivelMic, double nivelSaida, boolean falando,
                                 long agoraMs, long inicioFalaMs) {
            if (!falando) {
                acimaDesdeMs = -1;
                usuarioFalando = false;
                return false;
            }
            double limiar = referencia.limiar(nivelSaida);
            boolean acima = nivelMic > limiar;
            if (!acima) {
                // Só o Mix falando: aprende a atenuação real do eco.
                referencia.aprender(nivelMic, nivelSaida);
                acimaDesdeMs = -1;
                usuarioFalando = false;
                razaoEpisodio = 0;
                return false;
            }
            usuarioFalando = true;
            if (acimaDesdeMs < 0) {
                acimaDesdeMs = agoraMs;
                razaoEpisodio = 0;
            }
            if (nivelSaida > 0.05) {
                razaoEpisodio = Math.max(razaoEpisodio, nivelMic / nivelSaida);
            }
            // Guarda mínima no onset da frase (40 ms): a referência já
            // prevê o eco do início, então não precisa dos 300 ms
            // antigos que comiam o começo das interrupções dele.
            if (inicioFalaMs > 0 && agoraMs - inicioFalaMs < FiltroEco.PROTECAO_INICIO_FALA_MS) {
                return false;
            }
            if (agoraMs - ultimoDisparoMs < COOLDOWN_MS) return false;
            if (agoraMs - acimaDesdeMs >= SUSTENTACAO_MS) {
                ultimoDisparoMs = agoraMs;
                ultimaLatenciaMs = agoraMs - acimaDesdeMs;
                razaoUltimoDisparo = razaoEpisodio;
                acimaDesdeMs = -1;
                return true;
            }
            return false;
        }

        /** Compatibilidade: sem o instante de início da frase. */
        public boolean alimentar(double nivelMic, double nivelSaida, boolean falando, long agoraMs) {
            return alimentar(nivelMic, nivelSaida, falando, agoraMs, -1);
        }

        /**
         * Troca de fonte do microfone (2.2.3): zera o episódio e manda
         * o estimador reaprender o eco da fonte nova.
         */
        public void trocarFonte() {
            referencia.reiniciarParaNovaFonte();
            acimaDesdeMs = -1;
            usuarioFalando = false;
            razaoEpisodio = 0;
        }

        /**
         * Fala FORTE acima do eco (2.2.3): margem maior que a do
         * disparo. Durante a suspeita do CorteSuave a voz do Mix está
         * abafada — o eco dela cai junto (a referência usa a saída
         * abafada), mas a voz dele de verdade NÃO cai. Só fala forte
         * sustentada confirma o corte; eco sustentando o nível
         * "acima" por pouco (a cauda do eco pré-abafamento) não corta.
         */
        public boolean forte(double nivelMic, double nivelSaida) {
            double limiarForte = Math.max(LIMIAR_MINIMO,
                    referencia.ecoEsperado(nivelSaida) * MARGEM_ECO * 1.35 + FOLGA_ECO);
            return nivelMic > limiarForte;
        }
    }

    /**
     * Corte em duas etapas (2.2.2) — o "mute breve" da 2.2.1.
     *
     * Antes, qualquer disparo do detector cortava a fala NA HORA (apagava
     * a fila e descartava até 2,5 s do áudio que chegava). Eco forte da
     * própria voz disparava o detector: o Mix ficava mudo no meio da
     * frase sem ninguém ter falado.
     *
     * Agora:
     * 1. Disparo do detector → ABAFAR: a voz cai na hora para quase nada
     *    (soa como "parou"), mas o áudio continua na fila.
     * 2. Ele continua falando por {@link #CONFIRMAR_LOCAL_MS} desde o
     *    começo da fala, ou o servidor confirma a interrupção → CORTAR de
     *    vez (apaga a fila, descarta o resto do turno).
     * 3. Nada disso em {@link #PRAZO_SUSPEITA_MS} → RESTAURAR: era eco;
     *    a voz volta ao normal sem buraco e o estimador aprende o eco.
     */
    public static final class CorteSuave {
        /** Fala dele sustentada (desde o início) para cortar de vez sem esperar o servidor. */
        public static final long CONFIRMAR_LOCAL_MS = 450;
        /** Sem confirmação até aqui (e ele calado): falso alarme. */
        public static final long PRAZO_SUSPEITA_MS = 900;
        /**
         * 2.2.3: teto da suspeita mesmo com nível "acima do eco" — no
         * teste real o eco sustentava o nível acima do limiar e o
         * corte confirmava sozinho em ciclo. Sem fala FORTE (acima do
         * eco da voz já abafada) até aqui, é eco: restaura.
         */
        public static final long PRAZO_MAX_SUSPEITA_MS = 1400;
        /** Fala forte contínua mínima para confirmar o corte local. */
        public static final long FORTE_SUSTENTADO_MS = 250;
        /** Volume da voz do Mix enquanto a interrupção não se confirma. */
        public static final float VOLUME_ABAFADO = 0.12f;

        public enum Acao { NADA, ABAFAR, CORTAR, RESTAURAR }

        private long suspeitaDesdeMs = -1;
        private long falaDesdeMs = -1;
        private long forteDesdeMs = -1;
        private double razao = 0;

        public boolean suspeitando() { return suspeitaDesdeMs >= 0; }

        /** Razão mic/saída do disparo em suspeita (para aprender no falso alarme). */
        public double razao() { return razao; }

        /**
         * O detector disparou.
         * @param falaDesdeMs quando a fala dele (o episódio acima do eco) começou
         */
        public Acao disparou(long agoraMs, long falaDesdeMs, double razaoDisparo) {
            if (suspeitando()) return Acao.NADA;
            suspeitaDesdeMs = agoraMs;
            this.falaDesdeMs = falaDesdeMs > 0 ? falaDesdeMs : agoraMs;
            forteDesdeMs = -1;
            razao = razaoDisparo;
            return Acao.ABAFAR;
        }

        /**
         * A cada bloco do microfone durante a suspeita.
         *
         * @param forte fala bem acima do eco da voz JÁ ABAFADA (ver
         *              Detector.forte): a voz dele não cai quando o Mix
         *              abafa; o eco cai junto. Só fala forte sustentada
         *              confirma o corte — era o elo que faltava: o eco
         *              sustentava "usuarioFalando" e o corte confirmava
         *              sozinho em ciclo (teste 14/12 06:54).
         */
        public Acao avaliar(long agoraMs, boolean usuarioFalandoAgora, boolean forte) {
            if (!suspeitando()) return Acao.NADA;
            if (forte) {
                if (forteDesdeMs < 0) forteDesdeMs = agoraMs;
                if (agoraMs - falaDesdeMs >= CONFIRMAR_LOCAL_MS
                        && agoraMs - forteDesdeMs >= FORTE_SUSTENTADO_MS) {
                    encerrar();
                    return Acao.CORTAR;
                }
                return Acao.NADA;
            }
            forteDesdeMs = -1;
            if (!usuarioFalandoAgora
                    && agoraMs - suspeitaDesdeMs >= PRAZO_SUSPEITA_MS) {
                encerrar();
                return Acao.RESTAURAR;
            }
            if (agoraMs - suspeitaDesdeMs >= PRAZO_MAX_SUSPEITA_MS) {
                // Nível acima do eco sem nunca ficar forte: cauda de
                // eco, não é ele. Restaura e o estimador aprende.
                encerrar();
                return Acao.RESTAURAR;
            }
            return Acao.NADA;
        }

        /** Compatibilidade: forte = falando por cima. */
        public Acao avaliar(long agoraMs, boolean usuarioFalandoAgora) {
            return avaliar(agoraMs, usuarioFalandoAgora, usuarioFalandoAgora);
        }

        /** O servidor confirmou a interrupção (ou o turno acabou): sai da suspeita. */
        public void encerrar() {
            suspeitaDesdeMs = -1;
            falaDesdeMs = -1;
            forteDesdeMs = -1;
        }
    }

    /**
     * Janela de descarte do áudio do turno interrompido (2.1.6).
     *
     * Antes, um booleano "descartar até o fim do turno" podia ficar
     * preso se o servidor não mandasse o fim daquele turno — e aí TODO
     * áudio novo do modelo era descartado: ele entendia (transcrição
     * aparecia) mas nunca respondia. Agora o descarte tem prazo: vale
     * até a confirmação do servidor (interrompido/fim de turno) ou
     * {@link #PRAZO_MS}, o que vier primeiro. Áudio que chega depois
     * do prazo é resposta nova e toca.
     */
    public static final class JanelaDescarte {
        public static final long PRAZO_MS = 2500;

        private long inicioMs = -1;

        public void iniciar(long agoraMs) { inicioMs = agoraMs; }
        public void encerrar() { inicioMs = -1; }
        public boolean ativa() { return inicioMs >= 0; }

        /** Este áudio (chegando agora) ainda é do turno interrompido? */
        public boolean deveDescartar(long agoraMs) {
            if (inicioMs < 0) return false;
            if (agoraMs - inicioMs > PRAZO_MS) {
                inicioMs = -1; // prazo venceu: é resposta nova, toca
                return false;
            }
            return true;
        }
    }
}
