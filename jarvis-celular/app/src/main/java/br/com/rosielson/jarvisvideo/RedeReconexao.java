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

    // ---------- sessão quente em segundo plano (2.2.1) ----------

    /** Idade da sessão a partir da qual vale renovar preventivamente. */
    public static final long IDADE_RECONEXAO_PREVENTIVA_MS = 8 * 60_000;
    /** Silêncio (sem fala dele nem do Mix) mínimo para renovar sem cortar ninguém. */
    public static final long SILENCIO_PARA_RENOVAR_MS = 3000;
    /** goAway pendente: prazo máximo para fechar mesmo com conversa em curso. */
    public static final long PRAZO_GOAWAY_MS = 15_000;
    /** Ping sem nenhum quadro de volta por isto: sessão zumbi. */
    public static final long PING_SEM_RESPOSTA_MS = 20_000;
    /** Sem conexão por isto (Mix ligado): a vigia do serviço força a reconexão. */
    public static final long SEM_CONEXAO_PARA_FORCAR_MS = 15_000;
    /** Intervalo mínimo entre reconexões forçadas pela vigia do serviço. */
    public static final long INTERVALO_FORCAR_MS = 30_000;

    /**
     * Deve renovar a sessão agora (preventivamente ou por goAway)?
     * Só em janela segura: ninguém falando, nenhum turno dele aberto
     * e um respiro de silêncio — nunca corta fala no meio. Com
     * goAway pendente, o prazo máximo manda fechar mesmo assim (o
     * servidor vai derrubar de qualquer jeito; fechar antes com o
     * handle de retomada é melhor que cair no meio da frase).
     */
    public static boolean deveRenovarSessao(long idadeSessaoMs, boolean mixFalando,
                                            boolean turnoUsuarioAberto,
                                            long msDesdeUltimaFala,
                                            boolean goAwayPendente, long msDesdeGoAway) {
        if (goAwayPendente && msDesdeGoAway >= PRAZO_GOAWAY_MS) return true;
        boolean janelaSegura = !mixFalando && !turnoUsuarioAberto
                && msDesdeUltimaFala >= SILENCIO_PARA_RENOVAR_MS;
        if (!janelaSegura) return false;
        return goAwayPendente || idadeSessaoMs >= IDADE_RECONEXAO_PREVENTIVA_MS;
    }

    /**
     * Sessão zumbi: ping enviado e nenhum quadro (nem pong) de volta
     * dentro do prazo. Sem ping pendente, silêncio sozinho não mata a
     * sessão (ele pode ficar quieto ouvindo).
     */
    public static boolean sessaoMortaPorSilencio(long agoraMs, long ultimoQuadroMs,
                                                 long ultimoPingMs) {
        if (ultimoPingMs <= 0) return false;
        if (ultimoQuadroMs >= ultimoPingMs) return false; // algo voltou depois do ping
        return agoraMs - ultimoPingMs >= PING_SEM_RESPOSTA_MS;
    }

    /**
     * A vigia do serviço (ServicoBolha) deve forçar a reconexão?
     * Mix ligado pelo usuário, Live esperada mas sem conexão há tempo
     * demais, respeitando o intervalo entre tentativas forçadas —
     * sem depender de tocar na bolinha.
     */
    public static boolean deveForcarReconexao(boolean mixLigado, boolean liveEsperada,
                                              boolean conectada, long msSemConexao,
                                              long msDesdeUltimaForcada) {
        return mixLigado && liveEsperada && !conectada
                && msSemConexao >= SEM_CONEXAO_PARA_FORCAR_MS
                && msDesdeUltimaForcada >= INTERVALO_FORCAR_MS;
    }
}
