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
 *
 * 2.2.2 (revisão do teste da 2.2.1):
 * - O turno só abre com TRANSCRIÇÃO real da fala dele. O turno "por
 *   nível" foi retirado: com o ganho do microfone, o som do vídeo do
 *   Instagram passava do limiar, abria turno falso e a vigia forçava
 *   e reconectava ("voltei") sem ele ter falado nada.
 * - O fim da fala também é percebido quando a transcrição PARA de
 *   chegar por {@link #SILENCIO_TRANSCRICAO_MS}, mesmo com barulho de
 *   fundo mantendo o nível alto (antes, barulho contínuo = "ele ainda
 *   está falando" para sempre, e o turno nunca fechava).
 * - Forçar o fim do turno agora é "fim do áudio" (audioStreamEnd +
 *   silêncio), não activityEnd: o activityEnd só vale com a detecção
 *   automática de fala DESLIGADA, e a sessão usa a automática.
 */
public final class VigiaTurno {

    private VigiaTurno() {}

    /** Silêncio dele para considerar que a fala terminou. */
    public static final long SILENCIO_FIM_FALA_MS = 700;
    /**
     * Transcrição parada por isto = a fala dele terminou, mesmo que o
     * nível do microfone continue alto (vídeo/TV ao fundo).
     */
    public static final long SILENCIO_TRANSCRICAO_MS = 2500;
    /** Sem resposta do modelo por isto (desde o fim da fala): força o fim do turno. */
    public static final long PRAZO_FORCAR_MS = 2000;
    /** Depois de forçar, sem resposta por isto: sessão morta, reconecta. */
    public static final long PRAZO_RECONECTAR_MS = 5000;
    /** Meta: primeiro áudio da resposta até isto depois do fim da fala dele. */
    public static final long META_LATENCIA_RESPOSTA_MS = 2000;
    /**
     * Mantida só por compatibilidade: desde a 2.2.2 o nível sozinho
     * NUNCA abre turno (ver o comentário da classe).
     */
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
        private long ultimaTranscricaoMs = -1;

        public void reiniciar() {
            turnoUsuarioAberto = false;
            usuarioFalando = false;
            ultimoNivelFalaMs = -1;
            fimFalaMs = -1;
            forcouEmMs = -1;
            respondeu = false;
            textoTurno = "";
            ultimaTranscricaoMs = -1;
        }

        /** Chegou transcrição da fala dele (turno dele aberto). */
        public void transcricaoUsuario(String texto, long agoraMs) {
            if (texto == null || texto.trim().isEmpty()) return;
            turnoUsuarioAberto = true;
            respondeu = false;
            textoTurno = texto.trim();
            ultimoNivelFalaMs = agoraMs;
            ultimaTranscricaoMs = agoraMs;
            fimFalaMs = -1;
            forcouEmMs = -1;
        }

        /**
         * Nível de fala dele no microfone (acima do limiar de voz).
         * 2.2.2: só acompanha o turno que a transcrição abriu — o
         * nível sozinho (barulho, vídeo, TV) nunca abre turno.
         */
        public void nivelFalaUsuario(boolean falando, long agoraMs) {
            usuarioFalando = falando;
            if (falando && turnoUsuarioAberto && !respondeu) {
                ultimoNivelFalaMs = agoraMs;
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
        /** Desde a 2.2.2 o turno nunca abre só por nível: sempre false. */
        public boolean turnoPorNivel() { return false; }
        /** Quando a fala dele terminou neste turno (-1 = ainda não). */
        public long fimFalaMs() { return fimFalaMs; }
        /** O modelo já respondeu neste turno? */
        public boolean respondeu() { return respondeu; }

        /**
         * Avalia o estado agora. FORCAR_FIM_TURNO uma única vez por
         * turno; RECONECTAR depois do segundo prazo sem resposta.
         *
         * Fim da fala = o que vier primeiro: silêncio no microfone por
         * {@link #SILENCIO_FIM_FALA_MS} ou transcrição parada por
         * {@link #SILENCIO_TRANSCRICAO_MS} (barulho de fundo não
         * segura o turno aberto para sempre).
         */
        public Acao avaliar(long agoraMs) {
            if (!turnoUsuarioAberto || respondeu) return Acao.NADA;
            if (fimFalaMs < 0) {
                long fimPorNivel = -1;
                if (!usuarioFalando && ultimoNivelFalaMs >= 0
                        && agoraMs - ultimoNivelFalaMs >= SILENCIO_FIM_FALA_MS) {
                    fimPorNivel = ultimoNivelFalaMs + SILENCIO_FIM_FALA_MS;
                }
                long fimPorTranscricao = -1;
                if (ultimaTranscricaoMs >= 0
                        && agoraMs - ultimaTranscricaoMs >= SILENCIO_TRANSCRICAO_MS) {
                    fimPorTranscricao = ultimaTranscricaoMs + SILENCIO_TRANSCRICAO_MS;
                }
                if (fimPorNivel < 0 && fimPorTranscricao < 0) return Acao.NADA;
                fimFalaMs = fimPorNivel < 0 ? fimPorTranscricao
                        : fimPorTranscricao < 0 ? fimPorNivel
                        : Math.min(fimPorNivel, fimPorTranscricao);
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
                    r.motivo = "turno fechado pela vigia (fim do áudio)";
                } else {
                    r.motivo = "modelo demorou a gerar o áudio";
                }
            }
            return r;
        }
    }
}
