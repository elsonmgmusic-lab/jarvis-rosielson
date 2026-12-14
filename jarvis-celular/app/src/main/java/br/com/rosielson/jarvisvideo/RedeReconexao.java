package br.com.rosielson.jarvisvideo;

/**
 * Reconexão automática da Live quando a rede volta, em lógica pura.
 *
 * Sintoma (teste real 2026-12-13, 22:05): a internet dele caiu de
 * verdade (falha de DNS), a queda para a conversa reserva funcionou —
 * mas voltar para a inteligência completa exigia ele tocar no botão.
 * Agora: se a conversa continua ligada e a queda foi de rede, a volta
 * da rede religa a Live sozinha, com espera crescente entre tentativas.
 */
public final class RedeReconexao {

    private RedeReconexao() {}

    /** Intervalo da vigia periódica enquanto espera a rede voltar. */
    public static final long INTERVALO_VIGIA_MS = 20_000;
    /** Tentativas automáticas seguidas antes de parar de insistir. */
    public static final int MAX_TENTATIVAS = 6;

    /** A queda foi de rede (vale reconectar sozinho quando a rede voltar)? */
    public static boolean quedaFoiDeRede(DiagnosticoConexao.Resultado diagnostico) {
        if (diagnostico == null || diagnostico.sucesso) return false;
        switch (diagnostico.tipo) {
            case DNS:
            case CONEXAO:
            case TEMPO_ESGOTADO:
            case TLS:
            case SEM_REDE_CONFIRMADO:
            case REDE_NAO_CONFIRMADA:
                return true;
            case SERVIDOR:
                // LIVE_ESGOTADA por DNS/conexão também é rede (o detalhe traz o último erro).
                return diagnostico.liveEsgotada()
                        && diagnostico.detalheTecnico != null
                        && (diagnostico.detalheTecnico.contains("DNS")
                        || diagnostico.detalheTecnico.contains("UnknownHost")
                        || diagnostico.detalheTecnico.contains("CONEXAO")
                        || diagnostico.detalheTecnico.contains("Socket"));
            default:
                return false;
        }
    }

    /**
     * Deve religar a Live agora?
     *
     * @param conversaLigada   ele continua na conversa (não desligou)
     * @param liveAtiva        a Live já está ativa/conectando
     * @param caiuPorRede      a última queda foi de rede
     * @param redeTentavel     a foto da rede permite tentar (ou a rede voltou)
     * @param tentativas       reconexões automáticas já feitas seguidas
     * @param temChave         há chave do Google salva
     */
    public static boolean deveReconectar(boolean conversaLigada, boolean liveAtiva,
                                         boolean caiuPorRede, boolean redeTentavel,
                                         int tentativas, boolean temChave) {
        return conversaLigada && !liveAtiva && caiuPorRede && redeTentavel
                && temChave && tentativas < MAX_TENTATIVAS;
    }

    /** Espera antes da próxima tentativa automática (crescente, com teto). */
    public static long esperaMs(int tentativas) {
        if (tentativas <= 0) return 0;
        long espera = INTERVALO_VIGIA_MS * tentativas;
        return Math.min(espera, 120_000);
    }
}
