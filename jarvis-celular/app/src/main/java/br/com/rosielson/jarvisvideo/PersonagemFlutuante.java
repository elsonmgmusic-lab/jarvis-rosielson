package br.com.rosielson.jarvisvideo;

/**
 * Personagem flutuante (2.1.8): lógica pura do avatar do Rosielson em
 * pé sobre os outros aplicativos, no lugar da bolinha. O personagem
 * anda até o ponto explicado da tela, para ao lado sem cobrir o
 * elemento, aponta com um marcador luminoso, mexe a boca conforme a
 * amplitude da fala e volta para onde estava. Toque abre o app;
 * toque longo pausa/retoma (igual à bolinha).
 *
 * A imagem é um recorte com fundo transparente (assets/personagem.png,
 * 304x900). A boca animada é desenhada sobre o recorte no ponto
 * medido da imagem (frações abaixo): fechada, some (fica a boca da
 * foto); aberta, desenha o interior da boca conforme a amplitude do
 * áudio de saída — PCM real na Live e na voz do Gemini, envelope por
 * texto na voz do celular (que não expõe amplitude).
 */
public final class PersonagemFlutuante {

    private PersonagemFlutuante() {}

    // Boca na imagem do personagem desenhado (frações da largura/altura
    // do sprite 580x866; todos os sprites alinhados pela boca na 2.1.9).
    public static final double BOCA_X = 0.503;
    public static final double BOCA_Y = 0.197;
    /** Largura dos lábios como fração da largura da imagem. */
    public static final double BOCA_LARGURA = 0.110;
    /** Altura máxima da abertura como fração da largura dos lábios. */
    public static final double BOCA_ALTURA_MAX = 0.30;
    /** Abertura abaixo disto é boca fechada (fica a boca do desenho). */
    public static final double BOCA_MORTA = 0.10;
    /** Proporção do sprite (largura/altura = 580/866). */
    public static final double PROPORCAO = 580.0 / 866.0;

    public static final int ALTURA_PADRAO_DP = 170;
    public static final int ALTURA_MIN_DP = 96;
    public static final int ALTURA_MAX_DP = 260;
    public static final int PASSO_DP = 28;

    /** Novo tamanho ao pedir "fica menor/maior" (um passo, dentro dos limites). */
    public static int tamanhoAjustado(int atualDp, boolean maior) {
        int novo = atualDp + (maior ? PASSO_DP : -PASSO_DP);
        return Math.max(ALTURA_MIN_DP, Math.min(ALTURA_MAX_DP, novo));
    }

    public static int limitarTamanho(int dp) {
        return Math.max(ALTURA_MIN_DP, Math.min(ALTURA_MAX_DP, dp));
    }

    /** Largura da janela para uma altura dada, mantendo a proporção do recorte. */
    public static int larguraParaAltura(int alturaPx) {
        return Math.max(24, (int) Math.round(alturaPx * PROPORCAO));
    }

    /**
     * Onde o personagem para para apontar um ponto (px,py) da tela: ao
     * lado do elemento, sem cobri-lo. Prefere o lado com mais espaço
     * (ponto na metade direita → personagem à esquerda do ponto, e
     * vice-versa); se não couber, troca de lado. A altura alinha a
     * cabeça perto do ponto (topo do personagem um pouco acima).
     * Devolve {x, y, lado}: lado -1 = personagem à esquerda do ponto
     * (aponta para a direita), +1 = à direita (aponta para a esquerda).
     */
    public static int[] destinoAoLado(int px, int py, int telaW, int telaH,
                                      int charW, int charH, int margemPx) {
        boolean prefereEsquerda = px > telaW / 2;
        int xEsq = px - charW - margemPx;
        int xDir = px + margemPx;
        int x;
        int lado;
        if (prefereEsquerda) {
            if (xEsq >= 4) { x = xEsq; lado = -1; }
            else { x = xDir; lado = 1; }
        } else {
            if (xDir + charW <= telaW - 4) { x = xDir; lado = 1; }
            else { x = xEsq; lado = -1; }
        }
        int y = py - (int) Math.round(charH * 0.30);
        int[] limitado = EstadoBolha.limitarPosicaoWH(x, y, telaW, telaH, charW, charH);
        return new int[]{limitado[0], limitado[1], lado};
    }

    /** Virado para a direita quando anda para a direita (espelha o desenho). */
    public static boolean viradoParaDireita(int xAtual, int xDestino) {
        return xDestino >= xAtual;
    }

    /** Duração da caminhada: mais longe, mais tempo (com teto para não demorar). */
    public static long duracaoMovimentoMs(int distanciaPx, float densidade) {
        double distDp = distanciaPx / Math.max(0.5f, densidade);
        long ms = 380 + Math.round(distDp * 1.1);
        return Math.max(380, Math.min(1500, ms));
    }

    /** Distância entre dois pontos (px). */
    public static int distancia(int x1, int y1, int x2, int y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        return (int) Math.round(Math.sqrt(dx * dx + dy * dy));
    }

    /**
     * Abertura da boca a partir da amplitude do áudio (0..1), com
     * suavização: abre rápido no ataque da sílaba e fecha um pouco
     * mais devagar, para não tremer. Amplitude baixa (silêncio/pausa)
     * fecha a boca.
     */
    public static double aberturaBoca(double amplitude, double aberturaAnterior) {
        double alvo = (amplitude - 0.07) * 2.0;
        alvo = Math.max(0, Math.min(1, alvo));
        // Abre no ataque da sílaba e fecha mais devagar (sem tremer
        // nem "estalar" fechada entre sílabas).
        double passo = alvo > aberturaAnterior ? 0.55 : 0.18;
        return aberturaAnterior + (alvo - aberturaAnterior) * passo;
    }

    /**
     * Abertura que vai para o desenho: zona morta (boca fechada =
     * boca do desenho, nada desenhado por cima) e curva suave
     * (smoothstep) para a abertura crescer de forma natural.
     */
    public static double aberturaVisual(double abertura) {
        double a = Math.max(0, Math.min(1, abertura));
        if (a <= BOCA_MORTA) return 0;
        double t = (a - BOCA_MORTA) / (1.0 - BOCA_MORTA);
        return t * t * (3 - 2 * t);
    }

    /** Altura da abertura desenhada (px) para uma janela de larguraPx. */
    public static double alturaBocaPx(int larguraPx, double abertura) {
        return BOCA_LARGURA * larguraPx * BOCA_ALTURA_MAX * aberturaVisual(abertura);
    }

    /** Largura da abertura desenhada (px): cresce um pouco ao abrir. */
    public static double larguraAberturaPx(int larguraPx, double abertura) {
        return BOCA_LARGURA * larguraPx * (0.44 + 0.14 * aberturaVisual(abertura));
    }

    /**
     * Envelope de amplitude de um PCM 16-bit mono: RMS por janela,
     * normalizado 0..1. É o que sincroniza a boca com a fala de
     * verdade (Live usa o nível por trecho; a voz do Gemini usa este
     * envelope sobre o áudio inteiro).
     */
    public static double[] envelopePcm(byte[] pcm, int taxa, int janelaMs) {
        if (pcm == null || pcm.length < 2 || taxa <= 0) return new double[0];
        int amostrasJanela = Math.max(1, taxa * janelaMs / 1000);
        int totalAmostras = pcm.length / 2;
        int janelas = Math.max(1, (totalAmostras + amostrasJanela - 1) / amostrasJanela);
        double[] envelope = new double[janelas];
        for (int j = 0; j < janelas; j++) {
            int inicio = j * amostrasJanela;
            int fim = Math.min(totalAmostras, inicio + amostrasJanela);
            double soma = 0;
            for (int i = inicio; i < fim; i++) {
                int amostra = (pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8);
                double v = amostra / 32768.0;
                soma += v * v;
            }
            double rms = Math.sqrt(soma / Math.max(1, fim - inicio));
            envelope[j] = Math.max(0, Math.min(1, rms * 3.2));
        }
        return envelope;
    }

    /**
     * Envelope estimado a partir do texto (voz do celular, sem acesso
     * à amplitude): sílabas alternam abertura, vogais abrem mais, e a
     * boca fecha nas vírgulas e pontos. Janelas de janelaMs.
     */
    public static double[] envelopeTexto(String texto, int janelaMs) {
        if (texto == null || texto.trim().isEmpty()) return new double[0];
        java.util.List<Double> janelas = new java.util.ArrayList<>();
        String[] palavras = texto.trim().split("\\s+");
        int janela = 0;
        for (String palavra : palavras) {
            // ~3 janelas por sílaba (sílaba ≈ 150 ms com janela de 50 ms)
            int silabas = Math.max(1, contarSilabas(palavra));
            for (int s = 0; s < silabas; s++) {
                double abertura = 0.45 + 0.4 * Math.abs(Math.sin((janela + s) * 1.7));
                for (int k = 0; k < 3; k++) {
                    janelas.add(k == 2 ? abertura * 0.35 : abertura);
                }
                janela++;
            }
            // pausa entre palavras e nas pontuações (boca fecha)
            janelas.add(0.05);
            char fim = palavra.charAt(palavra.length() - 1);
            if (fim == ',' || fim == ';' || fim == ':') {
                janelas.add(0.0); janelas.add(0.0);
            } else if (fim == '.' || fim == '!' || fim == '?') {
                janelas.add(0.0); janelas.add(0.0); janelas.add(0.0); janelas.add(0.0);
            }
        }
        double[] envelope = new double[janelas.size()];
        for (int i = 0; i < envelope.length; i++) envelope[i] = janelas.get(i);
        return envelope;
    }

    private static int contarSilabas(String palavra) {
        int grupos = 0;
        boolean emVogal = false;
        String p = palavra.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            boolean vogal = "aeiouáéíóúâêôãõà".indexOf(c) >= 0;
            if (vogal && !emVogal) grupos++;
            emVogal = vogal;
        }
        return Math.max(1, grupos);
    }

    /** Centro e largura da boca em px para uma janela de larguraPx x alturaPx. */
    public static double[] posicaoBocaPx(int larguraPx, int alturaPx) {
        return posicaoBocaPx(larguraPx, alturaPx, false);
    }

    /** Idem, para o sprite espelhado (apontando para o outro lado). */
    public static double[] posicaoBocaPx(int larguraPx, int alturaPx, boolean espelhado) {
        double x = espelhado ? (1.0 - BOCA_X) : BOCA_X;
        return new double[]{x * larguraPx, BOCA_Y * alturaPx, BOCA_LARGURA * larguraPx};
    }

    // ---------- poses desenhadas (2.1.9) ----------

    /** Sprites do personagem desenhado (assets/personagem*.png). */
    public enum Pose { BASE, APONTAR, EXPLICAR, POSITIVO }

    /**
     * Pose do sprite para o gesto atual: apontando usa o braço
     * estendido; explicando alterna mãos gesticulando e repouso no
     * ritmo das frases (fase 0..1); positivo faz o polegar;
     * comemorando gesticula com as duas mãos (o corpo pula junto);
     * pensando/ouvindo fica na pose base (a inclinação da cabeça
     * mostra o estado).
     */
    public static Pose posePara(Gesto gesto, double fase, int lado) {
        if (gesto == null) return Pose.BASE;
        switch (gesto) {
            case APONTANDO: return Pose.APONTAR;
            case POSITIVO: return Pose.POSITIVO;
            case COMEMORANDO: return Pose.EXPLICAR;
            case EXPLICANDO:
                return Math.sin(fase * Math.PI * 2) >= 0 ? Pose.EXPLICAR : Pose.BASE;
            default: return Pose.BASE;
        }
    }

    /**
     * O sprite de apontar aponta para a direita da imagem; para
     * apontar para a esquerda usa o sprite espelhado.
     * lado: -1 ponto à direita do personagem, +1 à esquerda.
     */
    public static boolean espelhadoPara(Gesto gesto, int lado) {
        return gesto == Gesto.APONTANDO && lado > 0;
    }

    /** Expressão/postura por estado: inclinação da cabeça e balanço. */
    public static final class Expressao {
        public double inclinacaoGraus;   // inclinação lateral da cabeça/corpo
        public double balancoAmpGraus;   // amplitude do balanço (ouvindo/respirando)
        public double balancoPeriodoMs;  // período do balanço
        public double respiracaoEscala;  // amplitude da "respiração" (escala)
        public boolean bocaAtiva;        // boca mexe neste estado
    }

    public static Expressao expressao(EstadoBolha.Estado estado) {
        Expressao e = new Expressao();
        if (estado == null) estado = EstadoBolha.Estado.OUVINDO;
        switch (estado) {
            case FALANDO:
                e.inclinacaoGraus = 0;
                e.balancoAmpGraus = 0.8;
                e.balancoPeriodoMs = 900;
                e.respiracaoEscala = 0.006;
                e.bocaAtiva = true;
                break;
            case PENSANDO:
            case CONECTANDO:
                e.inclinacaoGraus = 5;
                e.balancoAmpGraus = 1.6;
                e.balancoPeriodoMs = 2400;
                e.respiracaoEscala = 0.010;
                e.bocaAtiva = false;
                break;
            case OLHANDO_TELA:
                e.inclinacaoGraus = -3;
                e.balancoAmpGraus = 0.6;
                e.balancoPeriodoMs = 2000;
                e.respiracaoEscala = 0.008;
                e.bocaAtiva = false;
                break;
            case PAUSADO:
                e.inclinacaoGraus = 0;
                e.balancoAmpGraus = 0.2;
                e.balancoPeriodoMs = 3200;
                e.respiracaoEscala = 0.004;
                e.bocaAtiva = false;
                break;
            case OUVINDO:
            default:
                e.inclinacaoGraus = 0;
                e.balancoAmpGraus = 1.2;
                e.balancoPeriodoMs = 1800;
                e.respiracaoEscala = 0.010;
                e.bocaAtiva = false;
                break;
        }
        return e;
    }

    /**
     * Inclinação ao apontar: o personagem se inclina na direção do
     * ponto (lado -1: ponto à direita dele → inclina para a direita).
     */
    public static double inclinacaoApontando(int lado) {
        return lado < 0 ? 6 : -6;
    }

    // ---------- gestos dos braços (2.1.8) ----------

    public enum Gesto { NENHUM, EXPLICANDO, APONTANDO, POSITIVO, PENSANDO, COMEMORANDO }

    /**
     * Gesto a partir do estado e de um gesto especial temporário
     * (positivo/comemoração têm prioridade curta; apontar vem do
     * apontamento; pensando do estado; falando gesticula explicando).
     */
    public static Gesto gestoPara(EstadoBolha.Estado estado, boolean apontando,
                                  Gesto especial) {
        if (especial == Gesto.POSITIVO || especial == Gesto.COMEMORANDO) return especial;
        if (apontando) return Gesto.APONTANDO;
        if (estado == EstadoBolha.Estado.PENSANDO
                || estado == EstadoBolha.Estado.CONECTANDO
                || estado == EstadoBolha.Estado.OLHANDO_TELA) return Gesto.PENSANDO;
        if (estado == EstadoBolha.Estado.FALANDO) return Gesto.EXPLICANDO;
        return Gesto.NENHUM;
    }

    /** O texto falado é uma confirmação/conquista? (dispara polegar/comemoração) */
    public static Gesto gestoDoTexto(String texto) {
        if (texto == null) return Gesto.NENHUM;
        String f = texto.toLowerCase(java.util.Locale.ROOT);
        if (f.contains("deu certo") || f.contains("consegui") || f.contains("pronto")
                || f.contains("concluído") || f.contains("concluido") || f.contains("feito")
                || f.contains("funcionou") || f.contains("vendeu") || f.contains("venda")) {
            return Gesto.POSITIVO;
        }
        return Gesto.NENHUM;
    }

    /**
     * Ângulos dos braços desenhados: {braçoEsq, antebraçoEsq, braçoDir,
     * antebraçoDir} em graus (0 = para baixo, positivo = afastando do
     * corpo para fora/cima). fase 0..1 anima o ritmo da fala.
     * lado: -1 ponto à direita do personagem, +1 à esquerda.
     */
    public static double[] angulosBracos(Gesto gesto, double fase, int lado) {
        double ritmo = Math.sin(fase * Math.PI * 2);
        switch (gesto) {
            case EXPLICANDO:
                // mãos acompanhando o ritmo das frases, alternando
                return new double[]{18 + ritmo * 10, 25 + ritmo * 14,
                        18 - ritmo * 10, 25 - ritmo * 14};
            case APONTANDO:
                // braço do lado do ponto estendido; o outro relaxado
                return lado < 0
                        ? new double[]{10, 15, 82, 6}
                        : new double[]{82, 6, 10, 15};
            case POSITIVO:
                // braço direito levantado com polegar; esquerdo relaxado
                return new double[]{12, 18, 55, 95};
            case PENSANDO:
                // mão no queixo: antebraço direito dobrado para cima
                return new double[]{8, 20, 30, 128};
            case COMEMORANDO:
                // os dois braços para cima, balançando
                return new double[]{150 + ritmo * 8, 10, 150 - ritmo * 8, 10};
            case NENHUM:
            default:
                return new double[]{6, 10, 6, 10};
        }
    }

    /** Ombros na imagem (frações): {xEsq, yEsq, xDir, yDir}. */
    public static final double[] OMBROS = {0.170, 0.238, 0.830, 0.238};
    /** Comprimento do braço+antebraço como fração da altura da imagem. */
    public static final double COMPRIMENTO_BRACO = 0.300;

    // ---------- pulo de entrada/saída (2.1.8) ----------

    /**
     * Altura do arco do pulo (fração 0..1 do salto): sobe rápido,
     * plana no topo e desce — parábola simples sobre a fração do tempo.
     */
    public static double arcoPulo(double fracao) {
        double f = Math.max(0, Math.min(1, fracao));
        return 4 * f * (1 - f);
    }

    /** Quique ao pousar: escala vertical (amassa e volta) após o pouso. */
    public static double quiquePouso(double fracao) {
        double f = Math.max(0, Math.min(1, fracao));
        return 1.0 - 0.10 * Math.sin(f * Math.PI) * (1 - f * 0.4);
    }
}
