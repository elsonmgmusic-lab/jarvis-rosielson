package br.com.rosielson.jarvisvideo;

/**
 * Vigia de turno da sessão Live (2.1.6), em lógica pura.
 *
 * Sintoma do teste real: "ele sempre entende o que eu estou falando,
 * mas tem hora que ele não responde" — a transcrição aparece, mas
 * nenhum turno do modelo vem. Causas possíveis: o VAD do servidor não
 * fechou o turno dele (ruído contínuo segurando o turno aberto), a
 * sessão está "viva" no socket mas morta por dentro, ou a resposta
 * foi descartada localmente.
 *
 * A vigia acompanha o turno dele (transcrição + fim da fala) e a
 * atividade do modelo (áudio tocado, texto, ferramenta). Se ele
 * falou, parou de falar e nada do modelo chegou:
 * - em ~2 s: força o fechamento do turno (activityEnd) — o servidor
 *   fecha o turno dele e responde;
 * - em mais ~5 s: a sessão é dada como morta — reconecta e o Mix diz
 *   "voltei" pedindo para ele repetir.
 * Cada turno sem resposta é registrado com o motivo.
 *
 * 2.2.1 (flutuante demorava/não respondia): os prazos caíram de
 * 6 s + 6 s para ~2 s + 5 s, o silêncio de fim de fala de 1200 ms
 * para 700 ms, e o turno também abre por NÍVEL de voz sustentado
 * (antes, sem transcrição a vigia nunca armava e a sessão zumbi
 * passava despercebida). A latência de cada turno (fim da fala →
 * transcrição final e → primeiro áudio) é medida contra a meta de
 * ~2 s, com o motivo quando passa dela.
 */
public final class VigiaTurno {

    private VigiaTurno() {}

    /** Silêncio dele para considerar que a fala terminou. */
    public static final long SILENCIO_FIM_FALA_MS = 700;
    /** Sem resposta do modelo por isto (desde o fim da fala): força o fim do turno. */
    public static final long PRAZO_FORCAR_MS = 2000;
    /** Depois de forçar, sem resposta por isto: sessão morta, reconecta. */
    public static final long PRAZO_RECONECTAR_MS = 5000;
    /** Meta: primeiro áudio da resposta até isto depois do fim da fala dele. */
    public static final long META_LATENCIA_RESPOSTA_MS = 2000;
    /** Fala sustentada por nível (sem transcrição ainda) que abre o turno. */
    public static final long FALA_POR_NIVEL_MS = 400;

    public enum Acao { NADA, FORCAR_FIM_TURNO, RECONECTAR }

    public static final class Vigia {
        private boolean turnoUsuarioAberto = false;
        private boolean usuarioFalando = false;
        private long ultimoNivelFalaMs = -1;
        private long fimFalaMs = -1;
        private long forcouEmMs = -1;
        private boolean respondeu = false;
        private String textoTurno = "";
        private long candidatoNivelDesdeMs = -1;
        private boolean turnoPorNivel = false;

        public void reiniciar() {
            turnoUsuarioAberto = false;
            usuarioFalando = false;
            ultimoNivelFalaMs = -1;
            fimFalaMs = -1;
            forcouEmMs = -1;
            respondeu = false;
            textoTurno = "";
            candidatoNivelDesdeMs = -1;
            turnoPorNivel = false;
        }

        /** Chegou transcrição da fala dele (turno dele aberto). */
        public void transcricaoUsuario(String texto, long agoraMs) {
            if (texto == null || texto.trim().isEmpty()) return;
            turnoUsuarioAberto = true;
            turnoPorNivel = false;
            respondeu = false;
            textoTurno = texto.trim();
            ultimoNivelFalaMs = agoraMs;
            fimFalaMs = -1;
        }

        /**
         * Nível de fala dele no microfone (acima do limiar de voz).
         * Fala sustentada por FALA_POR_NIVEL_MS abre o turno mesmo
         * sem transcrição (2.2.1): sessão zumbi/VAD travado não pode
         * deixar ele falando no vácuo sem a vigia perceber.
         */
        public void nivelFalaUsuario(boolean falando, long agoraMs) {
            usuarioFalando = falando;
            if (falando) {
                ultimoNivelFalaMs = agoraMs;
                fimFalaMs = -1;
                if (!turnoUsuarioAberto && !respondeu) {
                    if (candidatoNivelDesdeMs < 0) candidatoNivelDesdeMs = agoraMs;
                    if (agoraMs - candidatoNivelDesdeMs >= FALA_POR_NIVEL_MS) {
                        turnoUsuarioAberto = true;
                        turnoPorNivel = true;
                        if (textoTurno.isEmpty()) textoTurno = "(fala por nível, sem transcrição)";
                    }
                }
            } else {
                candidatoNivelDesdeMs = -1;
            }
        }

        /** O modelo fez algo visível: áudio tocado, texto ou ferramenta. */
        public void atividadeModelo(long agoraMs) {
            respondeu = true;
            turnoUsuarioAberto = false;
            forcouEmMs = -1;
            fimFalaMs = -1;
        }

        /** O servidor fechou o turno (turnComplete). */
        public void fimDeTurno(long agoraMs) {
            turnoUsuarioAberto = false;
            forcouEmMs = -1;
            fimFalaMs = -1;
        }

        /** Turno marcado como eco/ruído: não é fala dele, a vigia ignora. */
        public void turnoIgnorado() {
            turnoUsuarioAberto = false;
            forcouEmMs = -1;
            fimFalaMs = -1;
        }

        public boolean turnoAberto() { return turnoUsuarioAberto; }
        public String textoTurno() { return textoTurno; }
        /** O turno abriu por nível de voz (a transcrição ainda não chegou)? */
        public boolean turnoPorNivel() { return turnoPorNivel; }
        /** Quando a fala dele terminou neste turno (-1 = ainda não). */
        public long fimFalaMs() { return fimFalaMs; }
        /** O modelo já respondeu neste turno? */
        public boolean respondeu() { return respondeu; }

        /**
         * Avalia o estado agora. FORCAR_FIM_TURNO uma única vez por
         * turno; RECONECTAR depois do segundo prazo sem resposta.
         */
        public Acao avaliar(long agoraMs) {
            if (!turnoUsuarioAberto || respondeu) return Acao.NADA;
            if (usuarioFalando) {
                fimFalaMs = -1;
                return Acao.NADA;
            }
            if (fimFalaMs < 0) {
                if (ultimoNivelFalaMs < 0) return Acao.NADA;
                if (agoraMs - ultimoNivelFalaMs < SILENCIO_FIM_FALA_MS) return Acao.NADA;
                fimFalaMs = ultimoNivelFalaMs + SILENCIO_FIM_FALA_MS;
            }
            if (forcouEmMs < 0) {
                if (agoraMs - fimFalaMs >= PRAZO_FORCAR_MS) {
                    forcouEmMs = agoraMs;
                    return Acao.FORCAR_FIM_TURNO;
                }
                return Acao.NADA;
            }
            if (agoraMs - forcouEmMs >= PRAZO_RECONECTAR_MS) {
                turnoUsuarioAberto = false;
                forcouEmMs = -1;
                return Acao.RECONECTAR;
            }
            return Acao.NADA;
        }

        /** Há quanto tempo ele terminou de falar sem resposta (-1 = não se aplica). */
        public long esperaRespostaMs(long agoraMs) {
            if (!turnoUsuarioAberto || respondeu || fimFalaMs < 0) return -1;
            return agoraMs - fimFalaMs;
        }
    }

    /**
     * Medição de latência por turno (2.2.1): do fim da fala dele ao
     * primeiro áudio da resposta (e à transcrição final, quando há),
     * contra a meta de ~2 s. O motivo de estourar a meta sai daqui:
     * sem transcrição (VAD/servidor), transcrição lenta, modelo lento
     * ou turno forçado pela vigia.
     */
    public static final class MedidorLatencia {
        private long fimFalaMs = -1;
        private long ultimaTranscricaoMs = -1;
        private boolean forcouTurno = false;

        public void reiniciar() {
            fimFalaMs = -1;
            ultimaTranscricaoMs = -1;
            forcouTurno = false;
        }

        /** A vigia declarou o fim da fala dele neste instante. */
        public void fimDaFala(long agoraMs) {
            if (fimFalaMs < 0) fimFalaMs = agoraMs;
        }

        /** Chegou (mais um pedaço de) transcrição da fala dele. */
        public void transcricao(long agoraMs) {
            ultimaTranscricaoMs = agoraMs;
        }

        /** A vigia precisou forçar o fim do turno (activityEnd). */
        public void turnoForcado() { forcouTurno = true; }

        public static final class Resultado {
            public long latenciaAudioMs = -1;       // fim da fala -> primeiro áudio
            public long latenciaTranscricaoMs = -1; // fim da fala -> transcrição final
            public boolean dentroDaMeta = false;
            public String motivo = "";
        }

        /** Primeiro áudio da resposta chegou: fecha a conta do turno. */
        public Resultado primeiroAudio(long agoraMs) {
            Resultado r = new Resultado();
            if (fimFalaMs < 0) return r;
            r.latenciaAudioMs = agoraMs - fimFalaMs;
            if (ultimaTranscricaoMs >= fimFalaMs) {
                r.latenciaTranscricaoMs = ultimaTranscricaoMs - fimFalaMs;
            }
            r.dentroDaMeta = r.latenciaAudioMs <= META_LATENCIA_RESPOSTA_MS;
            if (!r.dentroDaMeta) {
                if (ultimaTranscricaoMs < 0) {
                    r.motivo = "sem transcrição do servidor (VAD/sessão)";
                } else if (r.latenciaTranscricaoMs > META_LATENCIA_RESPOSTA_MS * 3 / 5) {
                    r.motivo = "transcrição lenta do servidor";
                } else if (forcouTurno) {
                    r.motivo = "turno fechado pela vigia (activityEnd)";
                } else {
                    r.motivo = "modelo demorou a gerar o áudio";
                }
            }
            return r;
        }
    }
}
