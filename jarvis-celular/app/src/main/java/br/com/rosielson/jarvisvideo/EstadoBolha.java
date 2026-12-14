package br.com.rosielson.jarvisvideo;

/**
 * Estado da bolinha flutuante do Mix (2.1.4): lógica pura + ponte
 * estática entre a MainActivity (dona da sessão) e o ServicoBolha
 * (dono da janela flutuante e da notificação).
 *
 * A bolinha é a esfera dourada em miniatura por cima dos outros
 * aplicativos, como as bolinhas do Messenger: ele sai do Mix e a
 * conversa continua. Toque abre o aplicativo; toque longo pausa ou
 * retoma. Desligar o Mix remove a bolinha e fecha o microfone.
 */
public final class EstadoBolha {

    private EstadoBolha() {}

    public enum Estado {
        DESLIGADO,   // Mix desligado: sem bolinha, microfone fechado
        CONECTANDO,  // ligando a inteligência completa
        OUVINDO,     // microfone aberto, esperando ele falar
        FALANDO,     // Mix falando
        PENSANDO,    // pensando/editando
        OLHANDO_TELA, // capturando/analisando a tela a pedido dele
        PAUSADO      // "falando com outra pessoa": quieto, só escuta o "voltei"
    }

    /** Estado da bolinha a partir do estado da sessão/conversa. */
    public static Estado deSessao(boolean ligado, boolean conectando, boolean falando,
                                  boolean pausado, boolean pensando) {
        if (!ligado) return Estado.DESLIGADO;
        if (pausado) return Estado.PAUSADO;
        if (falando) return Estado.FALANDO;
        if (conectando) return Estado.CONECTANDO;
        if (pensando) return Estado.PENSANDO;
        return Estado.OUVINDO;
    }

    /** Estado visual da esfera em miniatura para cada estado da bolinha. */
    public static OrbAnimacao.EstadoVisual visual(Estado estado) {
        if (estado == null) return OrbAnimacao.EstadoVisual.ESPERA;
        switch (estado) {
            case FALANDO: return OrbAnimacao.EstadoVisual.FALANDO;
            case PAUSADO: return OrbAnimacao.EstadoVisual.PAUSADO;
            case PENSANDO:
            case OLHANDO_TELA:
            case CONECTANDO: return OrbAnimacao.EstadoVisual.PENSANDO;
            case OUVINDO: return OrbAnimacao.EstadoVisual.OUVINDO;
            default: return OrbAnimacao.EstadoVisual.ESPERA;
        }
    }

    /** Texto da notificação discreta do serviço em primeiro plano. */
    public static String textoNotificacao(Estado estado) {
        if (estado == null) return "Mix ouvindo";
        switch (estado) {
            case FALANDO: return "Mix falando";
            case PAUSADO: return "Mix pausado — toque longo no personagem para voltar";
            case CONECTANDO: return "Mix conectando...";
            case PENSANDO: return "Mix trabalhando";
            case OLHANDO_TELA: return "Mix olhando a tela";
            case DESLIGADO: return "Mix desligado";
            default: return "Mix ouvindo";
        }
    }

    /** Limita a posição da bolinha à tela (com margem), para ela nunca sumir. */
    public static int[] limitarPosicao(int x, int y, int larguraTela, int alturaTela,
                                       int tamanhoBolha) {
        return limitarPosicaoWH(x, y, larguraTela, alturaTela, tamanhoBolha, tamanhoBolha);
    }

    /** Limita a posição de uma janela largura x altura à tela (personagem não é quadrado). */
    public static int[] limitarPosicaoWH(int x, int y, int larguraTela, int alturaTela,
                                         int larguraJanela, int alturaJanela) {
        int margem = 8;
        int maxX = Math.max(margem, larguraTela - larguraJanela - margem);
        int maxY = Math.max(margem, alturaTela - alturaJanela - margem);
        int nx = Math.max(margem, Math.min(x, maxX));
        int ny = Math.max(margem, Math.min(y, maxY));
        return new int[]{nx, ny};
    }

    /**
     * O serviço de microfone (FGS) fica vivo enquanto o Mix estiver
     * LIGADO pelo usuário — independente de quedas/reconexões da Live
     * e da permissão da bolinha. (Até a 2.1.5 ele seguia o estado
     * transitório da conexão: uma queda em segundo plano derrubava o
     * serviço, o Android calava o microfone e só tocar na bolinha
     * "acordava" a escuta.) A bolinha visual é separada: aparece só
     * com a permissão de sobreposição e o modo flutuante habilitado.
     */
    public static boolean deveManterServicoMic(boolean jarvisLigadoPeloUsuario) {
        return jarvisLigadoPeloUsuario;
    }

    /** A bolinha visual aparece? (serviço vivo + permissão + modo flutuante ligado) */
    public static boolean deveMostrarBolha(boolean jarvisLigadoPeloUsuario,
                                           boolean flutuanteHabilitado,
                                           boolean permissaoSobreposicao) {
        return deveMostrarBolha(jarvisLigadoPeloUsuario, flutuanteHabilitado,
                permissaoSobreposicao, false);
    }

    /**
     * O personagem flutuante aparece? Só fora do aplicativo (2.1.9):
     * com o Mix aberto na frente, quem aparece é o personagem da
     * tela principal — nunca os dois ao mesmo tempo. Ao sair do
     * aplicativo ele pula para a tela; ao voltar, pula de volta e o
     * flutuante some.
     */
    public static boolean deveMostrarBolha(boolean jarvisLigadoPeloUsuario,
                                           boolean flutuanteHabilitado,
                                           boolean permissaoSobreposicao,
                                           boolean appEmPrimeiroPlano) {
        return jarvisLigadoPeloUsuario && flutuanteHabilitado && permissaoSobreposicao
                && !appEmPrimeiroPlano;
    }

    /** O aplicativo do Mix está na frente agora? (MainActivity escreve.) */
    private static volatile boolean appEmPrimeiroPlano = true;

    public static void definirAppEmPrimeiroPlano(boolean naFrente) {
        appEmPrimeiroPlano = naFrente;
    }

    public static boolean appEmPrimeiroPlano() { return appEmPrimeiroPlano; }

    // ---------- vigia da bolinha (2.1.7) ----------

    /** O que a vigia da bolinha deve fazer neste ciclo de verificação. */
    public enum AcaoVigia { NADA, MONTAR, REMONTAR, REMOVER, REPOSICIONAR }

    /** A posição está inteira dentro da tela (a mesma que limitarPosicao devolveria)? */
    public static boolean posicaoDentroDaTela(int x, int y, int larguraTela, int alturaTela,
                                              int tamanhoBolha) {
        return posicaoDentroDaTelaWH(x, y, larguraTela, alturaTela, tamanhoBolha, tamanhoBolha);
    }

    /** A posição da janela largura x altura está inteira dentro da tela? */
    public static boolean posicaoDentroDaTelaWH(int x, int y, int larguraTela, int alturaTela,
                                                int larguraJanela, int alturaJanela) {
        int[] limitada = limitarPosicaoWH(x, y, larguraTela, alturaTela, larguraJanela, alturaJanela);
        return limitada[0] == x && limitada[1] == y;
    }

    /**
     * Decisão pura da vigia (2.1.7): enquanto o modo flutuante estiver
     * ativo e o Mix ligado, a janela da bolinha tem que existir,
     * estar anexada, visível, com layout e dentro da tela. Janela
     * removida pelo sistema (permissão revogada, troca de tela) é
     * remontada; posição fora da tela (rotação) é reposicionada;
     * janela recém-adicionada ainda sem layout (largura 0) ganha
     * alguns ciclos de tolerância antes de remontar.
     */
    public static AcaoVigia acaoVigia(boolean deveMostrar, boolean temJanela, boolean anexada,
                                      boolean visivel, int larguraPx, int ciclosSemLayout,
                                      boolean posicaoOk) {
        if (!deveMostrar) return temJanela ? AcaoVigia.REMOVER : AcaoVigia.NADA;
        if (!temJanela) return AcaoVigia.MONTAR;
        if (!anexada || !visivel) return AcaoVigia.REMONTAR;
        if (larguraPx <= 0) return ciclosSemLayout >= 3 ? AcaoVigia.REMONTAR : AcaoVigia.NADA;
        if (!posicaoOk) return AcaoVigia.REPOSICIONAR;
        return AcaoVigia.NADA;
    }

    /** Toque curto abre o app; arrastar move; toque longo pausa/retoma. */
    public static boolean ehToque(long duracaoMs, int deslocamentoPx, int limitePx) {
        return duracaoMs < 350 && deslocamentoPx <= limitePx;
    }

    public static boolean ehToqueLongo(long duracaoMs, int deslocamentoPx, int limitePx) {
        return duracaoMs >= 450 && deslocamentoPx <= limitePx;
    }

    // ---------- ponte estática Activity <-> Serviço ----------

    public interface Ouvinte {
        void aoMudarEstado(Estado estado);
    }

    private static volatile Estado atual = Estado.DESLIGADO;
    private static volatile Ouvinte ouvinte;
    /** Modo flutuante habilitado pelo usuário (a bolinha visual; o serviço de microfone é separado). */
    private static volatile boolean flutuanteHabilitado = true;

    public static void definirFlutuanteHabilitado(boolean habilitado) {
        flutuanteHabilitado = habilitado;
    }

    public static boolean flutuanteHabilitado() { return flutuanteHabilitado; }
    private static volatile double nivelMic = 0;

    /** Pedido de pausa/retomada vindo da bolinha (toque longo). */
    public static volatile Runnable aoPedirPausa;

    public static void definirOuvinte(Ouvinte novo) { ouvinte = novo; }

    public static Estado atual() { return atual; }

    public static void definir(Estado novo) {
        if (novo == null || novo == atual) return;
        atual = novo;
        Ouvinte o = ouvinte;
        if (o != null) o.aoMudarEstado(novo);
    }

    /**
     * A janela da bolinha está de verdade na tela agora? Quem escreve é
     * o ServicoBolha (addView com sucesso + anexada + visível). A
     * confirmação "estou no modo flutuante" só pode sair com isto true
     * — serviço rodando não é bolinha visível (o erro da 2.1.6).
     */
    private static volatile boolean janelaVisivel = false;

    public static void definirJanelaVisivel(boolean visivel) { janelaVisivel = visivel; }

    public static boolean janelaVisivel() { return janelaVisivel; }

    /**
     * Pedido de sincronia imediata da bolinha: a MainActivity chama ao
     * ligar/desligar o modo flutuante ou ao voltar da tela de
     * permissão; o ServicoBolha registra o executor. Sem isto, com o
     * serviço já rodando, ninguém mandava montar a janela (2.1.6).
     */
    private static volatile Runnable aoSincronizar;

    public static void definirAoSincronizar(Runnable executor) { aoSincronizar = executor; }

    public static void solicitarSincroniaBolha() {
        Runnable r = aoSincronizar;
        if (r != null) r.run();
    }

    // ---------- vigia da sessão (2.2.1): serviço cobra a MainActivity ----------

    /**
     * Ponte da vigia de sessão: o ServicoBolha (sempre vivo com o Mix
     * ligado) confere se a Live está conectada; se ficou sem conexão
     * tempo demais, pede a reconexão à MainActivity por aqui — sem
     * depender de tocar na bolinha. Quem escreve o estado é a
     * MainActivity; quem lê e cobra é o serviço.
     */
    private static volatile boolean liveEsperada = false;
    private static volatile boolean sessaoConectada = false;
    private static volatile long sessaoSemConexaoDesdeMs = 0;
    private static volatile Runnable aoPedirReconexaoSessao;

    public static void definirLiveEsperada(boolean esperada) {
        liveEsperada = esperada;
        if (!esperada) sessaoSemConexaoDesdeMs = 0;
    }

    public static boolean liveEsperada() { return liveEsperada; }

    public static void definirSessaoConectada(boolean conectada, long agoraMs) {
        sessaoConectada = conectada;
        if (conectada) {
            sessaoSemConexaoDesdeMs = 0;
        } else if (sessaoSemConexaoDesdeMs == 0) {
            sessaoSemConexaoDesdeMs = agoraMs;
        }
    }

    public static boolean sessaoConectada() { return sessaoConectada; }

    /** Há quanto tempo a sessão está sem conexão (0 = conectada ou não esperada). */
    public static long msSemConexao(long agoraMs) {
        return sessaoSemConexaoDesdeMs == 0 ? 0 : agoraMs - sessaoSemConexaoDesdeMs;
    }

    public static void definirAoPedirReconexaoSessao(Runnable executor) {
        aoPedirReconexaoSessao = executor;
    }

    public static void pedirReconexaoSessao() {
        Runnable r = aoPedirReconexaoSessao;
        if (r != null) r.run();
    }

    /** Nível do microfone para a esfera pulsar igual à da tela principal. */
    public static void definirNivelMic(double nivel) {
        nivelMic = Math.max(0, Math.min(1, nivel));
    }

    public static double nivelMic() { return nivelMic; }

    // ---------- personagem flutuante (2.1.8) ----------

    /** Amplitude do áudio de saída (0..1): alimenta a boca do personagem. */
    private static volatile double amplitudeFala = 0;

    public static void definirAmplitudeFala(double amplitude) {
        amplitudeFala = Math.max(0, Math.min(1, amplitude));
    }

    public static double amplitudeFala() { return amplitudeFala; }

    /** Visual flutuante: personagem (true) ou bolinha/esfera (false). */
    private static volatile boolean estiloPersonagem = true;
    /** Altura do personagem em dp (ajustável por voz: "fica menor/maior"). */
    private static volatile int alturaPersonagemDp = PersonagemFlutuante.ALTURA_PADRAO_DP;

    public static void definirEstiloPersonagem(boolean personagem) {
        estiloPersonagem = personagem;
    }

    public static boolean estiloPersonagem() { return estiloPersonagem; }

    public static void definirAlturaPersonagemDp(int dp) {
        alturaPersonagemDp = PersonagemFlutuante.limitarTamanho(dp);
    }

    public static int alturaPersonagemDp() { return alturaPersonagemDp; }

    /**
     * Ponte do apontamento: a MainActivity prepara a sequência de
     * pontos da explicação e manda iniciar quando a fala começa; o
     * ServicoBolha registra o executor que anda com o personagem de
     * ponto em ponto e mostra o marcador.
     */
    public interface ExecutorApontamento {
        void apontar(java.util.List<ApontarTela.Ponto> pontos);
        void cancelar();
    }

    private static volatile ExecutorApontamento executorApontamento;

    /**
     * 2.2.2: pontos que chegaram sem o serviço do personagem de pé
     * ficam guardados por um tempo (antes eram jogados fora — "o
     * apontar some"). Quando o executor se registra, eles saem.
     */
    public static final long VALIDADE_PENDENTE_MS = 8000;
    private static java.util.List<ApontarTela.Ponto> apontamentoPendente;
    private static long apontamentoPendenteEmMs = 0;

    public static void definirExecutorApontamento(ExecutorApontamento executor) {
        executorApontamento = executor;
        if (executor == null) return;
        java.util.List<ApontarTela.Ponto> pendente = tirarPendente(System.currentTimeMillis());
        if (pendente != null) executor.apontar(pendente);
    }

    public static void apontar(java.util.List<ApontarTela.Ponto> pontos) {
        if (pontos == null || pontos.isEmpty()) return;
        ExecutorApontamento e = executorApontamento;
        if (e != null) {
            e.apontar(pontos);
            return;
        }
        synchronized (EstadoBolha.class) {
            apontamentoPendente = pontos;
            apontamentoPendenteEmMs = System.currentTimeMillis();
        }
    }

    /** Pontos guardados ainda válidos (e limpa a guarda). Null = nenhum. */
    public static synchronized java.util.List<ApontarTela.Ponto> tirarPendente(long agoraMs) {
        java.util.List<ApontarTela.Ponto> p = apontamentoPendente;
        long em = apontamentoPendenteEmMs;
        apontamentoPendente = null;
        apontamentoPendenteEmMs = 0;
        if (p == null || agoraMs - em > VALIDADE_PENDENTE_MS) return null;
        return p;
    }

    public static void cancelarApontamento() {
        synchronized (EstadoBolha.class) {
            apontamentoPendente = null;
            apontamentoPendenteEmMs = 0;
        }
        ExecutorApontamento e = executorApontamento;
        if (e != null) e.cancelar();
    }

    /**
     * Ponte da captura (2.2.2): na hora do quadro de uma pergunta, o
     * personagem some por um instante (a foto sai sem ele cobrindo a
     * tela e a mudança gera um quadro novo) e volta logo depois.
     */
    public interface OcultadorCaptura {
        /** Esconde o personagem; ele volta sozinho em {@code prazoMs} no máximo. */
        void ocultar(long prazoMs);
        void mostrar();
    }

    private static volatile OcultadorCaptura ocultadorCaptura;

    public static void definirOcultadorCaptura(OcultadorCaptura o) { ocultadorCaptura = o; }

    public static void ocultarParaCaptura(long prazoMs) {
        OcultadorCaptura o = ocultadorCaptura;
        if (o != null) o.ocultar(prazoMs);
    }

    public static void mostrarAposCaptura() {
        OcultadorCaptura o = ocultadorCaptura;
        if (o != null) o.mostrar();
    }

    /** Gesto especial temporário (positivo/comemoração) com validade. */
    private static volatile PersonagemFlutuante.Gesto gestoEspecial =
            PersonagemFlutuante.Gesto.NENHUM;
    private static volatile long gestoEspecialAteMs = 0;

    public static void definirGestoEspecial(PersonagemFlutuante.Gesto gesto, long duracaoMs) {
        gestoEspecial = gesto;
        gestoEspecialAteMs = System.currentTimeMillis() + duracaoMs;
    }

    public static PersonagemFlutuante.Gesto gestoEspecial() {
        return System.currentTimeMillis() <= gestoEspecialAteMs
                ? gestoEspecial : PersonagemFlutuante.Gesto.NENHUM;
    }

    /** Acompanhamento de tela em tempo real ativo? (indicador visível no personagem) */
    private static volatile boolean acompanhandoTela = false;

    public static void definirAcompanhandoTela(boolean ativo) { acompanhandoTela = ativo; }

    public static boolean acompanhandoTela() { return acompanhandoTela; }

    /** Sons discretos de efeito (estalo/pulo): ligados por padrão. */
    private static volatile boolean sonsEfeito = true;

    public static void definirSonsEfeito(boolean ligados) { sonsEfeito = ligados; }

    public static boolean sonsEfeito() { return sonsEfeito; }

    /**
     * Depois do toque que abre o app (pulo de volta), o personagem
     * fica escondido enquanto o app está na frente; ao sair do app,
     * ele pula de volta para a tela.
     */
    private static volatile boolean ocultarNoApp = false;

    public static void definirOcultarNoApp(boolean ocultar) { ocultarNoApp = ocultar; }

    public static boolean ocultarNoApp() { return ocultarNoApp; }

    /** Próxima montagem entra com pulo + estalo (ativação ou volta do app). */
    private static volatile boolean puloEntradaPendente = false;

    public static void definirPuloEntradaPendente(boolean pendente) {
        puloEntradaPendente = pendente;
    }

    public static boolean consumirPuloEntradaPendente() {
        boolean pendente = puloEntradaPendente;
        puloEntradaPendente = false;
        return pendente;
    }
}
