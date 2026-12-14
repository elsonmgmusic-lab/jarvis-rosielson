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
 * - em ~6 s: força o fechamento do turno (activityEnd) — o servidor
 *   fecha o turno dele e responde;
 * - em ~12 s: a sessão é dada como morta — reconecta e o Mix diz
 *   "voltei" pedindo para ele repetir.
 * Cada turno sem resposta é registrado com o motivo.
 */
public final class VigiaTurno {

    private VigiaTurno() {}

    /** Silêncio dele para considerar que a fala terminou. */
    public static final long SILENCIO_FIM_FALA_MS = 1200;
    /** Sem resposta do modelo por isto (desde o fim da fala): força o fim do turno. */
    public static final long PRAZO_FORCAR_MS = 6000;
    /** Depois de forçar, sem resposta por isto: sessão morta, reconecta. */
    public static final long PRAZO_RECONECTAR_MS = 6000;

    public enum Acao { NADA, FORCAR_FIM_TURNO, RECONECTAR }

    public static final class Vigia {
        private boolean turnoUsuarioAberto = false;
        private boolean usuarioFalando = false;
        private long ultimoNivelFalaMs = -1;
        private long fimFalaMs = -1;
        private long forcouEmMs = -1;
        private boolean respondeu = false;
        private String textoTurno = "";

        public void reiniciar() {
            turnoUsuarioAberto = false;
            usuarioFalando = false;
            ultimoNivelFalaMs = -1;
            fimFalaMs = -1;
            forcouEmMs = -1;
            respondeu = false;
            textoTurno = "";
        }

        /** Chegou transcrição da fala dele (turno dele aberto). */
        public void transcricaoUsuario(String texto, long agoraMs) {
            if (texto == null || texto.trim().isEmpty()) return;
            turnoUsuarioAberto = true;
            respondeu = false;
            textoTurno = texto.trim();
            ultimoNivelFalaMs = agoraMs;
            fimFalaMs = -1;
        }

        /** Nível de fala dele no microfone (acima do limiar de voz). */
        public void nivelFalaUsuario(boolean falando, long agoraMs) {
            usuarioFalando = falando;
            if (falando) {
                ultimoNivelFalaMs = agoraMs;
                fimFalaMs = -1;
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
}
