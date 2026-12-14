package br.com.rosielson.jarvisvideo;

/**
 * Lógica pura do efeito visual do Mix (a esfera/"mente" animada),
 * portada do visual "Esfera Holográfica" do Mix do PC
 * (src/jarvis/ui/visuais/esfera.js + estados do orb.html).
 *
 * Aqui fica só a matemática testável: qual estado visual vale agora,
 * os parâmetros de cada estado (agitação, mistura de cor, brilho,
 * quanto o nível de voz expande o olho), a suavização das transições,
 * a normalização do RMS do microfone e o pulso simulado da fala do
 * Mix (o TTS não entrega nível de áudio). O desenho em si fica em
 * OrbView, que só lê estes parâmetros.
 */
public class OrbAnimacao {

    /** Estados visuais da esfera (espelham os estados do orb do PC). */
    public enum EstadoVisual {
        ESPERA,     // modo conversa desligado: respiração lenta, brilho baixo
        OUVINDO,    // escutando o microfone: pulsa com o nível da voz dele
        AGUARDANDO, // esperando "sim/não": como ouvindo, com anel de atenção
        PENSANDO,   // pensando/editando: giro rápido, filamentos fortes
        FALANDO,    // Mix falando: olho pulsa no ritmo da fala
        PAUSADO     // não perturbe: apagada e lenta
    }

    /** Parâmetros de animação de um estado (valores-alvo; a View suaviza). */
    public static class Parametros {
        public double agitacao;             // 0..1: velocidade geral (giro, piscar)
        public double mistura;              // 0..1: quanto a cor do estado tinge a esfera
        public double brilho;               // 0..1: intensidade luminosa
        public int corAcento;               // ARGB da cor do estado
        public double pulsoNivel;           // quanto o nível (mic/fala) expande o olho
        public double velocidadeRespiracao; // multiplicador da respiração do olho
    }

    // Cores da paleta "aurora" do PC (esfera dourada + cores por estado).
    public static final int OURO_CLARO = 0xFFFFE3A3;
    public static final int AMBAR = 0xFFFFB23F;
    public static final int CIANO_OUVINDO = 0xFF38E1FF;
    public static final int VIOLETA_PENSANDO = 0xFF8B7CFF;
    public static final int TEAL_ESPERA = 0xFF2BA79B;
    public static final int CINZA_PAUSADO = 0xFF78909C;

    /**
     * Decide o estado visual a partir do estado da conversa e das
     * atividades fora dela (apertar-para-falar, TTS, edição por botão).
     */
    public static EstadoVisual estadoVisual(Conversa.Estado estado, boolean pensandoTransitorio,
                                            boolean ouvindoClassico, boolean falando,
                                            boolean ocupado) {
        if (estado != null && estado != Conversa.Estado.DESLIGADO) {
            switch (estado) {
                case PAUSADO: return EstadoVisual.PAUSADO;
                case PAUSADO_CONVERSA: return EstadoVisual.PAUSADO;
                case FALANDO: return EstadoVisual.FALANDO;
                case PENSANDO:
                case EXECUTANDO: return EstadoVisual.PENSANDO;
                case AGUARDANDO_CONFIRMACAO: return EstadoVisual.AGUARDANDO;
                case OUVINDO:
                    return pensandoTransitorio ? EstadoVisual.PENSANDO : EstadoVisual.OUVINDO;
                default: break;
            }
        }
        // Fora do modo conversa: a esfera ainda reage ao que está acontecendo.
        if (falando) return EstadoVisual.FALANDO;
        if (ouvindoClassico) return EstadoVisual.OUVINDO;
        if (ocupado) return EstadoVisual.PENSANDO;
        return EstadoVisual.ESPERA;
    }

    /** Parâmetros-alvo de cada estado (agitações iguais às do orb do PC). */
    public static Parametros parametros(EstadoVisual estado) {
        Parametros p = new Parametros();
        switch (estado) {
            case OUVINDO:
                p.agitacao = 0.30; p.mistura = 0.35; p.brilho = 0.90;
                p.corAcento = CIANO_OUVINDO; p.pulsoNivel = 0.35;
                p.velocidadeRespiracao = 1.15;
                break;
            case AGUARDANDO:
                p.agitacao = 0.45; p.mistura = 0.45; p.brilho = 1.00;
                p.corAcento = CIANO_OUVINDO; p.pulsoNivel = 0.30;
                p.velocidadeRespiracao = 1.35;
                break;
            case PENSANDO:
                p.agitacao = 1.00; p.mistura = 0.55; p.brilho = 1.00;
                p.corAcento = VIOLETA_PENSANDO; p.pulsoNivel = 0.0;
                p.velocidadeRespiracao = 1.60;
                break;
            case FALANDO:
                p.agitacao = 0.60; p.mistura = 1.00; p.brilho = 1.00;
                p.corAcento = AMBAR; p.pulsoNivel = 0.50;
                p.velocidadeRespiracao = 1.25;
                break;
            case PAUSADO:
                p.agitacao = 0.03; p.mistura = 0.0; p.brilho = 0.35;
                p.corAcento = CINZA_PAUSADO; p.pulsoNivel = 0.0;
                p.velocidadeRespiracao = 0.35;
                break;
            case ESPERA:
            default:
                p.agitacao = 0.08; p.mistura = 0.0; p.brilho = 0.55;
                p.corAcento = TEAL_ESPERA; p.pulsoNivel = 0.0;
                p.velocidadeRespiracao = 0.70;
                break;
        }
        return p;
    }

    /**
     * Normaliza o RMS do SpeechRecognizer (dB, tipicamente -2..10+)
     * para 0..1. Valores fora da faixa são cortados.
     */
    public static double normalizarRms(double rmsdB) {
        double n = (rmsdB + 2.0) / 12.0;
        if (n < 0) return 0;
        if (n > 1) return 1;
        return n;
    }

    /** Suavização exponencial (transições suaves entre estados). */
    public static double suavizar(double atual, double alvo, double dt, double taxa) {
        if (dt <= 0) return atual;
        return atual + (alvo - atual) * (1 - Math.exp(-dt * taxa));
    }

    /**
     * Suavização do nível de voz: sobe rápido (ataque) e desce devagar
     * (soltura), para a esfera acompanhar a fala sem tremer.
     */
    public static double suavizarNivel(double atual, double alvo, double dt) {
        double taxa = alvo > atual ? 18.0 : 5.0;
        return suavizar(atual, alvo, dt, taxa);
    }

    /**
     * Pulso simulado da fala do Mix (0..1), determinístico no tempo:
     * sílabas irregulares com pausas curtas, para o olho pulsar "falando"
     * sem precisar do nível real do TTS.
     */
    public static double pulsoFala(double tSegundos) {
        double silaba = Math.sin(tSegundos * 11.0) * 0.5 + Math.sin(tSegundos * 17.3 + 1.7) * 0.3
                + Math.sin(tSegundos * 5.1 + 0.6) * 0.2;
        double envelope = 0.55 + 0.45 * Math.sin(tSegundos * 1.9 + 0.4);
        double v = (0.5 + 0.5 * silaba) * envelope;
        if (v < 0) return 0;
        if (v > 1) return 1;
        return v;
    }

    /** Mistura duas cores ARGB (u=0 -> a, u=1 -> b). */
    public static int misturarCor(int a, int b, double u) {
        if (u < 0) u = 0;
        if (u > 1) u = 1;
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ra = (int) Math.round(aa + (ba - aa) * u);
        int rr = (int) Math.round(ar + (br - ar) * u);
        int rg = (int) Math.round(ag + (bg - ag) * u);
        int rb = (int) Math.round(ab + (bb - ab) * u);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    /** Aplica um alfa 0..1 a uma cor ARGB. */
    public static int comAlfa(int cor, double alfa) {
        if (alfa < 0) alfa = 0;
        if (alfa > 1) alfa = 1;
        return (cor & 0x00FFFFFF) | ((int) Math.round(alfa * 255) << 24);
    }

    // Piscar dos filamentos de energia (mesma curva do esfera.js).
    private static final double[] FLK_T = {0, 0.1, 0.14, 0.18, 0.4, 1};
    private static final double[] FLK_V = {0.05, 1, 0.3, 0.9, 0.1, 0.05};

    public static double piscar(double f) {
        f = f - Math.floor(f);
        for (int i = 1; i < FLK_T.length; i++) {
            if (f <= FLK_T[i]) {
                double u = (f - FLK_T[i - 1]) / (FLK_T[i] - FLK_T[i - 1]);
                return FLK_V[i - 1] + (FLK_V[i] - FLK_V[i - 1]) * u;
            }
        }
        return FLK_V[0];
    }
}
