package br.com.rosielson.jarvisvideo;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Sessão Gemini Live do Mix Vídeo: a mesma tecnologia do Mix do PC.
 *
 * Uma conexão WebSocket (BidiGenerateContent) com áudio do microfone em
 * PCM 16 kHz indo em tempo real e a voz do modelo (24 kHz) tocando em
 * tempo real. O modelo conversa naturalmente e chama as funções de edição
 * (FerramentasLive); quem executa é o aplicativo, com confirmação.
 *
 * Cliente WebSocket próprio (quadros RFC 6455) para não depender de
 * biblioteca externa no build manual. A chave vai primeiro na URL do
 * upgrade (?key=, a forma documentada do WebSocket) e, se recusada, no
 * cabeçalho x-goog-api-key; nunca em registro, e fica só no aparelho.
 */
public final class SessaoLive {

    public interface Ouvinte {
        void aoConectar();
        void aoProgressoConexao(String texto);
        void aoDesconectar(DiagnosticoConexao.Resultado diagnostico);
        void aoTranscricaoEntrada(String texto);
        void aoTranscricaoSaida(String texto);
        void aoFimDeTurno();
        void aoInterromper();
        void aoChamadaFerramenta(List<LiveProtocolo.Chamada> chamadas);
        void aoNivelMic(double nivel);
        void aoNivelSaida(double nivel);
        void aoEstadoFala(boolean falando);
        void aoHandleRetomada(String handle);
        void aoEvento(String descricao); // diagnóstico (sem a chave)
    }

    private static final String HOST = "generativelanguage.googleapis.com";
    private static final String CAMINHO =
            "/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";
    // 2.1.6: blocos curtos de 32 ms — o corte da interrupção e o VAD
    // do servidor reagem em dezenas de ms, não em centenas.
    private static final int BYTES_POR_LEITURA_MIC = 1024; // 32 ms a 16 kHz

    private final Ouvinte ouvinte;
    private final SecureRandom aleatorio = new SecureRandom();
    private final Object travaEnvio = new Object();
    private final LinkedBlockingQueue<byte[]> filaAudio = new LinkedBlockingQueue<>();

    /**
     * Todo envio do WebSocket passa por esta fila + thread dedicada.
     * Nenhuma escrita no socket acontece na thread chamadora (a principal
     * incluída) — foi o NetworkOnMainThreadException que fechava o socket
     * logo após a abertura e criava o ciclo de "conectando".
     */
    private final EnviadorQuadros enviador;
    private volatile DiagnosticoConexao.Resultado falhaEnvioLocal = null;

    private volatile boolean querConectar = false;
    private volatile boolean conectada = false;
    private volatile boolean setupPronto = false;
    private volatile boolean falando = false;
    private volatile boolean micSilenciado = false; // vídeo tocando / app em segundo plano
    private volatile String chave;
    private volatile String voz = VozGemini.VOZ_PADRAO;
    private volatile String modelo = LiveProtocolo.MODELOS_LIVE[0];
    private volatile int indiceModelo = 0;
    private volatile boolean setupMinimo = false;
    private volatile boolean setupFoiPronto = false;
    private volatile long ultimoQuadroEm = 0;
    private volatile long ultimoPingEm = 0;
    private final StringBuilder modelosTentados = new StringBuilder();
    private volatile String handleRetomada = "";
    private volatile boolean anunciarVozAoConectar = false;

    // Teto total de conexão (2.1.2): o relógio começa no conectar() e só
    // recomeça quando uma sessão estável (30 s+) cai ou o usuário/rodízio
    // chama conectar() de novo. Esgotado o teto, a Live desiste e a tela
    // cai para a conversa por voz — nunca um ciclo de "conectando".
    private volatile long inicioTentativasEm = 0;
    private volatile int tentativasConexao = 0;
    private volatile long setupConfirmadoEm = 0;
    private final StringBuilder registroTentativas = new StringBuilder();

    /** Prazo para o servidor confirmar a abertura (setupComplete). */
    static final long PRAZO_SETUP_MS = 10_000;
    /** Sem nenhum quadro por este tempo (sessão aberta), manda ping. */
    static final long SILENCIO_PING_MS = 25_000;
    /** Teto absoluto sem quadro (mesmo com pong): sessão morta. */
    static final long SILENCIO_MORTE_MS = 120_000;

    private Socket socket;
    private OutputStream saidaSocket;
    private String ultimoDetalheHandshake = "";
    private Thread threadConexao;
    private Thread threadMic;
    private Thread threadReproducao;
    private AudioRecord gravador;
    private AudioTrack reprodutor;
    private AcousticEchoCanceler canceladorEco;
    private NoiseSuppressor supressorRuido;
    private AutomaticGainControl controleGanho;
    private final Interrupcao.Detector detectorInterrupcao = new Interrupcao.Detector();
    private volatile double nivelSaidaAtual = 0;

    // ----- anti-eco (2.1.3): ele conversava consigo mesmo pelo eco -----
    private AudioManager gerenciadorAudio;
    private int modoAudioAnterior = AudioManager.MODE_NORMAL;
    /** Ganho digital da voz (2.1.4): o fluxo de voz sai baixo; padrão ALTO. */
    private volatile double ganhoSaida = SaidaVoz.VOLUME_PADRAO.ganho;

    /** Volume da voz escolhido nas configurações (baixo/normal/alto). */
    public void definirGanhoSaida(double ganho) {
        this.ganhoSaida = ganho > 0 ? ganho : SaidaVoz.VOLUME_PADRAO.ganho;
        // 2.1.5: troca de ganho caminha pela rampa (sem degrau de volume).
        aplicarAlvoRampa();
    }

    /**
     * Rampa do ganho de saída (2.1.5): ponto único de ganho — o PCM é
     * amplificado com rampa de ~150 ms e teto de pico; a trilha fica
     * em volume 1.0. Trocar de modo/fluxo muda só o alvo da rampa.
     */
    private final SaidaVoz.RampaGanho rampaSaida = new SaidaVoz.RampaGanho(
            SaidaVoz.VOLUME_PADRAO.ganho,
            SaidaVoz.amostrasRampa(SaidaVoz.RAMPA_MS, LiveProtocolo.TAXA_SAIDA));

    public double ganhoSaida() { return ganhoSaida; }
    private volatile long inicioFalaAtualMs = 0;
    private volatile long fimFalaEmMs = 0;
    /** Referência do eco esperado: nível de saída recente com decaimento. */
    private volatile double ecoReferencia = 0;
    private final StringBuilder transcricaoSaidaTurno = new StringBuilder();
    /**
     * Últimas falas do Mix (2.2.3), atravessando turnos: o eco volta
     * no turno SEGUINTE, quando transcricaoSaidaTurno já foi limpa —
     * comparar só com o turno atual deixava o fragmento de eco
     * passar como fala dele. Guarda os últimos ~800 caracteres.
     */
    private final StringBuilder saidaRecenteEco = new StringBuilder();
    private final StringBuilder transcricaoEntradaTurno = new StringBuilder();
    private volatile boolean ultimoTurnoEco = false;
    private volatile long silencioAteMs = 0;
    private final FiltroEco.ContadorEcos contadorEcos = new FiltroEco.ContadorEcos();
    private final AudioEntrada.ComparadorFontes comparadorFontes = new AudioEntrada.ComparadorFontes();
    private volatile long ultimoAvisoVozBaixaMs = 0;
    private volatile float volumeReproducao = 1.0f;

    /** O gerenciador de áudio do aparelho (para o modo de comunicação/AEC). */
    public void definirGerenciadorAudio(AudioManager am) {
        this.gerenciadorAudio = am;
    }

    /** O último turno de entrada foi eco da própria voz (não foi ele)? */
    public boolean ultimoTurnoFoiEco() { return ultimoTurnoEco; }

    /** Transcrição do turno em outro idioma (2.1.5): tratada como ruído. */
    private volatile boolean ultimoTurnoDuvidoso = false;
    /** O turno que acabou de fechar era duvidoso (lido no fim do turno). */
    private volatile boolean ultimoTurnoFechadoDuvidoso = false;

    /** A transcrição do turno atual/último saiu em outro idioma (ruído)? */
    public boolean ultimoTurnoTranscricaoDuvidosa() {
        return ultimoTurnoDuvidoso || ultimoTurnoFechadoDuvidoso;
    }

    // ----- foco de áudio educado (2.2.1): transitório com duck, só
    // enquanto o Mix fala; a voz sai como assistente/mídia, nunca
    // como ligação (sem MODE_IN_COMMUNICATION permanente, sem forçar
    // alto-falante de chamada nem subir volume do sistema) -----
    private android.media.AudioFocusRequest pedidoFocoAudio;
    private volatile boolean focoAudioConcedido = false;
    private volatile boolean focoPedido = false;
    /** Fator de foco sobre o ganho (1 = normal, duck/segurar conforme a política). */
    private volatile double fatorFoco = 1.0;
    /** Fala segurada por perda transitória de foco (retoma no ganho). */
    private volatile boolean falaSeguradaPorFoco = false;
    /** Estado de primeiro/segundo plano e do serviço de microfone (diagnóstico). */
    private volatile boolean emSegundoPlano = false;
    private volatile boolean servicoMicAtivo = false;
    private volatile boolean micMudoDetectado = false;

    /** Alvo único da rampa: ganho escolhido x fator anti-eco x fator de foco. */
    private void aplicarAlvoRampa() {
        rampaSaida.definirAlvo(ganhoSaida * volumeReproducao * fatorFoco);
    }

    private AudioManager.OnAudioFocusChangeListener ouvinteFoco() {
        return mudanca -> {
            String nome = mudanca == AudioManager.AUDIOFOCUS_GAIN ? "GANHOU"
                    : mudanca == AudioManager.AUDIOFOCUS_LOSS ? "PERDEU"
                    : mudanca == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ? "PERDEU_TRANSITORIO"
                    : mudanca == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ? "PERDEU_COM_DUCK"
                    : "codigo=" + mudanca;
            SaidaVoz.PoliticaFoco.Acao acao = SaidaVoz.PoliticaFoco.decidir(mudanca, falando);
            ouvinte.aoEvento("foco de áudio: " + nome + " acao=" + acao
                    + " falando=" + falando + " segundoPlano=" + emSegundoPlano
                    + " servicoMic=" + servicoMicAtivo);
            switch (acao) {
                case RETOMAR:
                    focoAudioConcedido = true;
                    fatorFoco = 1.0;
                    falaSeguradaPorFoco = false;
                    aplicarAlvoRampa();
                    if (micMudoDetectado) recriarGravador("foco de áudio recuperado");
                    break;
                case DUCK:
                    // Outro áudio entrou: abaixa a PRÓPRIA voz com rampa.
                    fatorFoco = SaidaVoz.PoliticaFoco.fatorPara(acao);
                    aplicarAlvoRampa();
                    break;
                case SEGURAR:
                    // Perda transitória: segura a fala sem gritar; o
                    // áudio espera na fila e retoma no ganho do foco.
                    fatorFoco = SaidaVoz.PoliticaFoco.fatorPara(acao);
                    falaSeguradaPorFoco = true;
                    aplicarAlvoRampa();
                    break;
                case REPEDIR:
                    // 2.2.2: perda definitiva no meio da fala (ex.: vídeo
                    // dos Stories tocando). A fala NÃO é jogada fora:
                    // continua abafada e o foco é pedido de novo (no
                    // máximo a cada 2 s, para não brigar com o outro app).
                    focoAudioConcedido = false;
                    fatorFoco = SaidaVoz.PoliticaFoco.fatorPara(acao);
                    falaSeguradaPorFoco = false;
                    aplicarAlvoRampa();
                    if (SaidaVoz.PoliticaFoco.pedirFocoDeNovo(System.currentTimeMillis(),
                            ultimoPedidoFocoMs)) {
                        focoPedido = false;
                        pedirFocoFala();
                    }
                    break;
                case PARAR:
                    // Perda definitiva com o Mix calado: só registra que
                    // o foco foi embora (nada tocando para parar). O
                    // próximo turno pede o foco de novo.
                    focoAudioConcedido = false;
                    fatorFoco = 1.0;
                    falaSeguradaPorFoco = false;
                    aplicarAlvoRampa();
                    if (gerenciadorAudio != null && pedidoFocoAudio != null) {
                        try { gerenciadorAudio.abandonAudioFocusRequest(pedidoFocoAudio); }
                        catch (Exception ignored) {}
                    }
                    focoPedido = false;
                    break;
                default:
                    break;
            }
        };
    }

    /** Pede o foco transitório com duck — só no início da fala do Mix. */
    private void pedirFocoFala() {
        if (gerenciadorAudio == null || !SaidaVoz.PoliticaFoco.devePedirFoco(true, focoPedido)) return;
        try {
            if (pedidoFocoAudio == null) {
                pedidoFocoAudio = new android.media.AudioFocusRequest.Builder(
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setOnAudioFocusChangeListener(ouvinteFoco())
                        .setAcceptsDelayedFocusGain(true)
                        .build();
            }
            ultimoPedidoFocoMs = System.currentTimeMillis();
            int resultado = gerenciadorAudio.requestAudioFocus(pedidoFocoAudio);
            focoPedido = true;
            focoAudioConcedido = resultado == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (focoAudioConcedido && fatorFoco < 1.0 && !falaSeguradaPorFoco) {
                // Repedido depois de uma perda: concedido = volta ao normal.
                fatorFoco = 1.0;
                aplicarAlvoRampa();
            }
            ouvinte.aoEvento("foco de áudio: pedido transitório (duck) "
                    + (focoAudioConcedido ? "concedido" : "aguardando/negado (" + resultado + ")"));
        } catch (Exception e) {
            ouvinte.aoEvento("foco de áudio: erro ao pedir (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** Solta o foco ao fim da fala: o vídeo do outro aplicativo des-ducka. */
    private void soltarFocoFala() {
        if (gerenciadorAudio == null || pedidoFocoAudio == null
                || !SaidaVoz.PoliticaFoco.deveSoltarFoco(falando, focoPedido)) return;
        try { gerenciadorAudio.abandonAudioFocusRequest(pedidoFocoAudio); } catch (Exception ignored) {}
        focoPedido = false;
        focoAudioConcedido = false;
        fatorFoco = 1.0;
        falaSeguradaPorFoco = false;
        aplicarAlvoRampa();
    }

    // ----- primeiro/segundo plano (2.1.6): diagnóstico e recuperação -----

    /**
     * A MainActivity avisa as transições de plano. Em segundo plano com
     * o serviço de microfone ativo, a conversa continua; se o sistema
     * calou o microfone (zeros), o gravador é recriado na hora — tocar
     * na bolinha não pode ser necessário para "acordar" a escuta.
     */
    public void definirEmSegundoPlano(boolean segundoPlano, boolean servicoMic) {
        boolean mudou = segundoPlano != emSegundoPlano || servicoMic != servicoMicAtivo;
        emSegundoPlano = segundoPlano;
        servicoMicAtivo = servicoMic;
        if (mudou) {
            ouvinte.aoEvento("plano: " + (segundoPlano ? "segundo plano" : "primeiro plano")
                    + " servicoMic=" + servicoMic + " focoAudio=" + focoAudioConcedido
                    + " sessao=" + (conectada() ? "conectada" : "sem sessao"));
        }
        if (segundoPlano && servicoMic && micMudoDetectado) {
            recriarGravador("segundo plano com microfone mudo");
        }
    }

    /** Recria o AudioRecord (microfone mudo/erro): a sessão Live continua. */
    private void recriarGravador(String motivo) {
        micMudoDetectado = false;
        blocosZeroSeguidos = 0;
        errosLeituraSeguidos = 0;
        geracaoMic++;
        ouvinte.aoEvento("microfone Live: recriando gravador (" + motivo + ")");
        AudioRecord rec = gravador;
        if (rec != null) {
            try { rec.stop(); } catch (Exception ignored) {}
        }
    }

    /**
     * Prepara a saída de voz (2.2.1): NÃO usa MODE_IN_COMMUNICATION
     * (era o "altão como ligação" no Instagram: modo de chamada +
     * fluxo de voz com volume forçado). O modo do aparelho fica como
     * está, nenhum volume do sistema é alterado, e a voz sai pela
     * trilha de assistente com o limitador suave. O AEC continua na
     * captura (AcousticEchoCanceler/NoiseSuppressor) somado ao filtro
     * por referência — sem depender de modo de ligação.
     */
    private void prepararSaidaAudio() {
        if (gerenciadorAudio == null) return;
        try {
            modoAudioAnterior = gerenciadorAudio.getMode();
            rampaSaida.reiniciarDe(ganhoSaida * volumeReproducao * 0.35,
                    ganhoSaida * volumeReproducao);
            ouvinte.aoEvento("áudio: saída como assistente (sem modo de ligação); modo do aparelho="
                    + modoAudioAnterior + " (não alterado); ganho digital "
                    + String.format(java.util.Locale.ROOT, "%.1f", ganhoSaida)
                    + "x com limitador de pico " + SaidaVoz.TETO_PICO
                    + "; foco transitório com duck só durante a fala");
        } catch (Exception e) {
            ouvinte.aoEvento("áudio: não consegui preparar a saída ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    /** Encerra a parte de áudio: solta o foco; o modo nunca foi alterado. */
    private void restaurarSaidaAudio() {
        falando = false; // deveSoltarFoco exige !falando
        soltarFocoFala();
        if (gerenciadorAudio == null) return;
        try {
            int modoAtual = gerenciadorAudio.getMode();
            if (modoAtual != modoAudioAnterior) {
                ouvinte.aoEvento("áudio: modo do aparelho mudou durante a sessão ("
                        + modoAudioAnterior + " -> " + modoAtual + "); não foi o Mix");
            }
        } catch (Exception ignored) {}
    }

    /**
     * Depois do barge-in local, descarta o áudio velho do turno
     * interrompido — com prazo (2.1.6): se o servidor não fechar o
     * turno, o descarte expira em 2,5 s e o áudio novo toca. Antes o
     * booleano podia ficar preso e ele "entendia mas não respondia".
     */
    private final Interrupcao.JanelaDescarte janelaDescarte = new Interrupcao.JanelaDescarte();
    /** Quando o corte local disparou (latência até a confirmação do servidor). */
    private volatile long inicioInterrupcaoLocalMs = 0;
    /** Corte em duas etapas (2.2.2): abafa na hora, corta só confirmado. */
    private final Interrupcao.CorteSuave corteSuave = new Interrupcao.CorteSuave();
    /** A voz está abafada esperando a confirmação da interrupção. */
    private volatile boolean vozAbafada = false;
    /** Sobe a cada corte de reprodução: o laço de reprodução larga o pedaço que tinha na mão. */
    private volatile int geracaoCorte = 0;

    // ----- saída de voz por turno (2.2.2) -----
    /** O servidor já mandou o fim do turno do modelo (todo o áudio já chegou). */
    private volatile boolean turnoModeloCompleto = true;
    /** Colchão de áudio: o turno só começa a tocar com ~300 ms juntados. */
    private final SaidaVoz.Colchao colchao = new SaidaVoz.Colchao();
    /** Nível do que está soando agora (boca e referência do eco). */
    private final SaidaVoz.NivelTocando nivelTocando = new SaidaVoz.NivelTocando();
    /** Último pedido de foco (para repedir no máximo a cada 2 s). */
    private volatile long ultimoPedidoFocoMs = 0;
    /** Depois de forçar o fim do turno, manda silêncio até aqui (o VAD vê o fim). */
    private volatile long silencioForcadoAteMs = 0;
    /** Última fala dele, para reenviar depois de uma reconexão da vigia. */
    private volatile String textoParaReenviar = "";

    // ----- vigia de turno (2.1.6): ele falou e o modelo não respondeu -----
    private final VigiaTurno.Vigia vigia = new VigiaTurno.Vigia();
    private final VigiaTurno.MedidorLatencia medidorLatencia = new VigiaTurno.MedidorLatencia();
    private volatile boolean aguardandoPrimeiroAudio = false;
    private volatile long ultimoNivelFalaUsuarioMs = 0;
    private volatile boolean goAwayPendente = false;
    private volatile long goAwayEmMs = 0;
    private volatile boolean reconexaoPreventiva = false;
    private volatile int renovacoesPreventivas = 0;
    private volatile int geracaoVigia = 0;
    private volatile boolean vigiaReconectando = false;
    private volatile int turnosSemResposta = 0;

    public SessaoLive(Ouvinte ouvinte) {
        this.ouvinte = ouvinte;
        this.enviador = new EnviadorQuadros(
                this::escreverQuadroSocket,
                resultado -> {
                    falhaEnvioLocal = resultado;
                    ouvinte.aoEvento("sessão Live: falha interna de envio: "
                            + resultado.resumoTecnico());
                    fecharSocket(); // desbloqueia a leitura; o laço usa este diagnóstico
                });
    }

    public boolean conectada() { return conectada && setupPronto; }
    public boolean falando() { return falando; }
    public String voz() { return voz; }
    public String modeloAtual() { return modelo; }
    public String handleRetomada() { return handleRetomada; }

    public void definirHandleRetomada(String handle) {
        this.handleRetomada = handle == null ? "" : handle;
    }

    /**
     * Liga a sessão. Cada chamada explícita (usuário ou rodízio de chave)
     * recomeça o teto total e a escada do zero; dentro do laço, quem manda
     * é o teto de 45 s — esgotado, a Live desiste e só volta com uma nova
     * chamada explícita (botão "Tentar conectar de novo").
     */
    public synchronized void conectar(String chaveGemini, String vozEscolhida) {
        this.chave = chaveGemini;
        this.voz = VozGemini.vozSegura(vozEscolhida);
        indiceModelo = 0;
        modelo = LiveProtocolo.MODELOS_LIVE[0];
        setupMinimo = false;
        modelosTentados.setLength(0);
        registroTentativas.setLength(0);
        tentativasConexao = 0;
        inicioTentativasEm = System.currentTimeMillis();
        setupConfirmadoEm = 0;
        if (querConectar) {
            // Já há um laço rodando (ex.: rodízio de chave): força a
            // reconexão já com a chave nova e o teto recomeçado.
            fecharSocket();
            if (threadConexao != null) threadConexao.interrupt();
            return;
        }
        querConectar = true;
        prepararSaidaAudio();
        threadConexao = new Thread(this::lacoConexao, "sessao-live");
        threadConexao.start();
    }

    /** Segundos decorridos dentro do teto total de conexão. */
    private long decorridoTentativasMs() {
        return inicioTentativasEm <= 0 ? 0
                : System.currentTimeMillis() - inicioTentativasEm;
    }

    /** Limpa o handle de retomada (sessão instável não retoma: recomeça limpa). */
    private void limparHandleRetomada(String motivo) {
        if (handleRetomada != null && !handleRetomada.isEmpty()) {
            handleRetomada = "";
            ouvinte.aoHandleRetomada("");
            ouvinte.aoEvento("sessão Live: handle de retomada limpo (" + motivo + ")");
        }
    }

    /** Troca a voz: fecha e reabre a sessão já com a voz nova. */
    public synchronized void trocarVoz(String novaVoz) {
        this.voz = VozGemini.vozSegura(novaVoz);
        this.anunciarVozAoConectar = true;
        this.handleRetomada = ""; // sessão nova para a voz valer
        fecharSocket();
    }

    public synchronized void desconectar() {
        querConectar = false;
        enviador.parar();
        fecharSocket();
        pararAudio();
        restaurarSaidaAudio();
    }

    /** Silencia o microfone (manda silêncio) sem fechar a sessão. */
    public void definirMicSilenciado(boolean silenciado) {
        this.micSilenciado = silenciado;
    }

    /** Texto avulso para o modelo (avisos internos do aplicativo). */
    public void enviarTextoSistema(String texto) {
        enviarTexto(LiveProtocolo.montarTextoCliente(texto));
    }

    /** Devolve ao modelo o resultado de uma chamada de função. */
    public void responderFerramenta(String id, String nome, String resultado) {
        enviarTexto(LiveProtocolo.montarRespostaFerramenta(id, nome, resultado));
    }

    // ---------- laço de conexão e reconexão ----------

    private void lacoConexao() {
        int falhasEstaveis = 0;
        while (querConectar) {
            tentativasConexao++;
            setupConfirmadoEm = 0;
            try {
                sessao();
                falhasEstaveis = 0;
            } catch (Exception e) {
                if (!querConectar) break;
                // Falha interna de envio tem prioridade sobre o "socket
                // fechou" que ela provoca: nunca vira "queda de rede" nem
                // reconecta no mesmo modelo em ciclo.
                DiagnosticoConexao.Resultado diagnostico = falhaEnvioLocal != null
                        ? falhaEnvioLocal
                        : e instanceof ErroLive
                        ? ((ErroLive) e).diagnostico
                        : DiagnosticoConexao.classificarExcecao(DiagnosticoConexao.Etapa.LIVE, e,
                                DiagnosticoConexao.StatusRede.INDETERMINADO);
                long agora = System.currentTimeMillis();
                long duracaoSessao = setupConfirmadoEm > 0 ? agora - setupConfirmadoEm : 0;
                long decorrido = decorridoTentativasMs();
                boolean estavel = LiveProtocolo.sessaoEstavel(duracaoSessao);
                registrarTentativa(diagnostico, duracaoSessao);
                ouvinte.aoEvento("sessão Live caiu: " + diagnostico.resumoTecnico()
                        + " duracaoSessao=" + duracaoSessao + "ms estavel=" + estavel
                        + " decorridoTotal=" + decorrido + "ms tentativas=" + tentativasConexao);
                if (reconexaoPreventiva) {
                    // Renovação preventiva/goAway: reconecta já, no mesmo
                    // modelo e com retomada — sem backoff, sem escada e
                    // sem avisar "queda" (a conversa continua quente).
                    reconexaoPreventiva = false;
                    renovacoesPreventivas++;
                    inicioTentativasEm = System.currentTimeMillis();
                    tentativasConexao = 0;
                    registroTentativas.setLength(0);
                    ouvinte.aoEvento("sessão Live: renovação preventiva #" + renovacoesPreventivas
                            + " — reconectando já (retomada=" + (!handleRetomada.isEmpty()) + ")");
                    dormir(300);
                    continue;
                }
                if (!estavel) limparHandleRetomada("sessão instável");
                if (diagnostico.tipo == DiagnosticoConexao.Tipo.CHAVE_RECUSADA
                        || diagnostico.tipo == DiagnosticoConexao.Tipo.COTA) {
                    ouvinte.aoDesconectar(diagnostico);
                    querConectar = false;
                    break;
                }
                LiveProtocolo.PassoEscada passo = LiveProtocolo.decidirAposFalha(
                        diagnostico.tipo, duracaoSessao, setupMinimo, indiceModelo,
                        decorrido, tentativasConexao);
                if (passo == LiveProtocolo.PassoEscada.MESMO_MODELO_SETUP_MINIMO) {
                    setupMinimo = true;
                    ouvinte.aoEvento("sessão Live: formato completo recusado ou sessão instável; "
                            + "tentando o setup mínimo no modelo " + modelo);
                    ouvinte.aoProgressoConexao("Tentando de novo, do jeito simples, no modelo "
                            + (indiceModelo + 1) + " de " + LiveProtocolo.MODELOS_LIVE.length
                            + " (" + (decorrido / 1000) + "s de "
                            + (LiveProtocolo.TETO_TOTAL_CONEXAO_MS / 1000) + "s)...");
                    continue;
                }
                if (passo == LiveProtocolo.PassoEscada.PROXIMO_MODELO) {
                    indiceModelo++;
                    modelo = LiveProtocolo.MODELOS_LIVE[indiceModelo];
                    setupMinimo = false;
                    ouvinte.aoEvento("sessão Live: avançando a escada para " + modelo
                            + " (" + diagnostico.resumoTecnico() + ")");
                    ouvinte.aoProgressoConexao("O modelo anterior não se manteve. "
                            + "Tentando outro modelo (" + (indiceModelo + 1) + " de "
                            + LiveProtocolo.MODELOS_LIVE.length + ", " + (decorrido / 1000)
                            + "s de " + (LiveProtocolo.TETO_TOTAL_CONEXAO_MS / 1000) + "s)...");
                    continue;
                }
                if (passo == LiveProtocolo.PassoEscada.ESGOTADA) {
                    DiagnosticoConexao.Resultado esgotada = DiagnosticoConexao.liveEsgotada(
                            diagnostico, modelosTentados + " || tentativas: " + registroTentativas);
                    ouvinte.aoEvento("sessão Live: teto total esgotado (" + decorrido
                            + "ms, " + tentativasConexao + " tentativas): " + esgotada.resumoTecnico());
                    ouvinte.aoDesconectar(esgotada);
                    querConectar = false;
                    break;
                }
                // NAO_AVANCA: sessão estável que caiu (reconecta no mesmo
                // modelo e o teto recomeça) ou falha que espera o teto
                // (sem rede). Backoff curto, nunca além do teto restante.
                if (estavel) {
                    falhasEstaveis++;
                    inicioTentativasEm = System.currentTimeMillis();
                    tentativasConexao = 0;
                    registroTentativas.setLength(0);
                }
                long espera = Math.min(2000L << Math.min(falhasEstaveis, 2), 8000L);
                long restante = LiveProtocolo.TETO_TOTAL_CONEXAO_MS - decorridoTentativasMs();
                if (!estavel && restante <= 0) {
                    DiagnosticoConexao.Resultado esgotada = DiagnosticoConexao.liveEsgotada(
                            diagnostico, modelosTentados + " || tentativas: " + registroTentativas);
                    ouvinte.aoDesconectar(esgotada);
                    querConectar = false;
                    break;
                }
                ouvinte.aoDesconectar(diagnostico);
                dormir(estavel ? espera : Math.min(espera, Math.max(0, restante)));
            } finally {
                conectada = false;
                setupPronto = false;
                enviador.parar();
                pararAudio();
                fecharSocket();
            }
        }
    }

    /** Registra o desfecho de uma tentativa para o diagnóstico completo. */
    private void registrarTentativa(DiagnosticoConexao.Resultado diagnostico, long duracaoSessaoMs) {
        if (registroTentativas.length() > 0) registroTentativas.append(" | ");
        registroTentativas.append('#').append(tentativasConexao)
                .append(" modelo=").append(modelo)
                .append(" setup=").append(setupMinimo ? "minimo" : "completo")
                .append(" setupConfirmado=").append(setupFoiPronto ? "sim" : "nao")
                .append(" duracao=").append(duracaoSessaoMs).append("ms")
                .append(" resultado=[").append(diagnostico.resumoTecnico()).append(']');
    }

    private static final class ErroLive extends Exception {
        final DiagnosticoConexao.Resultado diagnostico;
        ErroLive(DiagnosticoConexao.Resultado diagnostico) {
            super(diagnostico.mensagemUsuario);
            this.diagnostico = diagnostico;
        }
        ErroLive(DiagnosticoConexao.Resultado diagnostico, Throwable causa) {
            super(diagnostico.mensagemUsuario, causa);
            this.diagnostico = diagnostico;
        }
    }

    private void sessao() throws Exception {
        setupFoiPronto = false;
        if (modelosTentados.length() > 0) modelosTentados.append(", ");
        modelosTentados.append(modelo).append(setupMinimo ? "(min)" : "");
        ouvinte.aoProgressoConexao("Conectando à inteligência completa... modelo "
                + (indiceModelo + 1) + " de " + LiveProtocolo.MODELOS_LIVE.length + ": " + modelo
                + " (tentativa " + tentativasConexao + ", " + (decorridoTentativasMs() / 1000)
                + "s de " + (LiveProtocolo.TETO_TOTAL_CONEXAO_MS / 1000) + "s)");
        ouvinte.aoEvento("sessão Live: abrindo com o modelo " + modelo
                + (setupMinimo ? " (setup mínimo)" : " (setup completo)"));
        conectarSocket();
        falhaEnvioLocal = null;
        enviador.iniciar(); // a partir daqui, todo envio sai pela thread "live-envio"
        conectada = true;
        enviarTexto(LiveProtocolo.montarSetup(modelo, voz, PersonaJarvis.textoLive(),
                handleRetomada, !setupMinimo));
        long limiteSetup = System.currentTimeMillis() + PRAZO_SETUP_MS;
        ultimoQuadroEm = System.currentTimeMillis();
        ultimoPingEm = 0;
        BufferedInputStream entrada = new BufferedInputStream(socket.getInputStream(), 65536);
        StringBuilder fragmento = new StringBuilder();
        while (querConectar) {
            // Os prazos são conferidos a CADA volta do laço, chegue quadro ou
            // não: ping/quadro de controle do servidor não estende o prazo
            // de abertura nem o teto total. Só o setupComplete encerra a espera.
            {
                long agora = System.currentTimeMillis();
                if (LiveProtocolo.prazoSetupExpirado(setupPronto, agora, limiteSetup)) {
                    throw new ErroLive(DiagnosticoConexao.classificarExcecao(
                            DiagnosticoConexao.Etapa.LIVE,
                            new java.net.SocketTimeoutException("Read timed out: a sessão não "
                                    + "confirmou a abertura em " + (PRAZO_SETUP_MS / 1000)
                                    + " s (modelo " + modelo + ")"),
                            DiagnosticoConexao.StatusRede.INDETERMINADO));
                }
                if (!setupPronto
                        && decorridoTentativasMs() >= LiveProtocolo.TETO_TOTAL_CONEXAO_MS) {
                    throw new ErroLive(DiagnosticoConexao.classificarExcecao(
                            DiagnosticoConexao.Etapa.LIVE,
                            new java.net.SocketTimeoutException("Read timed out: teto total de "
                                    + "conexão esgotado sem confirmar a abertura (modelo "
                                    + modelo + ")"),
                            DiagnosticoConexao.StatusRede.INDETERMINADO));
                }
            }
            Quadro quadro = lerQuadroComVigia(entrada);
            if (quadro == null) {
                long agora = System.currentTimeMillis();
                if (setupPronto && (RedeReconexao.sessaoMortaPorSilencio(
                        agora, ultimoQuadroEm, ultimoPingEm)
                        || agora - ultimoQuadroEm > SILENCIO_MORTE_MS)) {
                    throw new ErroLive(DiagnosticoConexao.classificarExcecao(
                            DiagnosticoConexao.Etapa.LIVE,
                            new java.net.SocketTimeoutException("Read timed out: a sessão Live "
                                    + "parou de responder (modelo " + modelo + ")"),
                            DiagnosticoConexao.StatusRede.INDETERMINADO));
                }
                if (setupPronto && agora - ultimoQuadroEm > SILENCIO_PING_MS
                        && agora - ultimoPingEm > 10_000) {
                    ultimoPingEm = agora;
                    enviarQuadro(9, new byte[0]); // enfileira; falha vira ENVIO_LOCAL
                }
                continue;
            }
            ultimoQuadroEm = System.currentTimeMillis();
            if (quadro.opcode == 8) {
                int codigoFechamento = 1005;
                String motivoFechamento = "";
                if (quadro.dados.length >= 2) {
                    codigoFechamento = ((quadro.dados[0] & 0xFF) << 8) | (quadro.dados[1] & 0xFF);
                    if (quadro.dados.length > 2) {
                        motivoFechamento = new String(quadro.dados, 2, quadro.dados.length - 2,
                                StandardCharsets.UTF_8);
                    }
                }
                throw new ErroLive(DiagnosticoConexao.classificarFechamentoLive(
                        codigoFechamento, motivoFechamento));
            }
            if (quadro.opcode == 9) { enviarQuadro(0xA, quadro.dados); continue; }
            if (quadro.opcode == 10) continue;
            if (quadro.opcode != 1 && quadro.opcode != 0 && quadro.opcode != 2) continue;
            fragmento.append(new String(quadro.dados, StandardCharsets.UTF_8));
            if (!quadro.fim) continue;
            String mensagem = fragmento.toString();
            fragmento.setLength(0);
            tratarMensagem(mensagem);
        }
    }

    private void tratarMensagem(String json) throws ErroLive {
        for (LiveProtocolo.Evento ev : LiveProtocolo.interpretarServidor(json)) {
            switch (ev.tipo) {
                case ERRO_SERVIDOR:
                    throw new ErroLive(DiagnosticoConexao.classificarMensagemServidorLive(ev.texto));
                case SETUP_PRONTO:
                    goAwayPendente = false;
                    medidorLatencia.reiniciar();
                    aguardandoPrimeiroAudio = false;
                    setupPronto = true;
                    setupFoiPronto = true;
                    setupConfirmadoEm = System.currentTimeMillis();
                    ouvinte.aoEvento("sessão Live aberta (modelo " + modelo + ", voz " + voz
                            + ", setup=" + (setupMinimo ? "minimo" : "completo")
                            + ", decorridoTotal=" + decorridoTentativasMs() + "ms)");
                    iniciarAudio();
                    ouvinte.aoConectar();
                    if (vigiaReconectando) {
                        // 2.2.2: reconexão SILENCIOSA. Antes o Mix dizia
                        // "voltei, Rosielson" e pedia para repetir — soava
                        // como queda. Agora a última fala dele é reenviada
                        // e o modelo responde a ela como se nada tivesse
                        // acontecido.
                        vigiaReconectando = false;
                        String reenviar = textoParaReenviar;
                        textoParaReenviar = "";
                        ouvinte.aoEvento("vigia de turno: sessão reconectada após turno sem resposta; "
                                + "reenviando a última fala " + Privacidade.resumo(reenviar));
                        if (reenviar != null && !reenviar.trim().isEmpty()) {
                            enviarTextoSistema("[aviso interno] A conexão foi renovada. A última "
                                    + "fala do Rosielson foi: \"" + reenviar.trim() + "\". Responda "
                                    + "a ela agora, normalmente, sem dizer que a conexão caiu.");
                        }
                    }
                    if (anunciarVozAoConectar) {
                        anunciarVozAoConectar = false;
                        enviarTextoSistema("[aviso interno] A voz foi trocada para " + voz
                                + ". Cumprimente o Rosielson em uma frase curta já com a voz nova.");
                    }
                    break;
                case AUDIO: {
                    boolean descartar = janelaDescarte.deveDescartar(System.currentTimeMillis());
                    if (descartar) break; // áudio do turno interrompido (dentro do prazo)
                    if (ev.audioPcm != null && ev.audioPcm.length > 0) {
                        if (aguardandoPrimeiroAudio) {
                            aguardandoPrimeiroAudio = false;
                            VigiaTurno.MedidorLatencia.Resultado lat =
                                    medidorLatencia.primeiroAudio(System.currentTimeMillis());
                            ouvinte.aoEvento("latência turno: fimFala->primeiroAudio="
                                    + lat.latenciaAudioMs + "ms fimFala->transcricaoFinal="
                                    + lat.latenciaTranscricaoMs + "ms meta="
                                    + VigiaTurno.META_LATENCIA_RESPOSTA_MS + "ms dentroDaMeta="
                                    + lat.dentroDaMeta
                                    + (lat.motivo.isEmpty() ? "" : " motivo=" + lat.motivo)
                                    + " servicoMic=" + servicoMicAtivo
                                    + " foco=" + focoAudioConcedido
                                    + " renovacoesPreventivas=" + renovacoesPreventivas);
                        }
                        turnoModeloCompleto = false;
                        filaAudio.offer(ev.audioPcm);
                    }
                    break;
                }
                case TRANSCRICAO_ENTRADA:
                    if (ev.texto != null && !ev.texto.trim().isEmpty()) {
                        if (transcricaoEntradaTurno.length() == 0) {
                            ultimoTurnoFechadoDuvidoso = false; // turno novo
                        }
                        houveTranscricaoTurno = true;
                        transcricaoEntradaTurno.append(ev.texto);
                        // 2.1.5: transcrição em outro idioma (chinês/
                        // espanhol no teste real) é ruído: marca o turno
                        // como duvidoso — a tela mostra "(não peguei bem)"
                        // e nenhuma decisão (pausa, eco, configuração)
                        // usa esse texto. O idioma já vai fixado em pt-BR
                        // no setup; isto é a rede de segurança.
                        if (!ultimoTurnoDuvidoso
                                && IdiomaTranscricao.ehDuvidosa(transcricaoEntradaTurno.toString())) {
                            ultimoTurnoDuvidoso = true;
                            ouvinte.aoEvento("transcrição em outro idioma tratada como ruído "
                                    + Privacidade.resumo(transcricaoEntradaTurno.toString()));
                        }
                        // Vigia de turno: ele falou — a resposta tem que vir.
                        vigia.transcricaoUsuario(transcricaoEntradaTurno.toString(),
                                System.currentTimeMillis());
                        medidorLatencia.transcricao(System.currentTimeMillis());
                        // Filtro anti-eco por conteúdo: a entrada repete o
                        // que o Mix acabou de falar? É o eco voltando,
                        // não é o Rosielson. Atenua o microfone por um
                        // instante para quebrar o ciclo de auto-conversa.
                        long desdeFim = fimFalaEmMs > 0
                                ? System.currentTimeMillis() - fimFalaEmMs : 0;
                        if (!ultimoTurnoEco && FiltroEco.ehEco(
                                transcricaoEntradaTurno.toString(),
                                saidaRecenteEco.toString(), falando, desdeFim)) {
                            ultimoTurnoEco = true;
                            vigia.turnoIgnorado(); // eco não é turno dele
                            contadorEcos.registrarEco();
                            // 2.2.3: eco confirmado pelo conteúdo ensina o
                            // estimador — antes ele só aprendia no falso
                            // alarme restaurado, e o eco que o servidor
                            // confirmava nunca era aprendido (ciclo).
                            detectorInterrupcao.referencia().aprenderFalsoAlarme(
                                    detectorInterrupcao.razaoUltimoDisparo());
                            enviarTextoSistema("[aviso interno] A última entrada era eco "
                                    + "da sua própria voz voltando pelo microfone, não era "
                                    + "o Rosielson falando. Ignore essa entrada, não responda "
                                    + "a ela e continue a conversa de onde estava.");
                            silencioAteMs = System.currentTimeMillis() + FiltroEco.SILENCIO_POS_ECO_MS;
                            ouvinte.aoEvento("eco detectado e ignorado: a entrada repete a fala "
                                    + "do Mix " + Privacidade.resumo(transcricaoEntradaTurno.toString())
                                    + "; microfone atenuado por "
                                    + FiltroEco.SILENCIO_POS_ECO_MS + "ms");
                            if (contadorEcos.deveReduzirVolume()
                                    && volumeReproducao > FiltroEco.VOLUME_REDUZIDO) {
                                // 2.1.4: volumeReproducao virou FATOR sobre o
                                // ganho escolhido (o laço de reprodução aplica
                                // ganhoSaida * volumeReproducao no PCM).
                                volumeReproducao = FiltroEco.VOLUME_REDUZIDO;
                                aplicarAlvoRampa();
                                ouvinte.aoEvento("eco repetido: ganho de reprodução reduzido (fator "
                                        + volumeReproducao + " sobre "
                                        + String.format(java.util.Locale.ROOT, "%.1f", ganhoSaida) + "x)");
                                ouvinte.aoProgressoConexao("Estou ouvindo o eco da minha própria "
                                        + "voz. Abaixei meu volume um pouco — se continuar, "
                                        + "abaixa o volume do celular ou usa um fone.");
                            }
                        }
                    }
                    ouvinte.aoTranscricaoEntrada(ev.texto);
                    break;
                case TRANSCRICAO_SAIDA:
                    if (ev.texto != null) {
                        transcricaoSaidaTurno.append(ev.texto);
                        saidaRecenteEco.append(ev.texto);
                        if (saidaRecenteEco.length() > 800) {
                            saidaRecenteEco.delete(0, saidaRecenteEco.length() - 800);
                        }
                    }
                    vigia.atividadeModelo(System.currentTimeMillis());
                    ouvinte.aoTranscricaoSaida(ev.texto);
                    break;
                case INTERROMPIDO: {
                    janelaDescarte.encerrar();
                    corteSuave.encerrar(); // confirmado: corta de vez
                    turnoModeloCompleto = true;
                    filaAudio.clear();
                    interromperReproducao();
                    long agora = System.currentTimeMillis();
                    String latencia = inicioInterrupcaoLocalMs > 0
                            ? " latenciaServidor=" + (agora - inicioInterrupcaoLocalMs) + "ms"
                            : "";
                    // 2.2.3: se a entrada deste turno já foi classificada
                    // como eco pelo conteúdo, a "confirmação" do servidor
                    // era o eco — o estimador aprende esse nível para o
                    // próximo disparo não repetir o ciclo.
                    if (ultimoTurnoEco) {
                        detectorInterrupcao.referencia().aprenderFalsoAlarme(
                                detectorInterrupcao.razaoUltimoDisparo());
                        ouvinte.aoEvento("interrupção confirmada pelo servidor era eco "
                                + "(conteúdo repetia a fala do Mix); estimador aprendeu o eco");
                    }
                    ouvinte.aoEvento("interrupção confirmada pelo servidor (ele falou por cima)"
                            + latencia);
                    inicioInterrupcaoLocalMs = 0;
                    ouvinte.aoInterromper();
                    break;
                }
                case FIM_DE_TURNO: {
                    janelaDescarte.encerrar();
                    turnoModeloCompleto = true;
                    long espera = vigia.esperaRespostaMs(System.currentTimeMillis());
                    if (vigia.turnoAberto() && espera > 0) {
                        turnosSemResposta++;
                        ouvinte.aoEvento("turno fechado sem resposta visível do modelo: "
                                + "espera=" + espera + "ms texto=" + Privacidade.resumo(vigia.textoTurno())
                                + " motivo=" + (ultimoTurnoEco ? "eco"
                                        : ultimoTurnoDuvidoso ? "transcricao-outro-idioma"
                                        : "sem-audio-nem-texto"));
                    }
                    vigia.fimDeTurno(System.currentTimeMillis());
                    avaliarTurnoMic();
                    ouvinte.aoFimDeTurno();
                    break;
                }
                case CHAMADA_FERRAMENTA:
                    if (ev.chamadas != null && !ev.chamadas.isEmpty()) {
                        vigia.atividadeModelo(System.currentTimeMillis());
                        ouvinte.aoChamadaFerramenta(ev.chamadas);
                    }
                    break;
                case CANCELAR_CHAMADAS:
                    ouvinte.aoEvento("sessão Live: chamada de ferramenta cancelada pelo modelo");
                    break;
                case RETOMADA:
                    if (ev.handleRetomada != null && !ev.handleRetomada.isEmpty()) {
                        handleRetomada = ev.handleRetomada;
                        ouvinte.aoHandleRetomada(handleRetomada);
                    }
                    break;
                case VAI_DESCONECTAR:
                    // goAway (2.2.1): não derruba no meio da fala. Marca
                    // pendente; a vigia fecha em janela segura (ninguém
                    // falando) ou no prazo máximo, e o laço reconecta já
                    // no mesmo modelo com o handle de retomada.
                    goAwayPendente = true;
                    goAwayEmMs = System.currentTimeMillis();
                    ouvinte.aoEvento("sessão Live: goAway recebido; renovando em janela segura "
                            + "(prazo máximo " + (RedeReconexao.PRAZO_GOAWAY_MS / 1000) + "s)");
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * Fecha as contas do turno de microfone: registra nível e transcrição
     * no diagnóstico e, se houve voz presente mas nenhuma palavra veio
     * repetidamente, troca a fonte de captura sozinho.
     */
    private void avaliarTurnoMic() {
        double pico = statsTurno.pico();
        boolean vazio = !houveTranscricaoTurno && pico >= AudioEntrada.PICO_VOZ_PRESENTE;
        ouvinte.aoEvento("turno Live: fonte=" + AudioEntrada.nomeFonte(fonteMicAtual)
                + " " + statsTurno.resumo()
                + " transcricao=" + (ultimoTurnoDuvidoso ? "outro-idioma"
                        : houveTranscricaoTurno ? "sim" : "vazia")
                + " ganho=" + String.format(java.util.Locale.ROOT, "%.2f", ganhoMic.ganhoAtual())
                + (ultimoTurnoEco ? " eco=sim" : ""));
        if (ultimoTurnoDuvidoso) {
            // Turno em outro idioma: pede para repetir em português em
            // vez de responder ao texto errado.
            enviarTextoSistema("[aviso interno] A transcrição da última fala dele saiu em "
                    + "outro idioma e foi tratada como ruído. Se você não entendeu o áudio, "
                    + "peça para ele repetir em português; não responda a texto em outro idioma.");
            ultimoTurnoFechadoDuvidoso = true;
            ultimoTurnoDuvidoso = false;
        }
        if (ultimoTurnoEco) {
            // Turno de eco não conta como fala dele nem troca fonte.
            ultimoTurnoEco = false;
            transcricaoEntradaTurno.setLength(0);
            houveTranscricaoTurno = false;
            statsTurno.reiniciar();
            return;
        }
        if (houveTranscricaoTurno) {
            contadorEcos.registrarFalaReal();
            // 2.2.3: esta fonte transcreveu de verdade — a tela guarda
            // para a próxima sessão já começar nela.
            OuvinteFonteBoa ob = ouvinteFonteBoa;
            if (ob != null && !ultimoTurnoDuvidoso) ob.aoFonteBoa(fonteMicAtual);
        }
        // Comparador de fontes: voz baixa repetida troca para a fonte
        // de maior nível útil neste aparelho (nível BRUTO: é o nível
        // real de cada fonte, sem o ganho maquiar).
        boolean baixa = statsTurno.vozBaixa();
        int recomendada = comparadorFontes.registrarTurno(
                fonteMicAtual, statsTurno.nivelVozBruto(), baixa);
        if (baixa) {
            long agora = System.currentTimeMillis();
            if (agora - ultimoAvisoVozBaixaMs > 20_000) {
                ultimoAvisoVozBaixaMs = agora;
                ouvinte.aoProgressoConexao("Sua voz está chegando baixinha aqui. "
                        + "Chega mais perto do celular para eu pegar as palavras certinhas.");
                ouvinte.aoEvento("voz baixa no turno: " + statsTurno.resumo());
            }
        }
        if (recomendada != fonteMicAtual) {
            fonteMicAtual = recomendada;
            geracaoMic++;
            turnosVaziosSeguidos = 0;
            // 2.2.3: eco e ganho são por fonte — reaprender os dois.
            detectorInterrupcao.trocarFonte();
            ganhoMic.reiniciar();
            ouvinte.aoEvento("microfone Live: fonte trocada pelo comparador para "
                    + AudioEntrada.nomeFonte(recomendada) + " (nível útil maior neste aparelho)");
            AudioRecord rec = gravador;
            if (rec != null) {
                try { rec.stop(); } catch (Exception ignored) {}
            }
        } else if (vazio) {
            turnosVaziosSeguidos++;
            if (AudioEntrada.deveTrocarFonte(turnosVaziosSeguidos, pico)) {
                trocarFonteMic(turnosVaziosSeguidos + " turnos com voz presente e transcrição vazia");
            }
        } else if (houveTranscricaoTurno) {
            turnosVaziosSeguidos = 0;
        }
        transcricaoEntradaTurno.setLength(0);
        transcricaoSaidaTurno.setLength(0);
        houveTranscricaoTurno = false;
        statsTurno.reiniciar();
    }

    // ---------- WebSocket (RFC 6455) ----------

    private void conectarSocket() throws Exception {
        Exception ultimo = null;
        // Duas formas de apresentar a chave no upgrade: ?key= na URL (a
        // forma documentada para o WebSocket) e o cabeçalho x-goog-api-key.
        // As duas são tentadas antes de concluir que a chave foi recusada.
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            if (tentativa > 0
                    && decorridoTentativasMs() > LiveProtocolo.TETO_TOTAL_CONEXAO_MS - 5_000) {
                break; // sem tempo no teto total para a segunda forma de chave
            }
            try {
                SSLSocket ssl = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
                ssl.connect(new java.net.InetSocketAddress(HOST, 443), 6_000);
                ssl.setSoTimeout(8_000);
                ssl.startHandshake();
                socket = ssl;
                saidaSocket = ssl.getOutputStream();
                int status = handshake(tentativa == 0);
                if (status == 101) {
                    // Sem timeout infinito: a leitura trabalha em fatias de
                    // 1 s e os prazos de abertura/silêncio decidem (vigia).
                    ssl.setSoTimeout(1000);
                    return;
                }
                String detalhe = ultimoDetalheHandshake;
                fecharSocket();
                DiagnosticoConexao.Resultado diagnostico = DiagnosticoConexao.classificarHttp(
                        DiagnosticoConexao.Etapa.LIVE, status, detalhe);
                ouvinte.aoEvento("sessão Live: handshake recusado (HTTP " + status + ", "
                        + (tentativa == 0 ? "chave na URL" : "chave no cabeçalho") + "): "
                        + diagnostico.resumoTecnico());
                ultimo = new ErroLive(diagnostico);
            } catch (Exception e) {
                ultimo = new ErroLive(DiagnosticoConexao.classificarExcecao(
                        DiagnosticoConexao.Etapa.LIVE, e,
                        DiagnosticoConexao.StatusRede.INDETERMINADO), e);
                fecharSocket();
            }
        }
        throw ultimo != null ? ultimo : new ErroLive(DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.LIVE, new IOException("não consegui conectar"),
                DiagnosticoConexao.StatusRede.INDETERMINADO));
    }

    /** Upgrade HTTP -> WebSocket. 1ª tentativa: chave na URL; 2ª: no cabeçalho. */
    private int handshake(boolean chaveNaUrl) throws Exception {
        byte[] chaveWs = new byte[16];
        aleatorio.nextBytes(chaveWs);
        String caminho = CAMINHO + (chaveNaUrl
                ? "?key=" + java.net.URLEncoder.encode(chave, "UTF-8") : "");
        StringBuilder pedido = new StringBuilder();
        pedido.append("GET ").append(caminho).append(" HTTP/1.1\r\n");
        pedido.append("Host: ").append(HOST).append("\r\n");
        pedido.append("Upgrade: websocket\r\n");
        pedido.append("Connection: Upgrade\r\n");
        pedido.append("Sec-WebSocket-Key: ").append(Base64.encodeToString(chaveWs, Base64.NO_WRAP)).append("\r\n");
        pedido.append("Sec-WebSocket-Version: 13\r\n");
        if (!chaveNaUrl) pedido.append("x-goog-api-key: ").append(chave).append("\r\n");
        pedido.append("\r\n");
        saidaSocket.write(pedido.toString().getBytes(StandardCharsets.US_ASCII));
        saidaSocket.flush();

        InputStream entrada = socket.getInputStream();
        ByteArrayOutputStream cabecalho = new ByteArrayOutputStream();
        int estado = 0; // procura \r\n\r\n
        while (estado < 4) {
            int b = entrada.read();
            if (b < 0) throw new IOException("conexão fechou no handshake");
            cabecalho.write(b);
            if (cabecalho.size() > 16384) throw new IOException("resposta do handshake grande demais");
            if ((estado == 0 || estado == 2) && b == '\r') estado++;
            else if ((estado == 1 || estado == 3) && b == '\n') estado++;
            else estado = b == '\r' ? 1 : 0;
        }
        String texto = cabecalho.toString("US-ASCII");
        String primeiraLinha = texto.split("\r\n")[0];
        String[] partes = primeiraLinha.split(" ");
        if (partes.length < 2) throw new IOException("resposta do handshake inválida");
        int status = Integer.parseInt(partes[1]);
        ultimoDetalheHandshake = "";
        if (status != 101) {
            // Lê o corpo do erro (JSON do Google) para o diagnóstico exato.
            int tamanhoCorpo = 0;
            for (String linha : texto.split("\r\n")) {
                String minuscula = linha.toLowerCase(java.util.Locale.ROOT);
                if (minuscula.startsWith("content-length:")) {
                    try {
                        tamanhoCorpo = Integer.parseInt(linha.substring(linha.indexOf(':') + 1).trim());
                    } catch (NumberFormatException ignored) {}
                }
            }
            if (tamanhoCorpo > 0) {
                int ler = Math.min(tamanhoCorpo, 8192);
                byte[] corpo = new byte[ler];
                int lidos = 0;
                while (lidos < ler) {
                    int n = entrada.read(corpo, lidos, ler - lidos);
                    if (n < 0) break;
                    lidos += n;
                }
                ultimoDetalheHandshake = new String(corpo, 0, lidos, StandardCharsets.UTF_8);
            }
            if (ultimoDetalheHandshake.isEmpty()) ultimoDetalheHandshake = primeiraLinha;
        }
        return status;
    }

    /**
     * Enfileira o texto para a thread de envio. Nunca escreve no socket na
     * thread chamadora — a saudação ao conectar vem da thread principal e
     * foi exatamente isso que gerou o NetworkOnMainThreadException do ciclo.
     */
    private void enviarTexto(String texto) {
        if (!conectada) return;
        enviador.enviar(1, texto.getBytes(StandardCharsets.UTF_8));
    }

    /** Enfileira um quadro (ping/pong/texto/áudio) para a thread de envio. */
    private void enviarQuadro(int opcode, byte[] dados) {
        enviador.enviar(opcode, dados);
    }

    /** Escrita real no socket — só roda na thread "live-envio". */
    private void escreverQuadroSocket(int opcode, byte[] dados) throws IOException {
        synchronized (travaEnvio) {
            if (saidaSocket == null) throw new IOException("sem conexão");
            ByteArrayOutputStream quadro = new ByteArrayOutputStream(dados.length + 14);
            quadro.write(0x80 | opcode);
            byte[] mascara = new byte[4];
            aleatorio.nextBytes(mascara);
            int tamanho = dados.length;
            if (tamanho < 126) {
                quadro.write(0x80 | tamanho);
            } else if (tamanho <= 0xFFFF) {
                quadro.write(0x80 | 126);
                quadro.write((tamanho >> 8) & 0xFF);
                quadro.write(tamanho & 0xFF);
            } else {
                quadro.write(0x80 | 127);
                for (int i = 7; i >= 0; i--) quadro.write((int) ((tamanho >> (8 * i)) & 0xFF));
            }
            quadro.write(mascara);
            for (int i = 0; i < tamanho; i++) quadro.write(dados[i] ^ mascara[i % 4]);
            saidaSocket.write(quadro.toByteArray());
            saidaSocket.flush();
        }
    }

    private static final class Quadro {
        boolean fim;
        int opcode;
        byte[] dados = new byte[0];
    }

    /**
     * Lê um quadro com vigia de prazos: esperando o primeiro byte, a leitura
     * trabalha em fatias de 1 s e devolve null quando a fatia vence sem
     * quadro (quem chama confere os prazos de abertura e de silêncio).
     * Começado um quadro, o restante tem 10 s; estourar no meio é erro de
     * conexão. EOF vira IOException ("a conexão fechou").
     */
    private Quadro lerQuadroComVigia(InputStream entrada) throws IOException {
        int b0;
        definirTimeoutLeitura(1000);
        try {
            b0 = entrada.read();
        } catch (java.net.SocketTimeoutException e) {
            return null; // fatia vencida sem quadro: os prazos decidem
        }
        if (b0 < 0) throw new IOException("a conexão fechou");
        definirTimeoutLeitura(10_000);
        try {
            return lerRestoDoQuadro(entrada, b0);
        } finally {
            definirTimeoutLeitura(1000);
        }
    }

    private void definirTimeoutLeitura(int ms) {
        try {
            if (socket != null) socket.setSoTimeout(ms);
        } catch (Exception ignored) {}
    }

    private Quadro lerRestoDoQuadro(InputStream entrada, int b0) throws IOException {
        int b1 = entrada.read();
        if (b1 < 0) throw new IOException("a conexão fechou");
        Quadro q = new Quadro();
        q.fim = (b0 & 0x80) != 0;
        q.opcode = b0 & 0x0F;
        boolean mascarado = (b1 & 0x80) != 0;
        long tamanho = b1 & 0x7F;
        if (tamanho == 126) {
            tamanho = ((long) lerByte(entrada) << 8) | lerByte(entrada);
        } else if (tamanho == 127) {
            tamanho = 0;
            for (int i = 0; i < 8; i++) tamanho = (tamanho << 8) | lerByte(entrada);
        }
        if (tamanho < 0 || tamanho > 16 * 1024 * 1024) throw new IOException("quadro grande demais");
        byte[] mascara = new byte[4];
        if (mascarado) lerExato(entrada, mascara, 4);
        q.dados = new byte[(int) tamanho];
        lerExato(entrada, q.dados, (int) tamanho);
        if (mascarado) {
            for (int i = 0; i < q.dados.length; i++) q.dados[i] ^= mascara[i % 4];
        }
        return q;
    }

    private int lerByte(InputStream entrada) throws IOException {
        int b = entrada.read();
        if (b < 0) throw new IOException("conexão fechou no meio do quadro");
        return b;
    }

    private void lerExato(InputStream entrada, byte[] destino, int total) throws IOException {
        int lidos = 0;
        while (lidos < total) {
            int n = entrada.read(destino, lidos, total - lidos);
            if (n < 0) throw new IOException("conexão fechou no meio do quadro");
            lidos += n;
        }
    }

    private void fecharSocket() {
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        socket = null;
        saidaSocket = null;
    }

    // ---------- áudio: microfone 16 kHz e reprodução 24 kHz ----------

    private void iniciarAudio() {
        pararAudio();
        vigia.reiniciar();
        threadReproducao = new Thread(this::lacoReproducao, "live-reproducao");
        threadReproducao.start();
        threadMic = new Thread(this::lacoMic, "live-microfone");
        threadMic.start();
        int geracao = ++geracaoVigia;
        new Thread(() -> lacoVigia(geracao), "live-vigia-turno").start();
    }

    /**
     * Vigia de turno: ele falou, parou, e o modelo não respondeu?
     * Em 2 s força o fim do turno (fim do áudio + silêncio); em mais
     * 5 s dá a sessão como morta, reconecta em silêncio e reenvia a
     * última fala dele (2.2.2: sem o "voltei").
     */
    private void lacoVigia(int geracao) {
        while (querConectar && setupPronto && geracao == geracaoVigia) {
            dormir(250);
            if (!querConectar || !setupPronto || geracao != geracaoVigia) break;
            long agora = System.currentTimeMillis();
            VigiaTurno.Acao acao = vigia.avaliar(agora);
            if (vigia.fimFalaMs() >= 0 && !vigia.respondeu()) {
                medidorLatencia.fimDaFala(vigia.fimFalaMs());
                aguardandoPrimeiroAudio = true;
            }
            long ultimaFala = Math.max(ultimoNivelFalaUsuarioMs, fimFalaEmMs);
            if (RedeReconexao.deveRenovarSessao(
                    setupConfirmadoEm > 0 ? agora - setupConfirmadoEm : 0,
                    falando, vigia.turnoAberto(),
                    ultimaFala > 0 ? agora - ultimaFala : Long.MAX_VALUE,
                    goAwayPendente, goAwayPendente ? agora - goAwayEmMs : 0)) {
                ouvinte.aoEvento("sessão Live: renovação preventiva em janela segura (idade="
                        + (setupConfirmadoEm > 0 ? (agora - setupConfirmadoEm) / 1000 : 0)
                        + "s goAway=" + goAwayPendente + " servicoMic=" + servicoMicAtivo + ")");
                reconexaoPreventiva = true;
                fecharSocket(); // o laço reconecta já, com retomada
                break;
            }
            if (acao == VigiaTurno.Acao.FORCAR_FIM_TURNO) {
                medidorLatencia.turnoForcado();
                turnosSemResposta++;
                ouvinte.aoEvento("vigia de turno: ele falou e o modelo não respondeu em "
                        + (VigiaTurno.PRAZO_FORCAR_MS / 1000) + "s; forçando o fim do turno "
                        + "(audioStreamEnd + silêncio) texto=" + Privacidade.resumo(vigia.textoTurno()));
                // 2.2.2: activityEnd só vale com a detecção automática
                // desligada (a sessão usa a automática). audioStreamEnd
                // + ~900 ms de silêncio fecham o turno de verdade.
                enviarTexto(LiveProtocolo.montarFimAudio());
                silencioForcadoAteMs = agora + 900;
            } else if (acao == VigiaTurno.Acao.RECONECTAR) {
                ouvinte.aoEvento("vigia de turno: sessão sem resposta mesmo após forçar; "
                        + "dando a sessão como morta e reconectando (turnosSemResposta="
                        + turnosSemResposta + ")");
                textoParaReenviar = vigia.textoTurno() == null ? "" : vigia.textoTurno();
                vigiaReconectando = true;
                fecharSocket(); // o laço reconecta em silêncio e reenvia a fala
                break;
            }
        }
    }

    private void pararAudio() {
        geracaoVigia++;
        vigia.reiniciar();
        liberarEfeitosAudio();
        detectorInterrupcao.reiniciar();
        janelaDescarte.encerrar();
        nivelSaidaAtual = 0;
        if (gravador != null) {
            try { gravador.stop(); } catch (Exception ignored) {}
            try { gravador.release(); } catch (Exception ignored) {}
            gravador = null;
        }
        if (reprodutor != null) {
            try { reprodutor.stop(); } catch (Exception ignored) {}
            try { reprodutor.release(); } catch (Exception ignored) {}
            reprodutor = null;
        }
        filaAudio.clear();
        if (falando) {
            falando = false;
            ouvinte.aoEstadoFala(false);
        }
    }

    // Na Live (modo de comunicação), VOICE_COMMUNICATION primeiro: é a
    // fonte para a qual o AEC do aparelho tem a referência certa do
    // fluxo de voz. O comparador troca se outra fonte entregar nível
    // útil maior neste aparelho.
    private volatile int fonteMicAtual = AudioEntrada.FONTE_VOICE_COMMUNICATION;

    /** Avisa qual fonte transcreveu bem (a tela guarda para a próxima sessão). */
    public interface OuvinteFonteBoa {
        void aoFonteBoa(int fonte);
    }

    private volatile OuvinteFonteBoa ouvinteFonteBoa;

    public void definirOuvinteFonteBoa(OuvinteFonteBoa ouvinte) {
        this.ouvinteFonteBoa = ouvinte;
    }

    /**
     * Fonte inicial lembrada da última sessão que transcreveu bem
     * (2.2.3): sem isto, toda sessão recomeçava na fonte que neste
     * aparelho transcreve vazio e perdia os primeiros turnos.
     */
    public void definirFonteInicial(int fonte) {
        for (int f : AudioEntrada.ORDEM_FONTES) {
            if (f == fonte) {
                fonteMicAtual = fonte;
                return;
            }
        }
    }

    public int fonteMicAtual() { return fonteMicAtual; }
    private volatile int taxaCapturaAtual = LiveProtocolo.TAXA_ENTRADA;
    private volatile int geracaoMic = 0;
    private final AudioEntrada.Ganho ganhoMic = new AudioEntrada.Ganho();
    private final AudioEntrada.EstatisticasTurno statsTurno = new AudioEntrada.EstatisticasTurno();
    private volatile boolean houveTranscricaoTurno = false;
    private volatile int turnosVaziosSeguidos = 0;
    /** Vigia do microfone mudo/erro de leitura (2.1.6). */
    private volatile int blocosZeroSeguidos = 0;
    private volatile int errosLeituraSeguidos = 0;

    /**
     * Microfone sempre aberto, inclusive enquanto o Mix fala (barge-in,
     * igual ao PC): o áudio real vai para o modelo o tempo todo — é o VAD
     * do servidor que detecta a interrupção. O detector local corta a
     * reprodução na hora, sem esperar a ida e volta.
     *
     * Fonte: começa em VOICE_COMMUNICATION (ver fonteMicAtual: é a que
     * tem o cancelamento de eco do aparelho casado com a voz tocando).
     * Se turnos seguidos tiverem voz presente mas nenhuma transcrição, a
     * fonte troca sozinha (VOICE_RECOGNITION, depois MIC, na ordem de
     * AudioEntrada.ORDEM_FONTES) e o diagnóstico registra. O ganho
     * adaptativo mantém a voz num nível saudável sem clipar (2.2.2:
     * congelado enquanto o Mix fala).
     */
    private void lacoMic() {
        int minhaGeracao = geracaoMic;
        int minimo = AudioRecord.getMinBufferSize(LiveProtocolo.TAXA_ENTRADA,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int buffer = Math.max(minimo, BYTES_POR_LEITURA_MIC * 4);
        AudioRecord rec = criarGravador(buffer);
        if (rec == null) {
            ouvinte.aoEvento("sessão Live: microfone indisponível");
            fecharSocket();
            return;
        }
        gravador = rec;
        ligarEfeitosAudio(rec.getAudioSessionId());
        ouvinte.aoEvento("microfone Live: fonte=" + AudioEntrada.nomeFonte(fonteMicAtual)
                + " taxa=" + taxaCapturaAtual + " Hz");
        try {
            android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
            rec.startRecording();
            int bytesLeitura = taxaCapturaAtual == 48000
                    ? BYTES_POR_LEITURA_MIC * 3 : BYTES_POR_LEITURA_MIC;
            byte[] leitura = new byte[bytesLeitura];
            byte[] silencio = new byte[BYTES_POR_LEITURA_MIC];
            blocosZeroSeguidos = 0;
            errosLeituraSeguidos = 0;
            while (querConectar && setupPronto && gravador == rec && geracaoMic == minhaGeracao) {
                int n = rec.read(leitura, 0, leitura.length);
                if (n < 0) {
                    // Erro de leitura (ex.: microfone tomado por outro
                    // app): conta e recria o gravador em vez de dormir
                    // para sempre com a sessão "viva" e surda.
                    errosLeituraSeguidos++;
                    if (errosLeituraSeguidos == 1 || errosLeituraSeguidos % 20 == 0) {
                        ouvinte.aoEvento("microfone Live: erro de leitura codigo=" + n
                                + " seguidos=" + errosLeituraSeguidos
                                + " segundoPlano=" + emSegundoPlano
                                + " servicoMic=" + servicoMicAtivo);
                    }
                    if (errosLeituraSeguidos >= 5) {
                        recriarGravador("erros de leitura seguidos (codigo=" + n + ")");
                        break;
                    }
                    dormir(30);
                    continue;
                }
                if (n == 0) {
                    dormir(10);
                    continue;
                }
                errosLeituraSeguidos = 0;
                byte[] trechoBruto = n == leitura.length ? leitura
                        : java.util.Arrays.copyOf(leitura, n);
                byte[] trecho16 = taxaCapturaAtual == 48000
                        ? AudioEntrada.reamostrar48para16(trechoBruto) : trechoBruto;
                if (!AudioEntrada.blocoValido(trecho16)) continue;
                // Vigia do microfone mudo: zeros digitais seguidos com a
                // sessão ativa = o sistema calou a captura (segundo
                // plano sem serviço, foco tomado...). Recria o gravador
                // e registra o estado — tocar na bolinha não pode ser
                // o "acordador" da escuta.
                if (AudioEntrada.nivelPico(trecho16) == 0 && !micSilenciado) {
                    blocosZeroSeguidos++;
                    if (blocosZeroSeguidos >= 94 && !micMudoDetectado) { // ~3 s
                        micMudoDetectado = true;
                        ouvinte.aoEvento("microfone Live: MUDO (zeros digitais por ~3s) "
                                + "segundoPlano=" + emSegundoPlano
                                + " servicoMic=" + servicoMicAtivo
                                + " focoAudio=" + focoAudioConcedido
                                + " fonte=" + AudioEntrada.nomeFonte(fonteMicAtual));
                        recriarGravador("microfone mudo (zeros digitais)");
                        break;
                    }
                } else {
                    blocosZeroSeguidos = 0;
                    micMudoDetectado = false;
                }
                statsTurno.registrar(trecho16);
                long agora = System.currentTimeMillis();
                // 2.2.2: ganho CONGELADO enquanto o Mix fala e por meio
                // segundo depois (o eco ainda morrendo). Antes ele subia
                // o eco até o volume de uma voz e o detector cortava o
                // Mix sem ninguém ter falado.
                boolean adaptarGanho = !falando
                        && (fimFalaEmMs <= 0 || agora - fimFalaEmMs > 500);
                byte[] trecho = ganhoMic.aplicar(trecho16, adaptarGanho);
                statsTurno.registrarPosGanho(trecho);
                double nivelMic = micSilenciado ? 0 : LiveProtocolo.nivelPcm(trecho);
                ouvinte.aoNivelMic(nivelMic);
                // Referência do eco (2.1.6): saída pós-ganho limitada a
                // 0.7 alimenta o estimador, que aprende a atenuação
                // real do aparelho. O detector corta local em ~140 ms
                // de fala acima do eco esperado — sensação de ligação.
                // 2.2.2: é o nível do que está SOANDO agora (não do que
                // acabou de ser escrito no buffer) e, com a voz abafada
                // esperando confirmação, o eco esperado cai junto.
                double saidaRef = Math.min(nivelSaidaAtual
                        * (vozAbafada ? Interrupcao.CorteSuave.VOLUME_ABAFADO : 1.0), 0.7);
                ecoReferencia = detectorInterrupcao.referencia().ecoEsperado(saidaRef);
                boolean disparou = detectorInterrupcao.alimentar(nivelMic, saidaRef, falando,
                        agora, inicioFalaAtualMs);
                boolean eleFalando = falando
                        ? detectorInterrupcao.usuarioFalando()
                        : nivelMic > 0.10;
                vigia.nivelFalaUsuario(eleFalando && !micSilenciado, agora);
                if (eleFalando && !micSilenciado) ultimoNivelFalaUsuarioMs = agora;
                if (disparou) {
                    // 2.2.2 — corte em duas etapas. Primeiro ABAFA a voz
                    // na hora (soa como "parou para ouvir"), sem jogar o
                    // áudio fora; só corta de vez se ele continuar
                    // falando ou se o servidor confirmar. Eco forte
                    // sozinho não deixa mais o Mix mudo no meio da frase.
                    long latencia = detectorInterrupcao.ultimaLatenciaMs();
                    if (corteSuave.disparou(agora, agora - latencia,
                            detectorInterrupcao.razaoUltimoDisparo())
                            == Interrupcao.CorteSuave.Acao.ABAFAR) {
                        inicioInterrupcaoLocalMs = agora - latencia;
                        abafarVoz(true);
                        ouvinte.aoEvento("interrupção local: voz abafada em " + latencia
                                + "ms (meta <" + Interrupcao.META_LATENCIA_MS
                                + "ms), esperando confirmação; atenuacaoEco="
                                + String.format(java.util.Locale.ROOT, "%.2f",
                                        detectorInterrupcao.referencia().atenuacao()));
                    }
                }
                if (corteSuave.suspeitando()) {
                    // 2.2.3: confirma só com fala FORTE acima do eco da
                    // voz já abafada — o eco cai junto com o abafamento,
                    // a voz dele não. Era o elo que faltava no ciclo de
                    // interrupções falsas do teste de 14/12.
                    boolean forte = detectorInterrupcao.forte(nivelMic, saidaRef);
                    Interrupcao.CorteSuave.Acao passo =
                            corteSuave.avaliar(agora, detectorInterrupcao.usuarioFalando(), forte);
                    if (passo == Interrupcao.CorteSuave.Acao.CORTAR) {
                        // Ele continuou falando: corta de vez (sem esperar
                        // o servidor) e descarta o resto do turno velho.
                        janelaDescarte.iniciar(agora);
                        filaAudio.clear();
                        interromperReproducao();
                        ouvinte.aoEvento("interrupção local confirmada: ele continuou falando; "
                                + "fala do Mix cortada");
                        ouvinte.aoInterromper();
                    } else if (passo == Interrupcao.CorteSuave.Acao.RESTAURAR) {
                        // Ninguém confirmou: era eco. A voz volta sem
                        // buraco e o estimador aprende esse nível de eco.
                        abafarVoz(false);
                        if (falando) {
                            detectorInterrupcao.referencia().aprenderFalsoAlarme(corteSuave.razao());
                        }
                        inicioInterrupcaoLocalMs = 0;
                        ouvinte.aoEvento("interrupção local era falso alarme (eco): voz restaurada; "
                                + "atenuacaoEco="
                                + String.format(java.util.Locale.ROOT, "%.2f",
                                        detectorInterrupcao.referencia().atenuacao()));
                    }
                }
                // Duplex sem portões (2.1.6): o áudio vai SEMPRE. Só
                // atenua o bloco quando ele é provavelmente só eco
                // (Mix falando, nível no patamar do eco esperado)
                // ou no respiro pós-eco confirmado — o começo de uma
                // interrupção nunca é comido por silêncio forçado.
                byte[] enviar;
                if (micSilenciado || agora < silencioForcadoAteMs) {
                    // Silêncio forçado (2.2.2): logo depois do fim do
                    // áudio pedido pela vigia, o VAD vê o fim da fala.
                    enviar = silencio;
                } else {
                    double fator = agora < silencioAteMs
                            ? FiltroEco.FATOR_ECO
                            : FiltroEco.fatorEnvio(nivelMic, ecoReferencia, falando,
                                    detectorInterrupcao.usuarioFalando(),
                                    corteSuave.suspeitando());
                    enviar = fator >= 1.0 ? trecho : FiltroEco.atenuar(trecho, fator);
                }
                enviarTexto(LiveProtocolo.montarAudioEntrada(
                        Base64.encodeToString(enviar, Base64.NO_WRAP)));
            }
        } catch (Exception e) {
            ouvinte.aoEvento("sessão Live: erro no microfone (" + e.getClass().getSimpleName() + ")");
        } finally {
            liberarEfeitosAudio();
            try { rec.stop(); } catch (Exception ignored) {}
            try { rec.release(); } catch (Exception ignored) {}
            if (gravador == rec) gravador = null;
            // Troca de fonte pedida: religa o microfone já com a fonte nova.
            if (querConectar && setupPronto && geracaoMic != minhaGeracao) {
                threadMic = new Thread(this::lacoMic, "live-microfone");
                threadMic.start();
            }
        }
    }

    /**
     * Troca a fonte do microfone e religa a captura (a sessão Live continua).
     * Chamado quando há voz presente mas nenhuma palavra é transcrita.
     */
    private void trocarFonteMic(String motivo) {
        int anterior = fonteMicAtual;
        fonteMicAtual = AudioEntrada.proximaFonte(fonteMicAtual);
        geracaoMic++;
        turnosVaziosSeguidos = 0;
        // 2.2.3: eco e ganho são por fonte — reaprender os dois (a
        // atenuação aprendida com AEC não vale para a fonte sem AEC).
        detectorInterrupcao.trocarFonte();
        ganhoMic.reiniciar();
        ouvinte.aoEvento("microfone Live: trocando a fonte " + AudioEntrada.nomeFonte(anterior)
                + " -> " + AudioEntrada.nomeFonte(fonteMicAtual) + " (" + motivo + ")");
        ouvinte.aoProgressoConexao("Ouvi sua voz, mas as palavras não chegaram claras. "
                + "Ajustei o microfone (" + AudioEntrada.nomeFonte(fonteMicAtual)
                + "); pode falar de novo.");
        AudioRecord rec = gravador;
        if (rec != null) {
            try { rec.stop(); } catch (Exception ignored) {}
        }
    }

    /** VOICE_RECOGNITION primeiro; 16 kHz direto, com reserva de 48 kHz reamostrado. */
    private AudioRecord criarGravador(int buffer) {
        int[] taxas = {LiveProtocolo.TAXA_ENTRADA, 48000};
        for (int taxa : taxas) {
            try {
                AudioRecord rec = new AudioRecord(fonteMicAtual,
                        taxa, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(buffer, taxa == 48000 ? BYTES_POR_LEITURA_MIC * 12 : buffer));
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                    taxaCapturaAtual = taxa;
                    return rec;
                }
                rec.release();
            } catch (Exception ignored) {}
        }
        return null;
    }

    /** Cancelamento de eco + supressão de ruído + ganho, quando o aparelho oferece. */
    private void ligarEfeitosAudio(int sessaoAudio) {
        liberarEfeitosAudio();
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                canceladorEco = AcousticEchoCanceler.create(sessaoAudio);
                if (canceladorEco != null) canceladorEco.setEnabled(true);
            }
        } catch (Exception ignored) {}
        try {
            if (NoiseSuppressor.isAvailable()) {
                supressorRuido = NoiseSuppressor.create(sessaoAudio);
                if (supressorRuido != null) supressorRuido.setEnabled(true);
            }
        } catch (Exception ignored) {}
        try {
            if (AutomaticGainControl.isAvailable()) {
                controleGanho = AutomaticGainControl.create(sessaoAudio);
                if (controleGanho != null) controleGanho.setEnabled(true);
            }
        } catch (Exception ignored) {}
        boolean aecLigado = false;
        boolean nsLigado = false;
        boolean agcLigado = false;
        try { aecLigado = canceladorEco != null && canceladorEco.getEnabled(); } catch (Exception ignored) {}
        try { nsLigado = supressorRuido != null && supressorRuido.getEnabled(); } catch (Exception ignored) {}
        try { agcLigado = controleGanho != null && controleGanho.getEnabled(); } catch (Exception ignored) {}
        ouvinte.aoEvento("cancelamento de eco: " + (aecLigado ? "ligado" : "indisponível neste aparelho")
                + "; supressão de ruído: " + (nsLigado ? "ligada" : "indisponível")
                + "; ganho automático do aparelho: " + (agcLigado ? "ligado" : "indisponível")
                + "; fonte=" + AudioEntrada.nomeFonte(fonteMicAtual)
                + "; modo do aparelho: " + (gerenciadorAudio != null
                        ? String.valueOf(gerenciadorAudio.getMode()) : "?")
                + " (Mix não usa modo de ligação)");
    }

    private void liberarEfeitosAudio() {
        if (canceladorEco != null) {
            try { canceladorEco.release(); } catch (Exception ignored) {}
            canceladorEco = null;
        }
        if (supressorRuido != null) {
            try { supressorRuido.release(); } catch (Exception ignored) {}
            supressorRuido = null;
        }
        if (controleGanho != null) {
            try { controleGanho.release(); } catch (Exception ignored) {}
            controleGanho = null;
        }
    }

    /** Buffer do alto-falante (2.2.2): ~200 ms a 24 kHz (antes ~100 ms, secava fácil). */
    private static final int BUFFER_SAIDA_BYTES = 9600;
    /** Sub-blocos de escrita de 40 ms: a boca e o eco acompanham o som em passos curtos. */
    private static final int SUBBLOCO_SAIDA_BYTES = SaidaVoz.Colchao.BYTES_POR_MS * 40;
    private volatile long ultimoNivelPublicadoMs = 0;
    private volatile int underrunsInicioTurno = 0;
    /** Vezes que o alto-falante esvaziou NO MEIO do turno (a rede atrasou): o "mute breve". */
    private volatile int secasNoTurno = 0;

    private void lacoReproducao() {
        int minimo = AudioTrack.getMinBufferSize(LiveProtocolo.TAXA_SAIDA,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack trilha;
        try {
            // Saída como assistente (2.2.1): USAGE_ASSISTANT +
            // CONTENT_TYPE_SPEECH — mídia/assistente, nunca fluxo de
            // ligação. O eco é tratado pelo AEC da captura + filtro
            // por referência (FiltroEco/Interrupcao), sem depender do
            // modo de comunicação. 2.2.2: buffer de ~200 ms (o corte da
            // interrupção é por volume/flush, não depende do buffer).
            trilha = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(LiveProtocolo.TAXA_SAIDA)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build())
                    .setBufferSizeInBytes(Math.max(minimo, BUFFER_SAIDA_BYTES))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build();
            if (trilha.getState() != AudioTrack.STATE_INITIALIZED) {
                trilha.release();
                throw new IOException("alto-falante não inicializou");
            }
            try { trilha.setVolume(1.0f); } catch (Exception ignored) {}
            ouvinte.aoEvento("saída de voz: assistente/mídia (USAGE_ASSISTANT), ganho digital "
                    + String.format(java.util.Locale.ROOT, "%.1f", ganhoSaida)
                    + "x com rampa de 150ms e teto de pico 0.89 (ponto único de ganho); "
                    + "buffer=" + trilha.getBufferSizeInFrames() + " quadros, colchão "
                    + SaidaVoz.Colchao.INICIO_MS + "ms");
        } catch (Exception e) {
            ouvinte.aoEvento("sessão Live: alto-falante indisponível (" + e.getClass().getSimpleName() + ")");
            return;
        }
        reprodutor = trilha;
        nivelTocando.reiniciar();
        colchao.novoTurno();
        vozAbafada = false;
        try {
            android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
            trilha.play();
            byte[] emMaos = null;           // pedaço tirado da fila, ainda não tocado
            int geracaoVista = geracaoCorte;
            long fimAudioTocadoMs = 0;      // quando o último áudio escrito acabou de soar
            long seguradaDesdeMs = 0;       // fala segurada por perda transitória de foco
            while (querConectar && reprodutor == trilha) {
                if (geracaoVista != geracaoCorte) {
                    // Houve corte (interrupção): larga o que tinha na mão.
                    geracaoVista = geracaoCorte;
                    emMaos = null;
                    fimAudioTocadoMs = 0;
                }
                publicarNivelTocando(trilha);
                if (falaSeguradaPorFoco && falando) {
                    // Perda transitória de foco: segura a fala (o áudio
                    // espera) até o foco voltar — com prazo (2.2.2): mais
                    // de 6 s segurada, a fala velha é descartada.
                    long agora = System.currentTimeMillis();
                    if (seguradaDesdeMs == 0) {
                        seguradaDesdeMs = agora;
                        try { trilha.pause(); } catch (Exception ignored) {}
                    }
                    if (SaidaVoz.PoliticaFoco.segurarEsgotado(seguradaDesdeMs, agora)) {
                        ouvinte.aoEvento("foco de áudio: fala segurada por mais de "
                                + (SaidaVoz.PoliticaFoco.PRAZO_SEGURAR_MS / 1000)
                                + "s; descartada para não falar fora de hora");
                        seguradaDesdeMs = 0;
                        falaSeguradaPorFoco = false;
                        filaAudio.clear();
                        interromperReproducao();
                        continue;
                    }
                    dormir(50);
                    continue;
                }
                if (seguradaDesdeMs != 0) {
                    seguradaDesdeMs = 0;
                    try { trilha.play(); } catch (Exception ignored) {}
                }
                if (emMaos == null) {
                    emMaos = filaAudio.poll(falando ? 20 : 100, TimeUnit.MILLISECONDS);
                    if (emMaos == null) {
                        // Nada novo: o turno acabou? Só solta a fala/foco
                        // com tudo já tocado e (turno completo + 300 ms)
                        // ou 1,5 s sem áudio novo — não a cada respiro
                        // da rede, como na 2.2.1.
                        if (falando) {
                            long agora = System.currentTimeMillis();
                            if (nivelTocando.tocouTudo(cabecaReproducao(trilha))) {
                                if (fimAudioTocadoMs == 0) {
                                    fimAudioTocadoMs = agora;
                                    colchao.secou();
                                }
                                if (SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(true,
                                        turnoModeloCompleto, agora - fimAudioTocadoMs)) {
                                    encerrarFalaTurno(trilha);
                                    fimAudioTocadoMs = 0;
                                }
                            }
                        }
                        continue;
                    }
                    geracaoVista = geracaoCorte;
                }
                if (colchao.esperando()) {
                    // Colchão: começo do turno espera ~300 ms juntados
                    // (após uma seca, ~200 ms) — a rede pode atrasar um
                    // pedaço sem o alto-falante ficar mudo no meio.
                    int naFila = emMaos.length + bytesNaFila();
                    if (!colchao.podeTocar(naFila, turnoModeloCompleto, System.currentTimeMillis())) {
                        dormir(15);
                        continue;
                    }
                }
                if (!falando) {
                    falando = true;
                    inicioFalaAtualMs = System.currentTimeMillis();
                    underrunsInicioTurno = underruns(trilha);
                    secasNoTurno = 0;
                    pedirFocoFala();
                    ouvinte.aoEstadoFala(true);
                } else if (fimAudioTocadoMs != 0) {
                    secasNoTurno++; // tinha tocado tudo e o turno continuou
                }
                fimAudioTocadoMs = 0;
                escreverEmSubBlocos(trilha, emMaos, geracaoVista);
                emMaos = null;
                // Áudio tocando = o modelo respondeu (vigia de turno).
                vigia.atividadeModelo(System.currentTimeMillis());
            }
        } catch (Exception e) {
            ouvinte.aoEvento("sessão Live: erro no alto-falante (" + e.getClass().getSimpleName() + ")");
        } finally {
            try { trilha.stop(); } catch (Exception ignored) {}
            try { trilha.release(); } catch (Exception ignored) {}
            if (reprodutor == trilha) reprodutor = null;
            nivelTocando.reiniciar();
        }
    }

    /**
     * Escreve um pedaço da voz em sub-blocos de 40 ms. Cada sub-bloco
     * guarda o nível ANTES do ganho (boca) e DEPOIS do ganho (eco) junto
     * com o quadro em que termina: assim a boca e o detector de
     * interrupção usam o que está soando, não o que foi escrito.
     */
    private void escreverEmSubBlocos(AudioTrack trilha, byte[] trecho, int geracao) {
        // 2.1.5: ganho num único ponto (o PCM), com rampa de ~150 ms e
        // teto de pico — trocar de modo/fluxo não salta o volume.
        byte[] amplificado = SaidaVoz.aplicarGanhoComRampa(trecho, rampaSaida);
        for (int pos = 0; pos < amplificado.length; pos += SUBBLOCO_SAIDA_BYTES) {
            if (geracao != geracaoCorte || reprodutor != trilha || !querConectar) return;
            int tam = Math.min(SUBBLOCO_SAIDA_BYTES, amplificado.length - pos);
            tam -= tam % 2;
            if (tam <= 0) break;
            byte[] original = java.util.Arrays.copyOfRange(trecho, pos, pos + tam);
            byte[] saida = java.util.Arrays.copyOfRange(amplificado, pos, pos + tam);
            int escritos = trilha.write(saida, 0, saida.length);
            if (escritos > 0) {
                nivelTocando.escreveu(escritos / 2, SaidaVoz.nivelBoca(original),
                        LiveProtocolo.nivelPcm(saida));
            }
            publicarNivelTocando(trilha);
        }
    }

    /** Posição de reprodução em quadros (o int do Android é sem sinal). */
    private static long cabecaReproducao(AudioTrack trilha) {
        try { return trilha.getPlaybackHeadPosition() & 0xFFFFFFFFL; }
        catch (Exception e) { return Long.MAX_VALUE; }
    }

    private static int underruns(AudioTrack trilha) {
        try { return trilha.getUnderrunCount(); } catch (Exception e) { return 0; }
    }

    private int bytesNaFila() {
        int total = 0;
        for (byte[] b : filaAudio) total += b.length;
        return total;
    }

    /**
     * Nível do que está soando agora → referência do eco (pós-ganho) e
     * boca (antes do ganho; zero com a voz abafada). A boca recebe no
     * máximo a cada 30 ms.
     */
    private void publicarNivelTocando(AudioTrack trilha) {
        long cabeca = cabecaReproducao(trilha);
        nivelSaidaAtual = nivelTocando.nivelEcoEm(cabeca);
        if (!falando) return;
        long agora = System.currentTimeMillis();
        if (agora - ultimoNivelPublicadoMs < 30) return;
        ultimoNivelPublicadoMs = agora;
        ouvinte.aoNivelSaida(vozAbafada ? 0 : nivelTocando.nivelEm(cabeca));
    }

    /** Fim da fala do turno: solta o foco, registra falhas de buffer e avisa a tela. */
    private void encerrarFalaTurno(AudioTrack trilha) {
        if (!falando) return;
        falando = false;
        nivelSaidaAtual = 0;
        fimFalaEmMs = System.currentTimeMillis();
        colchao.novoTurno();
        if (vozAbafada) {
            // Acabou a fala com a voz abafada (interrupção não confirmada):
            // o próximo turno começa no volume normal.
            corteSuave.encerrar();
            abafarVoz(false);
        }
        soltarFocoFala();
        // O fim natural da fala também conta como underrun no Android;
        // o que importa são as secas no MEIO do turno.
        int falhas = underruns(trilha) - underrunsInicioTurno;
        if (secasNoTurno > 0 || falhas > 1 + secasNoTurno) {
            ouvinte.aoEvento("saída de voz: alto-falante secou " + secasNoTurno
                    + "x no meio do turno (rede atrasou); underruns do Android=" + falhas);
        }
        ouvinte.aoNivelSaida(0);
        ouvinte.aoEstadoFala(false);
    }

    /** Abafa (ou restaura) a voz na hora: o volume da trilha vale para o que já está no buffer. */
    private void abafarVoz(boolean abafar) {
        vozAbafada = abafar;
        AudioTrack trilha = reprodutor;
        if (trilha == null) return;
        try {
            trilha.setVolume(abafar ? Interrupcao.CorteSuave.VOLUME_ABAFADO : 1.0f);
        } catch (Exception ignored) {}
    }

    private void interromperReproducao() {
        geracaoCorte++;
        corteSuave.encerrar();
        AudioTrack trilha = reprodutor;
        if (trilha != null) {
            try {
                trilha.pause();
                trilha.flush();
                nivelTocando.reiniciar(); // flush zera a posição de reprodução
                trilha.setVolume(1.0f);
                trilha.play();
            } catch (Exception ignored) {}
        }
        vozAbafada = false;
        colchao.novoTurno();
        if (falando) {
            falando = false;
            nivelSaidaAtual = 0;
            fimFalaEmMs = System.currentTimeMillis();
            falaSeguradaPorFoco = false;
            soltarFocoFala();
            ouvinte.aoNivelSaida(0);
            ouvinte.aoEstadoFala(false);
        }
    }

    private void dormir(long ms) {
        // Sem re-armar a interrupção: ela serve para acordar o backoff
        // quando conectar() força uma reconexão (rodízio de chave).
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
