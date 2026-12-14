package br.com.rosielson.jarvisvideo;

/**
 * Decisões puras da captura de tela (2.1.6): o que fazer quando a
 * captura falha, como reconhecer um quadro preto (transição de tela)
 * e o tamanho do VirtualDisplay em cada tentativa.
 *
 * Sintoma do teste real: "deu um erro na hora que ele foi tentar
 * capturar a tela". Sem código de etapa, o erro era genérico. Agora
 * cada falha sai com etapa+código e a decisão de repetir (com
 * consentimento novo, uma vez) é tomada aqui, testável.
 */
public final class CapturaLogica {

    private CapturaLogica() {}

    // Códigos de falha da captura (etapa onde quebrou).
    public static final String COD_TOKEN_INVALIDO = "TOKEN_INVALIDO";
    public static final String COD_VD_FALHOU = "VD_FALHOU";
    public static final String COD_TIMEOUT_QUADRO = "TIMEOUT_QUADRO";
    public static final String COD_PROJECAO_ENCERRADA = "PROJECAO_ENCERRADA";
    public static final String COD_SERVICO = "SERVICO";
    public static final String COD_CONVERSAO = "CONVERSAO";
    public static final String COD_SEM_PERMISSAO = "SEM_PERMISSAO";

    public enum Decisao { TENTAR_NOVO_CONSENTIMENTO, DESISTIR }

    /**
     * Depois de uma falha de captura, vale pedir o consentimento de
     * novo (uma vez)? Token inválido, VirtualDisplay recusado, quadro
     * que não veio e projeção encerrada pelo sistema costumam se
     * resolver com um consentimento fresco. Sem permissão (ele tocou
     * em "não") nunca insiste.
     */
    public static Decisao decidirAposFalha(String codigo, boolean jaTentouDeNovo) {
        if (jaTentouDeNovo || codigo == null) return Decisao.DESISTIR;
        switch (codigo) {
            case COD_TOKEN_INVALIDO:
            case COD_VD_FALHOU:
            case COD_TIMEOUT_QUADRO:
            case COD_PROJECAO_ENCERRADA:
            case COD_SERVICO:
                return Decisao.TENTAR_NOVO_CONSENTIMENTO;
            default:
                return Decisao.DESISTIR;
        }
    }

    /**
     * Quadro preto? Amostras de pixels (ARGB) todas praticamente
     * pretas = transição de tela ou conteúdo protegido ainda não
     * desenhado: espera o próximo quadro em vez de entregar preto.
     */
    public static boolean ehQuadroPreto(int[] amostrasArgb) {
        if (amostrasArgb == null || amostrasArgb.length == 0) return false;
        for (int argb : amostrasArgb) {
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            if (r > 8 || g > 8 || b > 8) return false;
        }
        return true;
    }

    /**
     * Tamanho do VirtualDisplay por tentativa: 1ª no tamanho real da
     * tela; se o VirtualDisplay for recusado, 2ª reduzida (largura
     * máxima 720) — alguns aparelhos recusam VD em resolução cheia
     * com a bolinha sobreposta.
     */
    public static int[] tamanhoVirtualDisplay(int larguraTela, int alturaTela, int tentativa) {
        int w = Math.max(1, larguraTela);
        int h = Math.max(1, alturaTela);
        if (tentativa <= 1 || w <= 720) return new int[]{w, h};
        int novaAltura = Math.max(1, Math.round(h * (720f / w)));
        return new int[]{720, novaAltura};
    }

    // ---------- tela inteira de verdade (2.2.1) ----------

    /** Código: ele compartilhou só um aplicativo no acompanhamento. */
    public static final String COD_APP_UNICO = "APP_UNICO";

    /**
     * O pedido de captura deve preselecionar a tela inteira? No
     * Android 14+ sim, sempre: createConfigForDefaultDisplay faz o
     * diálogo abrir em "Tela inteira". Antes do 14 o diálogo padrão
     * já é a tela inteira (o seletor de aplicativo não existe).
     */
    public static boolean usarConfigTelaInteira(int sdkInt) {
        return sdkInt >= 34;
    }

    public enum InicioAcompanhamento {
        /** Consentimento novo de tela inteira (único caminho válido). */
        PEDIR_CONSENTIMENTO_TELA_INTEIRA
    }

    /**
     * Como o acompanhamento pode começar (2.2.1): SEMPRE com um
     * consentimento novo de tela inteira. O token guardado do
     * "permitir tudo" nunca inicia acompanhamento — o modo dele é
     * desconhecido (ele pode ter escolhido um aplicativo só no
     * diálogo) e app único não percebe troca de aplicativo. O token
     * guardado continua valendo só para a leitura avulsa.
     */
    public static InicioAcompanhamento decidirInicioAcompanhamento(
            boolean temTokenGuardado, int sdkInt) {
        return InicioAcompanhamento.PEDIR_CONSENTIMENTO_TELA_INTEIRA;
    }

    /** O token guardado pode iniciar o acompanhamento? Nunca (modo desconhecido). */
    public static boolean tokenGuardadoPodeIniciarAcompanhamento() {
        return false;
    }

    public enum ModoConteudo { TELA_INTEIRA, APP_UNICO, INDETERMINADO }

    /**
     * Classifica um onCapturedContentResize (2.2.1): resize sozinho
     * NÃO é app único — rotação da tela inteira também redimensiona.
     * Conteúdo igual à tela (em qualquer orientação, tolerância de
     * 2%) é tela inteira; conteúdo consistentemente menor que a tela
     * (área <= 90% em resizes seguidos, ou <= 75% de uma vez) é app
     * único; o resto é indeterminado e não gera aviso.
     */
    public static ModoConteudo classificarResize(int larguraConteudo, int alturaConteudo,
                                                 int larguraTela, int alturaTela,
                                                 int resizesMenoresSeguidos) {
        if (larguraConteudo <= 0 || alturaConteudo <= 0
                || larguraTela <= 0 || alturaTela <= 0) return ModoConteudo.INDETERMINADO;
        if (casaComTela(larguraConteudo, alturaConteudo, larguraTela, alturaTela)
                || casaComTela(larguraConteudo, alturaConteudo, alturaTela, larguraTela)) {
            return ModoConteudo.TELA_INTEIRA;
        }
        double areaConteudo = (double) larguraConteudo * alturaConteudo;
        double areaTela = (double) larguraTela * alturaTela;
        double fracao = areaConteudo / areaTela;
        if (fracao <= 0.75) return ModoConteudo.APP_UNICO;
        if (fracao <= 0.90 && resizesMenoresSeguidos >= 2) return ModoConteudo.APP_UNICO;
        return ModoConteudo.INDETERMINADO;
    }

    private static boolean casaComTela(int larguraConteudo, int alturaConteudo,
                                       int larguraTela, int alturaTela) {
        return Math.abs(larguraConteudo - larguraTela) <= Math.max(2, larguraTela * 0.02)
                && Math.abs(alturaConteudo - alturaTela) <= Math.max(2, alturaTela * 0.02);
    }

    /**
     * O leitor de quadros precisa ser recriado neste resize? Só
     * quando o tamanho do conteúdo mudou de verdade (rotação): o
     * VirtualDisplay muda de tamanho e o ImageReader acompanha.
     */
    public static boolean deveRecriarLeitor(int larguraAtual, int alturaAtual,
                                            int larguraNova, int alturaNova) {
        return larguraNova > 0 && alturaNova > 0
                && (larguraNova != larguraAtual || alturaNova != alturaAtual);
    }

    public enum AcaoModoProjecao { NADA, AVISAR, REPEDIR_TELA_INTEIRA }

    /**
     * O que fazer com o modo concedido: acompanhamento com app único
     * pede a tela inteira de novo (uma vez); leitura avulsa com app
     * único só avisa; tela inteira não faz nada.
     */
    public static AcaoModoProjecao decidirAposModoProjecao(boolean telaInteira,
                                                           boolean acompanhamento,
                                                           boolean jaPediuDeNovo) {
        if (telaInteira) return AcaoModoProjecao.NADA;
        if (acompanhamento && !jaPediuDeNovo) return AcaoModoProjecao.REPEDIR_TELA_INTEIRA;
        return AcaoModoProjecao.AVISAR;
    }

    /**
     * Leitura avulsa com o acompanhamento ativo reutiliza a sessão
     * viva (quadro atual) — nunca cria projeção paralela, que no
     * Android derrubaria a sessão contínua.
     */
    public static boolean reutilizarSessaoViva(boolean acompanhamentoAtivo) {
        return acompanhamentoAtivo;
    }

    /** Mensagem falada curta para cada código (o detalhe técnico vai no registro). */
    public static String mensagemFalada(String codigo) {
        if (codigo == null) return "deu um erro na leitura da tela";
        switch (codigo) {
            case COD_TOKEN_INVALIDO: return "a permissão de tela venceu";
            case COD_VD_FALHOU: return "o Android não abriu a captura";
            case COD_TIMEOUT_QUADRO: return "a tela não respondeu a tempo";
            case COD_PROJECAO_ENCERRADA: return "a leitura da tela foi interrompida";
            case COD_SERVICO: return "não consegui iniciar a leitura da tela";
            case COD_CONVERSAO: return "não consegui montar a imagem da tela";
            case COD_SEM_PERMISSAO: return "permissão de leitura da tela não concedida";
            default: return "deu um erro na leitura da tela";
        }
    }
}
