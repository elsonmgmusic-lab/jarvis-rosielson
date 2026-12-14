package br.com.rosielson.jarvisvideo;

/**
 * Vida do personagem quando parado (2.2.1): máquina de espera natural
 * em lógica pura, testável.
 *
 * Sem conversa ativa (sem fala do usuário nem do Mix por alguns
 * segundos, estado ouvindo ocioso) e sem apontamento/guia, o
 * personagem faz movimentos naturais de espera com intervalos
 * aleatórios e suaves: balanço/respiração (sempre, pela expressão),
 * olhar para os lados, ajeitar a postura, cruzar/descruzar os
 * braços, alongar ocasionalmente. Agachar rapidinho é raro e
 * contextual: só na espera longa ou ao pousar de um pulo — nunca em
 * loop frequente nem duas vezes em sequência curta.
 *
 * Ao ser chamado ("Mix"/"Jarvis", toque, início de fala do usuário
 * ou do Mix) a espera cancela NA HORA: pose base atenta, olhar de
 * frente. Durante conversa (ouvindo fala, pensando, falando) e
 * durante apontamento/guia, gesto de espera nenhum — só a
 * respiração/balanço mínimo e os gestos de fala/apontar.
 *
 * Sprites de espera (mesmo canvas, entregues pelos assets):
 * personagem_espera_cruzar.png, personagem_alongar.png,
 * personagem_agachar.png. Sem o sprite, o gesto sai por
 * transformação (rotação/escala/deslocamento suaves).
 */
public final class EsperaPersonagem {

    private EsperaPersonagem() {}

    /** Silêncio mínimo (sem atividade) para a espera começar. */
    public static final long OCIOSO_MIN_MS = 6000;
    /** Espera longa: a partir daqui o agachamento raro é permitido. */
    public static final long ESPERA_LONGA_MS = 45_000;
    /** Intervalo mínimo entre dois agachamentos. */
    public static final long AGACHAR_INTERVALO_MIN_MS = 90_000;
    /** Duração do agachamento breve ao pousar de um pulo. */
    public static final long AGACHAR_POUSO_MS = 700;

    public enum GestoEspera {
        NENHUM,
        OLHAR_ESQUERDA,
        OLHAR_DIREITA,
        AJUSTAR_POSTURA,
        CRUZAR_BRACOS,
        ALONGAR,
        AGACHAR
    }

    /** Arquivo do sprite do gesto (null = só transformação). */
    public static String arquivoSprite(GestoEspera gesto) {
        if (gesto == null) return null;
        switch (gesto) {
            case CRUZAR_BRACOS: return "personagem_espera_cruzar.png";
            case ALONGAR: return "personagem_alongar.png";
            case AGACHAR: return "personagem_agachar.png";
            default: return null;
        }
    }

    /** Fonte de aleatoriedade injetável (testes usam sequência fixa). */
    public interface Sorteio {
        /** Próximo número em [0,1). */
        double proximo();
    }

    /**
     * Transformação suave do gesto no progresso 0..1:
     * {rotaçãoGraus, escalaY, deslocamentoY (fração da altura),
     * deslocamentoX (fração da largura)}. Entrada e saída suaves
     * (seno), sem salto: o gesto nasce e morre na pose base.
     */
    public static double[] transformacao(GestoEspera gesto, double progresso) {
        double p = Math.max(0, Math.min(1, progresso));
        double sino = Math.sin(p * Math.PI); // 0 -> 1 -> 0
        switch (gesto) {
            case OLHAR_ESQUERDA:
                return new double[]{-5.0 * sino, 1.0, 0, -0.06 * sino};
            case OLHAR_DIREITA:
                return new double[]{5.0 * sino, 1.0, 0, 0.06 * sino};
            case AJUSTAR_POSTURA:
                return new double[]{1.8 * sino, 1.0 - 0.012 * sino, 0.008 * sino, 0.02 * sino};
            case CRUZAR_BRACOS:
                return new double[]{0, 1.0, 0, 0};
            case ALONGAR:
                return new double[]{0, 1.0 + 0.05 * sino, -0.02 * sino, 0};
            case AGACHAR: {
                // desce rápido, segura um instante e sobe (curva com platô)
                double curva = Math.sin(Math.min(1, p * 1.15) * Math.PI);
                return new double[]{0, 1.0 - 0.16 * curva, 0.035 * curva, 0};
            }
            default:
                return new double[]{0, 1.0, 0, 0};
        }
    }

    /** Máquina de espera: decide o gesto atual a cada quadro. */
    public static final class Maquina {
        private final Sorteio sorteio;
        private long ultimaAtividadeMs = -1;
        private GestoEspera gestoAtual = GestoEspera.NENHUM;
        private GestoEspera ultimoGesto = GestoEspera.NENHUM;
        private long gestoInicioMs = 0;
        private long gestoFimMs = 0;
        private long proximoGestoEmMs = -1;
        private long ultimoAgachamentoMs = -1;
        private boolean bloqueada = false;

        public Maquina(Sorteio sorteio) {
            this.sorteio = sorteio != null ? sorteio : () -> Math.random();
        }

        /** Maquina com aleatoriedade do sistema. */
        public Maquina() {
            this(null);
        }

        /**
         * Atividade agora (fala dele, fala do Mix, toque, chamado
         * pelo nome): cancela o gesto de espera na hora e reinicia
         * o relógio de ociosidade.
         */
        public void registrarAtividade(long agoraMs) {
            ultimaAtividadeMs = agoraMs;
            gestoAtual = GestoEspera.NENHUM;
            gestoFimMs = agoraMs;
            proximoGestoEmMs = -1;
        }

        /** Cancela a espera já (ele foi chamado): volta ao atento. */
        public void cancelar(long agoraMs) {
            registrarAtividade(agoraMs);
        }

        /**
         * Pouso de um pulo: agachamento breve contextual (amortecer
         * o pouso), se não estiver em conversa/apontamento. Conta
         * para o intervalo mínimo do agachamento.
         */
        public void pousoDePulo(long agoraMs, boolean conversaAtiva, boolean apontando) {
            if (conversaAtiva || apontando) return;
            gestoAtual = GestoEspera.AGACHAR;
            ultimoGesto = GestoEspera.AGACHAR;
            gestoInicioMs = agoraMs;
            gestoFimMs = agoraMs + AGACHAR_POUSO_MS;
            ultimoAgachamentoMs = agoraMs;
            proximoGestoEmMs = -1;
        }

        /**
         * Gesto de espera neste instante.
         *
         * @param conversaAtiva ouvindo fala/pensando/falando (bloqueia)
         * @param apontando     apontamento/guia em curso (bloqueia)
         */
        public GestoEspera atualizar(long agoraMs, boolean conversaAtiva, boolean apontando) {
            bloqueada = conversaAtiva || apontando;
            if (bloqueada) {
                gestoAtual = GestoEspera.NENHUM;
                gestoFimMs = agoraMs;
                proximoGestoEmMs = -1;
                return gestoAtual;
            }
            if (ultimaAtividadeMs < 0) ultimaAtividadeMs = agoraMs;
            long ociosoMs = agoraMs - ultimaAtividadeMs;
            // Gesto em curso (incl. o agachamento do pouso, que não
            // espera o ocioso mínimo) termina no seu prazo.
            if (gestoAtual != GestoEspera.NENHUM) {
                if (agoraMs < gestoFimMs) return gestoAtual;
                gestoAtual = GestoEspera.NENHUM;
                proximoGestoEmMs = agoraMs + intervaloAteProximo();
                return gestoAtual;
            }
            if (ociosoMs < OCIOSO_MIN_MS) {
                return GestoEspera.NENHUM;
            }
            if (proximoGestoEmMs < 0) {
                proximoGestoEmMs = ultimaAtividadeMs + OCIOSO_MIN_MS + intervaloAteProximo();
            }
            if (agoraMs < proximoGestoEmMs) return GestoEspera.NENHUM;
            gestoAtual = sortearGesto(ociosoMs, agoraMs);
            ultimoGesto = gestoAtual;
            gestoInicioMs = agoraMs;
            gestoFimMs = agoraMs + duracaoDe(gestoAtual);
            if (gestoAtual == GestoEspera.AGACHAR) ultimoAgachamentoMs = agoraMs;
            proximoGestoEmMs = -1;
            return gestoAtual;
        }

        public GestoEspera gestoAtual() { return gestoAtual; }

        /** Progresso 0..1 do gesto atual (para a transformação suave). */
        public double progresso(long agoraMs) {
            if (gestoAtual == GestoEspera.NENHUM || gestoFimMs <= gestoInicioMs) return 0;
            double p = (agoraMs - gestoInicioMs) / (double) (gestoFimMs - gestoInicioMs);
            return Math.max(0, Math.min(1, p));
        }

        /** Tempo ocioso atual (ms desde a última atividade). */
        public long ociosoMs(long agoraMs) {
            return ultimaAtividadeMs < 0 ? 0 : agoraMs - ultimaAtividadeMs;
        }

        private long intervaloAteProximo() {
            // 4–11 s entre gestos: espaçado, sem virar distração.
            return 4000 + (long) (sorteio.proximo() * 7000);
        }

        private long duracaoDe(GestoEspera gesto) {
            switch (gesto) {
                case OLHAR_ESQUERDA:
                case OLHAR_DIREITA:
                    return 1400 + (long) (sorteio.proximo() * 800);
                case AJUSTAR_POSTURA:
                    return 900;
                case CRUZAR_BRACOS:
                    return 3500 + (long) (sorteio.proximo() * 2500);
                case ALONGAR:
                    return 2200;
                case AGACHAR:
                    return 1100;
                default:
                    return 0;
            }
        }

        private GestoEspera sortearGesto(long ociosoMs, long agoraMs) {
            boolean podeAgachar = ociosoMs >= ESPERA_LONGA_MS
                    && ultimoGesto != GestoEspera.AGACHAR
                    && (ultimoAgachamentoMs < 0
                            || agoraMs - ultimoAgachamentoMs >= AGACHAR_INTERVALO_MIN_MS);
            double r = sorteio.proximo();
            // Pesos: olhar 35%, postura 20%, cruzar 20%, alongar 15%,
            // agachar 5% (só quando pode), resto olhar de novo.
            if (r < 0.175) return GestoEspera.OLHAR_ESQUERDA;
            if (r < 0.35) return GestoEspera.OLHAR_DIREITA;
            if (r < 0.55) return GestoEspera.AJUSTAR_POSTURA;
            if (r < 0.75) return GestoEspera.CRUZAR_BRACOS;
            if (r < 0.90) return GestoEspera.ALONGAR;
            if (r < 0.95 && podeAgachar) return GestoEspera.AGACHAR;
            return GestoEspera.OLHAR_DIREITA;
        }
    }
}
