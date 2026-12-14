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
    public static final double ATENUACAO_MIN = 0.03;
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
            atenuacao += (razao - atenuacao) * 0.12;
            if (atenuacao < ATENUACAO_MIN) atenuacao = ATENUACAO_MIN;
            if (atenuacao > ATENUACAO_MAX) atenuacao = ATENUACAO_MAX;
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

        public void reiniciar() {
            referencia.reiniciar();
            acimaDesdeMs = -1;
            ultimoDisparoMs = -10_000;
            ultimaLatenciaMs = -1;
            usuarioFalando = false;
        }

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
                return false;
            }
            usuarioFalando = true;
            if (acimaDesdeMs < 0) acimaDesdeMs = agoraMs;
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
                acimaDesdeMs = -1;
                return true;
            }
            return false;
        }

        /** Compatibilidade: sem o instante de início da frase. */
        public boolean alimentar(double nivelMic, double nivelSaida, boolean falando, long agoraMs) {
            return alimentar(nivelMic, nivelSaida, falando, agoraMs, -1);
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
