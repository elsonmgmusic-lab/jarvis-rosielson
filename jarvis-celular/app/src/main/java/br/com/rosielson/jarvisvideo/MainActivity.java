package br.com.rosielson.jarvisvideo;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.projection.MediaProjectionManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class MainActivity extends Activity {

    private static final int COD_ESCOLHER_VIDEO = 10;
    private static final int COD_MICROFONE = 11;
    private static final int COD_MICROFONE_CONVERSA = 12;
    private static final int COD_ESCOLHER_ARQUIVO = 20;
    private static final int COD_CAPTURA_TELA = 21;
    // 2.1.5: fluxo guiado "permitir tudo"
    private static final int COD_PERMISSAO_FLUXO_MIC = 31;
    private static final int COD_PERMISSAO_FLUXO_NOTIF = 32;
    private static final int COD_NOTIFICACOES = 22;

    /** Versão desta entrega (comparada com a release do GitHub na auto-atualização). */
    private static final String VERSAO_ATUAL = "2.2.3";

    private Editor editor;
    private VozLegenda vozLegenda;

    private OrbView orb;
    // Personagem na tela principal (2.1.8): substitui a esfera no centro.
    private FrameLayout corpoTela;
    private VisaoPersonagem.BocaView bocaTela;
    private VisaoPersonagem.BocaView bocaTopo;
    private android.widget.ImageView imagemTopo;
    private android.widget.ImageView imagemTelaPersonagem;
    private PersonagemFlutuante.Pose poseTelaAtual = PersonagemFlutuante.Pose.BASE;
    /** Máquina de espera do personagem da tela (2.2.1). */
    private final EsperaPersonagem.Maquina maquinaEsperaTela = new EsperaPersonagem.Maquina();
    private EsperaPersonagem.GestoEspera gestoEsperaTelaAnterior =
            EsperaPersonagem.GestoEspera.NENHUM;
    private String spriteEsperaTelaAtual = null;
    private final java.util.Map<String, android.graphics.Bitmap> spritesTela =
            new java.util.HashMap<>();
    private EstadoBolha.Estado estadoTela = EstadoBolha.Estado.DESLIGADO;
    private double aberturaBocaTela = 0;
    private long inicioAnimacaoTelaMs = 0;
    private Runnable animacaoTela;
    // Boca do personagem: envelope de amplitude da fala (2.1.8).
    private Runnable bocaLoop;
    private int bocaGeracao = 0;
    // Pontos da explicação aguardando a Live começar a falar (2.1.8).
    private java.util.List<ApontarTela.Ponto> pendenteApontamento;
    /**
     * 2.2.2: o modelo estava no meio de um turno quando os pontos
     * chegaram — eles esperam o turno SEGUINTE (o da explicação).
     */
    private boolean apontamentoEsperaTurnoSeguinte = false;
    /** O modelo tem um turno de fala aberto (transcrição de saída sem fim de turno). */
    private boolean turnoModeloAbertoLive = false;
    private final Runnable apontamentoPorPrazo = () -> despacharApontamento("prazo de 10 s");
    /** O diálogo de compartilhar a tela do Android está aberto (o onPause não é saída). */
    private boolean dialogoTelaAberto = false;
    private boolean ouvindoClassico = false; // apertar-para-falar ouvindo agora
    private SpeechRecognizer reconhecedorClassico;
    private VideoView previa;
    private TextView status;
    private TextView infoVideo;
    private ProgressBar progresso;
    private EditText campoInicio;
    private EditText campoFim;

    // modo conversa contínua
    private final Conversa conversa = new Conversa();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView estadoConversa;
    private TextView ultimaFala;
    private TextView ouvindoParcial;   // texto ao vivo do que o microfone capta
    private TextView dicaNome;         // "chame por Mix" quando fala sem o nome
    private Button botaoPausar;
    private Button botaoFalar;
    private Button botaoPermissaoMic;  // aparece quando falta a permissão do microfone
    private CheckBox opcaoNome;
    private SpeechRecognizer reconhecedorConversa;
    private boolean ouvindoAgora = false;
    private boolean emPrimeiroPlano = true;
    private boolean pensandoTransitorio = false;
    private boolean escutaSuspensaVideo = false;
    private boolean destruida = false;
    private int errosSeguidos = 0;
    private boolean prontoRecebido = false; // onReadyForSpeech chegou nesta escuta
    private boolean falouAlgo = false;      // houve sinal de voz nesta escuta
    private int falhasPronto = 0;           // escutas seguidas sem o "pronto" do reconhecedor
    private long ultimoAvisoNaoEntendiMs = 0;
    private long ultimoAvisoRedeMs = 0;
    private AlertDialog dialogoConfirmacao;
    private boolean ignorarCancelamentoDialogo = false;

    private File videoAtual;      // vídeo em trabalho (original copiado ou resultado da etapa)
    private File ultimoResultado; // último arquivo gerado
    private Uri uriResultado;     // URI na galeria do último resultado
    private boolean ocupado = false;

    private TextToSpeech tts;
    private boolean ttsPronto = false;
    private boolean falandoAgora = false;
    private String falaPendente = null;
    /** Texto que o Mix está falando agora (filtro de eco do barge-in). */
    private volatile String textoFaladoAtual = "";

    // voz do Mix do PC (Gemini, voz Charon por padrão)
    private TextView estadoVoz;
    private EditText campoChave;
    private EditText campoChave2;
    private EditText campoChave3;
    private Spinner seletorVoz;
    private String vozEscolhida = VozGemini.VOZ_PADRAO;
    private android.media.AudioTrack trilhaVoz;
    private volatile int geracaoFala = 0; // cancela a fala anterior quando uma nova começa
    private int contadorFala = 0;
    // 2.1.4: fila única de fala — uma fala de cada vez, sem sobreposição
    // entre avisos do aplicativo nem com a voz da Live.
    private final SaidaVoz.Fila filaFala = new SaidaVoz.Fila();
    /** Avisos pedidos enquanto a Live conecta: entregues via Live ao conectar. */
    private final java.util.List<String> pendentesLive = new ArrayList<>();
    /** Uma saudação por ligação do Mix (reconexão não saúda de novo). */
    private final SaidaVoz.Abertura aberturaMix = new SaidaVoz.Abertura();
    /** Volume da voz escolhido (baixo/normal/alto); padrão ALTO. */
    private SaidaVoz.Volume volumeVoz = SaidaVoz.VOLUME_PADRAO;
    // 2.1.4: bolinha flutuante — conversa continua fora da tela do app.
    private boolean bolhaAtiva = false;
    private boolean bolhaOferecida = false;
    /**
     * O Mix está LIGADO pelo usuário (Live ou conversa)? O serviço
     * de microfone segue ESTE estado — nunca o estado transitório da
     * conexão, senão uma queda em segundo plano cala o microfone.
     */
    private boolean jarvisLigadoPeloUsuario = false;
    private Button botaoBolha;
    private Button botaoPersonagem;
    private Button botaoSons;
    private Spinner seletorVolume;
    // 2.1.4: botão de ligar no topo (esfera que acende/apaga).
    private FrameLayout botaoTopo;
    private OrbView orbTopo;
    private TextView rotuloTopo;
    private String ultimoErroVozGemini = null; // motivo da última falha da voz do PC (tela)
    private DiagnosticoConexao.Resultado ultimoDiagnosticoVoz = null;
    private DiagnosticoConexao.Resultado ultimoDiagnosticoLive = null;
    private String motivoReservaAtual = null; // por que caiu para o modo reserva (falado ao ligar)

    // sessão Gemini Live (inteligência completa, igual à do PC)
    private SessaoLive sessaoLive;
    private boolean liveAtivo = false;
    private boolean liveConectando = false;
    private boolean livePausado = false;
    private boolean falandoLive = false;
    private int desconexoesLive = 0;
    private int rotacoesLive = 0; // giros de chave nesta sessão Live
    // Vigia anti-"conectando" (2.1.2): quedas rápidas seguidas e prazo total
    // da tela. O contador NÃO zera quando a sessão abre — só quando ela se
    // mantém estável (30 s+). Antes ele zerava a cada abertura e o ciclo
    // abrir→cair→reconectar nunca chegava ao limite.
    private int quedasRapidasLive = 0;
    private long ultimaConexaoLiveEm = 0;
    private int geracaoWatchdogLive = 0;
    private int esperasCotaLive = 0;   // 429 seguidos sem sessão estável
    private int geracaoRetryCota = 0;  // cancela a tentativa automática da Live
    private final StringBuilder turnoUsuarioLive = new StringBuilder();
    private final StringBuilder textoMixLive = new StringBuilder();
    private boolean turnoUsuarioFechado = true;
    private long janelaLiveAte = 0;
    private FerramentasLive.Pendente pendenteLive;
    private TextView estadoLive;
    private Button botaoReconectarLive;
    private ProgressBar medidorMic;
    private long ultimoMedidorMs = 0;
    private EscutaLocal escutaLocal;
    private boolean usandoEscutaLocal = false;
    /** Apertar-para-falar rodando no ouvido local (Vosk), fora da conversa. */
    private boolean escutaLocalClassica = false;
    private boolean downloadModeloDisparado = false;
    private TextView textoMix;
    // Tela enxuta 2.1.3: área do vídeo só com vídeo escolhido; configurações recolhíveis.
    private LinearLayout areaVideo;
    private Button toqueVideo;
    private LinearLayout containerConfig;
    // Reconexão automática da Live quando a rede volta (2.1.3).
    private boolean liveCaiuPorRede = false;
    private boolean pausaConversaLive;
    // 2.1.5: configuração por voz — o modelo chamou a função neste turno?
    private volatile boolean configAplicadaNoTurno = false;
    // 2.1.5: "sim" por voz antes de olhar a tela / abrir a permissão da bolinha
    private boolean aguardandoSimOlharTela = false;
    private boolean aguardandoSimPermissaoBolha = false;
    private boolean bolhaPendenteSair = false;
    // 2.1.5: fluxo guiado "permitir tudo"
    private boolean fluxoPermitirTudoAtivo = false;
    private PermissoesFluxo.Permissao etapaPermitirTudo = null;
    private boolean fluxoTelaPermitirTudo = false;
    private TextView estadoPermissoesView;
    // 2.1.5: copiar texto da tela
    private boolean objetivoCopia = false;
    private CopiaTela.Alvo alvoCopiaAtual = CopiaTela.Alvo.TUDO;
    private String descricaoCopiaAtual = "";
    private byte[] jpegPendenteCopia;
    private java.util.List<CopiaTela.Candidato> candidatosCopia;
    private boolean aguardandoEscolhaCopia = false;
    private String textoCopiaPendente;
    private boolean aguardandoConfirmacaoCopiaPessoal = false;
    // 2.1.5: aviso de cota 429 uma vez por episódio + frases pré-geradas
    private final CacheVoz.AvisoCota avisoCotaVoz = new CacheVoz.AvisoCota();
    private String preGeracaoFeita = "";
    private java.util.List<Intencao.Palpite> sugestoesPendentes;
    private String falaSugeridaOriginal = "";
    private String pedidoAprendizadoPendente;
    private final Intencao.AprendizadoSessao aprendizadoSessao = new Intencao.AprendizadoSessao();
    private int tentativasReconexaoRede = 0;
    private int geracaoReconexaoRede = 0;
    private android.net.ConnectivityManager.NetworkCallback callbackRede;
    private final Dialogo.Historico historicoDialogo = new Dialogo.Historico();
    private volatile int geracaoDialogo = 0;

    // ---------- Mix completo 2.0.0: programar, GitHub, rotina, leitura ----------
    private EditText campoPedidoMuse;
    private EditText campoTokenGithub;
    private EditText campoBusca;
    private EditText campoLembreteTexto;
    private EditText campoLembreteQuando;
    private EditText campoAlarmeHora;
    private EditText campoAlarmeMinuto;
    private TextView estadoGithub;
    private TextView estadoAtualizacao;
    private TextView listaLembretesView;
    private CheckBox opcaoProgramar;
    private CheckBox opcaoGithub;
    private CheckBox opcaoTela;
    private CheckBox opcaoArquivos;
    private CheckBox opcaoRotina;
    private String textoCompartilhadoMuse; // resposta da Muse compartilhada para o Mix
    private boolean ditandoParaMuse = false; // o próximo ditado vai para o campo do pedido
    private boolean lanternaLigada = false;
    private String idCameraLanterna;
    private String urlApkNova;   // APK da release mais nova encontrada
    private String urlAssetApiNova; // URL da API do asset (download com token; repo privado)
    private String tagNova;      // versão da release mais nova encontrada
    private boolean baixandoAtualizacao = false;
    private String ultimaParcialTexto = ""; // último texto parcial do reconhecedor (conversa)
    private String ultimaParcialClassica = ""; // idem, apertar-para-falar

    /** Retorno de texto para quem chamou (Live responde ao modelo; reserva fala). */
    private interface RetornoTexto { void pronto(String texto); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RegistroErros.instalar(this);
        try {
            editor = new Editor(this);
            vozLegenda = new VozLegenda(this);
            SharedPreferences prefs = getSharedPreferences("jarvisvideo", MODE_PRIVATE);
            // 2.1.3: com o Mix ligado, a fala é para ele sem precisar
            // chamar "Mix" em cada frase (conversa fluida). A opção
            // continua nas Permissões para quem quiser voltar.
            if (!prefs.contains("fluxo_livre_213")) {
                prefs.edit().putBoolean("exigir_nome", false)
                        .putBoolean("fluxo_livre_213", true).apply();
            }
            conversa.definirExigirNome(prefs.getBoolean("exigir_nome", false));
            volumeVoz = SaidaVoz.volumeDe(prefs.getString("volume_voz", SaidaVoz.VOLUME_PADRAO.chave));
            // Toque longo na bolinha pausa/retoma a conversa.
            EstadoBolha.aoPedirPausa = () -> runOnUiThread(this::alternarPausa);
            // 2.2.1: vigia do serviço cobra a reconexão da Live sem
            // depender de tocar na bolinha.
            EstadoBolha.definirAoPedirReconexaoSessao(() -> runOnUiThread(() -> {
                if (destruida || !liveAtivo || livePausado || sessaoLive == null) return;
                if (sessaoLive.conectada()) return;
                String chave = lerChave();
                if (chave == null) return;
                RegistroErros.evento(this, "live",
                        "vigia do serviço: Live sem conexão há "
                                + (EstadoBolha.msSemConexao(System.currentTimeMillis()) / 1000)
                                + "s; reconectando sem toque na bolinha");
                sessaoLive.conectar(chave, vozEscolhida);
                armarWatchdogLive();
            }));
            montarTela();
            registrarCallbackRede();
            prepararFonte();
            try { iniciarTts(); } catch (Throwable t) { RegistroErros.registrar(this, "iniciar voz (TTS)", t); }
            tratarIntentCompartilhado(getIntent());
            // Ao abrir, ele fala qual modo está ativo (nunca deixar dúvida).
            handler.postDelayed(() -> {
                if (!destruida) anunciarModo(true);
                verificarLembreteDisparado();
            }, 1600);
        } catch (Throwable t) {
            RegistroErros.registrar(this, "abertura do app", t);
            mostrarTelaErro(t);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        tratarIntentCompartilhado(intent);
    }

    /** Resposta da Muse compartilhada para o Mix (share sheet → "Mix"). */
    private void tratarIntentCompartilhado(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction())
                && "text/plain".equals(intent.getType())) {
            String texto = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (texto != null && !texto.trim().isEmpty()) {
                textoCompartilhadoMuse = texto.trim();
                RegistroErros.evento(this, "programar", "resposta da Muse recebida por compartilhamento ("
                        + textoCompartilhadoMuse.length() + " caracteres)");
                mostrarStatus("Recebi a resposta da Muse. Toque em \"Ler resposta da Muse\" "
                        + "ou diga \"Mix, lê a resposta da Muse\".");
                falar("Recebi a resposta da Muse, Rosielson. Quer que eu leia? "
                        + "Diz: lê a resposta da Muse.");
            }
        }
    }

    /**
     * Fala, sem deixar dúvida, qual inteligência está ativa e por quê.
     * Chamado ao abrir o app e ao ligar a conversa.
     */
    private void anunciarModo(boolean naAbertura) {
        String chave = lerChave();
        SnapshotRede foto = snapshotRede();
        String modo;
        if (chave != null && foto.podeTentar()) {
            modo = naAbertura
                    ? "Inteligência completa pronta, Rosielson. Toque no personagem no topo para falar comigo "
                            + "igual ao Mix do computador."
                    : "Inteligência completa ligada.";
            RegistroErros.evento(this, "modo", "inteligência completa disponível (chave + rede tentável: "
                    + foto.status + " | " + foto.detalhe + ")");
        } else if (chave == null) {
            modo = "Estou no modo simples porque falta a chave do Google. "
                    + "Toque em Configurar a voz e a inteligência para ligar a inteligência completa.";
            RegistroErros.evento(this, "modo", "modo simples: sem a chave do Google salva");
        } else {
            modo = "Estou no modo simples porque o celular está sem rede agora: "
                    + "o Android não encontrou Wi-Fi nem dados móveis. "
                    + "A inteligência completa volta quando houver rede.";
            RegistroErros.evento(this, "modo", "modo simples: com chave, sem rede confirmada ("
                    + foto.detalhe + ")");
        }
        mostrarStatus(modo);
        falar(modo);
    }

    /** Tela amigável quando algo falha na abertura: explica e oferece copiar o erro. */
    private void mostrarTelaErro(Throwable t) {
        try {
            LinearLayout raiz = new LinearLayout(this);
            raiz.setOrientation(LinearLayout.VERTICAL);
            raiz.setPadding(48, 48, 48, 48);
            raiz.setBackgroundColor(Color.parseColor("#101418"));

            TextView titulo = texto("O Mix tropeçou ao abrir", 24, "#FFFFFF", true);
            raiz.addView(titulo);
            raiz.addView(texto("Não se preocupe: seus vídeos estão seguros. Toque em \"Copiar o erro\" e cole "
                    + "na conversa com a Muse para ela corrigir. Depois toque em \"Tentar abrir de novo\".",
                    16, "#B0BEC5", false));

            final String detalhe = "Mix " + VERSAO_ATUAL + " — erro na abertura:\n" + t + "\n\n"
                    + RegistroErros.lerUltimos(this);
            TextView caixa = texto(detalhe, 12, "#90A4AE", false);
            caixa.setBackgroundColor(Color.parseColor("#1C242C"));
            caixa.setPadding(20, 20, 20, 20);
            ScrollView rol = new ScrollView(this);
            rol.addView(caixa);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 700);
            lp.setMargins(0, 24, 0, 0);
            rol.setLayoutParams(lp);
            raiz.addView(rol);

            raiz.addView(botao("📋  Copiar o erro", "#38E1FF", v -> {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("erro Mix Vídeo", detalhe));
                    Toast.makeText(this, "Erro copiado. Cole na conversa com a Muse.", Toast.LENGTH_LONG).show();
                }
            }));
            raiz.addView(botao("🔄  Tentar abrir de novo", "#38E1FF", v -> recreate()));
            setContentView(raiz);
        } catch (Throwable ignored) {
            // Se nem a tela de erro abrir, o registro em arquivo já guardou o problema.
        }
    }

    // ---------- tela ----------
    private void montarTela() {
        ScrollView rolagem = new ScrollView(this);
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setPadding(dp(18), dp(18), dp(18), dp(28));
        raiz.setBackgroundResource(R.drawable.fundo_tela);
        rolagem.addView(raiz);

        // Cabeçalho (2.1.4): nome à esquerda; à direita, a esfera-botão de
        // ligar/desligar — acende quando o Mix está ligado. Nada de
        // botão grande de "conversar": ligou ali, o microfone abre.
        LinearLayout cabecalho = new LinearLayout(this);
        cabecalho.setOrientation(LinearLayout.HORIZONTAL);
        cabecalho.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout colunaTitulo = new LinearLayout(this);
        colunaTitulo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpTitulo = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colunaTitulo.setLayoutParams(lpTitulo);
        TextView titulo = texto("M I X", 24, "#38E1FF", true);
        titulo.setLetterSpacing(0.35f);
        colunaTitulo.addView(titulo);
        TextView subtitulo = texto("ASSISTENTE COMPLETO · vídeo, programação, rotina e leitura", 12, "#8FA3BF", false);
        subtitulo.setLetterSpacing(0.08f);
        colunaTitulo.addView(subtitulo);
        cabecalho.addView(colunaTitulo);

        LinearLayout colunaTopo = new LinearLayout(this);
        colunaTopo.setOrientation(LinearLayout.VERTICAL);
        colunaTopo.setGravity(Gravity.CENTER);
        botaoTopo = new FrameLayout(this);
        LinearLayout.LayoutParams lpTopo = new LinearLayout.LayoutParams(dp(64), dp(64));
        botaoTopo.setLayoutParams(lpTopo);
        try {
            // Mini personagem no botão do topo (2.1.8): o mesmo recorte.
            android.graphics.Bitmap mini = carregarBitmapPersonagemTela();
            if (mini != null) {
                // Mini personagem com a mesma boca animada (2.1.9):
                // caixa na proporção do sprite, imagem + boca por cima.
                FrameLayout caixaMini = new FrameLayout(this);
                int alturaMini = dp(56);
                FrameLayout.LayoutParams lpCaixaMini = new FrameLayout.LayoutParams(
                        PersonagemFlutuante.larguraParaAltura(alturaMini), alturaMini);
                lpCaixaMini.gravity = Gravity.CENTER;
                caixaMini.setLayoutParams(lpCaixaMini);
                imagemTopo = new android.widget.ImageView(this);
                imagemTopo.setImageBitmap(mini);
                imagemTopo.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                caixaMini.addView(imagemTopo, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                bocaTopo = new VisaoPersonagem.BocaView(this);
                bocaTopo.definirSprites(VisaoPersonagem.spritesBoca(getAssets()));
                bocaTopo.definirAssets(getAssets());
                caixaMini.addView(bocaTopo, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                botaoTopo.addView(caixaMini);
            } else {
                orbTopo = new OrbView(this);
                FrameLayout.LayoutParams lpOrbTopo = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
                lpOrbTopo.setMargins(dp(5), dp(5), dp(5), dp(5));
                botaoTopo.addView(orbTopo, lpOrbTopo);
            }
        } catch (Throwable t) {
            orbTopo = null;
            RegistroErros.registrar(this, "personagem do topo", t);
        }
        botaoTopo.setContentDescription("Ligar ou desligar o Mix");
        botaoTopo.setOnClickListener(v -> alternarConversa());
        colunaTopo.addView(botaoTopo);
        rotuloTopo = texto("DESLIGADO", 10, "#8FA3BF", true);
        rotuloTopo.setLetterSpacing(0.18f);
        rotuloTopo.setGravity(Gravity.CENTER);
        colunaTopo.addView(rotuloTopo);
        cabecalho.addView(colunaTopo);
        raiz.addView(cabecalho);
        atualizarBotaoTopo();

        // ----- personagem do Mix (o centro visual da tela, 2.1.8) -----
        // O mesmo personagem do modo flutuante: mexe a boca ao falar,
        // gesticula e mostra os estados (ouvindo/falando/pensando).
        // Sem a imagem no build, volta a esfera como reserva.
        try {
            android.graphics.Bitmap bitmapTela = carregarBitmapPersonagemTela();
            if (bitmapTela != null) {
                corpoTela = new FrameLayout(this);
                imagemTelaPersonagem = new android.widget.ImageView(this);
                imagemTelaPersonagem.setImageBitmap(bitmapTela);
                imagemTelaPersonagem.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                corpoTela.addView(imagemTelaPersonagem, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                // 2.1.9: os braços são os do desenho (sprites por gesto).
                bocaTela = new VisaoPersonagem.BocaView(this);
                bocaTela.definirSprites(VisaoPersonagem.spritesBoca(getAssets()));
                bocaTela.definirAssets(getAssets());
                corpoTela.addView(bocaTela, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                int alturaTela = dp(280);
                LinearLayout.LayoutParams lpCorpo = new LinearLayout.LayoutParams(
                        PersonagemFlutuante.larguraParaAltura(alturaTela), alturaTela);
                lpCorpo.gravity = Gravity.CENTER_HORIZONTAL;
                lpCorpo.setMargins(0, dp(6), 0, 0);
                corpoTela.setLayoutParams(lpCorpo);
                corpoTela.setContentDescription("Personagem do Mix");
                raiz.addView(corpoTela);
                inicioAnimacaoTelaMs = System.currentTimeMillis();
                iniciarAnimacaoTela();
            } else {
                orb = new OrbView(this);
                LinearLayout.LayoutParams lpOrb = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(230));
                lpOrb.setMargins(0, dp(6), 0, 0);
                orb.setLayoutParams(lpOrb);
                raiz.addView(orb);
            }
        } catch (Throwable t) {
            orb = null; // sem personagem o app continua funcionando
            corpoTela = null;
            RegistroErros.registrar(this, "personagem da tela principal", t);
        }

        // Pílula de estado igual à do PC: ponto luminoso + estado em caixa alta
        estadoConversa = texto("●  MODO CONVERSA DESLIGADO", 13, "#8FA3BF", true);
        estadoConversa.setLetterSpacing(0.14f);
        estadoConversa.setBackgroundResource(R.drawable.caixa_estado);
        estadoConversa.setPadding(dp(16), dp(10), dp(16), dp(10));
        estadoConversa.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpEstado = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpEstado.setMargins(0, dp(8), 0, 0);
        estadoConversa.setLayoutParams(lpEstado);
        raiz.addView(estadoConversa);

        // Medidor do microfone: prova visual de que a voz está chegando
        medidorMic = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        medidorMic.setMax(100);
        medidorMic.setProgress(0);
        LinearLayout.LayoutParams lpMedidor = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        lpMedidor.setMargins(dp(16), dp(6), dp(16), 0);
        medidorMic.setLayoutParams(lpMedidor);
        medidorMic.setVisibility(View.GONE);
        raiz.addView(medidorMic);

        // Texto ao vivo do que o microfone está captando (prova de que ele ouve)
        ouvindoParcial = texto("", 16, "#E6F1FF", false);
        ouvindoParcial.setTypeface(android.graphics.Typeface.MONOSPACE);
        ouvindoParcial.setGravity(Gravity.CENTER);
        ouvindoParcial.setPadding(dp(8), dp(8), dp(8), dp(2));
        ouvindoParcial.setVisibility(View.GONE);
        raiz.addView(ouvindoParcial);

        dicaNome = texto("", 14, "#FFB23F", true);
        dicaNome.setGravity(Gravity.CENTER);
        dicaNome.setVisibility(View.GONE);
        raiz.addView(dicaNome);

        ultimaFala = texto("", 15, "#B7A6FF", false);
        ultimaFala.setGravity(Gravity.CENTER);
        raiz.addView(ultimaFala);

        textoMix = texto("", 15, "#E6F1FF", false);
        textoMix.setGravity(Gravity.CENTER);
        raiz.addView(textoMix);

        // Área do vídeo (2.1.3): só aparece quando há vídeo escolhido.
        // Sem vídeo, um toque discreto abre o seletor — o resto é por voz.
        toqueVideo = botao("🎬  Toque para escolher um vídeo", "#38E1FF", v -> escolherVideo());
        toqueVideo.setTextSize(15);
        raiz.addView(toqueVideo);

        areaVideo = new LinearLayout(this);
        areaVideo.setOrientation(LinearLayout.VERTICAL);
        areaVideo.setVisibility(View.GONE);
        raiz.addView(areaVideo);

        previa = new VideoView(this);
        LinearLayout.LayoutParams lpVideo = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(200));
        lpVideo.setMargins(0, dp(14), 0, dp(6));
        previa.setLayoutParams(lpVideo);
        previa.setBackgroundColor(Color.BLACK);
        previa.setOnClickListener(v -> {
            if (previa.isPlaying()) {
                previa.pause();
                retomarEscutaAposVideo();
            } else {
                previa.start();
                suspenderEscutaPorVideo();
            }
        });
        previa.setOnCompletionListener(mp -> retomarEscutaAposVideo());
        areaVideo.addView(previa);

        infoVideo = texto("", 14, "#8FA3BF", false);
        infoVideo.setTypeface(android.graphics.Typeface.MONOSPACE);
        areaVideo.addView(infoVideo);
        areaVideo.addView(texto("Toque no vídeo para assistir ou pausar. A edição é por voz: "
                + "\"tira as pausas\", \"coloca a legenda\", \"corta de 10 a 20 segundos\", "
                + "\"faz tudo\", \"compartilha\". Para trocar, diga \"escolhe outro vídeo\".",
                13, "#8FA3BF", false));

        // ----- modo conversa contínua (painel de vidro estilo PC) -----
        LinearLayout painelConversa = painel(raiz, "CONVERSA COM O MIX");

        // 2.1.4: sem botão grande de ligar — quem liga é a esfera no topo.
        painelConversa.addView(texto("Toque no personagem no topo para ligar: o microfone abre "
                + "e a conversa começa. Edição só roda depois do seu \"sim\". "
                + "Para parar de ouvir, diga \"para de ouvir\".",
                13, "#8FA3BF", false));
        estadoLive = texto("", 14, "#FFB23F", true);
        LinearLayout.LayoutParams lpLive = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpLive.setMargins(0, dp(8), 0, 0);
        estadoLive.setLayoutParams(lpLive);
        painelConversa.addView(estadoLive);
        botaoReconectarLive = botao("🔄  Tentar conectar de novo", "#8B7CFF", v -> {
            botaoReconectarLive.setVisibility(View.GONE);
            ultimoDiagnosticoLive = null;
            ligarLive();
        });
        botaoReconectarLive.setVisibility(View.GONE);
        painelConversa.addView(botaoReconectarLive);

        botaoPermissaoMic = botao("🎤  Permitir o microfone", "#FFB23F", v -> acaoBotaoPermissaoMic());
        botaoPermissaoMic.setVisibility(View.GONE);
        painelConversa.addView(botaoPermissaoMic);

        botaoPausar = botao("⏸️  Não perturbe", "#FFB23F", v -> alternarPausa());
        botaoPausar.setTextSize(14);
        botaoPausar.setVisibility(View.GONE);
        painelConversa.addView(botaoPausar);

        // Apertar-para-falar saiu da tela (2.1.3): a conversa cobre tudo.
        // O botão continua existindo para o código de estado, fora do layout.
        botaoFalar = botao("🎤  FALAR COM O MIX", "#8B7CFF", v -> pedirPorVoz());

        opcaoNome = new CheckBox(this);
        opcaoNome.setText("Só responder quando eu chamar \"Mix\"");
        opcaoNome.setTextColor(Color.WHITE);
        opcaoNome.setTextSize(16);
        opcaoNome.setChecked(conversa.exigirNome());
        opcaoNome.setOnCheckedChangeListener((b, marcado) -> {
            conversa.definirExigirNome(marcado);
            getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                    .edit().putBoolean("exigir_nome", marcado).apply();
        });
        LinearLayout.LayoutParams lpNome = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpNome.setMargins(0, 10, 0, 0);
        opcaoNome.setLayoutParams(lpNome);

        // ----- configurações e ajuda (recolhível; a tela principal fica enxuta) -----
        Button botaoConfig = botao("⚙️  Configurações e ajuda", "#8FA3BF", v -> {
            boolean mostrar = containerConfig.getVisibility() != View.VISIBLE;
            containerConfig.setVisibility(mostrar ? View.VISIBLE : View.GONE);
            ((Button) v).setText(mostrar ? "⚙️  Fechar configurações" : "⚙️  Configurações e ajuda");
        });
        botaoConfig.setTextSize(15);
        raiz.addView(botaoConfig);
        containerConfig = new LinearLayout(this);
        containerConfig.setOrientation(LinearLayout.VERTICAL);
        containerConfig.setVisibility(View.GONE);
        raiz.addView(containerConfig);

        LinearLayout painelAjuda = painel(containerConfig, "O QUE O MIX SABE FAZER");
        painelAjuda.addView(texto(
                "Tudo por voz — é só tocar em CONVERSAR e pedir:\n"
                + "• Conversa: \"você tá me ouvindo?\", \"que horas são?\", \"oi, tudo bem?\", \"bora fazer um serviço\"\n"
                + "• Vídeo: \"escolhe um vídeo\", \"tira as pausas\", \"melhora o áudio\", \"edita sem legenda\", "
                + "\"coloca a legenda\", \"faz tudo\", \"corta de 10 a 20 segundos\", \"mantém só de 0:05 a 0:30\", "
                + "\"gera a prévia leve\", \"assiste o resultado\", \"compartilha\"\n"
                + "• Programar: \"chama a Muse\", \"manda pra Muse: ...\", \"lê a resposta da Muse\"\n"
                + "• GitHub: \"o que mudou no projeto?\", \"baixa as atualizações\"\n"
                + "• Rotina: \"abre o Instagram\", \"me lembra amanhã às 9 de postar o story\", "
                + "\"busca o preço do monitor\", \"como tá o clima?\", \"liga a lanterna\"\n"
                + "• Leitura: \"lê esse arquivo\", \"lê o que tá na tela\"\n"
                + "• Tela em tempo real: \"acompanha minha tela\", \"me acompanha aqui\", \"para de olhar\"\n"
                + "• Mix: \"se atualiza\", \"para de ouvir\", \"não perturbe\"\n"
                + "• Configurações por voz: \"ativa o modo flutuante\", \"desliga a bolinha\", "
                + "\"aumenta sua voz\", \"troca sua voz pra Charon\", \"liga o modo não perturbe\"\n"
                + "Edição e envios só acontecem depois do seu \"sim\".",
                14, "#E6F1FF", false));

        // ----- voz do Mix do PC -----
        LinearLayout painelVoz = painel(containerConfig, "VOZ DO MIX");
        estadoVoz = texto("", 15, "#FFB23F", true);
        painelVoz.addView(estadoVoz);
        painelVoz.addView(texto("A mesma voz do Mix do computador (Charon, do Google). "
                + "Cole uma vez a sua chave gratuita do Google AI Studio — a mesma do PC. "
                + "Ela fica guardada só neste celular.", 13, "#8FA3BF", false));

        seletorVoz = new Spinner(this);
        ArrayAdapter<String> adaptadorVozes = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, VozGemini.DESCRICOES_VOZES);
        adaptadorVozes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        seletorVoz.setAdapter(adaptadorVozes);
        seletorVoz.setBackgroundResource(R.drawable.campo_texto);
        seletorVoz.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lpVoz = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpVoz.setMargins(0, dp(8), 0, 0);
        seletorVoz.setLayoutParams(lpVoz);
        String salva = getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .getString("voz_gemini", VozGemini.VOZ_PADRAO);
        vozEscolhida = VozGemini.vozSegura(salva);
        for (int i = 0; i < VozGemini.VOZES.length; i++) {
            if (VozGemini.VOZES[i].equals(vozEscolhida)) seletorVoz.setSelection(i);
        }
        seletorVoz.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                String anterior = vozEscolhida;
                vozEscolhida = VozGemini.VOZES[pos];
                getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                        .edit().putString("voz_gemini", vozEscolhida).apply();
                atualizarEstadoVoz();
                if (liveAtivo && sessaoLive != null && sessaoLive.conectada()
                        && !vozEscolhida.equals(anterior)) {
                    sessaoLive.trocarVoz(vozEscolhida);
                    mostrarStatus("Trocando para a voz " + vozEscolhida + "...");
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
        painelVoz.addView(seletorVoz);

        // 2.1.4: volume da voz do Mix (padrão ALTO — no fluxo de
        // comunicação a voz saía baixa demais).
        painelVoz.addView(texto("Volume da voz do Mix:", 14, "#E6F1FF", true));
        seletorVolume = new Spinner(this);
        ArrayAdapter<String> adaptadorVolumes = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"Baixo", "Normal", "Alto (recomendado)"});
        adaptadorVolumes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        seletorVolume.setAdapter(adaptadorVolumes);
        seletorVolume.setBackgroundResource(R.drawable.campo_texto);
        seletorVolume.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lpVolume = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpVolume.setMargins(0, dp(8), 0, 0);
        seletorVolume.setLayoutParams(lpVolume);
        volumeVoz = SaidaVoz.volumeDe(getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .getString("volume_voz", SaidaVoz.VOLUME_PADRAO.chave));
        seletorVolume.setSelection(volumeVoz.ordinal());
        seletorVolume.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            private boolean primeiraVez = true;
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                SaidaVoz.Volume novo = SaidaVoz.Volume.values()[pos];
                boolean mudou = novo != volumeVoz;
                aplicarVolumeVoz(novo);
                if (mudou && !primeiraVez) {
                    falar("Volume " + novo.chave + ", Rosielson. É assim que eu vou falar.");
                }
                primeiraVez = false;
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
        painelVoz.addView(seletorVolume);

        // ----- modo flutuante (2.1.4; personagem na 2.1.8) -----
        LinearLayout painelBolha = painel(containerConfig, "MODO FLUTUANTE");
        painelBolha.addView(texto("O personagem do Mix (ou a bolinha) por cima dos outros "
                + "aplicativos: você sai do Mix e a conversa continua. O personagem anda até "
                + "o ponto da tela que está explicando, mexe a boca ao falar e gesticula. "
                + "Toque nele para abrir o Mix; toque longo para pausar ou voltar. "
                + "O microfone fica aberto enquanto ele estiver visível — desligando "
                + "o Mix, ele some e o microfone fecha. Também dá para comandar falando: "
                + "\"ativa o modo flutuante\", \"volta pra bolinha\", \"fica menor\" ou "
                + "\"sem sons de efeito\".",
                13, "#8FA3BF", false));
        botaoBolha = botao("🫧  Permitir a bolinha flutuante", "#38E1FF", v -> {
            if (!ServicoBolha.permissaoConcedida(this)) {
                oferecerPermissaoBolha();
            } else {
                boolean novo = !bolinhaHabilitada();
                getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                        .edit().putBoolean("bolinha_ativa", novo).apply();
                atualizarBolha();
                if (novo && jarvisLigadoPeloUsuario) {
                    // 2.1.5/2.1.7: ativar sai do aplicativo só com a
                    // bolinha visível confirmada; o status final vem
                    // da verificação, não da intenção.
                    mostrarStatus(ConfiguracaoVoz.ativandoBolha());
                    sairParaModoFlutuante(ConfiguracaoVoz.AcaoBolha.ATIVAR_E_SAIR, false);
                } else if (novo) {
                    mostrarStatus("Bolinha ligada: ela aparece quando você ligar o Mix "
                            + "no botão do topo.");
                } else {
                    mostrarStatus("Bolinha desligada.");
                }
            }
        });
        painelBolha.addView(botaoBolha);
        atualizarBotaoBolha();

        // 2.2.3: acesso ao uso — o Mix sabe o aplicativo em primeiro
        // plano pelo pacote, sem adivinhar pela imagem da tela.
        painelBolha.addView(botao("👁  Permitir saber o aplicativo aberto", "#38E1FF", v -> {
            if (temAcessoUsoApps()) {
                mostrarStatus("Acesso ao uso já liberado: eu sei o aplicativo aberto "
                        + "pelo sistema, sem adivinhar.");
                return;
            }
            try {
                startActivity(new Intent(
                        android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                mostrarStatus("Na lista, toque em Mix e ligue \"Permitir acesso ao "
                        + "uso\". Depois volte — eu passo a saber o aplicativo "
                        + "certinho no acompanhamento de tela.");
            } catch (Exception e) {
                mostrarStatus("Não consegui abrir a tela do acesso ao uso. "
                        + "Configurações do celular → Acesso ao uso → Mix → permitir.");
            }
        }));

        // Visual flutuante (2.1.8): personagem do Rosielson ou bolinha.
        botaoPersonagem = botao("🧍  Personagem flutuante: ligado", "#38E1FF", v -> {
            android.content.SharedPreferences prefs =
                    getSharedPreferences("jarvisvideo", MODE_PRIVATE);
            boolean personagem = !prefs.getBoolean("flutuante_personagem", true);
            prefs.edit().putBoolean("flutuante_personagem", personagem).apply();
            atualizarBolha();
            EstadoBolha.solicitarSincroniaBolha();
            atualizarBotaoBolha();
            mostrarStatus(personagem
                    ? "Personagem flutuante ligado: ele aparece no modo flutuante."
                    : "Bolinha flutuante ligada: a bolinha volta no modo flutuante.");
        });
        painelBolha.addView(botaoPersonagem);
        LinearLayout linhaTamanho = new LinearLayout(this);
        linhaTamanho.setOrientation(LinearLayout.HORIZONTAL);
        Button botaoMenor = botao("➖  Personagem menor", "#8FA3BF", v -> {
            ConfiguracaoVoz.Resultado c = new ConfiguracaoVoz.Resultado();
            c.tipo = ConfiguracaoVoz.Tipo.PERSONAGEM;
            c.valor = "menor";
            mostrarStatus(aplicarConfiguracao(c));
        });
        Button botaoMaior = botao("➕  Personagem maior", "#8FA3BF", v -> {
            ConfiguracaoVoz.Resultado c = new ConfiguracaoVoz.Resultado();
            c.tipo = ConfiguracaoVoz.Tipo.PERSONAGEM;
            c.valor = "maior";
            mostrarStatus(aplicarConfiguracao(c));
        });
        linhaTamanho.addView(botaoMenor);
        linhaTamanho.addView(botaoMaior);
        painelBolha.addView(linhaTamanho);
        botaoSons = botao("🔔  Sons de efeito: ligados", "#8FA3BF", v -> {
            android.content.SharedPreferences prefs =
                    getSharedPreferences("jarvisvideo", MODE_PRIVATE);
            boolean sons = !prefs.getBoolean("sons_efeito", true);
            prefs.edit().putBoolean("sons_efeito", sons).apply();
            atualizarBolha();
            atualizarBotaoBolha();
            mostrarStatus(sons ? "Sons de efeito ligados." : "Sons de efeito desligados.");
        });
        painelBolha.addView(botaoSons);
        atualizarBotaoBolha();

        campoChave = new EditText(this);
        campoChave.setHint("Cole aqui a chave do Google AI Studio");
        campoChave.setHintTextColor(Color.parseColor("#78909C"));
        campoChave.setTextColor(Color.WHITE);
        campoChave.setTextSize(15);
        campoChave.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        campoChave.setBackgroundResource(R.drawable.campo_texto);
        campoChave.setPadding(dp(14), dp(12), dp(14), dp(12));
        campoChave.setMinHeight(dp(56));
        LinearLayout.LayoutParams lpChave = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpChave.setMargins(0, dp(8), 0, 0);
        campoChave.setLayoutParams(lpChave);
        painelVoz.addView(campoChave);

        campoChave2 = campoChaveExtra("Chave 2 (opcional, rodízio)");
        painelVoz.addView(campoChave2);
        campoChave3 = campoChaveExtra("Chave 3 (opcional, rodízio)");
        painelVoz.addView(campoChave3);
        painelVoz.addView(texto("Rodízio de chaves, igual ao Assistência UNI: pode colar até 3 chaves "
                + "(as mesmas que você já usa no UNI para transcrição). Se uma atingir o limite do Google, "
                + "o Mix passa para a próxima sozinho e avisa aqui qual está usando.",
                13, "#8FA3BF", false));

        painelVoz.addView(botao("🔑  Salvar chaves", "#38E1FF", v -> salvarChaveDaTela()));
        painelVoz.addView(botao("▶  Testar a voz (rede, chave e voz)", "#8B7CFF", v -> testarVoz()));
        painelVoz.addView(botao("🗑️  Apagar chave", "#8FA3BF", v -> {
            apagarChave();
            ultimoErroVozGemini = null;
            ultimoDiagnosticoVoz = null;
            ultimoDiagnosticoLive = null;
            campoChave.setText("");
            atualizarEstadoVoz();
            Toast.makeText(this, "Chave apagada. Voltou para a voz do celular.", Toast.LENGTH_LONG).show();
        }));
        painelVoz.addView(botao("⚙️  Configurar a voz e a inteligência", "#FFB23F",
                v -> abrirConfiguracaoChave()));
        painelVoz.addView(texto("Como pegar a chave gratuita: abra o site Google AI Studio, entre com sua conta "
                + "do Google, toque em \"Get API key\" (ou \"Criar chave de API\"), copie a chave e cole aqui. "
                + "É a mesma chave do Mix do PC. A voz do Google precisa de internet; sem chave ou sem "
                + "internet, o app usa a voz do celular e avisa aqui.", 13, "#8FA3BF", false));
        atualizarEstadoVoz();

        // ----- permissões próprias (desligadas por padrão, igual ao PC) -----
        LinearLayout painelPermissoes = painel(containerConfig, "PERMISSÕES");
        // 2.1.5: "permitir tudo" — fluxo guiado único das permissões do Android.
        painelPermissoes.addView(botao("✅  Permitir tudo (fluxo guiado)", "#34D399",
                v -> iniciarFluxoPermitirTudo()));
        estadoPermissoesView = texto("", 14, "#C7D2E4", false);
        painelPermissoes.addView(estadoPermissoesView);
        painelPermissoes.addView(texto("O Android não tem um botão único que libere tudo: cada "
                + "permissão sensível pede um toque seu no diálogo do sistema. O \"permitir tudo\" "
                + "junta todos esses toques numa sequência guiada: microfone → notificações → "
                + "bolinha → leitura de tela, pulando o que já está liberado. Também funciona "
                + "falando: \"permitir tudo\".", 13, "#8FA3BF", false));
        painelPermissoes.addView(texto("Cada área tem a sua permissão, desligada por padrão, igual ao Mix "
                + "do computador. Ligue as que você quiser usar; o microfone, a tela e as notificações "
                + "o Android ainda pede na hora do uso.", 13, "#8FA3BF", false));
        painelPermissoes.addView(opcaoNome);
        opcaoProgramar = opcaoPermissao(painelPermissoes, "Programar com a Muse (enviar pedidos)",
                "perm_programar");
        opcaoGithub = opcaoPermissao(painelPermissoes, "GitHub (ver mudanças e atualizações)",
                "perm_github");
        opcaoRotina = opcaoPermissao(painelPermissoes, "Rotina (abrir apps, lembretes, lanterna, volume)",
                "perm_rotina");
        opcaoArquivos = opcaoPermissao(painelPermissoes, "Ler arquivos (PDF, texto e imagem)",
                "perm_arquivos");
        opcaoTela = opcaoPermissao(painelPermissoes, "Ler a tela (só quando você pedir)",
                "perm_tela");

        // ----- programar com a Muse -----
        LinearLayout painelProgramar = painel(containerConfig, "PROGRAMAR COM A MUSE");
        painelProgramar.addView(texto("O ciclo de programação no celular: você dita o que quer, o Mix "
                + "manda para a Muse, ela escreve o código, publica no GitHub e gera o aplicativo "
                + "pronto para você instalar. Sem VS Code no celular: programar é pela Muse.",
                13, "#8FA3BF", false));
        painelProgramar.addView(botao("🧠  Chamar a Muse", "#38E1FF", v -> chamarMuse()));
        campoPedidoMuse = campo("Pedido pra Muse (ex.: cria um app de lista de compras)");
        campoPedidoMuse.setMinLines(2);
        LinearLayout.LayoutParams lpPedido = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpPedido.setMargins(0, dp(8), 0, 0);
        campoPedidoMuse.setLayoutParams(lpPedido);
        painelProgramar.addView(campoPedidoMuse);
        painelProgramar.addView(botao("🎤  Ditar o pedido", "#8B7CFF", v -> ditarPedidoMuse()));
        painelProgramar.addView(botao("📨  Enviar pra Muse", "#38E1FF", v -> confirmarEnviarMuse()));
        painelProgramar.addView(botao("🔊  Ler resposta da Muse", "#8B7CFF", v -> lerRespostaMuse()));
        painelProgramar.addView(texto("Para eu ler a resposta: compartilhe o texto da Muse para o Mix "
                + "(botão compartilhar → Mix) ou copie o texto e toque em Ler resposta. "
                + "Ao enviar, o texto vai copiado e o aplicativo da Muse abre: confira e toque em enviar.",
                13, "#8FA3BF", false));

        // ----- GitHub -----
        LinearLayout painelGithub = painel(containerConfig, "GITHUB");
        estadoGithub = texto("", 15, "#FFB23F", true);
        painelGithub.addView(estadoGithub);
        painelGithub.addView(texto("Veja o que mudou nos seus projetos (Assistencia-UNI, jarvis-rosielson, "
                + "lvmotos-site, lanmix-tv) e se há atualização. Cole um token de leitura do GitHub: "
                + "ele fica guardado só neste celular.", 13, "#8FA3BF", false));
        campoTokenGithub = new EditText(this);
        campoTokenGithub.setHint("Cole aqui o token de leitura do GitHub");
        campoTokenGithub.setHintTextColor(Color.parseColor("#78909C"));
        campoTokenGithub.setTextColor(Color.WHITE);
        campoTokenGithub.setTextSize(15);
        campoTokenGithub.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        campoTokenGithub.setBackgroundResource(R.drawable.campo_texto);
        campoTokenGithub.setPadding(dp(14), dp(12), dp(14), dp(12));
        campoTokenGithub.setMinHeight(dp(56));
        LinearLayout.LayoutParams lpToken = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpToken.setMargins(0, dp(8), 0, 0);
        campoTokenGithub.setLayoutParams(lpToken);
        painelGithub.addView(campoTokenGithub);
        painelGithub.addView(botao("🔑  Salvar token", "#38E1FF", v -> salvarTokenGithub()));
        painelGithub.addView(botao("🗑️  Apagar token", "#8FA3BF", v -> {
            apagarTokenGithub();
            campoTokenGithub.setText("");
            atualizarEstadoGithub();
            Toast.makeText(this, "Token apagado.", Toast.LENGTH_LONG).show();
        }));
        painelGithub.addView(botao("🔍  O que mudou no projeto?", "#8B7CFF",
                v -> githubMudancas("todos", texto -> { mostrarStatus(texto); falar(texto); })));
        painelGithub.addView(botao("⬇️  Verificar atualizações", "#8B7CFF",
                v -> githubAtualizacoes(texto -> { mostrarStatus(texto); falar(texto); })));
        painelGithub.addView(texto("Como criar o token de leitura: no site do GitHub, toque na sua foto, "
                + "Settings, Developer settings, Personal access tokens, Fine-grained tokens, "
                + "Generate new token. Dê acesso só de leitura (Contents: Read-only) aos seus "
                + "repositórios, copie o token e cole aqui.", 13, "#8FA3BF", false));
        atualizarEstadoGithub();

        // ----- rotina -----
        LinearLayout painelRotina = painel(containerConfig, "ROTINA");
        painelRotina.addView(botao("📷  Abrir Instagram", "#38E1FF", v -> abrirAplicativo("instagram")));
        painelRotina.addView(botao("💬  Abrir WhatsApp", "#38E1FF", v -> abrirAplicativo("whatsapp")));
        painelRotina.addView(botao("🎬  Abrir CapCut", "#38E1FF", v -> abrirAplicativo("capcut")));
        painelRotina.addView(botao("▶️  Abrir YouTube", "#38E1FF", v -> abrirAplicativo("youtube")));
        painelRotina.addView(botao("📸  Abrir câmera", "#38E1FF", v -> abrirAplicativo("camera")));
        painelRotina.addView(botao("🖼️  Abrir galeria", "#38E1FF", v -> abrirAplicativo("galeria")));
        painelRotina.addView(botao("🔦  Lanterna liga/desliga", "#FFB23F", v -> lanterna(!lanternaLigada)));
        painelRotina.addView(botao("🔊  Volume mais", "#8FA3BF", v -> volume("aumentar")));
        painelRotina.addView(botao("🔉  Volume menos", "#8FA3BF", v -> volume("diminuir")));
        painelRotina.addView(botao("⏱️  Timer de 5 minutos", "#8B7CFF", v -> definirTimer(5)));
        LinearLayout linhaAlarme = new LinearLayout(this);
        linhaAlarme.setOrientation(LinearLayout.HORIZONTAL);
        campoAlarmeHora = campo("Hora 7");
        campoAlarmeMinuto = campo("Min 30");
        linhaAlarme.addView(campoAlarmeHora);
        linhaAlarme.addView(campoAlarmeMinuto);
        painelRotina.addView(linhaAlarme);
        painelRotina.addView(botao("⏰  Definir alarme", "#8B7CFF", v -> definirAlarmeDaTela()));
        campoLembreteTexto = campo("Lembrete (ex.: postar o story da DSL)");
        campoLembreteQuando = campo("Quando (ex.: amanhã às 9)");
        painelRotina.addView(campoLembreteTexto);
        painelRotina.addView(campoLembreteQuando);
        painelRotina.addView(botao("🔔  Criar lembrete", "#38E1FF", v -> criarLembreteDaTela()));
        listaLembretesView = texto("", 14, "#B7A6FF", false);
        painelRotina.addView(listaLembretesView);
        painelRotina.addView(botao("🗑️  Cancelar último lembrete", "#8FA3BF",
                v -> cancelarLembrete("", texto -> { mostrarStatus(texto); falar(texto); })));
        campoBusca = campo("Buscar na internet (ex.: preço do monitor 19 polegadas)");
        painelRotina.addView(campoBusca);
        painelRotina.addView(botao("🌐  Buscar", "#8B7CFF", v -> buscarDaTela()));
        painelRotina.addView(botao("🌤️  Clima de hoje", "#8B7CFF",
                v -> climaNoticias(false, texto -> { mostrarStatus(texto); falar(texto); })));
        painelRotina.addView(botao("📰  Notícias de hoje", "#8B7CFF",
                v -> climaNoticias(true, texto -> { mostrarStatus(texto); falar(texto); })));
        atualizarListaLembretes();

        // ----- arquivos e tela -----
        LinearLayout painelLeitura = painel(containerConfig, "ARQUIVOS E TELA");
        painelLeitura.addView(botao("📄  Ler arquivo", "#38E1FF", v -> escolherArquivoParaLer()));
        painelLeitura.addView(texto("Escolha um PDF, texto ou imagem e eu leio e resumo em voz alta.",
                13, "#8FA3BF", false));
        painelLeitura.addView(botao("👁️  Ler a tela", "#8B7CFF", v -> lerTela()));
        painelLeitura.addView(texto("Só quando você pedir: o Android pede permissão a cada leitura, "
                + "a foto da tela vai para o Google com a sua chave e não fica salva.",
                13, "#8FA3BF", false));

        // ----- atualização do aplicativo -----
        LinearLayout painelAtualizacao = painel(containerConfig, "ATUALIZAÇÃO DO MIX");
        estadoAtualizacao = texto("Versão atual: " + VERSAO_ATUAL + ".", 15, "#FFB23F", true);
        painelAtualizacao.addView(estadoAtualizacao);
        painelAtualizacao.addView(botao("🔄  Verificar atualização", "#38E1FF",
                v -> verificarAtualizacao(texto -> { mostrarStatus(texto); falar(texto); })));
        painelAtualizacao.addView(botao("⬇️  Baixar e instalar a nova versão", "#FFB23F",
                v -> confirmarAtualizarApp()));
        painelAtualizacao.addView(texto("A Muse publica a versão nova no seu GitHub; o Mix verifica, "
                + "baixa e pede a sua confirmação para instalar por cima, sem perder nada.",
                13, "#8FA3BF", false));

        // Edição, cortes e resultado saíram da tela (2.1.3): tudo é por
        // voz ("tira as pausas", "coloca a legenda", "corta de 10 a 20
        // segundos", "compartilha") — ver "O que o Mix sabe fazer".
        // Os campos de tempo continuam existindo para o código interno.
        campoInicio = campo("Início 0:10");
        campoFim = campo("Fim 0:25");

        progresso = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progresso.setMax(100);
        progresso.setVisibility(ProgressBar.GONE);
        LinearLayout.LayoutParams lpProg = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpProg.setMargins(0, 28, 0, 8);
        progresso.setLayoutParams(lpProg);
        raiz.addView(progresso);

        status = texto("", 16, "#FFFFFF", false);
        raiz.addView(status);

        raiz.addView(botao("🧾  Ver / copiar registro", "#8FA3BF", v -> {
            String registro = RegistroErros.lerUltimos(this);
            if (registro.trim().isEmpty()) {
                Toast.makeText(this, "Nenhum erro registrado. Tudo certo por aqui.", Toast.LENGTH_LONG).show();
                return;
            }
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("registro Mix Vídeo", registro));
            }
            new AlertDialog.Builder(this)
                    .setTitle("Registro de erros (copiado)")
                    .setMessage(registro.length() > 3000 ? registro.substring(registro.length() - 3000) : registro)
                    .setPositiveButton("Fechar", null)
                    .show();
        }));

        setContentView(rolagem);
        atualizarEstadoUI();
        atualizarEstadoLive();
    }

    /** Caixa de permissão própria (desligada por padrão, igual ao PC). */
    private CheckBox opcaoPermissao(LinearLayout painel, String rotuloTexto, String chavePref) {
        CheckBox caixa = new CheckBox(this);
        caixa.setText(rotuloTexto);
        caixa.setTextColor(Color.WHITE);
        caixa.setTextSize(16);
        caixa.setChecked(getSharedPreferences("jarvisvideo", MODE_PRIVATE).getBoolean(chavePref, false));
        caixa.setOnCheckedChangeListener((b, marcado) -> {
            getSharedPreferences("jarvisvideo", MODE_PRIVATE).edit().putBoolean(chavePref, marcado).apply();
            RegistroErros.evento(this, "permissoes", chavePref + "=" + marcado);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, 0);
        caixa.setLayoutParams(lp);
        painel.addView(caixa);
        return caixa;
    }

    private boolean permitirProgramar() { return opcaoProgramar != null && opcaoProgramar.isChecked(); }
    private boolean permitirGithub() { return opcaoGithub != null && opcaoGithub.isChecked(); }
    private boolean permitirRotina() { return opcaoRotina != null && opcaoRotina.isChecked(); }
    private boolean permitirArquivos() { return opcaoArquivos != null && opcaoArquivos.isChecked(); }
    private boolean permitirTela() { return opcaoTela != null && opcaoTela.isChecked(); }

    /** Avisa (tela + voz) que a área está desligada nas Permissões. */
    private String avisoPermissaoDesligada(String area) {
        String msg = "A permissão de " + area + " está desligada, Rosielson. "
                + "Liga ela no painel Permissões aqui da tela e pede de novo.";
        mostrarStatus(msg);
        return msg;
    }

    private TextView texto(String t, int tamanho, String cor, boolean negrito) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(tamanho);
        tv.setTextColor(Color.parseColor(cor));
        if (negrito) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        return tv;
    }

    /** Converte dp para pixels da tela (layout igual em qualquer aparelho). */
    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }

    /** Título de seção no estilo do PC: caixa alta espaçada, discreta, com barrinha ciano→violeta. */
    private View rotulo(String t) {
        LinearLayout linha = new LinearLayout(this);
        linha.setOrientation(LinearLayout.HORIZONTAL);
        linha.setGravity(Gravity.CENTER_VERTICAL);
        View barra = new View(this);
        barra.setBackgroundResource(R.drawable.barra_secao);
        LinearLayout.LayoutParams lpBarra = new LinearLayout.LayoutParams(dp(4), dp(18));
        lpBarra.setMargins(0, 0, dp(10), 0);
        barra.setLayoutParams(lpBarra);
        linha.addView(barra);
        TextView tv = texto(t, 12, "#8FA3BF", true);
        tv.setLetterSpacing(0.22f);
        linha.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(4));
        linha.setLayoutParams(lp);
        return linha;
    }

    /**
     * Painel de vidro igual aos do HUD do PC (paleta Aurora): fundo translúcido
     * azul-marinho, borda fina, cantos discretos e título espaçado no topo.
     * Devolve o painel já adicionado à raiz, para receber os controles.
     */
    private LinearLayout painel(LinearLayout raiz, String tituloSecao) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.painel_vidro);
        p.setPadding(dp(14), dp(12), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(16), 0, 0);
        p.setLayoutParams(lp);
        p.addView(rotulo(tituloSecao));
        raiz.addView(p);
        return p;
    }

    /**
     * Botão no estilo do PC: vidro escuro translúcido, borda fina na cor de
     * destaque, cantos discretos e brilho ao tocar — igual aos botões do
     * painel do computador (paleta Aurora: ciano/violeta/âmbar).
     */
    private android.graphics.drawable.Drawable fundoBotao(String corHex) {
        int acento = Color.parseColor(corHex);

        android.graphics.drawable.GradientDrawable normal =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{Color.parseColor("#16224A"), Color.parseColor("#0B1124")});
        normal.setCornerRadius(dp(6));
        normal.setStroke(dp(1), acento);

        android.graphics.drawable.GradientDrawable pressionado =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{escurecer(acento, 0.55f), Color.parseColor("#0B1124")});
        pressionado.setCornerRadius(dp(6));
        pressionado.setStroke(dp(2), clarear(acento, 0.35f));

        android.graphics.drawable.GradientDrawable desabilitado =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{Color.parseColor("#10182E"), Color.parseColor("#0A0F1F")});
        desabilitado.setCornerRadius(dp(6));
        desabilitado.setStroke(dp(1), Color.parseColor("#1A2444"));

        android.graphics.drawable.StateListDrawable estados =
                new android.graphics.drawable.StateListDrawable();
        estados.addState(new int[]{android.R.attr.state_pressed}, pressionado);
        estados.addState(new int[]{-android.R.attr.state_enabled}, desabilitado);
        estados.addState(new int[]{}, normal);

        int[][] estadosRipple = new int[][]{new int[]{}};
        android.content.res.ColorStateList corRipple =
                new android.content.res.ColorStateList(estadosRipple,
                        new int[]{Color.argb(80, Color.red(acento), Color.green(acento), Color.blue(acento))});
        return new android.graphics.drawable.RippleDrawable(corRipple, estados, null);
    }

    private int clarear(int cor, float fator) {
        int r = (int) (Color.red(cor) + (255 - Color.red(cor)) * fator);
        int g = (int) (Color.green(cor) + (255 - Color.green(cor)) * fator);
        int b = (int) (Color.blue(cor) + (255 - Color.blue(cor)) * fator);
        return Color.rgb(r, g, b);
    }

    private int escurecer(int cor, float fator) {
        int r = (int) (Color.red(cor) * (1 - fator));
        int g = (int) (Color.green(cor) * (1 - fator));
        int b = (int) (Color.blue(cor) * (1 - fator));
        return Color.rgb(r, g, b);
    }

    private Button botao(String t, String cor, android.view.View.OnClickListener acao) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextSize(16);
        b.setTextColor(Color.parseColor("#E6F1FF"));
        b.setLetterSpacing(0.06f);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        b.setBackground(fundoBotao(cor));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(false);
        b.setMaxLines(3);
        b.setEllipsize(null);
        b.setIncludeFontPadding(true);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setMinHeight(dp(56));
        b.setElevation(dp(4));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(acao);
        return b;
    }

    /** Campo de chave extra (2 e 3) do rodízio, mesmo visual do campo principal. */
    private EditText campoChaveExtra(String dica) {
        EditText campo = new EditText(this);
        campo.setHint(dica);
        campo.setHintTextColor(Color.parseColor("#78909C"));
        campo.setTextColor(Color.WHITE);
        campo.setTextSize(15);
        campo.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        campo.setBackgroundResource(R.drawable.campo_texto);
        campo.setPadding(dp(14), dp(12), dp(14), dp(12));
        campo.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        campo.setLayoutParams(lp);
        return campo;
    }

    private EditText campo(String dica) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(Color.parseColor("#78909C"));
        e.setTextColor(Color.WHITE);
        e.setTextSize(17);
        e.setBackgroundResource(R.drawable.campo_texto);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(56));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, dp(8), dp(8), 0);
        e.setLayoutParams(lp);
        return e;
    }

    // ---------- utilidades ----------
    private void mostrarStatus(String msg) {
        runOnUiThread(() -> status.setText(msg));
    }

    private void mostrarProgresso(int pct, String etapa) {
        runOnUiThread(() -> {
            progresso.setVisibility(ProgressBar.VISIBLE);
            progresso.setProgress(pct);
            if (etapa != null) status.setText(etapa);
        });
    }

    private void esconderProgresso() {
        runOnUiThread(() -> progresso.setVisibility(ProgressBar.GONE));
    }

    private boolean prontoParaEditar() {
        if (ocupado) { Toast.makeText(this, "Espera a etapa atual terminar.", Toast.LENGTH_SHORT).show(); return false; }
        if (videoAtual == null || !videoAtual.exists()) {
            Toast.makeText(this, "Escolha um vídeo primeiro.", Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    /**
     * Edição começou: o microfone continua aberto (tempo real, igual ao
     * PC) — ele pode perguntar "e o vídeo?" no meio da edição.
     */
    private void conversaTrabalhando() {
        if (liveAtivo) {
            atualizarEstadoUI();
            return;
        }
        if (conversa.ativa()) {
            conversa.iniciarExecucao();
            agendarEscuta(0);
        }
        atualizarEstadoUI();
    }

    /** Fala um aviso só quando há conversa ativa (Live ou reserva). */
    private void falarSeConversa(String msg) {
        if (liveAtivo || conversa.ativa()) falar(msg);
    }

    /** Hora atual falada por extenso, para a conversa local ("que horas são?"). */
    private String horaAgoraFalada() {
        java.util.Calendar agora = java.util.Calendar.getInstance();
        int hora = agora.get(java.util.Calendar.HOUR_OF_DAY);
        int minuto = agora.get(java.util.Calendar.MINUTE);
        if (minuto == 0) return hora + " horas em ponto";
        return hora + " horas e " + minuto + (minuto == 1 ? " minuto" : " minutos");
    }

    /** Data de hoje falada ("sábado, 13 de dezembro de 2026"). */
    private String dataHojeFalada() {
        java.text.SimpleDateFormat formato = new java.text.SimpleDateFormat(
                "EEEE, d 'de' MMMM 'de' yyyy", new Locale("pt", "BR"));
        return formato.format(new java.util.Date());
    }

    /**
     * Conversa de verdade no modo reserva: resposta local imediata para
     * perguntas simples; conversa geral pelo Gemini por texto (com a memória
     * curta); sem chave/internet, o aviso gentil com o que ele sabe fazer.
     */
    private void responderConversa(String falaOriginal, String textoLimpo) {
        String local = Dialogo.respostaLocal(textoLimpo, horaAgoraFalada(), dataHojeFalada(),
                videoAtual != null && videoAtual.exists(), ocupado);
        if (local != null) {
            RegistroErros.evento(this, "conversa", "caminho=local para " + Privacidade.resumo(falaOriginal));
            historicoDialogo.registrarUsuario(falaOriginal);
            historicoDialogo.registrarMix(local);
            mostrarStatus(local);
            falar(local);
            return;
        }
        String chave = lerChave();
        SnapshotRede foto = snapshotRede();
        if (chave != null && foto.podeTentar()) {
            int geracao = ++geracaoDialogo;
            mostrarStatus("Pensando...");
            new Thread(() -> {
                try {
                    String resposta = executarComRodizio(
                            c -> DialogoGemini.perguntar(c, historicoDialogo, falaOriginal,
                                    snapshotRede().status),
                            DiagnosticoConexao.Etapa.CONVERSA);
                    RegistroErros.evento(this, "conversa", "caminho=texto-gemini para "
                            + Privacidade.resumo(falaOriginal));
                    if (geracao != geracaoDialogo || destruida) return;
                    historicoDialogo.registrarUsuario(falaOriginal);
                    historicoDialogo.registrarMix(resposta);
                    runOnUiThread(() -> {
                        mostrarStatus(resposta);
                        falar(resposta);
                    });
                } catch (Exception e) {
                    RegistroErros.registrar(this, "conversa por texto", e);
                    DiagnosticoConexao.Resultado diagnostico =
                            diagnosticoDe(e, DiagnosticoConexao.Etapa.CONVERSA);
                    RegistroErros.evento(this, "conversa",
                            "falha diagnosticada: " + diagnostico.resumoTecnico());
                    if (geracao != geracaoDialogo || destruida) return;
                    runOnUiThread(() -> {
                        String aviso = "Estou com um problema para conversar agora, Rosielson: "
                                + diagnostico.mensagemUsuario
                                + ". Posso editar seu vídeo, abrir aplicativos, "
                                + "criar lembretes e ler a tela. Tenta de outro jeito?";
                        mostrarStatus(aviso);
                        falar(aviso);
                    });
                }
            }, "dialogo-gemini").start();
            return;
        }
        if (chave != null && foto.semRedeConfirmado()) {
            String aviso = "Estou sem rede agora, Rosielson: o Android não encontrou Wi-Fi nem dados "
                    + "móveis. Posso editar seu vídeo, abrir aplicativos, criar lembretes e ler a tela.";
            mostrarStatus(aviso);
            falar(aviso);
            return;
        }
        mostrarStatus(Dialogo.AVISO_SEM_CHAVE);
        falar(Dialogo.AVISO_SEM_CHAVE);
    }

    private Editor.Retorno retornoPadrao() {
        return new Editor.Retorno() {
            @Override public void progresso(int pct, String etapa) { mostrarProgresso(pct, etapa); }
            @Override public void pronto(File arquivo, String mensagem) {
                ocupado = false;
                conversa.terminouExecucao(System.currentTimeMillis());
                esconderProgresso();
                videoAtual = arquivo;
                ultimoResultado = arquivo;
                mostrarStatus(mensagem + " Salvando na galeria...");
                falar("Pronto! " + mensagem);
                salvarNaGaleria(arquivo);
                mostrarVideo(arquivo);
                atualizarInfo();
                atualizarEstadoUI();
            }
            @Override public void erro(String mensagem) {
                ocupado = false;
                conversa.terminouExecucao(System.currentTimeMillis());
                esconderProgresso();
                mostrarStatus(mensagem);
                falarSeConversa(mensagem);
                atualizarEstadoUI();
            }
        };
    }

    private void mostrarVideo(File arquivo) {
        runOnUiThread(() -> {
            previa.setVideoPath(arquivo.getAbsolutePath());
            previa.seekTo(1);
        });
    }

    private void atualizarInfo() {
        if (videoAtual == null) return;
        new Thread(() -> {
            Editor.Info info = editor.info(videoAtual);
            runOnUiThread(() -> infoVideo.setText(String.format(Locale.US,
                    "Vídeo atual: %s • %dx%d • %.1f MB",
                    Tempos.formatar(info.duracao), info.largura, info.altura,
                    videoAtual.length() / 1048576.0)));
        }).start();
    }

    private void prepararFonte() {
        new Thread(() -> {
            try {
                File pasta = new File(getFilesDir(), "fontes");
                pasta.mkdirs();
                File fonte = new File(pasta, "DejaVuSans-Bold.ttf");
                if (!fonte.exists()) {
                    try (InputStream in = getAssets().open("fonte-legenda.ttf");
                         OutputStream out = new FileOutputStream(fonte)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                }
            } catch (Exception ignored) {}
        }).start();
    }

    // ---------- escolher vídeo ----------
    private void escolherVideo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, COD_ESCOLHER_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == COD_ESCOLHER_ARQUIVO) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                processarArquivoEscolhido(data.getData());
            } else {
                falar("Nenhum arquivo escolhido, Rosielson.");
            }
            return;
        }
        if (requestCode == COD_CAPTURA_TELA) {
            dialogoTelaAberto = false;
            if (fluxoTelaPermitirTudo) {
                // "Permitir tudo": guarda o token para a próxima leitura
                // de tela não abrir o diálogo de novo; não captura nada.
                fluxoTelaPermitirTudo = false;
                if (resultCode == RESULT_OK && data != null) {
                    ServicoCaptura.guardarToken(resultCode, data);
                    RegistroErros.evento(this, "permissoes",
                            "permitir tudo: leitura de tela liberada (token guardado)");
                }
                avancarFluxoPermitirTudo();
                return;
            }
            if (resultCode == RESULT_OK && data != null) {
                RegistroErros.evento(this, "captura",
                        "consentimento de tela concedido (etapa=consentimento codigo=OK)");
                if (destinoAcompanhamento) {
                    // 2.2.0: consentimento único do acompanhamento —
                    // a projeção fica viva e ele navega à vontade.
                    destinoAcompanhamento = false;
                    veioDeSegundoPlanoCaptura = false;
                    iniciarAcompanhamentoComPermissao(resultCode, data);
                    return;
                }
                // 2.1.6: ele concedeu — sai da frente para a tela dele
                // voltar (a captura em 5 s pega o app que ele abrir).
                if (veioDeSegundoPlanoCaptura) {
                    veioDeSegundoPlanoCaptura = false;
                    moveTaskToBack(true);
                }
                // 2.2.2: o consentimento de tela inteira liga o
                // acompanhamento contínuo (até "para de olhar"); antes
                // era uma foto só e cada pergunta pedia o diálogo de novo.
                iniciarLeituraComAcompanhamento(resultCode, data);
            } else {
                if (destinoAcompanhamento) {
                    destinoAcompanhamento = false;
                    acompanhamentoAtivo = false;
                    falar("Permissão de tela negada, Rosielson. Quando quiser que eu "
                            + "acompanhe sua tela, pede de novo e toca em Tela inteira "
                            + "e Iniciar agora.");
                    return;
                }
                RegistroErros.evento(this, "captura",
                        "consentimento de tela NEGADO (etapa=consentimento codigo="
                                + CapturaLogica.COD_SEM_PERMISSAO + ")");
                encerrarOlharTela();
                falar("Permissão de leitura da tela negada, Rosielson. "
                        + "Quando quiser, pede de novo e toca em Tela inteira e Iniciar agora.");
            }
            return;
        }
        if (requestCode == COD_ESCOLHER_VIDEO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            mostrarStatus("Copiando o vídeo para o Mix...");
            new Thread(() -> {
                try {
                    String tipo = getContentResolver().getType(uri);
                    String ext = ".mp4";
                    if (tipo != null && tipo.contains("quicktime")) ext = ".mov";
                    else if (tipo != null && tipo.contains("webm")) ext = ".webm";
                    else if (tipo != null && tipo.contains("matroska")) ext = ".mkv";
                    File destino = editor.arquivoTrabalho("entrada-" + System.currentTimeMillis() + ext);
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         OutputStream out = new FileOutputStream(destino)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while (in != null && (n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    videoAtual = destino;
                    ultimoResultado = null;
                    uriResultado = null;
                    mostrarStatus("Vídeo pronto. Toque no vídeo para assistir; escolha a edição abaixo.");
                    mostrarVideo(destino);
                    atualizarInfo();
                    falarSeConversa("Vídeo escolhido. Pode pedir a edição.");
                } catch (Exception e) {
                    mostrarStatus("Não consegui abrir esse vídeo. Tente outro arquivo.");
                    falarSeConversa("Não consegui abrir esse vídeo. Tente outro arquivo.");
                }
            }).start();
        }
    }

    // ---------- ações ----------
    private void acaoTirarPausas() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        editor.tirarPausas(videoAtual, retornoPadrao());
    }

    private void acaoMelhorarAudio() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        editor.melhorarAudio(videoAtual, retornoPadrao());
    }

    private void acaoEditarSemLegenda() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        editor.editarSemLegenda(videoAtual, retornoPadrao());
    }

    private void acaoPrevia() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        editor.previaLeve(videoAtual, retornoPadrao());
    }

    private void acaoCortar(boolean manterSoTrecho) {
        if (!prontoParaEditar()) return;
        double ini = Tempos.paraSegundos(campoInicio.getText().toString());
        double fim = Tempos.paraSegundos(campoFim.getText().toString());
        if (ini < 0 || fim < 0) {
            Toast.makeText(this, "Digite os tempos assim: 0:10 e 0:25", Toast.LENGTH_LONG).show();
            return;
        }
        ocupado = true;
        conversaTrabalhando();
        editor.cortar(videoAtual, ini, fim, manterSoTrecho, retornoPadrao());
    }

    private void acaoColocarLegenda() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        colocarLegenda(videoAtual, retornoPadrao());
    }

    private void acaoTudoDeUmaVez() {
        if (!prontoParaEditar()) return;
        ocupado = true;
        conversaTrabalhando();
        editor.editarSemLegenda(videoAtual, new Editor.Retorno() {
            @Override public void progresso(int pct, String etapa) { mostrarProgresso(pct / 2, etapa); }
            @Override public void pronto(File arquivo, String mensagem) {
                videoAtual = arquivo;
                colocarLegenda(arquivo, retornoPadrao());
            }
            @Override public void erro(String mensagem) {
                ocupado = false;
                conversa.terminouExecucao(System.currentTimeMillis());
                esconderProgresso();
                mostrarStatus(mensagem);
                falarSeConversa(mensagem);
            }
        });
    }

    private void colocarLegenda(File entrada, Editor.Retorno retornoFinal) {
        Editor.Info info = editor.info(entrada);
        if (!info.temAudio) {
            ocupado = false;
            conversa.terminouExecucao(System.currentTimeMillis());
            mostrarStatus("Esse vídeo não tem áudio para legendar.");
            falarSeConversa("Esse vídeo não tem áudio para legendar.");
            return;
        }
        vozLegenda.garantirModelo(new VozLegenda.Retorno() {
            @Override public void progresso(int pct, String etapa) { mostrarProgresso(pct, etapa); }
            @Override public void pronto(List<Legenda.Palavra> palavras) {}
            @Override public void erro(String mensagem) {
                ocupado = false;
                conversa.terminouExecucao(System.currentTimeMillis());
                esconderProgresso();
                mostrarStatus(mensagem);
                falarSeConversa(mensagem);
            }
        }, () -> {
            mostrarProgresso(2, "Extraindo o áudio para a legenda...");
            new Thread(() -> {
                File audio = editor.extrairAudioCru(entrada);
                if (audio == null) {
                    ocupado = false;
                    conversa.terminouExecucao(System.currentTimeMillis());
                    esconderProgresso();
                    mostrarStatus("Não consegui extrair o áudio desse vídeo.");
                    falarSeConversa("Não consegui extrair o áudio desse vídeo.");
                    return;
                }
                vozLegenda.transcrever(audio, info.duracao, new VozLegenda.Retorno() {
                    @Override public void progresso(int pct, String etapa) { mostrarProgresso(pct / 2, etapa); }
                    @Override public void pronto(List<Legenda.Palavra> palavras) {
                        try {
                            int largura = info.largura > 0 ? info.largura : 720;
                            int altura = info.altura > 0 ? info.altura : 1280;
                            String ass = Legenda.gerarAss(palavras, largura, altura);
                            File arqAss = editor.arquivoTrabalho("legenda.ass");
                            try (OutputStream out = new FileOutputStream(arqAss)) {
                                out.write(ass.getBytes("UTF-8"));
                            }
                            mostrarProgresso(55, "Gravando a legenda no vídeo...");
                            editor.queimarLegenda(entrada, arqAss, new File(getFilesDir(), "fontes"), retornoFinal);
                        } catch (Exception e) {
                            ocupado = false;
                            conversa.terminouExecucao(System.currentTimeMillis());
                            esconderProgresso();
                            mostrarStatus("A legenda falhou na gravação. Tente de novo.");
                            falarSeConversa("A legenda falhou na gravação. Tente de novo.");
                        }
                    }
                    @Override public void erro(String mensagem) {
                        ocupado = false;
                        conversa.terminouExecucao(System.currentTimeMillis());
                        esconderProgresso();
                        mostrarStatus(mensagem);
                        falarSeConversa(mensagem);
                    }
                });
            }).start();
        });
    }

    // ---------- resultado ----------
    private void assistirResultado() {
        if (ultimoResultado != null && ultimoResultado.exists()) {
            mostrarVideo(ultimoResultado);
            previa.start();
            suspenderEscutaPorVideo();
        } else if (videoAtual != null) {
            mostrarVideo(videoAtual);
            previa.start();
            suspenderEscutaPorVideo();
        } else {
            Toast.makeText(this, "Escolha um vídeo primeiro.", Toast.LENGTH_SHORT).show();
        }
    }

    private void salvarNaGaleria(File arquivo) {
        new Thread(() -> {
            try {
                String nome = "jarvis-video-" + System.currentTimeMillis() + ".mp4";
                ContentValues valores = new ContentValues();
                valores.put(MediaStore.Video.Media.DISPLAY_NAME, nome);
                valores.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                if (Build.VERSION.SDK_INT >= 29) {
                    valores.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MixVideo");
                    valores.put(MediaStore.Video.Media.IS_PENDING, 1);
                }
                Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores);
                if (uri == null) throw new Exception("sem uri");
                try (InputStream in = new FileInputStream(arquivo);
                     OutputStream out = getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while (out != null && (n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    valores.clear();
                    valores.put(MediaStore.Video.Media.IS_PENDING, 0);
                    getContentResolver().update(uri, valores, null, null);
                }
                uriResultado = uri;
                mostrarStatus("Pronto! Salvo na galeria (Movies/MixVideo). Toque em Compartilhar para enviar.");
            } catch (Exception e) {
                mostrarStatus("O vídeo ficou pronto, mas não consegui salvar na galeria. Tente Compartilhar.");
            }
        }).start();
    }

    private void compartilhar() {
        if (uriResultado == null) {
            Toast.makeText(this, "Gere um resultado primeiro (ele é salvo na galeria).", Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("video/mp4");
        i.putExtra(Intent.EXTRA_STREAM, uriResultado);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Enviar vídeo"));
    }

    // ---------- microfone: permissão e reconhecedor ----------
    private boolean temPermissaoMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Pede a permissão do microfone explicando antes, em linguagem simples.
     * Se o Android não deixar pedir de novo, mostra o caminho dos Ajustes.
     */
    private void pedirPermissaoMic(boolean paraConversa) {
        if (temPermissaoMic()) {
            if (paraConversa) ligarConversaOuLive(); else pedirPorVoz();
            return;
        }
        RegistroErros.evento(this, "escuta", "pedindo permissão do microfone (conversa=" + paraConversa + ")");
        boolean podePedirDeNovo = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                || !getSharedPreferences("jarvisvideo", MODE_PRIVATE).getBoolean("mic_ja_pedido", false);
        if (!podePedirDeNovo) {
            mostrarSemPermissaoMic();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Permissão do microfone")
                .setMessage("O Mix precisa do microfone para ouvir os seus pedidos por voz. "
                        + "O áudio só é usado para entender o comando, enquanto você estiver falando com ele.")
                .setPositiveButton("Permitir", (d, w) -> {
                    getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                            .edit().putBoolean("mic_ja_pedido", true).apply();
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                            paraConversa ? COD_MICROFONE_CONVERSA : COD_MICROFONE);
                })
                .setNegativeButton("Agora não", (d, w) ->
                        mostrarStatus("Sem o microfone, use os botões. Para liberar depois: toque em Permitir o microfone."))
                .show();
    }

    /** Sem permissão e sem poder pedir de novo: explica e oferece abrir os Ajustes do app. */
    private void mostrarSemPermissaoMic() {
        String msg = "O microfone está bloqueado para o Mix. Para liberar: Ajustes do celular > "
                + "Aplicativos > Mix Vídeo > Permissões > Microfone > Permitir. "
                + "Enquanto isso, os botões funcionam normalmente.";
        mostrarStatus(msg);
        falar(msg);
        if (botaoPermissaoMic != null) {
            botaoPermissaoMic.setText("⚙️  Abrir Ajustes do app");
            botaoPermissaoMic.setVisibility(View.VISIBLE);
        }
        RegistroErros.evento(this, "escuta", "microfone bloqueado (pedir de novo não é possível)");
    }

    private void abrirAjustesDoApp() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Abra Ajustes > Aplicativos > Mix Vídeo > Permissões.", Toast.LENGTH_LONG).show();
        }
    }

    /** Há algum reconhecedor de voz utilizável neste aparelho? */
    private boolean reconhecedorDisponivel() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) return true;
        return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
    }

    /**
     * Cria o reconhecedor: o do sistema (Google) quando existe; senão, o do
     * próprio aparelho (Android 12+), que funciona sem o serviço do Google.
     */
    private SpeechRecognizer criarReconhecedor() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            return SpeechRecognizer.createSpeechRecognizer(this);
        }
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            RegistroErros.evento(this, "escuta", "usando reconhecedor do próprio aparelho (sem serviço do Google)");
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
        }
        return null;
    }

    private void avisarReconhecedorIndisponivel() {
        String msg = "O reconhecimento de voz não está disponível neste aparelho. "
                + "Verifique se o aplicativo do Google está ativo e atualizado. "
                + "Enquanto isso, os botões funcionam normalmente.";
        mostrarStatus(msg);
        falar(msg);
        RegistroErros.evento(this, "escuta", "reconhecedor indisponível neste aparelho");
    }

    private Intent intentEscuta() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300);
        return i;
    }

    /** Mostra na tela, ao vivo, o que o microfone está captando. */
    private void mostrarParcial(String parcial) {
        String rotulo = Conversa.rotuloParcial(parcial);
        runOnUiThread(() -> {
            if (ouvindoParcial == null) return;
            if (rotulo.isEmpty()) {
                ouvindoParcial.setVisibility(View.GONE);
            } else {
                ouvindoParcial.setText(rotulo);
                ouvindoParcial.setVisibility(View.VISIBLE);
            }
        });
    }

    private void esconderParcial() {
        runOnUiThread(() -> {
            if (ouvindoParcial != null) ouvindoParcial.setVisibility(View.GONE);
        });
    }

    private void mostrarDicaNome(boolean mostrar) {
        runOnUiThread(() -> {
            if (dicaNome == null) return;
            if (mostrar) {
                dicaNome.setText("Ouvi você — chame por \"Mix\" para eu responder.");
                dicaNome.setVisibility(View.VISIBLE);
            } else {
                dicaNome.setVisibility(View.GONE);
            }
        });
    }

    // ---------- voz: apertar para falar (modo clássico) ----------
    private void pedirPorVoz() {
        if (liveAtivo || conversa.ativa()) {
            Toast.makeText(this, "O modo conversa já está ouvindo. É só falar.", Toast.LENGTH_SHORT).show();
            return;
        }
        pararFalaAtual(); // apertou para falar: a fala atual para na hora
        if (!temPermissaoMic()) {
            pedirPermissaoMic(false);
            return;
        }
        // Ouvido local (Vosk) primeiro: no POCO dele o reconhecedor do
        // Android devolve erro 7 repetido sem captar as palavras. Sem o
        // modelo, baixa guiado na tela e usa o Android enquanto isso.
        if (vozLegenda != null && vozLegenda.modeloPronto()) {
            pedirPorVozVosk();
            return;
        }
        dispararDownloadModeloEscuta();
        pedirPorVozAndroid();
    }

    /** Apertar-para-falar com o ouvido local (Vosk): uma fala, medidor e parcial ao vivo. */
    private void pedirPorVozVosk() {
        if (escutaLocal == null) {
            escutaLocal = new EscutaLocal(ouvinteEscutaLocal, vozLegenda.pastaModelo());
        }
        escutaLocalClassica = true;
        ouvindoClassico = true;
        ultimaParcialClassica = "";
        atualizarEstadoUI();
        mostrarStatus("Estou ouvindo com o ouvido local, pode falar. "
                + "Ex.: tira as pausas / coloca legenda / faz tudo");
        mostrarParcial("...");
        RegistroErros.evento(this, "escuta", "apertar-para-falar: ouvido local (Vosk) ligado");
        escutaLocal.iniciarUmaVez(12_000);
    }

    private void pedirPorVozAndroid() {
        if (!reconhecedorDisponivel()) {
            avisarReconhecedorIndisponivel();
            return;
        }
        if (reconhecedorClassico != null) {
            try { reconhecedorClassico.destroy(); } catch (Exception ignored) {}
            reconhecedorClassico = null;
        }
        SpeechRecognizer rec = criarReconhecedor();
        if (rec == null) {
            avisarReconhecedorIndisponivel();
            return;
        }
        reconhecedorClassico = rec;
        final boolean[] falou = {false};
        rec.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                ouvindoClassico = true;
                atualizarEstadoUI();
                mostrarStatus("Estou ouvindo, pode falar. Ex.: tira as pausas / coloca legenda / faz tudo");
                RegistroErros.evento(MainActivity.this, "escuta", "apertar-para-falar: pronto para ouvir");
            }
            @Override public void onBeginningOfSpeech() {
                falou[0] = true;
                mostrarParcial("...");
            }
            @Override public void onRmsChanged(float rmsdB) {
                if (orb != null) orb.definirNivelMic(OrbAnimacao.normalizarRms(rmsdB));
            atualizarMedidorMic(OrbAnimacao.normalizarRms(rmsdB));
                if (rmsdB > 2f) falou[0] = true;
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int error) {
                ouvindoClassico = false;
                esconderParcial();
                atualizarEstadoUI();
                RegistroErros.evento(MainActivity.this, "escuta",
                        "apertar-para-falar: erro " + error + " (" + Conversa.nomeErro(error) + "), falou=" + falou[0]
                                + ", parcial=\"" + ultimaParcialClassica + "\"");
                try { rec.destroy(); } catch (Exception ignored) {}
                if (reconhecedorClassico == rec) reconhecedorClassico = null;
                if (error == Conversa.ERRO_SEM_PERMISSAO) {
                    ditandoParaMuse = false;
                    mostrarSemPermissaoMic();
                } else if (!ultimaParcialClassica.trim().isEmpty()) {
                    // O reconhecedor falhou no fim, mas já tinha captado palavras:
                    // usa o texto parcial em vez de responder "não entendi" seco.
                    String parcial = ultimaParcialClassica.trim();
                    ultimaParcialClassica = "";
                    RegistroErros.evento(MainActivity.this, "escuta",
                            "apertar-para-falar: resgatando parcial \"" + parcial + "\"");
                    interpretarPedido(parcial.toLowerCase(Locale.ROOT));
                } else if (error == Conversa.ERRO_SEM_CORRESPONDENCIA
                        && vozLegenda != null && vozLegenda.modeloPronto()) {
                    // Erro 7 do Android sem nenhuma palavra: tenta de novo com
                    // o ouvido local em vez de repetir o mesmo reconhecedor.
                    RegistroErros.evento(MainActivity.this, "escuta",
                            "apertar-para-falar: erro 7 do Android; tentando com o ouvido local");
                    mostrarStatus("O reconhecedor do Android não pegou. "
                            + "Tentando com o ouvido local: pode falar de novo.");
                    falar("Não peguei com o reconhecedor do Android. "
                            + "Tentando com o ouvido local: pode falar de novo.");
                    pedirPorVozVosk();
                } else if (falou[0]) {
                    ditandoParaMuse = false;
                    String aviso = Dialogo.naoEntendiFalado(ultimaParcialClassica);
                    mostrarStatus(aviso);
                    falar(aviso);
                } else {
                    ditandoParaMuse = false;
                    mostrarStatus("Não ouvi nada. Toque em Falar com o Mix e fale perto do celular.");
                }
            }
            @Override public void onResults(Bundle results) {
                ouvindoClassico = false;
                esconderParcial();
                atualizarEstadoUI();
                ArrayList<String> lista = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                try { rec.destroy(); } catch (Exception ignored) {}
                if (reconhecedorClassico == rec) reconhecedorClassico = null;
                if (lista == null || lista.isEmpty()) {
                    if (!ultimaParcialClassica.trim().isEmpty()) {
                        String parcial = ultimaParcialClassica.trim();
                        ultimaParcialClassica = "";
                        interpretarPedido(parcial.toLowerCase(Locale.ROOT));
                        return;
                    }
                    String aviso = Dialogo.naoEntendiFalado(ultimaParcialClassica);
                    mostrarStatus(aviso);
                    falar(aviso);
                    return;
                }
                ultimaParcialClassica = "";
                RegistroErros.evento(MainActivity.this, "escuta", "apertar-para-falar: ouviu "
                        + Privacidade.resumo(lista.get(0)));
                interpretarPedido(lista.get(0).toLowerCase(Locale.ROOT));
            }
            @Override public void onPartialResults(Bundle partialResults) {
                ArrayList<String> lista = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (lista != null && !lista.isEmpty()) {
                    falou[0] = true;
                    ultimaParcialClassica = lista.get(0);
                    mostrarParcial(lista.get(0));
                }
            }
            @Override public void onEvent(int eventType, Bundle params) {}
        });
        try {
            rec.startListening(intentEscuta());
        } catch (Exception e) {
            ouvindoClassico = false;
            RegistroErros.registrar(this, "iniciar escuta (apertar-para-falar)", e);
            mostrarStatus("Não consegui ligar o microfone agora. Tente de novo.");
            falar("Não consegui ligar o microfone agora. Tente de novo.");
        }
    }

    private void interpretarPedido(String pedido) {
        // 2.1.5: respostas pendentes de "sim" por voz têm prioridade.
        if (tratarRespostasPendentes(pedido)) return;
        if (aguardandoConfirmacaoTela) {
            Boolean sim = TelaVoz.confirmacaoSensivel(pedido);
            if (sim != null) {
                resolverConfirmacaoTela(sim);
            } else {
                falar("Não entendi: diz sim para eu olhar a tela, ou não para descartar.");
            }
            return;
        }
        if (ditandoParaMuse) {
            ditandoParaMuse = false;
            if (campoPedidoMuse != null) campoPedidoMuse.setText(pedido);
            mostrarStatus("Pedido ditado: \"" + pedido + "\". Toque em Enviar pra Muse.");
            falar("Anotei o pedido. Confere na tela e toca em Enviar pra Muse.");
            return;
        }
        ComandoVoz.Resultado r = ComandoVoz.interpretar(pedido);
        mostrarStatus("Você pediu: \"" + pedido + "\"");
        switch (r.acao) {
            case DESCONHECIDO:
                if (tentarPermitirTudo(pedido)) {
                    // fluxo guiado de permissões iniciado
                } else if (tentarCopiaTela(pedido)) {
                    // copiar texto da tela: perguntou o sim
                } else if (tentarConfiguracaoVoz(pedido)) {
                    // configuração por voz aplicada e confirmada
                } else if (Dialogo.pareceTentativaDeEdicao(r)) {
                    falar(r.descricao);
                    mostrarStatus(r.descricao);
                } else if (!tentarComandoGeral(pedido)) {
                    // Não é comando: conversa de verdade.
                    responderConversa(pedido, pedido);
                }
                break;
            case ASSISTIR:
                falar("Assistindo o resultado.");
                assistirResultado();
                break;
            case COMPARTILHAR:
                falar("Abrindo o compartilhamento.");
                compartilhar();
                break;
            case ESCOLHER_VIDEO:
                falar("Escolha o vídeo.");
                escolherVideo();
                break;
            default:
                // Ações de edição demoram: confirma falando e na tela antes de executar
                confirmarComando(r);
        }
    }

    private void confirmarComando(ComandoVoz.Resultado r) {
        String pergunta = "Entendi: " + r.descricao + ". Posso fazer?";
        falar(pergunta);
        ignorarCancelamentoDialogo = false;
        dialogoConfirmacao = new AlertDialog.Builder(this)
                .setTitle("Mix Vídeo")
                .setMessage(pergunta + (conversa.ativa() ? "\n\nPode responder falando: sim ou não." : ""))
                .setPositiveButton("Fazer", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    if (conversa.ativa()) conversa.confirmarPorToque();
                    executarComando(r);
                })
                .setNegativeButton("Cancelar", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    cancelarConfirmacao();
                })
                .setOnCancelListener(d -> {
                    if (!ignorarCancelamentoDialogo) cancelarConfirmacao();
                })
                .show();
    }

    private void cancelarConfirmacao() {
        if (conversa.ativa()) {
            conversa.cancelarPorToque();
            mostrarStatus("Cancelado. Pode pedir de outro jeito.");
            falar("Cancelado. Pode pedir de outro jeito.");
        } else {
            mostrarStatus("Cancelado. Pode pedir de outro jeito.");
        }
        atualizarEstadoUI();
    }

    private void fecharDialogoConfirmacao() {
        if (dialogoConfirmacao != null && dialogoConfirmacao.isShowing()) {
            ignorarCancelamentoDialogo = true;
            dialogoConfirmacao.dismiss();
        }
        dialogoConfirmacao = null;
    }

    private void executarComando(ComandoVoz.Resultado r) {
        switch (r.acao) {
            case TIRAR_PAUSAS: acaoTirarPausas(); break;
            case MELHORAR_AUDIO: acaoMelhorarAudio(); break;
            case EDITAR_SEM_LEGENDA: acaoEditarSemLegenda(); break;
            case COLOCAR_LEGENDA: acaoColocarLegenda(); break;
            case TUDO: acaoTudoDeUmaVez(); break;
            case PREVIA: acaoPrevia(); break;
            case CORTAR_REMOVER:
                if (prontoParaEditar()) { ocupado = true; conversaTrabalhando(); editor.cortar(videoAtual, r.inicio, r.fim, false, retornoPadrao()); }
                break;
            case CORTAR_MANTER:
                if (prontoParaEditar()) { ocupado = true; conversaTrabalhando(); editor.cortar(videoAtual, r.inicio, r.fim, true, retornoPadrao()); }
                break;
            default: break;
        }
    }

    // ---------- modo conversa contínua ----------
    private void alternarConversa() {
        if (liveAtivo) {
            desligarLive();
        } else if (conversa.ativa()) {
            desligarConversa();
        } else {
            ligarConversaOuLive();
        }
    }

    /** Com chave e rede tentável: sessão Live (igual ao PC). Sem: modo reserva com o motivo exato. */
    private void ligarConversaOuLive() {
        if (!temPermissaoMic()) {
            pedirPermissaoMic(true);
            return;
        }
        jarvisLigadoPeloUsuario = true;
        // 2.1.6: o serviço de microfone sobe AGORA, com o app em
        // primeiro plano (regra do Android 14) — depois ele pode sair
        // do app que a escuta continua, sem tocar na bolinha.
        atualizarBolha();
        // 2.1.4: ele tocou em LIGAR — corta o anúncio de abertura em curso
        // para a saudação da conversa não falar por cima dele.
        pararFalaAtual();
        SnapshotRede foto = snapshotRede();
        RegistroErros.evento(this, "modo", "ligar conversa: rede=" + foto.status + " (" + foto.detalhe + ")");
        if (lerChave() != null && foto.podeTentar()) {
            ligarLive();
        } else {
            motivoReservaAtual = lerChave() == null
                    ? "Estou no modo simples porque falta a chave do Google. "
                    : "Estou no modo simples porque o celular está sem rede agora: "
                            + "o Android não encontrou Wi-Fi nem dados móveis. ";
            ligarConversa();
        }
        atualizarEstadoLive();
    }

    private void acaoBotaoPermissaoMic() {
        boolean podePedir = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                || !getSharedPreferences("jarvisvideo", MODE_PRIVATE).getBoolean("mic_ja_pedido", false);
        if (temPermissaoMic()) {
            botaoPermissaoMic.setVisibility(View.GONE);
            ligarConversaOuLive();
        } else if (podePedir) {
            pedirPermissaoMic(true);
        } else {
            abrirAjustesDoApp();
        }
    }

    // ---------- sessão Gemini Live (inteligência completa) ----------

    private void ligarLive() {
        if (!temPermissaoMic()) {
            pedirPermissaoMic(true);
            return;
        }
        String chave = lerChave();
        SnapshotRede foto = snapshotRede();
        if (chave == null || !foto.podeTentar()) {
            motivoReservaAtual = chave == null
                    ? "Estou no modo simples porque falta a chave do Google. "
                    : "Estou no modo simples porque o celular está sem rede agora: "
                            + "o Android não encontrou Wi-Fi nem dados móveis. ";
            ligarConversa();
            atualizarEstadoLive();
            return;
        }
        liveAtivo = true;
        livePausado = false;
        liveConectando = true;
        EstadoBolha.definirLiveEsperada(true);
        EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
        aberturaMix.novaLigacao(); // 2.1.4: uma saudação nesta ligação
        pendentesLive.clear();
        desconexoesLive = 0;
        quedasRapidasLive = 0;
        rotacoesLive = 0;
        geracaoRetryCota++; // ligação manual cancela a tentativa automática pendente
        ultimaConexaoLiveEm = 0;
        turnoUsuarioLive.setLength(0);
        textoMixLive.setLength(0);
        turnoUsuarioFechado = true;
        janelaLiveAte = System.currentTimeMillis() + Conversa.JANELA_CONVERSA_MS;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (sessaoLive == null) sessaoLive = new SessaoLive(ouvinteLive);
        prepararFonteMic(sessaoLive);
        sessaoLive.definirGerenciadorAudio((AudioManager) getSystemService(AUDIO_SERVICE));
        sessaoLive.definirGanhoSaida(volumeVoz.ganho);
        sessaoLive.definirHandleRetomada(getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .getString("live_handle", ""));
        sessaoLive.conectar(chave, vozEscolhida);
        RegistroErros.evento(this, "live", "sessão Live ligando (voz " + vozEscolhida + ")");
        armarWatchdogLive();
        atualizarEstadoUI();
        atualizarEstadoLive();
    }

    /**
     * Fonte do microfone lembrada (2.2.3): a sessão começa na fonte
     * que transcreveu bem da última vez e guarda a nova quando ela
     * transcreve de verdade — sem perder os primeiros turnos de cada
     * sessão na fonte que neste aparelho transcreve vazio.
     */
    private void prepararFonteMic(SessaoLive sessao) {
        android.content.SharedPreferences prefs =
                getSharedPreferences("jarvisvideo", MODE_PRIVATE);
        int lembrada = prefs.getInt("fonte_mic_live", -1);
        if (lembrada > 0) sessao.definirFonteInicial(lembrada);
        sessao.definirOuvinteFonteBoa(fonte -> prefs.edit()
                .putInt("fonte_mic_live", fonte).apply());
    }

    /**
     * Depois de um 429 (limite por minuto), tenta a Live de novo sozinho
     * após a espera — só se ele continuar na conversa por voz. Se ele
     * desligar a conversa, a tentativa é cancelada.
     */
    private void agendarRetryCota(long esperaMs) {
        final int geracao = ++geracaoRetryCota;
        RegistroErros.evento(this, "live", "cota 429: nova tentativa da Live em "
                + (esperaMs / 1000) + "s (espera " + esperasCotaLive + ")");
        handler.postDelayed(() -> {
            if (destruida || geracao != geracaoRetryCota) return;
            if (liveAtivo || !conversa.ativa()) return; // ele desligou: não insiste
            RegistroErros.evento(this, "live", "cota 429: tentando a Live de novo");
            ligarLive();
        }, esperaMs);
    }

    /**
     * Vigia da tela: 50 s depois de ligar, se a Live não estiver conectada,
     * cai para a conversa por voz com o motivo registrado. É a garantia
     * final contra qualquer travamento do laço de conexão — a tela nunca
     * fica em "CONECTANDO..." para sempre.
     */
    private void armarWatchdogLive() {
        final int geracao = ++geracaoWatchdogLive;
        handler.postDelayed(() -> {
            if (destruida || geracao != geracaoWatchdogLive || !liveAtivo || livePausado) return;
            if (sessaoLive != null && sessaoLive.conectada()) return; // conectou: tudo certo
            RegistroErros.evento(this, "live",
                    "watchdog: 50 s sem conectar; caindo para a conversa por voz");
            ultimoDiagnosticoLive = DiagnosticoConexao.liveEsgotada(ultimoDiagnosticoLive,
                    "watchdog da tela (50 s sem conectar)");
            cairParaReserva("A conversa em tempo real não conectou em 50 segundos. "
                    + "Estou no modo conversa por voz, com a mesma voz do PC. "
                    + "Toque em Tentar conectar de novo quando quiser.");
        }, 50_000);
    }

    private void desligarLive() {
        liveAtivo = false;
        EstadoBolha.definirLiveEsperada(false);
        EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
        pendentesLive.clear();
        livePausado = false;
        pausaConversaLive = false;
        liveCaiuPorRede = false;
        geracaoReconexaoRede++;
        liveConectando = false;
        falandoLive = false;
        geracaoWatchdogLive++;
        ultimaConexaoLiveEm = 0;
        pendenteLive = null;
        fecharDialogoConfirmacao();
        if (sessaoLive != null) sessaoLive.desconectar();
        jarvisLigadoPeloUsuario = false; // só o desligar dele para o serviço de microfone
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        atualizarEstadoUI();
        atualizarEstadoLive();
        falar("Mix desligado. O microfone fechou.");
        mostrarStatus("Mix desligado. Toque no personagem no topo para conversar.");
    }

    private void pausarLive() {
        EstadoBolha.definirLiveEsperada(false);
        EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
        jarvisLigadoPeloUsuario = false; // pausa dele: microfone fecha de verdade
        livePausado = true;
        pausaConversaLive = false;
        liveCaiuPorRede = false;
        geracaoReconexaoRede++;
        falandoLive = false;
        geracaoWatchdogLive++;
        ultimaConexaoLiveEm = 0;
        pendenteLive = null;
        fecharDialogoConfirmacao();
        if (sessaoLive != null) sessaoLive.desconectar();
        atualizarEstadoUI();
        atualizarEstadoLive();
        falar("Tá bom, parei de ouvir. Toque em Voltar a ouvir quando quiser.");
    }

    private void retomarLive() {
        EstadoBolha.definirLiveEsperada(true);
        EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
        jarvisLigadoPeloUsuario = true;
        atualizarBolha(); // serviço de microfone sobe em primeiro plano
        livePausado = false;
        liveConectando = true;
        janelaLiveAte = System.currentTimeMillis() + Conversa.JANELA_CONVERSA_MS;
        String chave = lerChave();
        SnapshotRede foto = snapshotRede();
        if (chave == null || !foto.podeTentar()) {
            liveAtivo = false;
            motivoReservaAtual = chave == null
                    ? "Estou no modo simples porque falta a chave do Google. "
                    : "Estou no modo simples porque o celular está sem rede agora: "
                            + "o Android não encontrou Wi-Fi nem dados móveis. ";
            ligarConversa();
            atualizarEstadoLive();
            return;
        }
        if (sessaoLive == null) sessaoLive = new SessaoLive(ouvinteLive);
        prepararFonteMic(sessaoLive);
        sessaoLive.definirGerenciadorAudio((AudioManager) getSystemService(AUDIO_SERVICE));
        sessaoLive.definirGanhoSaida(volumeVoz.ganho);
        sessaoLive.conectar(chave, vozEscolhida);
        armarWatchdogLive();
        atualizarEstadoUI();
        atualizarEstadoLive();
    }

    /** A sessão Live caiu de vez: cai para o modo reserva avisando o motivo exato. */
    private void cairParaReserva(String motivo) {
        liveAtivo = false;
        EstadoBolha.definirLiveEsperada(false);
        EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
        pendentesLive.clear(); // avisos da Live não atravessam para a reserva
        livePausado = false;
        liveConectando = false;
        falandoLive = false;
        geracaoWatchdogLive++; // cancela a vigia pendente
        ultimaConexaoLiveEm = 0;
        // Handle de retomada velho não atravessa para a próxima tentativa.
        getSharedPreferences("jarvisvideo", MODE_PRIVATE).edit().remove("live_handle").apply();
        if (sessaoLive != null) sessaoLive.desconectar();
        pausaConversaLive = false;
        // Queda de rede (DNS/conexão): quando a internet voltar, a Live
        // reconecta sozinha, sem ele tocar em nada.
        liveCaiuPorRede = RedeReconexao.quedaFoiDeRede(ultimoDiagnosticoLive);
        motivoReservaAtual = motivo.endsWith(" ") ? motivo : motivo + " ";
        mostrarStatus(motivo);
        atualizarEstadoLive();
        ligarConversa();
        if (liveCaiuPorRede) agendarVigiaReconexao();
    }

    /** Vigia periódica: se a Live caiu por rede, tenta voltar quando der. */
    private void agendarVigiaReconexao() {
        final int geracao = ++geracaoReconexaoRede;
        long espera = RedeReconexao.esperaMs(tentativasReconexaoRede);
        handler.postDelayed(() -> {
            if (destruida || geracao != geracaoReconexaoRede) return;
            tentarReconectarRede();
        }, espera);
    }

    private void tentarReconectarRede() {
        if (destruida || liveAtivo || !liveCaiuPorRede) return;
        if (!conversa.ativa()) return; // ele desligou: não insiste
        SnapshotRede foto = snapshotRede();
        if (!RedeReconexao.deveReconectar(conversa.ativa(), liveAtivo, liveCaiuPorRede,
                foto.podeTentar(), tentativasReconexaoRede, lerChave() != null)) {
            if (tentativasReconexaoRede < RedeReconexao.MAX_TENTATIVAS) agendarVigiaReconexao();
            return;
        }
        tentativasReconexaoRede++;
        RegistroErros.evento(this, "live", "rede voltou: reconectando a Live sozinho (tentativa "
                + tentativasReconexaoRede + ")");
        mostrarStatus("A internet voltou. Reconectando a conversa em tempo real...");
        ligarLive();
    }

    /** A rede voltou (Wi-Fi/dados): se a Live caiu por rede, volta sozinha. */
    private void registrarCallbackRede() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return;
            callbackRede = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    runOnUiThread(() -> {
                        if (liveCaiuPorRede && !liveAtivo) tentarReconectarRede();
                    });
                }
            };
            cm.registerDefaultNetworkCallback(callbackRede);
        } catch (Exception e) {
            RegistroErros.registrar(this, "callback de rede", e);
        }
    }

    private boolean chamouNomeLive() {
        return Conversa.contemNome(ComandoVoz.normalizar(turnoUsuarioLive.toString()).split(" "));
    }

    private boolean janelaLiveAberta() {
        return System.currentTimeMillis() <= janelaLiveAte;
    }

    private final SessaoLive.Ouvinte ouvinteLive = new SessaoLive.Ouvinte() {
        @Override public void aoProgressoConexao(String texto) {
            runOnUiThread(() -> {
                if (!liveAtivo) return;
                mostrarStatus(texto);
                atualizarEstadoUI();
            });
        }

        @Override public void aoConectar() {
            runOnUiThread(() -> {
                EstadoBolha.definirSessaoConectada(true, System.currentTimeMillis());
                liveConectando = false;
                liveCaiuPorRede = false;
                tentativasReconexaoRede = 0;
                // NÃO zera quedas rápidas nem rotações aqui: abrir e cair em
                // segundos repetia o ciclo para sempre (causa do "conectando"
                // piscando). Os contadores só zeram com sessão estável (30 s+)
                // ou quando ele liga a conversa de novo.
                ultimaConexaoLiveEm = System.currentTimeMillis();
                janelaLiveAte = System.currentTimeMillis() + Conversa.JANELA_CONVERSA_MS;
                atualizarEstadoUI();
                atualizarEstadoLive();
                mostrarStatus("Inteligência completa ativa. Pode falar, Rosielson.");
                // 2.1.4: UMA voz só. Corta qualquer fala do aplicativo em
                // curso (ex.: o anúncio de abertura) e saúda uma única vez
                // por ligação — reconexão não saúda de novo. Era a saudação
                // duplicada e sobreposta do teste da 2.1.3.
                pararFalaAtual();
                if (sessaoLive != null) {
                    if (aberturaMix.tentarSaudar()) {
                        sessaoLive.enviarTextoSistema("[aviso interno] A conversa acabou de ligar com a "
                                + "inteligência completa. Cumprimente o Rosielson em uma frase curta dizendo "
                                + "que você está pronto e ouvindo. Esta é a única saudação de abertura.");
                    } else {
                        sessaoLive.enviarTextoSistema("[aviso interno] A conexão voltou. Continue a "
                                + "conversa de onde parou, sem cumprimentar de novo.");
                    }
                    for (String pendente : pendentesLive) {
                        sessaoLive.enviarTextoSistema("[aviso interno] Diga ao Rosielson em uma frase curta: \""
                                + pendente + "\"");
                    }
                    pendentesLive.clear();
                }
            });
        }

        @Override public void aoDesconectar(DiagnosticoConexao.Resultado diagnosticoBruto) {
            runOnUiThread(() -> {
                EstadoBolha.definirSessaoConectada(false, System.currentTimeMillis());
                if (!liveAtivo) return;
                DiagnosticoConexao.Resultado diagnostico =
                        ajustarDiagnosticoComRede(diagnosticoBruto);
                ultimoDiagnosticoLive = diagnostico;
                liveConectando = true;
                atualizarEstadoUI();
                atualizarEstadoLive();
                long agora = System.currentTimeMillis();
                long duracaoSessao = ultimaConexaoLiveEm > 0 ? agora - ultimaConexaoLiveEm : 0;
                boolean teveConexao = ultimaConexaoLiveEm > 0;
                ultimaConexaoLiveEm = 0;
                if (teveConexao) {
                    if (LiveProtocolo.sessaoEstavel(duracaoSessao)) {
                        quedasRapidasLive = 0;
                        esperasCotaLive = 0;
                    } else {
                        quedasRapidasLive++;
                    }
                }
                RegistroErros.evento(MainActivity.this, "live",
                        "queda diagnosticada: " + diagnostico.resumoTecnico()
                                + " duracaoSessao=" + duracaoSessao + "ms quedasRapidas="
                                + quedasRapidasLive);
                // Escada de modelos esgotada: cai já para a conversa por
                // texto + voz do PC, sem ficar preso em "conectando".
                if (diagnostico.liveEsgotada()) {
                    cairParaReserva("A conversa em tempo real não conectou: "
                            + diagnostico.mensagemUsuario
                            + ". Estou no modo conversa por voz, com a mesma voz do PC. "
                            + "Toque em Tentar conectar de novo quando quiser.");
                    return;
                }
                // Rodízio: chave recusada, no limite ou sem o modelo → gira e reconecta.
                RodizioChaves.MotivoTroca motivoTroca = DiagnosticoConexao.motivoTroca(diagnostico);
                if (motivoTroca != RodizioChaves.MotivoTroca.NENHUM
                        && rotacoesLive < Math.max(0, lerChaves().size() - 1)
                        && avancarChave(motivoTroca)) {
                    rotacoesLive++;
                    String novaChave = lerChave();
                    RegistroErros.evento(MainActivity.this, "rodizio",
                            "Live reconectando com a " + RodizioChaves.rotulo(
                                    indiceChaveAtual(lerChaves().size()), lerChaves().size()));
                    if (novaChave != null && sessaoLive != null) {
                        sessaoLive.conectar(novaChave, vozEscolhida);
                        mostrarStatus("Reconectando com a próxima chave do rodízio...");
                        return;
                    }
                }
                if (diagnostico.tipo == DiagnosticoConexao.Tipo.COTA) {
                    // 429: limite por minuto da chave gratuita. Sem martelar:
                    // conversa por voz agora e uma nova tentativa da Live
                    // depois da espera crescente (30 s, 60 s, 120 s).
                    esperasCotaLive++;
                    if (esperasCotaLive <= LiveProtocolo.MAX_ESPERAS_COTA) {
                        long espera = LiveProtocolo.esperaCotaMs(esperasCotaLive);
                        cairParaReserva("Limite por minuto da chave gratuita atingido. "
                                + "Estou na conversa por voz e tento a inteligência completa "
                                + "de novo em " + (espera / 1000) + " segundos. "
                                + "Se você colar as 3 chaves do Assistência UNI, o rodízio "
                                + "resolve na hora.");
                        agendarRetryCota(espera);
                    } else {
                        cairParaReserva("Limite por minuto da chave gratuita atingido várias "
                                + "vezes. Fico na conversa por voz; toque em Tentar conectar "
                                + "de novo daqui a pouco, ou cole as 3 chaves do Assistência UNI "
                                + "para o rodízio resolver.");
                    }
                    return;
                }
                if (diagnostico.deveTrocarChave()) {
                    cairParaReserva("A inteligência completa parou porque "
                            + diagnostico.mensagemUsuario
                            + ". Confira a chave na seção Voz do Mix; usando o modo reserva enquanto isso.");
                    return;
                }
                desconexoesLive++;
                mostrarStatus("A inteligência completa falhou na etapa Live: "
                        + diagnostico.mensagemUsuario + ". Tentando de novo...");
                if (quedasRapidasLive >= 3) {
                    cairParaReserva("A inteligência completa abriu e caiu rápido demais "
                            + "várias vezes porque " + diagnostico.mensagemUsuario
                            + ". Estou no modo conversa por voz; toque em Tentar conectar "
                            + "de novo quando quiser.");
                }
            });
        }

        @Override public void aoTranscricaoEntrada(String texto) {
            runOnUiThread(() -> {
                if (turnoUsuarioFechado) {
                    turnoUsuarioLive.setLength(0);
                    turnoUsuarioFechado = false;
                    textoMixLive.setLength(0);
                    configAplicadaNoTurno = false;
                }
                turnoUsuarioLive.append(texto);
                // 2.1.5: transcrição em outro idioma é ruído — não vai
                // para a tela nem decide pausa/configuração.
                if (sessaoLive != null && sessaoLive.ultimoTurnoTranscricaoDuvidosa()) {
                    mostrarParcial("(não peguei bem as palavras...)");
                    return;
                }
                mostrarParcial(turnoUsuarioLive.toString());
                detectarPausaLive();
            });
        }

        @Override public void aoTranscricaoSaida(String texto) {
            runOnUiThread(() -> {
                turnoModeloAbertoLive = true;
                if (pendenteApontamento != null && !apontamentoEsperaTurnoSeguinte && falandoLive) {
                    despacharApontamento("fala da explicação em andamento");
                }
                textoMixLive.append(texto);
                if (textoMix != null) {
                    String t = textoMixLive.toString().trim();
                    textoMix.setText(t.isEmpty() ? "" : "Mix: \"" + t + "\"");
                }
            });
        }

        @Override public void aoFimDeTurno() {
            runOnUiThread(() -> {
                // 2.2.2: o turno em que os pontos chegaram acabou; o
                // próximo é o da explicação.
                turnoModeloAbertoLive = false;
                apontamentoEsperaTurnoSeguinte = false;
                turnoUsuarioFechado = true;
                String fala = turnoUsuarioLive.toString().trim();
                boolean duvidoso = sessaoLive != null && sessaoLive.ultimoTurnoTranscricaoDuvidosa();
                if (!fala.isEmpty() && duvidoso) {
                    ultimaFala.setText("Você: (fala não transcrita direito)");
                    RegistroErros.evento(MainActivity.this, "live",
                            "decisão: transcrição em outro idioma ignorada como ruído [caminho=live]");
                } else if (!fala.isEmpty()) {
                    ultimaFala.setText("Você: \"" + fala + "\"");
                    RegistroErros.evento(MainActivity.this, "live",
                            "decisão: conversa respondida pelo modelo para " + Privacidade.resumo(fala)
                                    + " [caminho=live]");
                    // 2.1.5: respostas pendentes de "sim" por voz (olhar a
                    // tela, permissão da bolinha, escolha de cópia).
                    tratarRespostasPendentesLive(fala);
                    // 2.1.5: rede de segurança da configuração por voz —
                    // se o modelo só conversou e não chamou a função, o
                    // aplicativo aplica o pedido reconhecido.
                    redeSegurancaVozLive(fala);
                }
                esconderParcial();
                janelaLiveAte = System.currentTimeMillis() + Conversa.JANELA_CONVERSA_MS;
                atualizarEstadoUI();
            });
        }

        @Override public void aoInterromper() {
            RegistroErros.evento(MainActivity.this, "live",
                    "interrupção (barge-in): ele falou por cima e o Mix parou para ouvir");
            runOnUiThread(() -> {
                turnoModeloAbertoLive = false;
                apontamentoEsperaTurnoSeguinte = false;
                mostrarStatus("Pode falar, Rosielson. Tô ouvindo.");
                atualizarEstadoUI();
            });
        }

        @Override public void aoChamadaFerramenta(List<LiveProtocolo.Chamada> chamadas) {
            new Thread(() -> {
                for (LiveProtocolo.Chamada chamada : chamadas) tratarChamadaLive(chamada);
            }, "ferramentas-live").start();
        }

        @Override public void aoNivelMic(double nivel) {
            // A esfera reage à voz dele mesmo enquanto o Mix fala (barge-in).
            if (orb != null) orb.definirNivelMic(nivel);
            EstadoBolha.definirNivelMic(nivel);
            atualizarMedidorMic(nivel);
        }

        @Override public void aoNivelSaida(double nivel) {
            if (orb != null) orb.definirNivelMic(nivel);
            // Boca do personagem: amplitude real do áudio da Live (2.1.8).
            EstadoBolha.definirAmplitudeFala(nivel);
        }

        @Override public void aoEstadoFala(boolean falando) {
            runOnUiThread(() -> {
                falandoLive = falando;
                if (falando && pendenteApontamento != null && !apontamentoEsperaTurnoSeguinte) {
                    // A explicação começou a ser falada (a voz já está
                    // saindo: o colchão de áudio encheu): o personagem
                    // anda até os pontos na ordem das frases (2.1.8).
                    despacharApontamento("início da fala");
                }
                if (!falando) {
                    EstadoBolha.definirAmplitudeFala(0);
                    janelaLiveAte = System.currentTimeMillis() + Conversa.JANELA_CONVERSA_MS;
                }
                atualizarEstadoUI();
            });
        }

        @Override public void aoHandleRetomada(String handle) {
            getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                    .edit().putString("live_handle", handle).apply();
        }

        @Override public void aoEvento(String descricao) {
            RegistroErros.evento(MainActivity.this, "live", descricao);
        }
    };

    /** Contexto atual para a política de confirmação/permissões das ferramentas. */
    private FerramentasLive.Contexto contextoLive() {
        FerramentasLive.Contexto ctx = new FerramentasLive.Contexto();
        ctx.temVideo = videoAtual != null && videoAtual.exists();
        ctx.chamouNome = chamouNomeLive();
        ctx.janelaAberta = janelaLiveAberta();
        ctx.exigirNome = conversa.exigirNome();
        ctx.temChaveGoogle = lerChave() != null;
        ctx.temTokenGithub = lerTokenGithub() != null;
        ctx.permitirProgramar = permitirProgramar();
        ctx.permitirGithub = permitirGithub();
        ctx.permitirTela = permitirTela();
        ctx.permitirArquivos = permitirArquivos();
        ctx.permitirRotina = permitirRotina();
        return ctx;
    }

    /** Executa (ou segura) uma chamada de função do modelo, com o portão de confirmação. */
    /** Último comando explícito de pausa/parar de ouvir (autoriza a ferramenta na Live). */
    private long ultimoComandoPausaExplicitoMs = 0;
    private long ultimoComandoPararExplicitoMs = 0;

    /** Pausa/retomada na Live: SÓ comando explícito (2.2.1), nunca intenção. */
    private void detectarPausaLive() {
        // Transcrição em outro idioma não decide pausa.
        if (sessaoLive != null && sessaoLive.ultimoTurnoTranscricaoDuvidosa()) return;
        String turno = turnoUsuarioLive.toString();
        String f = ComandoVoz.normalizar(turno);
        String[] tokens = f.split(" ");
        boolean chamou = Conversa.contemNome(tokens);
        long agora = System.currentTimeMillis();
        if (Conversa.querPararDeOuvirExplicito(f, tokens, chamou)) {
            ultimoComandoPararExplicitoMs = agora;
        }
        if (!pausaConversaLive) {
            if (Conversa.querPausarExplicito(f, tokens, chamou, janelaLiveAberta())) {
                ultimoComandoPausaExplicitoMs = agora;
                pausaConversaLive = true;
                RegistroErros.evento(this, "pausa", "motivo=comando de voz com o nome (gatilho=\""
                        + Conversa.gatilhoPausa(f, tokens) + "\")");
                mostrarStatus("Pausado. Diga \"Mix, voltei\" para retomar.");
                if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                        "[aviso interno] O Rosielson mandou você ficar quieto com um comando explícito. "
                                + "Diga só \"Beleza, fico quieto aqui\" e depois fique em silêncio absoluto: "
                                + "não responda nada do que ouvir até ele dizer que voltou.");
                atualizarEstadoUI();
            }
        } else if (Conversa.querRetomarConversa(f, tokens, chamou)) {
            pausaConversaLive = false;
            RegistroErros.evento(this, "live", "retomada da conversa por intenção");
            mostrarStatus("Conversa retomada. Pode falar, Rosielson.");
            if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                    "[aviso interno] O Rosielson voltou. Diga \"Voltei, pode falar\" e continue a conversa de onde parou.");
            atualizarEstadoUI();
        }
    }

    private void tratarChamadaLive(LiveProtocolo.Chamada chamada) {
        FerramentasLive.Roteado r = FerramentasLive.rotear(chamada.nome, chamada.args);
        // Eco da própria voz não executa nada (a auto-conversa morre aqui).
        if (sessaoLive != null && sessaoLive.ultimoTurnoFoiEco()
                && r.tipo != FerramentasLive.Tipo.RETOMAR_CONVERSA) {
            RegistroErros.evento(this, "live", "função ignorada: turno era eco da própria voz (" + chamada.nome + ")");
            responderLive(chamada, "IGNORE: isso foi eco da sua própria voz voltando pelo microfone, "
                    + "não foi o Rosielson falando. Não responda nada e continue ouvindo.");
            return;
        }
        // Pausado (falando com outra pessoa): só a retomada passa.
        if (pausaConversaLive && r.tipo != FerramentasLive.Tipo.RETOMAR_CONVERSA) {
            responderLive(chamada, "IGNORE: a conversa está pausada porque o Rosielson está falando "
                    + "com outra pessoa. Fique em silêncio absoluto até ele dizer que voltou.");
            return;
        }
        RegistroErros.evento(this, "live", "função chamada: " + chamada.nome
                + " (confirmado=" + r.confirmado + ") [caminho=live]");
        FerramentasLive.Decisao decisao = FerramentasLive.decidir(r, pendenteLive, contextoLive());

        if (decisao != FerramentasLive.Decisao.EXECUTAR) {
            if (decisao == FerramentasLive.Decisao.PEDIR_CONFIRMACAO) {
                pendenteLive = FerramentasLive.pendenteDe(r);
                runOnUiThread(() -> mostrarDialogoConfirmacaoLive(r));
            }
            responderLive(chamada, FerramentasLive.respostaParaModelo(decisao, r));
            return;
        }

        switch (r.tipo) {
            case EDICAO:
                if (ocupado) {
                    responderLive(chamada, "OCUPADO: já estou editando um vídeo agora. "
                            + "Avise que termina esta edição primeiro e ele pode pedir de novo.");
                    return;
                }
                pendenteLive = null;
                runOnUiThread(this::fecharDialogoConfirmacao);
                responderLive(chamada, FerramentasLive.respostaComecou(r));
                runOnUiThread(() -> executarComando(r.comando));
                break;
            case EXTERNA:
                pendenteLive = null;
                runOnUiThread(this::fecharDialogoConfirmacao);
                responderLive(chamada, FerramentasLive.respostaComecou(r));
                runOnUiThread(() -> executarExterna(r, texto -> {
                    if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                            "[aviso interno] " + texto + " Conte ao Rosielson em uma frase curta.");
                }));
                break;
            case ROTINA:
                executarRotinaLive(chamada, r);
                break;
            case CONSULTA:
                executarConsultaLive(chamada, r);
                break;
            case RAPIDA:
                executarRapidaLive(chamada, r);
                break;
            case INFO:
                responderLive(chamada, textoInfoVideo());
                break;
            case CANCELAR:
                pendenteLive = null;
                runOnUiThread(this::fecharDialogoConfirmacao);
                responderLive(chamada, "Pedido cancelado. Confirme o cancelamento em uma frase curta.");
                break;
            case PAUSAR: {
                // 2.2.1: parar de ouvir só com o comando explícito
                // recente; chamada do modelo por inferência é ignorada.
                String turnoParar = turnoUsuarioLive.toString();
                String fp = ComandoVoz.normalizar(turnoParar);
                boolean explicitoParar = Conversa.querPararDeOuvirExplicito(
                        fp, fp.split(" "), Conversa.contemNome(fp.split(" ")))
                        || Conversa.comandoExplicitoRecente(
                                System.currentTimeMillis(), ultimoComandoPararExplicitoMs);
                if (!explicitoParar) {
                    RegistroErros.evento(this, "pausa",
                            "parar_de_ouvir RECUSADO: sem comando explícito recente "
                                    + Privacidade.resumo(turnoParar));
                    responderLive(chamada, "NÃO parei de ouvir: não houve comando explícito. NÃO "
                            + "diga que vai parar de ouvir. Continue a conversa normalmente.");
                    break;
                }
                RegistroErros.evento(this, "pausa", "motivo=parar de ouvir por comando explícito");
                responderLive(chamada, "Ele pediu para parar de ouvir. Despeça-se em uma frase curta.");
                handler.postDelayed(() -> { if (liveAtivo) pausarLive(); }, 3500);
                break;
            }
            case PAUSAR_CONVERSA: {
                // 2.2.1: a ferramenta só vale com comando explícito
                // ("pausa"/"fica quieto") no turno atual ou recente.
                // Intenção, terceiros, espera e ambiente são ignorados.
                String turno = turnoUsuarioLive.toString();
                String f = ComandoVoz.normalizar(turno);
                String[] tokens = f.split(" ");
                boolean duvidoso = sessaoLive != null && sessaoLive.ultimoTurnoTranscricaoDuvidosa();
                boolean explicito = !duvidoso && (Conversa.querPausarExplicito(
                        f, tokens, Conversa.contemNome(tokens), janelaLiveAberta())
                        || Conversa.comandoExplicitoRecente(
                                System.currentTimeMillis(), ultimoComandoPausaExplicitoMs));
                if (!explicito) {
                    RegistroErros.evento(this, "pausa",
                            "pausar_conversa RECUSADA: sem comando explícito com o nome "
                                    + Privacidade.resumo(turno));
                    // 2.2.2: o modelo não pode anunciar "vou ficar quieto"
                    // quando a pausa foi recusada (soava como pausa e ele
                    // continuava ouvindo).
                    responderLive(chamada, "A pausa NÃO aconteceu: só pauso com o nome e uma "
                            + "ordem clara (\"Mix, pausa\" ou \"Mix, fica quieto\"). NÃO diga que "
                            + "vai ficar quieto nem que vai pausar. Continue a conversa e responda "
                            + "o Rosielson normalmente.");
                    break;
                }
                RegistroErros.evento(this, "pausa", "motivo=ferramenta pausar_conversa com comando "
                        + "explícito (gatilho=\"" + Conversa.gatilhoPausa(f, tokens) + "\")");
                ultimoComandoPausaExplicitoMs = System.currentTimeMillis();
                pausaConversaLive = true;
                runOnUiThread(() -> {
                    mostrarStatus("Pausado. Diga \"Mix, voltei\" para retomar.");
                    atualizarEstadoUI();
                });
                responderLive(chamada, "Diga só \"Beleza, fico quieto aqui\" e depois fique em silêncio "
                        + "absoluto: não responda nada do que ouvir até ele dizer que voltou.");
                break;
            }
            case RETOMAR_CONVERSA:
                pausaConversaLive = false;
                runOnUiThread(() -> {
                    mostrarStatus("Conversa retomada. Pode falar, Rosielson.");
                    atualizarEstadoUI();
                });
                responderLive(chamada, "Ele voltou. Diga \"Voltei, pode falar\" e continue a conversa de onde parou.");
                break;
            default:
                responderLive(chamada, FerramentasLive.respostaParaModelo(
                        FerramentasLive.Decisao.DESCONHECIDA, r));
                break;
        }
    }

    /** Ações que enviam algo para fora (só depois do "sim" dele). */
    private void executarExterna(FerramentasLive.Roteado r, RetornoTexto retorno) {
        switch (r.funcao) {
            case "enviar_para_muse":
                enviarParaMuse(r.texto);
                retorno.pronto("Pedido enviado para a Muse: \"" + resumir(r.texto, 120)
                        + "\". O texto foi copiado e o aplicativo da Muse abriu para ele conferir e enviar.");
                break;
            case "compartilhar_texto":
                compartilharTexto(r.texto);
                retorno.pronto("Compartilhamento do texto aberto na tela para ele escolher o aplicativo.");
                break;
            case "atualizar_app":
                baixarEInstalarAtualizacao(retorno);
                break;
            default:
                retorno.pronto("Essa ação não existe neste aplicativo.");
                break;
        }
    }

    /** Rotina imediata: abrir apps, lembretes, timer, lanterna, volume. */
    private void executarRotinaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        switch (r.funcao) {
            case "abrir_aplicativo":
                runOnUiThread(() -> responderLive(chamada, abrirAplicativo(r.aplicativo)));
                break;
            case "chamar_muse":
                runOnUiThread(() -> responderLive(chamada, chamarMuse()));
                break;
            case "criar_lembrete":
                responderLive(chamada, criarLembrete(r.texto, r.quando));
                break;
            case "cancelar_lembrete":
                cancelarLembrete(r.texto, texto -> responderLive(chamada, texto));
                break;
            case "definir_timer": {
                int minutos = (int) Math.round(r.numero);
                responderLive(chamada, definirTimer(minutos));
                break;
            }
            case "definir_alarme":
                responderLive(chamada, definirAlarme(r.hora, r.minuto));
                break;
            case "lanterna":
                runOnUiThread(() -> responderLive(chamada, lanterna(r.numero > 0)));
                break;
            case "volume":
                runOnUiThread(() -> responderLive(chamada, volume(r.texto)));
                break;
            case "ajustar_configuracao": {
                configAplicadaNoTurno = true;
                ConfiguracaoVoz.Resultado c = configuracaoDeLive(r.texto, r.aplicativo);
                // 2.2.3: aplicar configuração mexe na tela (animação do
                // pulo, botões) e esta thread ("ferramentas-live") não
                // tem Looper — o ValueAnimator quebrava aqui, o app
                // fechava e o flutuante nunca aparecia (teste 14/12).
                // Tudo na thread da tela, como os outros casos.
                runOnUiThread(() -> {
                    String confirmacao = aplicarConfiguracao(c);
                    RegistroErros.evento(this, "config-voz", "live: " + c.tipo + " -> " + c.valor);
                    if (c.tipo == ConfiguracaoVoz.Tipo.BOLINHA && "ligar".equals(c.valor)
                            && ServicoBolha.permissaoConcedida(this)) {
                        // 2.1.7: a bolinha ainda está sendo colocada na tela;
                        // a confirmação final vem do aplicativo quando ela
                        // aparecer de verdade. O modelo não confirma antes.
                        responderLive(chamada, "O aplicativo está colocando a bolinha na tela "
                                + "agora e confirma falando assim que ela aparecer de verdade. "
                                + "Diga só \"um instante\" e não confirme o modo flutuante ainda.");
                    } else {
                        responderLive(chamada, confirmacao + " Confirme ao Rosielson em uma frase curta.");
                    }
                });
                break;
            }
            case "permitir_tudo":
                responderLive(chamada, "Vou conduzir as permissões uma a uma: microfone, "
                        + "notificações, bolinha e leitura de tela, pulando o que já está "
                        + "liberado. Avise em uma frase que cada permissão pede um toque dele "
                        + "no diálogo do Android.");
                runOnUiThread(this::iniciarFluxoPermitirTudo);
                break;
            default:
                responderLive(chamada, FerramentasLive.respostaParaModelo(
                        FerramentasLive.Decisao.DESCONHECIDA, r));
                break;
        }
    }

    /** Consultas: GitHub, busca, clima/notícias, leitura e atualização. */
    private void executarConsultaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        switch (r.funcao) {
            case "ler_resposta_muse":
                lerRespostaMuse(texto -> responderLive(chamada, texto));
                break;
            case "github_mudancas":
                githubMudancas(r.repositorio, texto -> responderLive(chamada, texto));
                break;
            case "github_atualizacoes":
                githubAtualizacoes(texto -> responderLive(chamada, texto));
                break;
            case "buscar_web":
                buscarWeb(r.texto, texto -> responderLive(chamada, texto));
                break;
            case "clima_e_noticias":
                climaNoticias("noticias".equals(r.texto), texto -> responderLive(chamada, texto));
                break;
            case "listar_lembretes":
                responderLive(chamada, listarLembretes());
                break;
            case "ler_arquivo":
                responderLive(chamada, "Seletor de arquivos aberto na tela. Diga para ele escolher "
                        + "o arquivo; quando ele escolher, eu leio e conto o resumo.");
                runOnUiThread(this::escolherArquivoParaLer);
                break;
            case "acompanhar_tela": {
                acompanharTelaLive(chamada, r);
                break;
            }
            case "ler_tela": {
                lerTelaLive(chamada, r);
                break;
            }
            case "copiar_texto_tela": {
                copiarTextoTelaLive(chamada, r);
                break;
            }
            case "verificar_atualizacao":
                verificarAtualizacao(texto -> responderLive(chamada, texto));
                break;
            case "que_horas_sao":
                responderLive(chamada, "Agora são " + horaAgoraFalada() + ". Hoje é "
                        + dataHojeFalada() + ". Responda em uma frase curta.");
                break;
            default:
                responderLive(chamada, FerramentasLive.respostaParaModelo(
                        FerramentasLive.Decisao.DESCONHECIDA, r));
                break;
        }
    }

    private void responderLive(LiveProtocolo.Chamada chamada, String resultado) {
        if (sessaoLive != null) sessaoLive.responderFerramenta(chamada.id, chamada.nome, resultado);
    }

    private void executarRapidaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        switch (r.comando.acao) {
            case ESCOLHER_VIDEO:
                runOnUiThread(this::escolherVideo);
                responderLive(chamada, "Seletor de vídeo aberto na tela. Diga para ele escolher o vídeo.");
                break;
            case ASSISTIR:
                if (videoAtual == null && ultimoResultado == null) {
                    responderLive(chamada, "SEM_VIDEO: ele ainda não escolheu um vídeo. "
                            + "Ofereça abrir o seletor com escolher_video.");
                } else {
                    runOnUiThread(this::assistirResultado);
                    responderLive(chamada, "Tocando o vídeo na tela agora.");
                }
                break;
            case COMPARTILHAR:
                if (uriResultado == null) {
                    responderLive(chamada, "SEM_RESULTADO: ainda não há vídeo pronto para compartilhar. "
                            + "Diga para ele gerar uma edição primeiro.");
                } else {
                    runOnUiThread(this::compartilhar);
                    responderLive(chamada, "Compartilhamento aberto na tela para ele escolher o aplicativo.");
                }
                break;
            default:
                responderLive(chamada, FerramentasLive.respostaParaModelo(
                        FerramentasLive.Decisao.DESCONHECIDA, r));
                break;
        }
    }

    private String textoInfoVideo() {
        if (videoAtual == null || !videoAtual.exists()) {
            return "Nenhum vídeo escolhido ainda. Ofereça abrir o seletor com escolher_video.";
        }
        Editor.Info info = editor.info(videoAtual);
        return "Vídeo escolhido: duração de " + Tempos.formatar(info.duracao) + ", "
                + info.largura + " por " + info.altura + ", "
                + String.format(Locale.US, "%.1f", videoAtual.length() / 1048576.0) + " MB. "
                + (ultimoResultado != null ? "Já há um resultado pronto para assistir ou compartilhar."
                        : "Ainda não há resultado gerado.");
    }

    // ---------- Mix completo: programar, GitHub, rotina, leitura, atualização ----------

    private static String resumir(String texto, int max) {
        if (texto == null) return "";
        String t = texto.trim();
        return t.length() <= max ? t : t.substring(0, max) + "...";
    }

    /** Fala um texto longo em pedaços (frases), sem estourar a voz. */
    private void falarLongo(String texto) {
        if (texto == null || texto.trim().isEmpty()) return;
        String limpo = texto.replaceAll("\\s+", " ").trim();
        java.util.List<String> pedacos = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        for (String frase : limpo.split("(?<=[.!?]) ")) {
            if (atual.length() + frase.length() > 420 && atual.length() > 0) {
                pedacos.add(atual.toString());
                atual = new StringBuilder();
            }
            if (atual.length() > 0) atual.append(' ');
            atual.append(frase);
        }
        if (atual.length() > 0) pedacos.add(atual.toString());
        // 2.1.4: a fila única fala os pedaços em sequência, sem relógio fixo.
        for (String pedaco : pedacos) falar(pedaco);
        if (pedacos.isEmpty()) falar(limpo);
    }

    private String abrirAplicativo(String aplicativo) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        String nome = aplicativo == null ? "" : aplicativo;
        RegistroErros.evento(this, "rotina", "abrir aplicativo: " + nome);
        try {
            switch (nome) {
                case "camera":
                    startActivity(new Intent(MediaStore.ACTION_IMAGE_CAPTURE));
                    return "Câmera aberta.";
                case "galeria": {
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
                    startActivity(i);
                    return "Galeria aberta.";
                }
                case "navegador":
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")));
                    return "Navegador aberto.";
                case "muse":
                    return chamarMuse();
                default: {
                    String pacote;
                    String rotulo;
                    switch (nome) {
                        case "instagram": pacote = "com.instagram.android"; rotulo = "Instagram"; break;
                        case "whatsapp": pacote = "com.whatsapp"; rotulo = "WhatsApp"; break;
                        case "capcut": pacote = "com.lemon.lvoverseas"; rotulo = "CapCut"; break;
                        case "youtube": pacote = "com.google.android.youtube"; rotulo = "YouTube"; break;
                        case "github": pacote = "com.github.android"; rotulo = "GitHub"; break;
                        default: return "Não conheço esse aplicativo, Rosielson. Sei abrir Instagram, "
                                + "WhatsApp, CapCut, YouTube, câmera, galeria, navegador e GitHub.";
                    }
                    Intent i = getPackageManager().getLaunchIntentForPackage(pacote);
                    if (i == null) {
                        if ("github".equals(nome)) {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com")));
                            return "Abri o GitHub no navegador.";
                        }
                        return "Não achei o " + rotulo + " instalado neste celular, Rosielson.";
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    return rotulo + " aberto.";
                }
            }
        } catch (Exception e) {
            RegistroErros.registrar(this, "abrir aplicativo", e);
            return "Não consegui abrir esse aplicativo agora, Rosielson.";
        }
    }

    private String chamarMuse() {
        RegistroErros.evento(this, "programar", "chamar a Muse");
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://agent.meta.ai"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return "Muse aberta. É só falar ou digitar o que você quer programar.";
        } catch (Exception e) {
            RegistroErros.registrar(this, "chamar a Muse", e);
            return "Não consegui abrir a Muse agora, Rosielson. Abre o aplicativo da Muse aí.";
        }
    }

    private void ditarPedidoMuse() {
        if (liveAtivo || conversa.ativa()) {
            falar("No modo conversa, fala direto, Rosielson: manda pra Muse, e o pedido.");
            mostrarStatus("No modo conversa, fale: \"manda pra Muse\" e o pedido.");
            return;
        }
        ditandoParaMuse = true;
        mostrarStatus("Ditanto o pedido pra Muse: pode falar.");
        pedirPorVoz();
    }

    private void confirmarEnviarMuse() {
        String texto = campoPedidoMuse != null ? campoPedidoMuse.getText().toString().trim() : "";
        if (texto.isEmpty()) {
            Toast.makeText(this, "Escreva ou dite o pedido pra Muse primeiro.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!permitirProgramar()) {
            falar(avisoPermissaoDesligada("programar com a Muse"));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Enviar pra Muse?")
                .setMessage("\"" + resumir(texto, 300) + "\"\n\nO texto vai copiado e a Muse abre "
                        + "para você conferir e tocar em enviar.")
                .setPositiveButton("Enviar", (d, w) -> {
                    enviarParaMuse(texto);
                    falar("Pedido pronto na Muse, Rosielson. Confere e toca em enviar.");
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /**
     * Envia o pedido para a Muse pelo caminho real e seguro: copia o texto e
     * abre o compartilhamento (a Muse aparece na lista) — ele confere e toca
     * em enviar. Sem acessibilidade automática (frágil e insegura).
     */
    private void enviarParaMuse(String texto) {
        String pedido = texto == null ? "" : texto.trim();
        if (pedido.isEmpty()) return;
        RegistroErros.evento(this, "programar", "enviar pedido para a Muse (" + pedido.length() + " caracteres)");
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("pedido para a Muse", pedido));
        } catch (Exception ignored) {}
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, pedido);
            startActivity(Intent.createChooser(i, "Enviar para a Muse"));
            mostrarStatus("Pedido copiado e compartilhamento aberto. Escolha a Muse, confira e envie.");
        } catch (Exception e) {
            RegistroErros.registrar(this, "enviar para a Muse", e);
            chamarMuse();
            mostrarStatus("Pedido copiado. Cole na conversa da Muse e toque em enviar.");
        }
    }

    private void compartilharTexto(String texto) {
        String t = texto == null ? "" : texto.trim();
        if (t.isEmpty()) return;
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, t);
            startActivity(Intent.createChooser(i, "Compartilhar texto"));
        } catch (Exception e) {
            RegistroErros.registrar(this, "compartilhar texto", e);
            mostrarStatus("Não consegui abrir o compartilhamento agora.");
        }
    }

    /** Lê a resposta da Muse (compartilhada para o Mix ou copiada) e resume em voz. */
    private void lerRespostaMuse() {
        lerRespostaMuse(texto -> { mostrarStatus(texto); falar(texto); });
    }

    private void lerRespostaMuse(RetornoTexto retorno) {
        String texto = textoCompartilhadoMuse;
        if (texto == null || texto.trim().isEmpty()) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                    if (clip != null) texto = clip.toString().trim();
                }
            } catch (Exception ignored) {}
        }
        if (texto == null || texto.trim().isEmpty()) {
            retorno.pronto("Ainda não recebi a resposta da Muse, Rosielson. Na conversa da Muse, "
                    + "compartilhe a resposta para o Mix, ou copie o texto e pede de novo.");
            return;
        }
        final String resposta = texto.trim();
        RegistroErros.evento(this, "programar", "lendo resposta da Muse (" + resposta.length() + " caracteres)");
        if (lerChave() != null && temInternet() && resposta.length() > 500) {
            new Thread(() -> {
                try {
                    String resumo = executarComRodizio(c -> GeminiConsulta.resumirTexto(c, resposta,
                            "Resuma esta resposta da Muse para o Rosielson ouvir: o que foi feito, "
                                    + "o que ele precisa fazer agora e qualquer pergunta pendente. "
                                    + "No máximo 3 frases faladas, em português do Brasil."));
                    runOnUiThread(() -> {
                        mostrarDialogoTexto("Resposta da Muse", resposta);
                        retorno.pronto(resumo);
                    });
                } catch (Exception e) {
                    RegistroErros.registrar(this, "resumir resposta da Muse", e);
                    runOnUiThread(() -> {
                        mostrarDialogoTexto("Resposta da Muse", resposta);
                        retorno.pronto("A resposta da Muse chegou. Vou ler o começo: "
                                + resumir(resposta, 400));
                    });
                }
            }, "ler-resposta-muse").start();
        } else {
            mostrarDialogoTexto("Resposta da Muse", resposta);
            retorno.pronto("A resposta da Muse diz: " + resumir(resposta, 600));
        }
    }

    private void mostrarDialogoTexto(String titulo, String texto) {
        runOnUiThread(() -> {
            TextView caixa = texto(texto, 14, "#E6F1FF", false);
            caixa.setPadding(dp(16), dp(12), dp(16), dp(12));
            ScrollView rol = new ScrollView(this);
            rol.addView(caixa);
            new AlertDialog.Builder(this)
                    .setTitle(titulo)
                    .setView(rol)
                    .setPositiveButton("Ouvir tudo", (d, w) -> falarLongo(texto))
                    .setNeutralButton("Copiar", (d, w) -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(titulo, texto));
                        Toast.makeText(this, "Texto copiado.", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Fechar", null)
                    .show();
        });
    }

    // ---------- GitHub ----------

    private void githubMudancas(String repositorio, RetornoTexto retorno) {
        if (!permitirGithub()) {
            retorno.pronto(avisoPermissaoDesligada("GitHub"));
            return;
        }
        String token = lerTokenGithub();
        if (token == null) {
            retorno.pronto("Falta o token de leitura do GitHub, Rosielson. Cola ele no painel "
                    + "GitHub aqui da tela que eu te conto as mudanças.");
            return;
        }
        if (!temInternet()) {
            retorno.pronto("Sem rede agora, Rosielson: o Android não encontrou Wi-Fi nem dados móveis. O GitHub volta quando houver rede.");
            return;
        }
        mostrarStatus("Consultando o GitHub...");
        new Thread(() -> {
            try {
                StringBuilder sb = new StringBuilder();
                String[] repos = "todos".equals(repositorio) || repositorio == null || repositorio.isEmpty()
                        ? GitHubCliente.REPOSITORIOS : new String[]{repositorio};
                for (String repo : repos) {
                    List<GitHubCliente.Commit> commits = GitHubCliente.buscarCommits(token, repo, 3);
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(GitHubCliente.resumirCommits(repo, commits));
                }
                String texto = sb.toString().trim();
                RegistroErros.evento(this, "github", "mudanças consultadas (" + repos.length + " repositório(s))");
                runOnUiThread(() -> retorno.pronto(texto.isEmpty()
                        ? "Não achei mudanças recentes nos seus projetos, Rosielson." : texto));
            } catch (Exception e) {
                RegistroErros.registrar(this, "GitHub mudanças", e);
                runOnUiThread(() -> retorno.pronto("Não consegui consultar o GitHub agora, Rosielson: "
                        + e.getMessage()));
            }
        }, "github-mudancas").start();
    }

    private void githubAtualizacoes(RetornoTexto retorno) {
        githubMudancas("todos", textoMudancas -> verificarAtualizacao(textoAtualizacao ->
                retorno.pronto(textoMudancas + " " + textoAtualizacao)));
    }

    // ---------- busca, clima e notícias ----------

    private void buscarDaTela() {
        String consulta = campoBusca != null ? campoBusca.getText().toString().trim() : "";
        if (consulta.isEmpty()) {
            Toast.makeText(this, "Digite o que você quer buscar.", Toast.LENGTH_LONG).show();
            return;
        }
        buscarWeb(consulta, texto -> { mostrarStatus(texto); falar(texto); });
    }

    private void buscarWeb(String consulta, RetornoTexto retorno) {
        if (!permitirRotina()) {
            retorno.pronto(avisoPermissaoDesligada("rotina"));
            return;
        }
        if (consulta == null || consulta.trim().isEmpty()) {
            retorno.pronto("Me diz o que você quer buscar, Rosielson.");
            return;
        }
        if (lerChave() == null || !temInternet()) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://www.google.com/search?q=" + Uri.encode(consulta.trim()))));
                retorno.pronto("Abri a busca no navegador, Rosielson. Com a chave do Google eu leio o resumo pra você.");
            } catch (Exception e) {
                retorno.pronto("Não consegui abrir a busca agora, Rosielson.");
            }
            return;
        }
        mostrarStatus("Buscando...");
        new Thread(() -> {
            try {
                String resposta = executarComRodizio(c -> GeminiConsulta.buscarComGoogle(c, consulta.trim()));
                RegistroErros.evento(this, "busca", "caminho=busca-google para " + Privacidade.resumo(consulta));
                runOnUiThread(() -> retorno.pronto(resposta));
            } catch (Exception e) {
                RegistroErros.registrar(this, "busca web", e);
                runOnUiThread(() -> retorno.pronto("Não consegui buscar agora, Rosielson: " + e.getMessage()));
            }
        }, "busca-web").start();
    }

    private void climaNoticias(boolean noticias, RetornoTexto retorno) {
        if (!permitirRotina()) {
            retorno.pronto(avisoPermissaoDesligada("rotina"));
            return;
        }
        if (lerChave() == null || !temInternet()) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(noticias
                        ? "https://www.google.com/search?q=principais+not%C3%ADcias+de+hoje+no+Brasil"
                        : "https://www.google.com/search?q=clima+hoje")));
                retorno.pronto(noticias
                        ? "Abri as notícias no navegador, Rosielson."
                        : "Abri o clima no navegador, Rosielson.");
            } catch (Exception e) {
                retorno.pronto("Não consegui abrir agora, Rosielson.");
            }
            return;
        }
        mostrarStatus(noticias ? "Buscando as notícias..." : "Buscando o clima...");
        new Thread(() -> {
            try {
                String resposta = executarComRodizio(c -> GeminiConsulta.climaNoticias(c, noticias));
                runOnUiThread(() -> retorno.pronto(resposta));
            } catch (Exception e) {
                RegistroErros.registrar(this, "clima/noticias", e);
                runOnUiThread(() -> retorno.pronto("Não consegui buscar agora, Rosielson: " + e.getMessage()));
            }
        }, "clima-noticias").start();
    }

    // ---------- lembretes, timer, alarme, lanterna e volume ----------

    private static final class Lembrete {
        long id;
        long quandoMs;
        String texto;
    }

    private List<Lembrete> lerLembretes() {
        List<Lembrete> lista = new ArrayList<>();
        String guardado = getSharedPreferences("jarvisvideo", MODE_PRIVATE).getString("lembretes", "");
        if (guardado == null || guardado.isEmpty()) return lista;
        for (String linha : guardado.split("\n")) {
            String[] partes = linha.split("\\|", 3);
            if (partes.length < 3) continue;
            try {
                Lembrete l = new Lembrete();
                l.id = Long.parseLong(partes[0]);
                l.quandoMs = Long.parseLong(partes[1]);
                l.texto = partes[2].replace("\\n", "\n").replace("\\p", "|");
                lista.add(l);
            } catch (Exception ignored) {}
        }
        return lista;
    }

    private void guardarLembretes(List<Lembrete> lista) {
        StringBuilder sb = new StringBuilder();
        for (Lembrete l : lista) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(l.id).append('|').append(l.quandoMs).append('|')
                    .append(l.texto.replace("|", "\\p").replace("\n", "\\n"));
        }
        getSharedPreferences("jarvisvideo", MODE_PRIVATE).edit()
                .putString("lembretes", sb.toString()).apply();
    }

    private PendingIntent pendenteLembrete(Lembrete l) {
        Intent i = new Intent(this, LembreteReceiver.class);
        i.setAction(LembreteReceiver.ACAO);
        i.putExtra("texto", l.texto);
        i.putExtra("id", l.id);
        return PendingIntent.getBroadcast(this, (int) (l.id % 100000), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private String criarLembrete(String texto, String quandoFrase) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        String oQue = texto == null ? "" : texto.trim();
        if (oQue.isEmpty()) return "Me diz o que você quer que eu lembre, Rosielson.";
        Lembretes.Quando quando = Lembretes.analisar(quandoFrase, Calendar.getInstance());
        if (!quando.ok) {
            return "Não peguei o momento do lembrete, Rosielson. Diga assim: "
                    + "me lembra amanhã às 9 de " + resumir(oQue, 60) + ".";
        }
        Lembrete l = new Lembrete();
        l.id = System.currentTimeMillis();
        l.quandoMs = quando.quandoMs;
        l.texto = oQue;
        List<Lembrete> lista = lerLembretes();
        lista.add(l);
        guardarLembretes(lista);
        pedirPermissaoNotificacoesSePreciso();
        try {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, l.quandoMs, pendenteLembrete(l));
            }
        } catch (Exception e) {
            RegistroErros.registrar(this, "agendar lembrete", e);
        }
        atualizarListaLembretes();
        RegistroErros.evento(this, "lembretes", "criado: " + Privacidade.resumo(oQue) + " para " + quando.descricao);
        return "Lembrete criado, Rosielson: " + oQue + ", " + quando.descricao + ".";
    }

    private void criarLembreteDaTela() {
        String texto = campoLembreteTexto != null ? campoLembreteTexto.getText().toString().trim() : "";
        String quando = campoLembreteQuando != null ? campoLembreteQuando.getText().toString().trim() : "";
        String resultado = criarLembrete(texto, quando);
        mostrarStatus(resultado);
        falar(resultado);
        if (resultado.startsWith("Lembrete criado")) {
            campoLembreteTexto.setText("");
            campoLembreteQuando.setText("");
        }
    }

    private String listarLembretes() {
        List<Lembrete> lista = lerLembretes();
        long agora = System.currentTimeMillis();
        List<Lembrete> futuros = new ArrayList<>();
        for (Lembrete l : lista) if (l.quandoMs > agora) futuros.add(l);
        if (futuros.isEmpty()) return "Você não tem lembretes marcados, Rosielson.";
        SimpleDateFormat formato = new SimpleDateFormat("dd/MM 'às' HH:mm", new Locale("pt", "BR"));
        StringBuilder sb = new StringBuilder(futuros.size() == 1
                ? "Você tem 1 lembrete: " : "Você tem " + futuros.size() + " lembretes: ");
        for (int i = 0; i < futuros.size(); i++) {
            if (i > 0) sb.append("; ");
            sb.append(futuros.get(i).texto).append(", ").append(formato.format(new java.util.Date(futuros.get(i).quandoMs)));
        }
        return sb.append('.').toString();
    }

    private void cancelarLembrete(String trecho, RetornoTexto retorno) {
        List<Lembrete> lista = lerLembretes();
        if (lista.isEmpty()) {
            retorno.pronto("Você não tem lembretes para cancelar, Rosielson.");
            return;
        }
        Lembrete alvo = null;
        String busca = trecho == null ? "" : ComandoVoz.normalizar(trecho);
        if (!busca.isEmpty()) {
            for (Lembrete l : lista) {
                if (ComandoVoz.normalizar(l.texto).contains(busca)) { alvo = l; break; }
            }
        }
        if (alvo == null) alvo = lista.get(lista.size() - 1);
        try {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null) am.cancel(pendenteLembrete(alvo));
        } catch (Exception ignored) {}
        lista.remove(alvo);
        guardarLembretes(lista);
        atualizarListaLembretes();
        retorno.pronto("Lembrete cancelado, Rosielson: " + alvo.texto + ".");
    }

    private void atualizarListaLembretes() {
        if (listaLembretesView == null) return;
        runOnUiThread(() -> listaLembretesView.setText(listarLembretes()));
    }

    private void pedirPermissaoNotificacoesSePreciso() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, COD_NOTIFICACOES);
        }
    }

    /** Lembrete que disparou com o app fechado: fala ao voltar. */
    private void verificarLembreteDisparado() {
        SharedPreferences prefs = getSharedPreferences("jarvisvideo", MODE_PRIVATE);
        String texto = prefs.getString("lembrete_disparado", null);
        if (texto != null && !texto.trim().isEmpty()) {
            prefs.edit().remove("lembrete_disparado").remove("lembrete_disparado_ms").apply();
            mostrarStatus("Lembrete: " + texto);
            falar("Lembrete, Rosielson: " + texto);
            // limpa lembretes vencidos da lista
            List<Lembrete> lista = lerLembretes();
            lista.removeIf(l -> l.quandoMs <= System.currentTimeMillis());
            guardarLembretes(lista);
            atualizarListaLembretes();
        }
    }

    private String definirTimer(int minutos) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        if (minutos <= 0) return "Me diz de quantos minutos é o timer, Rosielson.";
        try {
            Intent i = new Intent(AlarmClock.ACTION_SET_TIMER);
            i.putExtra(AlarmClock.EXTRA_LENGTH, minutos * 60);
            i.putExtra(AlarmClock.EXTRA_MESSAGE, "Mix");
            i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            startActivity(i);
            return "Timer de " + minutos + (minutos == 1 ? " minuto" : " minutos") + " ligado, Rosielson.";
        } catch (Exception e) {
            RegistroErros.registrar(this, "timer", e);
            return "Não consegui ligar o timer agora, Rosielson.";
        }
    }

    private String definirAlarme(int hora, int minuto) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        if (hora < 0 || hora > 23 || minuto < 0 || minuto > 59) {
            return "Me diz a hora do alarme, Rosielson. Por exemplo: alarme pras 7 e meia.";
        }
        try {
            Intent i = new Intent(AlarmClock.ACTION_SET_ALARM);
            i.putExtra(AlarmClock.EXTRA_HOUR, hora);
            i.putExtra(AlarmClock.EXTRA_MINUTES, minuto);
            i.putExtra(AlarmClock.EXTRA_MESSAGE, "Mix");
            i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            startActivity(i);
            return "Alarme definido para " + hora + " horas e " + minuto + " minutos, Rosielson.";
        } catch (Exception e) {
            RegistroErros.registrar(this, "alarme", e);
            return "Não consegui definir o alarme agora, Rosielson.";
        }
    }

    private void definirAlarmeDaTela() {
        int hora = -1, minuto = 0;
        try {
            hora = Integer.parseInt(campoAlarmeHora.getText().toString().trim());
            String m = campoAlarmeMinuto.getText().toString().trim();
            minuto = m.isEmpty() ? 0 : Integer.parseInt(m);
        } catch (Exception ignored) {}
        String resultado = definirAlarme(hora, minuto);
        mostrarStatus(resultado);
        falar(resultado);
    }

    private String lanterna(boolean ligar) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (cm == null) return "Não achei a lanterna neste celular, Rosielson.";
            if (idCameraLanterna == null) {
                for (String id : cm.getCameraIdList()) {
                    Boolean temFlash = cm.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (temFlash != null && temFlash) { idCameraLanterna = id; break; }
                }
            }
            if (idCameraLanterna == null) return "Este celular não tem lanterna, Rosielson.";
            cm.setTorchMode(idCameraLanterna, ligar);
            lanternaLigada = ligar;
            return ligar ? "Lanterna ligada." : "Lanterna desligada.";
        } catch (Exception e) {
            RegistroErros.registrar(this, "lanterna", e);
            return "Não consegui mexer na lanterna agora, Rosielson.";
        }
    }

    private String volume(String acao) {
        if (!permitirRotina()) return avisoPermissaoDesligada("rotina");
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return "Não consegui mexer no volume agora, Rosielson.";
            switch (acao == null ? "" : acao) {
                case "aumentar":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE,
                            AudioManager.FLAG_SHOW_UI);
                    return "Volume aumentado.";
                case "diminuir":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER,
                            AudioManager.FLAG_SHOW_UI);
                    return "Volume diminuído.";
                case "mudo":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE,
                            AudioManager.FLAG_SHOW_UI);
                    return "Som no mudo.";
                case "restaurar":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE,
                            AudioManager.FLAG_SHOW_UI);
                    return "Som de volta.";
                default:
                    return "Me diz: aumenta o volume, diminui o volume ou coloca no mudo.";
            }
        } catch (Exception e) {
            RegistroErros.registrar(this, "volume", e);
            return "Não consegui mexer no volume agora, Rosielson.";
        }
    }

    // ---------- ler arquivos e tela ----------

    private void escolherArquivoParaLer() {
        if (!permitirArquivos()) {
            falar(avisoPermissaoDesligada("ler arquivos"));
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, COD_ESCOLHER_ARQUIVO);
        } catch (Exception e) {
            RegistroErros.registrar(this, "escolher arquivo", e);
            mostrarStatus("Não consegui abrir o seletor de arquivos.");
        }
    }

    private void processarArquivoEscolhido(Uri uri) {
        mostrarStatus("Lendo o arquivo...");
        new Thread(() -> {
            try {
                String mime = getContentResolver().getType(uri);
                String nome = nomeDoArquivo(uri);
                RegistroErros.evento(this, "leitura", "arquivo escolhido: " + nome + " (" + mime + ")");
                if (LeituraArquivo.ehTexto(mime, nome)) {
                    String texto;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        texto = LeituraArquivo.lerTexto(in, 12000);
                    }
                    entregarLeitura("Arquivo " + nome, texto);
                } else if (LeituraArquivo.ehImagem(mime, nome)) {
                    byte[] jpeg = lerImagemComoJpeg(uri);
                    entregarLeituraImagem("Imagem " + nome, jpeg,
                            "Leia esta imagem para o Rosielson: transcreva o texto que houver e "
                                    + "descreva o conteúdo em até 3 frases faladas, em português do Brasil.");
                } else if (LeituraArquivo.ehPdf(mime, nome)) {
                    List<byte[]> paginas = PdfPaginas.renderizarPrimeirasPaginas(this, uri, 3, 1100);
                    if (paginas.isEmpty()) {
                        runOnUiThread(() -> falar("Não consegui ler esse PDF, Rosielson. "
                                + "Ele pode estar protegido ou vazio."));
                        return;
                    }
                    StringBuilder junto = new StringBuilder();
                    for (int i = 0; i < paginas.size(); i++) {
                        final int idx = i;
                        String parte = executarComRodizio(c -> GeminiConsulta.lerImagem(c, paginas.get(idx),
                                "Transcreva o texto desta página de PDF, fiel ao original, sem resumir."));
                        if (junto.length() > 0) junto.append("\n\n");
                        junto.append(parte);
                    }
                    entregarLeitura("PDF " + nome, junto.toString());
                } else {
                    runOnUiThread(() -> {
                        mostrarStatus("Esse tipo de arquivo eu ainda não leio: " + nome);
                        falar("Esse tipo de arquivo eu ainda não leio, Rosielson. "
                                + "Sei ler PDF, texto e imagem.");
                    });
                }
            } catch (Exception e) {
                RegistroErros.registrar(this, "ler arquivo", e);
                runOnUiThread(() -> {
                    mostrarStatus("Não consegui ler esse arquivo: " + e.getMessage());
                    falar("Não consegui ler esse arquivo, Rosielson: " + e.getMessage());
                });
            }
        }, "ler-arquivo").start();
    }

    private String nomeDoArquivo(Uri uri) {
        String nome = "arquivo";
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String n = cursor.getString(0);
                if (n != null && !n.trim().isEmpty()) nome = n.trim();
            }
        } catch (Exception ignored) {}
        return nome;
    }

    private byte[] lerImagemComoJpeg(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(in);
            if (bmp == null) throw new Exception("imagem ilegível");
            int maior = Math.max(bmp.getWidth(), bmp.getHeight());
            if (maior > 1280) {
                float escala = 1280f / maior;
                bmp = android.graphics.Bitmap.createScaledBitmap(bmp,
                        Math.round(bmp.getWidth() * escala), Math.round(bmp.getHeight() * escala), true);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, bos);
            return bos.toByteArray();
        }
    }

    /** Entrega a leitura de texto: resume com o Gemini (ou lê o começo) e fala. */
    private void entregarLeitura(String titulo, String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            runOnUiThread(() -> falar("Esse arquivo parece vazio, Rosielson."));
            return;
        }
        if (lerChave() != null && temInternet() && texto.length() > 500) {
            try {
                String resumo = executarComRodizio(c -> GeminiConsulta.resumirTexto(c, texto,
                        "Resuma este documento para o Rosielson ouvir: assunto, pontos principais e "
                                + "qualquer valor, data ou prazo importante. No máximo 3 frases faladas, "
                                + "em português do Brasil."));
                runOnUiThread(() -> {
                    mostrarDialogoTexto(titulo, texto);
                    mostrarStatus(resumo);
                    falar(resumo);
                    avisarLiveLeitura(titulo, resumo);
                });
                return;
            } catch (Exception e) {
                RegistroErros.registrar(this, "resumir leitura", e);
            }
        }
        runOnUiThread(() -> {
            mostrarDialogoTexto(titulo, texto);
            String comeco = resumir(texto, 600);
            mostrarStatus(comeco);
            falar("Vou ler o começo, Rosielson: " + comeco);
            avisarLiveLeitura(titulo, comeco);
        });
    }

    private void entregarLeituraImagem(String titulo, byte[] jpeg, String instrucao) {
        if (lerChave() == null || !temInternet()) {
            runOnUiThread(() -> falar("Para ler imagem preciso da chave do Google e de internet, "
                    + "Rosielson. Cola a chave no painel Voz do Mix."));
            return;
        }
        try {
            String leitura = executarComRodizio(c -> GeminiConsulta.lerImagem(c, jpeg, instrucao));
            runOnUiThread(() -> {
                mostrarDialogoTexto(titulo, leitura);
                mostrarStatus(leitura);
                falar(leitura);
                avisarLiveLeitura(titulo, leitura);
            });
        } catch (Exception e) {
            RegistroErros.registrar(this, "ler imagem", e);
            runOnUiThread(() -> falar("Não consegui ler a imagem, Rosielson: " + e.getMessage()));
        }
    }

    private void avisarLiveLeitura(String titulo, String resumo) {
        if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
            sessaoLive.enviarTextoSistema("[aviso interno] Leitura pronta (" + titulo + "): \""
                    + resumir(resumo, 500) + "\". Conte ao Rosielson em uma frase curta.");
        }
    }

    // 2.1.4: olhar a tela por voz (ler/traduzir/explicar), inclusive com a
    // bolinha sobre outros aplicativos. Captura só no comando; a imagem
    // vive só na memória; tela sensível só é olhada com o "sim" dele.
    private TelaVoz.Pedido pedidoTelaAtual = TelaVoz.Pedido.LER;
    private boolean olhandoTela = false;
    private byte[] jpegSensivelPendente;
    private boolean aguardandoConfirmacaoTela = false;
    /** Pedido de captura chegou com o app em segundo plano: abre o diálogo ao voltar. */
    private boolean abrirCapturaAoVoltar = false;
    /** A captura veio de segundo plano: após o consentimento, sai da frente dele. */
    private boolean veioDeSegundoPlanoCaptura = false;
    /** Já repetiu a captura com consentimento novo nesta leitura? (uma vez só) */
    private boolean jaTentouNovaPermissaoTela = false;

    // Acompanhamento de tela em tempo real (2.2.0)
    private boolean acompanhamentoAtivo = false;
    private boolean acompanhamentoGuiado = false;
    private boolean destinoAcompanhamento = false;
    private boolean jaPediuDeNovoAcompanhamento = false;
    private boolean sensivelPausadoAtual = false;
    private AcompanhamentoTela.Contexto contextoTelaAtual;
    private long ultimoComentarioTelaMs = 0;
    // 2.2.3: backoff da análise de tela após 429 + identificação do
    // aplicativo pelo pacote em primeiro plano (UsageStats).
    private long proximaAnaliseTelaMs = 0;
    private long esperaCotaTelaMs = AcompanhamentoTela.ESPERA_COTA_INICIAL_MS;
    private boolean avisouCotaTela = false;
    private boolean jaAvisouUsoApps = false;
    private String ultimoPacoteTela = "";

    private void lerTela() {
        pedirTela(TelaVoz.Pedido.LER);
    }

    /** Validações antes de olhar a tela; devolve o motivo falado ou null se ok. */
    private String validarOlharTela() {
        if (!permitirTela()) return avisoPermissaoDesligada("ler a tela");
        if (lerChave() == null) {
            return "Para olhar a tela preciso da chave do Google, Rosielson. "
                    + "Toque em Configurar a voz e a inteligência.";
        }
        if (!temInternet()) return "Para olhar a tela preciso de internet, Rosielson.";
        return null;
    }

    /**
     * Pedido de olhar a tela (caminho local, 2.1.5): pergunta "Posso
     * olhar sua tela?" e só abre o diálogo do Android depois do "sim"
     * dele (por voz ou no botão). Sem sim, nada captura.
     */
    private void pedirTela(TelaVoz.Pedido pedido) {
        String motivo = validarOlharTela();
        if (motivo != null) {
            falar(motivo);
            return;
        }
        pedidoTelaAtual = pedido;
        objetivoCopia = false;
        jaTentouNovaPermissaoTela = false;
        aguardandoSimOlharTela = true;
        olhandoTela = true;
        atualizarBolha();
        mostrarStatus(TelaVoz.PERGUNTA_OLHAR);
        falar(TelaVoz.PERGUNTA_OLHAR);
        if (emPrimeiroPlano) {
            new AlertDialog.Builder(this)
                    .setTitle("Olhar a tela")
                    .setMessage("Posso olhar sua tela? O Android vai pedir um toque em "
                            + "\"Iniciar agora\" — é exigência dele, um toque só.")
                    .setPositiveButton("Pode olhar", (d, w) -> responderSimOlharTela(true))
                    .setNegativeButton("Agora não", (d, w) -> responderSimOlharTela(false))
                    .setOnCancelListener(d -> responderSimOlharTela(false))
                    .show();
        }
    }

    /** Ele respondeu sim/não ao "Posso olhar sua tela?" (voz ou botão). */
    private void responderSimOlharTela(boolean sim) {
        if (!aguardandoSimOlharTela) return;
        aguardandoSimOlharTela = false;
        if (TelaVoz.proximoPasso(true, sim) == TelaVoz.Passo.ABRIR_DIALOGO) {
            abrirDialogoCapturaTela();
        } else {
            encerrarOlharTela();
            falar("Beleza, não olhei.");
            mostrarStatus("Leitura de tela cancelada (sem o sim, nada captura).");
        }
    }

    /**
     * Abre NA HORA o diálogo de captura do Android na frente dele (um
     * toque em "Iniciar agora"). Com token guardado pelo "permitir
     * tudo", captura direto, sem diálogo.
     */
    private void abrirDialogoCapturaTela() {
        if (acompanhamentoAtivo && ServicoCaptura.acompanhamentoAtivo()) {
            // 2.2.0: já compartilhando em tempo real — quadro atual
            // direto da sessão viva, sem diálogo e sem foto nova.
            mostrarStatus("Olhando a tela atual...");
            ServicoCaptura.capturarAgora(ouvinteCaptura());
            return;
        }
        if (ServicoCaptura.temToken()) {
            mostrarStatus("Capturando a tela...");
            handler.postDelayed(() -> {
                if (destruida) return;
                ServicoCaptura.capturarComTokenGuardado(this, ouvinteCaptura());
            }, 1200);
            return;
        }
        if (!emPrimeiroPlano) {
            // 2.1.6: o diálogo do Android não aparece com o app atrás
            // de outro (era um dos erros de captura). Traz o Mix
            // para a frente e abre o diálogo ao voltar; depois do
            // consentimento ele sai da frente de novo.
            abrirCapturaAoVoltar = true;
            veioDeSegundoPlanoCaptura = true;
            RegistroErros.evento(this, "captura",
                    "pedido em segundo plano: trazendo o app para a frente para o diálogo");
            falarOuAvisarLive("Vou abrir o pedido de tela inteira, Rosielson: "
                    + "toque em Tela inteira e depois em Iniciar agora.");
            try {
                Intent frente = new Intent(this, MainActivity.class);
                frente.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(frente);
            } catch (Exception e) {
                RegistroErros.registrar(this, "captura: trazer para a frente", e);
                abrirCapturaAoVoltar = false;
                encerrarOlharTela();
                falar("Não consegui abrir o pedido de tela, Rosielson. Abra o Mix e pede de novo.");
            }
            return;
        }
        pedirPermissaoTela();
    }

    /**
     * Abre o diálogo de captura JÁ na tela inteira (2.1.6): no
     * Android 14+ a configuração de tela padrão faz o diálogo vir
     * preselecionado em "Tela inteira" — nada de escolher aplicativo,
     * o Mix lê a tela em que ele estiver.
     */
    private void pedirPermissaoTela() {
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (mpm == null) throw new Exception("sem serviço de captura");
            boolean primeiraVez = !getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                    .getBoolean("tela_explicada", false);
            String explicacao = primeiraVez
                    ? "Para olhar a tela, o Android vai pedir uma permissão. "
                            + "Eu vejo a tela só enquanto o compartilhamento estiver ligado, até "
                            + "você dizer para de olhar, e nenhuma imagem fica salva no celular. "
                    : "";
            getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                    .edit().putBoolean("tela_explicada", true).apply();
            if (destinoAcompanhamento) {
                mostrarStatus("Toque em Tela inteira e depois em Iniciar agora: é uma vez só, "
                        + "depois eu acompanho para onde você for.");
                falar(explicacao + "Toque em Tela inteira e depois em Iniciar agora. "
                        + "É uma vez só: depois eu acompanho sua tela para onde você for.");
            } else {
                mostrarStatus("Toque em Tela inteira e depois em Iniciar agora. Depois, abra a tela "
                        + "que você quer que eu veja: capturo em 5 segundos e sigo vendo até "
                        + "você dizer \"para de olhar\".");
                falar(explicacao + "Toque em Tela inteira e depois em Iniciar agora. "
                        + "Depois abra a tela que você quer que eu veja: capturo em cinco segundos, "
                        + "e sigo vendo até você dizer para de olhar.");
            }
            Intent pedido;
            if (CapturaLogica.usarConfigTelaInteira(android.os.Build.VERSION.SDK_INT)) {
                pedido = mpm.createScreenCaptureIntent(
                        android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay());
                RegistroErros.evento(this, "captura",
                        "diálogo de captura: tela inteira preselecionada (Android 14+)");
            } else {
                pedido = mpm.createScreenCaptureIntent();
                RegistroErros.evento(this, "captura",
                        "diálogo de captura: padrão (Android anterior ao 14)");
            }
            dialogoTelaAberto = true;
            startActivityForResult(pedido, COD_CAPTURA_TELA);
        } catch (Exception e) {
            RegistroErros.registrar(this, "olhar a tela (permissão)", e);
            encerrarOlharTela();
            falar("Não consegui pedir a permissão de leitura da tela, Rosielson.");
        }
    }

    /**
     * Guarda os pontos até a explicação começar a ser falada (2.2.2).
     * Se o modelo estava no meio de outro turno, espera o próximo; e um
     * prazo de 10 s garante que os pontos nunca se perdem.
     */
    private void prepararApontamentoLive(java.util.List<ApontarTela.Ponto> pontos) {
        pendenteApontamento = pontos;
        apontamentoEsperaTurnoSeguinte = falandoLive || turnoModeloAbertoLive;
        handler.removeCallbacks(apontamentoPorPrazo);
        handler.postDelayed(apontamentoPorPrazo, 10_000);
    }

    private void despacharApontamento(String motivo) {
        handler.removeCallbacks(apontamentoPorPrazo);
        java.util.List<ApontarTela.Ponto> pontos = pendenteApontamento;
        pendenteApontamento = null;
        apontamentoEsperaTurnoSeguinte = false;
        if (pontos == null || pontos.isEmpty()) return;
        RegistroErros.evento(this, "bolha", "apontamento disparado (" + motivo + ", "
                + pontos.size() + " ponto(s))");
        EstadoBolha.apontar(pontos);
    }

    /** Ouvinte padrão da captura (mesmo destino com ou sem diálogo). */
    private ServicoCaptura.Ouvinte ouvinteCaptura() {
        return new ServicoCaptura.Ouvinte() {
            @Override public void aoCapturar(byte[] jpeg) {
                RegistroErros.evento(MainActivity.this, "leitura", "tela capturada (" + jpeg.length + " bytes)");
                analisarTela(jpeg);
            }
            @Override public void aoFalhar(String motivo) {
                aoFalhar(motivo, CapturaLogica.COD_SERVICO);
            }
            @Override public void aoFalhar(String motivo, String codigo) {
                runOnUiThread(() -> {
                    // 2.1.6: falhou com código que vale repetir? Uma
                    // nova tentativa com consentimento novo, sozinha.
                    if (CapturaLogica.decidirAposFalha(codigo, jaTentouNovaPermissaoTela)
                            == CapturaLogica.Decisao.TENTAR_NOVO_CONSENTIMENTO) {
                        jaTentouNovaPermissaoTela = true;
                        RegistroErros.evento(MainActivity.this, "captura",
                                "repetindo com consentimento novo (codigo=" + codigo + ")");
                        mostrarStatus("A captura falhou (" + codigo + "): pedindo a tela de novo...");
                        falar("A captura falhou, Rosielson: vou pedir a tela de novo. "
                                + "Toque em Tela inteira e Iniciar agora.");
                        abrirDialogoCapturaTela();
                        return;
                    }
                    encerrarOlharTela();
                    mostrarStatus("Não consegui capturar a tela: " + motivo + " (código " + codigo + ")");
                    falar(CapturaLogica.mensagemFalada(codigo));
                });
            }
            @Override public void aoModoProjecao(boolean telaInteira) {
                runOnUiThread(() -> {
                    RegistroErros.evento(MainActivity.this, "captura",
                            "modo de projeção concedido: "
                                    + (telaInteira ? "TELA INTEIRA" : "APP ÚNICO"));
                    if (!telaInteira) {
                        falarOuAvisarLive("Você compartilhou só um aplicativo, Rosielson: "
                                + "para eu ver qualquer tela, escolha Tela inteira da próxima vez.");
                    }
                });
            }
        };
    }

    /**
     * ler_tela na Live (2.1.5, dois passos): sem confirmado, manda o
     * modelo perguntar "Posso olhar sua tela?"; com o sim dele
     * (confirmado=true), abre o diálogo do Android na hora; com não,
     * cancela sem capturar. Tela sensível usa confirmado_sensivel.
     */
    private void lerTelaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        if (acompanhamentoAtivo && ServicoCaptura.acompanhamentoAtivo()
                && !aguardandoConfirmacaoTela && !aguardandoSimOlharTela) {
            // 2.2.0: ele já compartilha em tempo real — responde da
            // tela atual, sem pedir foto nem diálogo de novo.
            pedidoTelaAtual = r.texto.equals("traduzir") ? TelaVoz.Pedido.TRADUZIR
                    : r.texto.equals("explicar") ? TelaVoz.Pedido.EXPLICAR
                    : TelaVoz.Pedido.LER;
            objetivoCopia = false;
            olhandoTela = true;
            runOnUiThread(this::atualizarBolha);
            responderLive(chamada, "Ele já está compartilhando a tela em tempo real: "
                    + "vou olhar a tela atual agora, sem novo diálogo. "
                    + AcompanhamentoTela.resumoParaModelo(contextoTelaAtual));
            ServicoCaptura.capturarAgora(ouvinteCaptura());
            return;
        }
        if (aguardandoConfirmacaoTela) {
            boolean sim = r.confirmadoSensivel || r.confirmado;
            responderLive(chamada, sim
                    ? "Ele autorizou: vou olhar a tela sensível agora."
                    : "Ele não autorizou: imagem descartada, não olhei.");
            runOnUiThread(() -> resolverConfirmacaoTela(sim));
            return;
        }
        if (aguardandoSimOlharTela && !objetivoCopia) {
            aguardandoSimOlharTela = false;
            if (r.confirmado) {
                responderLive(chamada, "Ele disse sim: abrindo o diálogo do Android agora "
                        + "(um toque em Iniciar agora) e capturando em seguida. Diga para ele "
                        + "abrir a tela que quer que eu veja.");
                runOnUiThread(this::abrirDialogoCapturaTela);
            } else {
                runOnUiThread(this::encerrarOlharTela);
                responderLive(chamada, "Ele disse não: não olhei nada. Confirme em uma frase curta.");
            }
            return;
        }
        String motivo = validarOlharTela();
        if (motivo != null) {
            responderLive(chamada, motivo + " Conte ao Rosielson em uma frase curta.");
            return;
        }
        pedidoTelaAtual = r.texto.equals("traduzir") ? TelaVoz.Pedido.TRADUZIR
                : r.texto.equals("explicar") ? TelaVoz.Pedido.EXPLICAR
                : TelaVoz.Pedido.LER;
        objetivoCopia = false;
        jaTentouNovaPermissaoTela = false;
        aguardandoSimOlharTela = true;
        olhandoTela = true;
        runOnUiThread(this::atualizarBolha);
        responderLive(chamada, "PERGUNTE ao Rosielson: \"Posso olhar sua tela?\" e avise que é "
                + "um toque em Iniciar agora no diálogo do Android. Se ele disser sim, chame "
                + "ler_tela com confirmado=true. Se disser não, chame com confirmado=false e "
                + "confirme que não olhou. Não capture nada antes do sim.");
    }

    // ---------- acompanhamento de tela em tempo real (2.2.0) ----------

    /** Liga o acompanhamento contínuo (um consentimento só). */
    private void iniciarAcompanhamento(boolean guiado) {
        String motivo = validarOlharTela();
        if (motivo != null) {
            falar(motivo);
            return;
        }
        acompanhamentoGuiado = guiado;
        if (acompanhamentoAtivo && ServicoCaptura.acompanhamentoAtivo()) {
            falar(guiado ? AcompanhamentoTela.FALA_LIGADO_GUIADO
                    : "Já estou acompanhando sua tela em tempo real, Rosielson.");
            mostrarStatus(guiado ? "Acompanhamento guiado ligado."
                    : "Acompanhamento em tempo real já ativo.");
            return;
        }
        jaPediuDeNovoAcompanhamento = false;
        destinoAcompanhamento = true;
        mostrarStatus("Abrindo o compartilhamento da tela (uma vez só)...");
        falar("Vou abrir o compartilhamento da tela, Rosielson: toque em Tela inteira "
                + "e depois em Iniciar agora. É uma vez só — depois eu acompanho "
                + "para onde você for.");
        abrirDialogoAcompanhamento();
    }

    private void abrirDialogoAcompanhamento() {
        // 2.2.1: o acompanhamento NUNCA usa o token guardado do
        // "permitir tudo" (o modo dele é desconhecido e app único
        // não percebe troca de aplicativo). Sempre um consentimento
        // novo de tela inteira, preselecionada no Android 14+.
        if (CapturaLogica.decidirInicioAcompanhamento(
                ServicoCaptura.temToken(), android.os.Build.VERSION.SDK_INT)
                == CapturaLogica.InicioAcompanhamento.PEDIR_CONSENTIMENTO_TELA_INTEIRA
                && ServicoCaptura.temToken()) {
            RegistroErros.evento(this, "acompanhamento",
                    "token guardado ignorado: acompanhamento pede tela inteira nova");
        }
        if (!emPrimeiroPlano) {
            abrirCapturaAoVoltar = true;
            veioDeSegundoPlanoCaptura = true;
            try {
                Intent frente = new Intent(this, MainActivity.class);
                frente.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(frente);
            } catch (Exception e) {
                RegistroErros.registrar(this, "acompanhamento: trazer para a frente", e);
                destinoAcompanhamento = false;
                falar("Não consegui abrir o compartilhamento, Rosielson. Abra o Mix e pede de novo.");
            }
            return;
        }
        pedirPermissaoTela();
    }

    private void iniciarAcompanhamentoComPermissao(int codigoResultado, Intent dados) {
        ServicoCaptura.iniciarAcompanhamento(this, codigoResultado, dados, ouvinteContinuo());
        acompanhamentoAtivo = true;
        sensivelPausadoAtual = false;
        EstadoBolha.definirAcompanhandoTela(true);
        RegistroErros.evento(this, "acompanhamento",
                "compartilhamento em tempo real iniciado (guiado=" + acompanhamentoGuiado + ")");
        handler.postDelayed(() -> {
            if (destruida || !acompanhamentoAtivo) return;
            moveTaskToBack(true);
            falar(acompanhamentoGuiado ? AcompanhamentoTela.FALA_LIGADO_GUIADO
                    : AcompanhamentoTela.FALA_LIGADO);
            mostrarStatus("Acompanhando sua tela em tempo real.");
            // 2.2.3: sem o "acesso ao uso" o Mix não sabe o aplicativo
            // pelo pacote e pode errar o nome — avisa uma vez, com o
            // caminho exato (botão nas Configurações do Mix).
            if (!temAcessoUsoApps() && !jaAvisouUsoApps) {
                jaAvisouUsoApps = true;
                handler.postDelayed(() -> {
                    if (destruida || !acompanhamentoAtivo) return;
                    falarOuAvisarLive("Um aviso rápido, Rosielson: para eu saber o "
                            + "aplicativo certinho sem adivinhar, libera o acesso ao uso "
                            + "nas Configurações do Mix, no botão \"Permitir saber o "
                            + "aplicativo aberto\". É uma vez só.");
                }, 6000);
            }
        }, 900);
    }

    /** Encerra o acompanhamento na hora ("para de olhar" ou Mix desligado). */
    private void pararAcompanhamento(boolean falarConfirmacao) {
        if (!acompanhamentoAtivo && !ServicoCaptura.acompanhamentoAtivo()) {
            if (falarConfirmacao) falar("Eu não estava olhando sua tela, Rosielson.");
            return;
        }
        ServicoCaptura.pararAcompanhamento();
        acompanhamentoAtivo = false;
        acompanhamentoGuiado = false;
        destinoAcompanhamento = false;
        sensivelPausadoAtual = false;
        contextoTelaAtual = null;
        EstadoBolha.definirAcompanhandoTela(false);
        RegistroErros.evento(this, "acompanhamento", "acompanhamento encerrado");
        mostrarStatus("Acompanhamento de tela desligado.");
        if (falarConfirmacao) falar(AcompanhamentoTela.FALA_DESLIGADO);
    }

    private ServicoCaptura.OuvinteContinuo ouvinteContinuo() {
        return new ServicoCaptura.OuvinteContinuo() {
            @Override public void aoMudancaRelevante(byte[] jpeg) {
                analisarContextoTela(jpeg);
            }
            @Override public void aoProjecaoEncerrada() {
                runOnUiThread(() -> {
                    acompanhamentoAtivo = false;
                    EstadoBolha.definirAcompanhandoTela(false);
                    RegistroErros.evento(MainActivity.this, "acompanhamento",
                            "Android encerrou a projeção");
                    if (jaPediuDeNovoAcompanhamento) {
                        falar("O Android encerrou o compartilhamento de novo, Rosielson. "
                                + "Quando quiser, pede \"acompanha minha tela\" que eu tento outra vez.");
                        return;
                    }
                    jaPediuDeNovoAcompanhamento = true;
                    destinoAcompanhamento = true;
                    falar(AcompanhamentoTela.FALA_PROJECAO_ENCERRADA);
                    abrirDialogoAcompanhamento();
                });
            }
            @Override public void aoFalharContinuo(String motivo, String codigo) {
                runOnUiThread(() -> {
                    acompanhamentoAtivo = false;
                    EstadoBolha.definirAcompanhandoTela(false);
                    if (CapturaLogica.decidirAposFalha(codigo, jaPediuDeNovoAcompanhamento)
                            == CapturaLogica.Decisao.TENTAR_NOVO_CONSENTIMENTO) {
                        jaPediuDeNovoAcompanhamento = true;
                        destinoAcompanhamento = true;
                        falar("O compartilhamento falhou, Rosielson: vou pedir a tela de novo. "
                                + "Toque em Tela inteira e Iniciar agora.");
                        abrirDialogoAcompanhamento();
                        return;
                    }
                    falar(CapturaLogica.mensagemFalada(codigo)
                            + ". O acompanhamento não ligou, Rosielson.");
                    mostrarStatus("Acompanhamento falhou: " + motivo + " (código " + codigo + ")");
                });
            }
            @Override public void aoModoProjecao(boolean telaInteira) {
                runOnUiThread(() -> {
                    RegistroErros.evento(MainActivity.this, "acompanhamento",
                            "modo de projeção: " + (telaInteira ? "TELA INTEIRA" : "APP ÚNICO"));
                    CapturaLogica.AcaoModoProjecao acao =
                            CapturaLogica.decidirAposModoProjecao(
                                    telaInteira, true, jaPediuDeNovoAcompanhamento);
                    if (acao == CapturaLogica.AcaoModoProjecao.REPEDIR_TELA_INTEIRA) {
                        // App único não acompanha troca de aplicativo:
                        // encerra e pede a tela inteira uma vez, falando.
                        jaPediuDeNovoAcompanhamento = true;
                        ServicoCaptura.pararAcompanhamento();
                        acompanhamentoAtivo = false;
                        EstadoBolha.definirAcompanhandoTela(false);
                        destinoAcompanhamento = true;
                        falarOuAvisarLive("Você compartilhou só um aplicativo, Rosielson. "
                                + "Vou pedir de novo: toque em Tela inteira e depois em "
                                + "Iniciar agora, para eu acompanhar para onde você for.");
                        abrirDialogoAcompanhamento();
                    } else if (acao == CapturaLogica.AcaoModoProjecao.AVISAR) {
                        falarOuAvisarLive("Você compartilhou só um aplicativo, Rosielson: "
                                + "se trocar de aplicativo, o Android encerra o acompanhamento. "
                                + "Para eu acompanhar para onde você for, escolha Tela inteira "
                                + "da próxima vez.");
                    }
                });
            }
        };
    }

    /** O Android liberou o "acesso ao uso" (saber o app em primeiro plano)? */
    private boolean temAcessoUsoApps() {
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager)
                    getSystemService(APP_OPS_SERVICE);
            if (ops == null) return false;
            int modo = ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), getPackageName());
            return modo == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Pacote do aplicativo em primeiro plano agora (UsageStats), ou ""
     * sem o acesso liberado. É a fonte confiável do nome do app —
     * nunca o palpite do Gemini pela imagem (2.2.3).
     */
    private String pacoteEmPrimeiroPlano() {
        if (!temAcessoUsoApps()) return "";
        try {
            android.app.usage.UsageStatsManager usm =
                    (android.app.usage.UsageStatsManager)
                            getSystemService(USAGE_STATS_SERVICE);
            if (usm == null) return "";
            long agora = System.currentTimeMillis();
            android.app.usage.UsageEvents eventos =
                    usm.queryEvents(agora - 20_000, agora);
            android.app.usage.UsageEvents.Event ev =
                    new android.app.usage.UsageEvents.Event();
            String ultimo = "";
            while (eventos.hasNextEvent()) {
                eventos.getNextEvent(ev);
                int tipo = ev.getEventType();
                if (tipo == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
                        || tipo == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    if (ev.getPackageName() != null) ultimo = ev.getPackageName();
                }
            }
            return ultimo;
        } catch (Exception e) {
            return "";
        }
    }

    /** Rótulo do aplicativo no sistema (nome como aparece no celular). */
    private String rotuloDoPacote(String pacote) {
        if (pacote == null || pacote.isEmpty()) return null;
        try {
            android.content.pm.ApplicationInfo info =
                    getPackageManager().getApplicationInfo(pacote, 0);
            CharSequence rotulo = getPackageManager().getApplicationLabel(info);
            return rotulo == null ? null : rotulo.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Atualiza o aplicativo do contexto pelo pacote, sem gastar cota:
     * troca de app é percebida na hora e certa, mesmo com a análise
     * de imagem em backoff de 429.
     */
    private void atualizarAppLocal() {
        String pacote = pacoteEmPrimeiroPlano();
        if (pacote.isEmpty() || pacote.equals(ultimoPacoteTela)) return;
        ultimoPacoteTela = pacote;
        String nome = IdentificadorApp.nomeAmigavel(pacote, rotuloDoPacote(pacote));
        runOnUiThread(() -> {
            if (!acompanhamentoAtivo) return;
            AcompanhamentoTela.Contexto anterior = contextoTelaAtual;
            AcompanhamentoTela.Contexto novo = new AcompanhamentoTela.Contexto();
            if (anterior != null) {
                novo.tela = anterior.tela;
                novo.elementos = anterior.elementos;
                novo.sensivel = anterior.sensivel;
            }
            novo.aplicativo = nome;
            novo.atualizadoEmMs = System.currentTimeMillis();
            contextoTelaAtual = novo;
            RegistroErros.evento(this, "acompanhamento",
                    "aplicativo pelo pacote: " + nome + " (" + pacote + ")");
            if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                sessaoLive.enviarTextoSistema(AcompanhamentoTela.resumoParaModelo(novo));
            }
            long agora = System.currentTimeMillis();
            if (AcompanhamentoTela.deveComentar(acompanhamentoGuiado, anterior, novo,
                    agora, ultimoComentarioTelaMs)) {
                ultimoComentarioTelaMs = agora;
                falarOuAvisarLive(AcompanhamentoTela.fraseMudancaContexto(anterior, novo));
            }
        });
    }

    /** Atualiza o contexto da tela a partir de uma mudança relevante. */
    private void analisarContextoTela(byte[] jpeg) {
        if (!acompanhamentoAtivo) return;
        // 2.2.3: o aplicativo vem do pacote, na hora e sem cota.
        atualizarAppLocal();
        long agora = System.currentTimeMillis();
        if (!AcompanhamentoTela.podeAnalisarAposCota(agora, proximaAnaliseTelaMs)) {
            // Backoff de 429: não martela a análise a cada quadro.
            return;
        }
        final String pacote = pacoteEmPrimeiroPlano();
        final String nomeApp = IdentificadorApp.nomeAmigavel(pacote, rotuloDoPacote(pacote));
        final String instrucao = nomeApp.isEmpty()
                ? AcompanhamentoTela.INSTRUCAO_CONTEXTO
                : IdentificadorApp.instrucaoComApp(nomeApp);
        new Thread(() -> {
            try {
                String resposta = executarComRodizio(
                        c -> GeminiConsulta.lerImagem(c, jpeg, instrucao));
                esperaCotaTelaMs = AcompanhamentoTela.ESPERA_COTA_INICIAL_MS;
                avisouCotaTela = false;
                AcompanhamentoTela.Contexto doGemini = AcompanhamentoTela.interpretarContexto(
                        resposta, System.currentTimeMillis());
                // O aplicativo é o do pacote; o Gemini só descreve.
                AcompanhamentoTela.Contexto novo = IdentificadorApp.mesclar(
                        doGemini, pacote, rotuloDoPacote(pacote));
                runOnUiThread(() -> {
                    if (!acompanhamentoAtivo) return;
                    if (novo.sensivel) {
                        contextoTelaAtual = novo;
                        if (!sensivelPausadoAtual) {
                            sensivelPausadoAtual = true;
                            RegistroErros.evento(this, "acompanhamento",
                                    "tela sensível: análise pausada");
                            mostrarStatus("Tela sensível: análise pausada.");
                            falarOuAvisarLive(AcompanhamentoTela.FALA_SENSIVEL_PAUSADO);
                        }
                        return;
                    }
                    sensivelPausadoAtual = false;
                    // 2.2.3: contexto vazio nunca apaga um contexto bom.
                    if (!AcompanhamentoTela.contextoSubstituivel(novo)) {
                        RegistroErros.evento(this, "acompanhamento",
                                "contexto vazio ignorado (mantido o anterior)");
                        return;
                    }
                    AcompanhamentoTela.Contexto anterior = contextoTelaAtual;
                    contextoTelaAtual = novo;
                    RegistroErros.evento(this, "acompanhamento",
                            "contexto: app=" + novo.aplicativo + " tela=" + novo.tela);
                    if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                        sessaoLive.enviarTextoSistema(AcompanhamentoTela.resumoParaModelo(novo));
                    }
                    long agoraUi = System.currentTimeMillis();
                    if (AcompanhamentoTela.deveComentar(acompanhamentoGuiado, anterior, novo,
                            agoraUi, ultimoComentarioTelaMs)) {
                        ultimoComentarioTelaMs = agoraUi;
                        falarOuAvisarLive(AcompanhamentoTela.fraseMudancaContexto(anterior, novo));
                    }
                });
            } catch (Exception e) {
                DiagnosticoConexao.Resultado diag =
                        diagnosticoDe(e, DiagnosticoConexao.Etapa.CONSULTA);
                if (diag != null && diag.tipo == DiagnosticoConexao.Tipo.COTA) {
                    // 2.2.3: 429 na análise de tela — backoff dobrando
                    // e aviso claro UMA vez por episódio (antes só
                    // registrava a exceção e tentava no próximo quadro).
                    long espera = esperaCotaTelaMs;
                    proximaAnaliseTelaMs = System.currentTimeMillis() + espera;
                    esperaCotaTelaMs = AcompanhamentoTela.proximaEsperaCota(espera);
                    RegistroErros.evento(this, "acompanhamento",
                            "cota 429 na análise de tela: próxima tentativa em "
                                    + (espera / 1000) + "s");
                    if (!avisouCotaTela) {
                        avisouCotaTela = true;
                        runOnUiThread(() -> {
                            mostrarStatus("Cota da chave do Google no limite: "
                                    + "análise de tela em espera.");
                            falarOuAvisarLive("A cota da chave do Google acabou por agora, "
                                    + "Rosielson. Continuo sabendo em qual aplicativo você "
                                    + "está e tento a análise da tela de novo em instantes. "
                                    + "Com as três chaves do UNI isso some.");
                        });
                    }
                } else {
                    RegistroErros.registrar(this, "acompanhamento: analisar contexto", e);
                }
            }
        }, "contexto-tela").start();
    }

    /** acompanhar_tela na Live: liga/desliga o tempo real. */
    private void acompanharTelaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        if ("desligar".equals(r.texto)) {
            boolean estava = acompanhamentoAtivo;
            runOnUiThread(() -> pararAcompanhamento(false));
            responderLive(chamada, estava
                    ? "Acompanhamento desligado: confirmei o encerramento do compartilhamento."
                    : "Ele não estava acompanhando a tela.");
            return;
        }
        boolean guiado = "guiado".equals(r.texto);
        String motivo = validarOlharTela();
        if (motivo != null) {
            responderLive(chamada, motivo + " Conte ao Rosielson em uma frase curta.");
            return;
        }
        if (acompanhamentoAtivo && ServicoCaptura.acompanhamentoAtivo()) {
            acompanhamentoGuiado = guiado;
            responderLive(chamada, "Já estou acompanhando a tela em tempo real"
                    + (guiado ? " no modo guiado: comente as trocas de tela e se adapte" : "")
                    + ". " + AcompanhamentoTela.resumoParaModelo(contextoTelaAtual));
            return;
        }
        responderLive(chamada, "Vou abrir o compartilhamento da tela (uma vez só): diga para "
                + "ele tocar em Tela inteira e depois em Iniciar agora. Depois disso eu "
                + "acompanho para onde ele for.");
        runOnUiThread(() -> iniciarAcompanhamento(guiado));
    }

    private void encerrarOlharTela() {
        olhandoTela = false;
        aguardandoConfirmacaoTela = false;
        aguardandoSimOlharTela = false;
        jpegSensivelPendente = null;
        objetivoCopia = false;
        jpegPendenteCopia = null;
        candidatosCopia = null;
        aguardandoEscolhaCopia = false;
        textoCopiaPendente = null;
        aguardandoConfirmacaoCopiaPessoal = false;
        atualizarBolha();
        atualizarPermissoesUI();
    }

    /**
     * 2.2.2: leitura com o consentimento de TELA INTEIRA. A projeção fica
     * viva (acompanhamento contínuo, notificação visível) até ele dizer
     * "para de olhar"; a leitura pedida sai de um quadro novo em 5 s.
     */
    private void iniciarLeituraComAcompanhamento(int codigoResultado, Intent dados) {
        ServicoCaptura.iniciarAcompanhamento(this, codigoResultado, dados, ouvinteContinuo());
        acompanhamentoAtivo = true;
        acompanhamentoGuiado = false;
        sensivelPausadoAtual = false;
        EstadoBolha.definirAcompanhandoTela(true);
        RegistroErros.evento(this, "acompanhamento",
                "consentimento da leitura virou compartilhamento contínuo (até \"para de olhar\")");
        mostrarStatus("Capturando a tela em 5 segundos: abra a tela que você quer que eu veja. "
                + "Sigo vendo até você dizer \"para de olhar\".");
        handler.postDelayed(() -> {
            if (destruida) return;
            ServicoCaptura.capturarAgora(ouvinteCaptura());
        }, 5000);
    }

    /**
     * Classifica a tela (só SIM/NAO, sem descrever conteúdo): se parecer
     * de banco/senha, avisa e só olha de verdade com o "sim" dele.
     */
    private void analisarTela(byte[] jpeg) {
        new Thread(() -> {
            try {
                String classificacao = executarComRodizio(
                        c -> GeminiConsulta.lerImagem(c, jpeg, TelaVoz.INSTRUCAO_CLASSIFICACAO));
                if (TelaVoz.pareceSensivel(classificacao)) {
                    jpegSensivelPendente = jpeg;
                    aguardandoConfirmacaoTela = true;
                    RegistroErros.evento(this, "leitura", "tela sensível detectada: aguardando o sim dele");
                    runOnUiThread(() -> {
                        mostrarStatus(TelaVoz.AVISO_SENSIVEL);
                        if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                            String funcao = objetivoCopia ? "copiar_texto_tela" : "ler_tela";
                            sessaoLive.enviarTextoSistema("[aviso interno] A tela capturada parece de "
                                    + "banco ou senha. Pergunte ao Rosielson: \"" + TelaVoz.AVISO_SENSIVEL
                                    + "\" Se ele disser sim, chame " + funcao + " com confirmado_sensivel=true; "
                                    + "se disser não, chame " + funcao + " com confirmado_sensivel=false.");
                        } else {
                            falar(TelaVoz.AVISO_SENSIVEL);
                        }
                        if (emPrimeiroPlano) new AlertDialog.Builder(this)
                                .setTitle("Tela sensível")
                                .setMessage("Essa parece uma tela de banco ou senha. "
                                        + "Quer que eu olhe mesmo assim?")
                                .setPositiveButton("Olhar mesmo assim", (d, w) -> resolverConfirmacaoTela(true))
                                .setNegativeButton("Não olhar", (d, w) -> resolverConfirmacaoTela(false))
                                .setOnCancelListener(d -> resolverConfirmacaoTela(false))
                                .show();
                    });
                    return;
                }
                if (objetivoCopia) {
                    extrairCopiaTela(jpeg);
                } else {
                    analisarTelaConfirmada(jpeg);
                }
            } catch (Exception e) {
                RegistroErros.registrar(this, "classificar tela", e);
                runOnUiThread(() -> {
                    encerrarOlharTela();
                    falar("Não consegui analisar a tela, Rosielson: " + e.getMessage());
                });
            }
        }, "analisar-tela").start();
    }

    /** Ele respondeu sim/não (por voz ou no diálogo) sobre a tela sensível. */
    private void resolverConfirmacaoTela(boolean olhar) {
        if (!aguardandoConfirmacaoTela) return;
        aguardandoConfirmacaoTela = false;
        byte[] jpeg = jpegSensivelPendente;
        jpegSensivelPendente = null;
        if (!olhar || jpeg == null) {
            encerrarOlharTela();
            falar("Beleza, não olhei. A imagem foi descartada.");
            mostrarStatus("Tela sensível não analisada (imagem descartada).");
            return;
        }
        if (objetivoCopia) {
            extrairCopiaTela(jpeg);
        } else {
            analisarTelaConfirmada(jpeg);
        }
    }

    private void analisarTelaConfirmada(byte[] jpeg) {
        new Thread(() -> {
            try {
                // Explicar (2.1.8): o Gemini devolve também as coordenadas
                // de cada passo, e o personagem anda até os pontos.
                boolean explicar = pedidoTelaAtual == TelaVoz.Pedido.EXPLICAR;
                String instrucao = explicar
                        ? ApontarTela.INSTRUCAO_APONTANDO
                        : TelaVoz.instrucaoPara(pedidoTelaAtual);
                String leituraBruta = executarComRodizio(
                        c -> GeminiConsulta.lerImagem(c, jpeg, instrucao));
                ApontarTela.Resultado apontamento = explicar
                        ? ApontarTela.interpretar(leituraBruta)
                        : new ApontarTela.Resultado();
                String leitura = explicar && !apontamento.resposta.isEmpty()
                        ? apontamento.resposta : leituraBruta;
                runOnUiThread(() -> {
                    encerrarOlharTela();
                    if (emPrimeiroPlano) mostrarDialogoTexto("Leitura da tela", leitura);
                    mostrarStatus(leitura);
                    boolean temPontos = !apontamento.pontos.isEmpty();
                    if (temPontos) {
                        RegistroErros.evento(this, "leitura",
                                "explicação com " + apontamento.pontos.size()
                                        + " ponto(s) para o personagem apontar");
                    }
                    if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                        if (temPontos) prepararApontamentoLive(apontamento.pontos);
                        avisarLiveLeitura("Leitura da tela", leitura
                                + (temPontos
                                        ? " (Fale as frases na ordem: o personagem vai andar "
                                                + "até cada ponto da tela conforme você fala.)"
                                        : ""));
                    } else {
                        if (temPontos) EstadoBolha.apontar(apontamento.pontos);
                        falar(leitura);
                    }
                });
            } catch (Exception e) {
                RegistroErros.registrar(this, "ler tela", e);
                runOnUiThread(() -> {
                    encerrarOlharTela();
                    falar("Não consegui ler a tela, Rosielson: " + e.getMessage());
                });
            }
        }, "ler-tela").start();
    }

    // ---------- copiar texto da tela (2.1.5) ----------

    /** copiar_texto_tela na Live: mesmo fluxo de "sim" do ler_tela. */
    private void copiarTextoTelaLive(LiveProtocolo.Chamada chamada, FerramentasLive.Roteado r) {
        if (aguardandoEscolhaCopia) {
            String escolha = !r.escolhaCopia.isEmpty() ? r.escolhaCopia : r.texto;
            CopiaTela.Candidato c = CopiaTela.escolherCandidato(candidatosCopia, escolha);
            if (c == null) {
                responderLive(chamada, "Não identifiquei a escolha. Pergunte de novo: \""
                        + CopiaTela.perguntaQual(candidatosCopia)
                        + "\" e chame copiar_texto_tela com a escolha dele em escolha.");
                return;
            }
            aguardandoEscolhaCopia = false;
            concluirCopiaComTexto(c.texto, r.confirmadoSensivel, chamada);
            return;
        }
        if (aguardandoConfirmacaoCopiaPessoal) {
            aguardandoConfirmacaoCopiaPessoal = false;
            if (r.confirmadoSensivel) {
                String confirmacao = copiarParaAreaTransferencia(textoCopiaPendente);
                textoCopiaPendente = null;
                runOnUiThread(this::encerrarOlharTela);
                responderLive(chamada, confirmacao + " Confirme ao Rosielson em uma frase curta.");
            } else {
                textoCopiaPendente = null;
                runOnUiThread(this::encerrarOlharTela);
                responderLive(chamada, "Ele disse não: não copiei nada. Confirme em uma frase curta.");
            }
            return;
        }
        if (aguardandoConfirmacaoTela) {
            boolean sim = r.confirmadoSensivel || r.confirmado;
            responderLive(chamada, sim
                    ? "Ele autorizou: vou olhar a tela sensível para copiar."
                    : "Ele não autorizou: imagem descartada, não copiei.");
            runOnUiThread(() -> resolverConfirmacaoTela(sim));
            return;
        }
        if (aguardandoSimOlharTela && objetivoCopia) {
            aguardandoSimOlharTela = false;
            if (r.confirmado) {
                responderLive(chamada, "Ele disse sim: abrindo o diálogo do Android agora "
                        + "(um toque em Iniciar agora) e capturando para copiar. Diga para ele "
                        + "abrir a tela com o texto.");
                runOnUiThread(this::abrirDialogoCapturaTela);
            } else {
                runOnUiThread(this::encerrarOlharTela);
                responderLive(chamada, "Ele disse não: não copiei nada. Confirme em uma frase curta.");
            }
            return;
        }
        String motivo = validarOlharTela();
        if (motivo != null) {
            responderLive(chamada, motivo + " Conte ao Rosielson em uma frase curta.");
            return;
        }
        if (acompanhamentoAtivo && ServicoCaptura.acompanhamentoAtivo()) {
            alvoCopiaAtual = "item".equals(r.alvoCopia) ? CopiaTela.Alvo.ITEM : CopiaTela.Alvo.TUDO;
            descricaoCopiaAtual = r.texto;
            objetivoCopia = true;
            olhandoTela = true;
            runOnUiThread(this::atualizarBolha);
            responderLive(chamada, "Ele já está compartilhando a tela em tempo real: "
                    + "vou copiar da tela atual agora, sem novo diálogo.");
            ServicoCaptura.capturarAgora(ouvinteCaptura());
            return;
        }
        alvoCopiaAtual = "item".equals(r.alvoCopia) ? CopiaTela.Alvo.ITEM : CopiaTela.Alvo.TUDO;
        descricaoCopiaAtual = r.texto;
        objetivoCopia = true;
        aguardandoSimOlharTela = true;
        olhandoTela = true;
        runOnUiThread(this::atualizarBolha);
        responderLive(chamada, "PERGUNTE ao Rosielson: \"Posso olhar sua tela para copiar?\" e "
                + "avise que é um toque em Iniciar agora no diálogo do Android. Se ele disser "
                + "sim, chame copiar_texto_tela com confirmado=true. Se disser não, chame com "
                + "confirmado=false e confirme que não copiou. Não capture nada antes do sim.");
    }

    /** Pedido local de cópia ("copia o preço"): pergunta o sim e captura. */
    private boolean tentarCopiaTela(String pedido) {
        CopiaTela.Pedido p = CopiaTela.interpretarPedido(pedido);
        if (!p.quer) return false;
        String motivo = validarOlharTela();
        if (motivo != null) {
            falar(motivo);
            return true;
        }
        alvoCopiaAtual = p.alvo;
        descricaoCopiaAtual = p.descricao;
        objetivoCopia = true;
        aguardandoSimOlharTela = true;
        olhandoTela = true;
        atualizarBolha();
        RegistroErros.evento(this, "copia-tela", "pedido de cópia: alvo=" + p.alvo
                + (p.descricao.isEmpty() ? "" : " (" + p.descricao + ")"));
        mostrarStatus(TelaVoz.PERGUNTA_COPIAR);
        falar(TelaVoz.PERGUNTA_COPIAR);
        if (emPrimeiroPlano) {
            new AlertDialog.Builder(this)
                    .setTitle("Copiar texto da tela")
                    .setMessage("Posso olhar sua tela para copiar? O Android vai pedir um toque "
                            + "em \"Iniciar agora\" — é exigência dele, um toque só.")
                    .setPositiveButton("Pode copiar", (d, w) -> responderSimOlharTela(true))
                    .setNegativeButton("Agora não", (d, w) -> responderSimOlharTela(false))
                    .setOnCancelListener(d -> responderSimOlharTela(false))
                    .show();
        }
        return true;
    }

    /** Extrai o texto pedido da imagem capturada e decide a cópia. */
    private void extrairCopiaTela(byte[] jpeg) {
        new Thread(() -> {
            try {
                String resposta = executarComRodizio(c -> GeminiConsulta.lerImagem(c, jpeg,
                        CopiaTela.instrucaoExtracao(alvoCopiaAtual, descricaoCopiaAtual)));
                CopiaTela.Extracao extracao = CopiaTela.interpretarRespostaExtracao(resposta);
                runOnUiThread(() -> decidirCopia(extracao, jpeg));
            } catch (Exception e) {
                RegistroErros.registrar(this, "copiar texto da tela", e);
                runOnUiThread(() -> {
                    encerrarOlharTela();
                    falar("Não consegui copiar o texto da tela, Rosielson: " + e.getMessage());
                });
            }
        }, "copiar-tela").start();
    }

    /** Aplica a decisão de cópia: copia, pergunta qual, pede sim ou recusa. */
    private void decidirCopia(CopiaTela.Extracao extracao, byte[] jpeg) {
        CopiaTela.Decisao decisao = CopiaTela.decidir(extracao, alvoCopiaAtual, false);
        RegistroErros.evento(this, "copia-tela", "extração: categoria=" + extracao.categoria
                + " candidatos=" + extracao.candidatos.size() + " decisão=" + decisao);
        switch (decisao) {
            case COPIAR: {
                String confirmacao = copiarParaAreaTransferencia(extracao.texto);
                encerrarOlharTela();
                falarOuAvisarLive(confirmacao);
                break;
            }
            case PERGUNTAR_QUAL: {
                jpegPendenteCopia = jpeg;
                candidatosCopia = extracao.candidatos;
                aguardandoEscolhaCopia = true;
                String pergunta = CopiaTela.perguntaQual(candidatosCopia);
                mostrarStatus(pergunta);
                if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                    sessaoLive.enviarTextoSistema("[aviso interno] Há vários textos candidatos "
                            + "para copiar. Pergunte ao Rosielson: \"" + pergunta
                            + "\" Quando ele escolher, chame copiar_texto_tela com a escolha dele "
                            + "em escolha.");
                } else {
                    falar(pergunta);
                }
                break;
            }
            case PEDIR_CONFIRMACAO_PESSOAL: {
                textoCopiaPendente = extracao.texto;
                aguardandoConfirmacaoCopiaPessoal = true;
                String pergunta = CopiaTela.perguntaPessoal(CopiaTela.tipoPessoal(extracao.texto));
                mostrarStatus(pergunta);
                if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                    sessaoLive.enviarTextoSistema("[aviso interno] O texto a copiar parece dado "
                            + "pessoal dele. Pergunte: \"" + pergunta + "\" Se ele disser sim, chame "
                            + "copiar_texto_tela com confirmado_sensivel=true; se não, com false.");
                } else {
                    falar(pergunta);
                }
                break;
            }
            case RECUSAR_SENHA:
                encerrarOlharTela();
                falarOuAvisarLive(CopiaTela.AVISO_SENHA);
                break;
            case RECUSAR_BANCARIO:
                encerrarOlharTela();
                falarOuAvisarLive(CopiaTela.AVISO_BANCARIO);
                break;
            default:
                encerrarOlharTela();
                falarOuAvisarLive("Não achei esse texto na tela, Rosielson. "
                        + "Abre a tela com o texto e pede de novo.");
                break;
        }
    }

    /** Conclui a cópia de um texto já escolhido (desambiguação). */
    private void concluirCopiaComTexto(String texto, boolean confirmadoPessoal,
                                       LiveProtocolo.Chamada chamada) {
        CopiaTela.Extracao extracao = new CopiaTela.Extracao();
        extracao.texto = texto == null ? "" : texto;
        extracao.categoria = CopiaTela.categoriaEfetiva(CopiaTela.Categoria.NORMAL, extracao.texto);
        CopiaTela.Decisao decisao = CopiaTela.decidir(extracao, CopiaTela.Alvo.ITEM, confirmadoPessoal);
        switch (decisao) {
            case COPIAR: {
                String confirmacao = copiarParaAreaTransferencia(extracao.texto);
                encerrarOlharTela();
                if (chamada != null) {
                    responderLive(chamada, confirmacao + " Confirme ao Rosielson em uma frase curta.");
                } else {
                    falarOuAvisarLive(confirmacao);
                }
                break;
            }
            case PEDIR_CONFIRMACAO_PESSOAL: {
                textoCopiaPendente = extracao.texto;
                aguardandoConfirmacaoCopiaPessoal = true;
                String pergunta = CopiaTela.perguntaPessoal(CopiaTela.tipoPessoal(extracao.texto));
                if (chamada != null) {
                    responderLive(chamada, "PERGUNTE ao Rosielson: \"" + pergunta
                            + "\" Se ele disser sim, chame copiar_texto_tela com "
                            + "confirmado_sensivel=true; se não, com false.");
                } else {
                    falar(pergunta);
                }
                break;
            }
            case RECUSAR_SENHA:
                encerrarOlharTela();
                if (chamada != null) responderLive(chamada, CopiaTela.AVISO_SENHA + " Conte a ele.");
                else falarOuAvisarLive(CopiaTela.AVISO_SENHA);
                break;
            case RECUSAR_BANCARIO:
                encerrarOlharTela();
                if (chamada != null) responderLive(chamada, CopiaTela.AVISO_BANCARIO + " Conte a ele.");
                else falarOuAvisarLive(CopiaTela.AVISO_BANCARIO);
                break;
            default:
                encerrarOlharTela();
                falarOuAvisarLive("Não achei esse texto na tela, Rosielson.");
                break;
        }
    }

    /** Coloca o texto na área de transferência e devolve a confirmação falada. */
    private String copiarParaAreaTransferencia(String texto) {
        String limpo = texto == null ? "" : texto.trim();
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Mix", limpo));
            }
            RegistroErros.evento(this, "copia-tela",
                    "texto copiado para a área de transferência (" + limpo.length() + " caracteres)");
        } catch (Exception e) {
            RegistroErros.registrar(this, "copiar para a área de transferência", e);
            return "Não consegui copiar agora, Rosielson. Tenta de novo.";
        }
        mostrarStatus("Texto copiado: é só colar onde quiser.");
        return CopiaTela.confirmacaoFalada(limpo, alvoCopiaAtual);
    }

    /** Fala um aviso: pela Live (nota interna) ou pela voz local. */
    private void falarOuAvisarLive(String texto) {
        if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
            sessaoLive.enviarTextoSistema("[aviso interno] Diga ao Rosielson, em uma frase "
                    + "curta: \"" + texto + "\"");
        } else {
            falar(texto);
        }
    }

    // ---------- respostas pendentes de "sim" por voz (2.1.5) ----------

    /**
     * Turno Live fechado: se havia pergunta pendente (olhar a tela,
     * permissão da bolinha, escolha de cópia, dado pessoal), a fala
     * dele pode ser a resposta — o aplicativo age na hora, sem
     * depender só do modelo chamar a função de novo.
     */
    private void tratarRespostasPendentesLive(String fala) {
        if (aguardandoSimOlharTela) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                responderSimOlharTela(sim);
                return;
            }
        }
        if (aguardandoSimPermissaoBolha) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                responderSimPermissaoBolha(sim);
                return;
            }
        }
        if (aguardandoEscolhaCopia) {
            CopiaTela.Candidato c = CopiaTela.escolherCandidato(candidatosCopia, fala);
            if (c != null) {
                aguardandoEscolhaCopia = false;
                concluirCopiaComTexto(c.texto, false, null);
                return;
            }
        }
        if (aguardandoConfirmacaoCopiaPessoal) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                aguardandoConfirmacaoCopiaPessoal = false;
                if (sim) {
                    String confirmacao = copiarParaAreaTransferencia(textoCopiaPendente);
                    textoCopiaPendente = null;
                    encerrarOlharTela();
                    falarOuAvisarLive(confirmacao);
                } else {
                    textoCopiaPendente = null;
                    encerrarOlharTela();
                    falarOuAvisarLive("Beleza, não copiei.");
                }
            }
        }
    }

    /** As mesmas respostas pendentes no caminho local (sem Live). True se tratou. */
    private boolean tratarRespostasPendentes(String fala) {
        if (aguardandoSimOlharTela) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                responderSimOlharTela(sim);
                return true;
            }
            falar(objetivoCopia ? TelaVoz.PERGUNTA_COPIAR : TelaVoz.PERGUNTA_OLHAR);
            return true;
        }
        if (aguardandoSimPermissaoBolha) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                responderSimPermissaoBolha(sim);
                return true;
            }
            falar("Diz sim que eu abro a tela da permissão da bolinha, ou não para deixar pra lá.");
            return true;
        }
        if (aguardandoEscolhaCopia) {
            CopiaTela.Candidato c = CopiaTela.escolherCandidato(candidatosCopia, fala);
            if (c != null) {
                aguardandoEscolhaCopia = false;
                concluirCopiaComTexto(c.texto, false, null);
                return true;
            }
            falar(CopiaTela.perguntaQual(candidatosCopia));
            return true;
        }
        if (aguardandoConfirmacaoCopiaPessoal) {
            Boolean sim = TelaVoz.confirmacaoSensivel(fala);
            if (sim != null) {
                aguardandoConfirmacaoCopiaPessoal = false;
                if (sim) {
                    String confirmacao = copiarParaAreaTransferencia(textoCopiaPendente);
                    textoCopiaPendente = null;
                    encerrarOlharTela();
                    falar(confirmacao);
                } else {
                    textoCopiaPendente = null;
                    encerrarOlharTela();
                    falar("Beleza, não copiei.");
                }
                return true;
            }
            falar("Diz sim para eu copiar, ou não para descartar.");
            return true;
        }
        return false;
    }

    /** Ele disse sim/não à abertura da permissão da bolinha. */
    private void responderSimPermissaoBolha(boolean sim) {
        if (!aguardandoSimPermissaoBolha) return;
        aguardandoSimPermissaoBolha = false;
        if (!sim) {
            falarOuAvisarLive("Beleza, a bolinha fica para depois. "
                    + "Quando quiser, fala \"ativa o modo flutuante\".");
            return;
        }
        bolhaPendenteSair = true;
        abrirPermissaoBolha();
        falarOuAvisarLive("Abri a tela da permissão: liga a chave do Mix e volta, "
                + "que eu entro no modo flutuante na hora.");
    }

    /**
     * Rede de segurança da Live (2.1.5): o modelo respondeu conversando
     * sem chamar a função de um pedido claro (configuração, "permitir
     * tudo", copiar texto). O aplicativo reconhece o pedido e aplica,
     * avisando o modelo para confirmar. Espera 1,5 s para dar chance de
     * a chamada de função chegar (a flag evita aplicar duas vezes).
     */
    private void redeSegurancaVozLive(String fala) {
        if (pausaConversaLive || fala.isEmpty()) return;
        if (sessaoLive != null && (sessaoLive.ultimoTurnoFoiEco()
                || sessaoLive.ultimoTurnoTranscricaoDuvidosa())) return;
        handler.postDelayed(() -> {
            if (destruida || !liveAtivo || pausaConversaLive) return;
            if (aguardandoSimOlharTela || aguardandoSimPermissaoBolha
                    || aguardandoEscolhaCopia || aguardandoConfirmacaoCopiaPessoal) return;
            if (!configAplicadaNoTurno) {
                ConfiguracaoVoz.Resultado c = ConfiguracaoVoz.interpretar(fala);
                if (c.tipo != ConfiguracaoVoz.Tipo.DESCONHECIDO) {
                    configAplicadaNoTurno = true;
                    String confirmacao = aplicarConfiguracao(c);
                    RegistroErros.evento(this, "config-voz",
                            "rede de segurança aplicou " + c.tipo + " -> " + c.valor
                                    + " (o modelo não chamou a função)");
                    mostrarStatus(confirmacao);
                    if (sessaoLive != null) {
                        if (c.tipo == ConfiguracaoVoz.Tipo.BOLINHA && "ligar".equals(c.valor)
                                && ServicoBolha.permissaoConcedida(this)) {
                            // 2.1.7: confirmação final só com a bolinha visível.
                            sessaoLive.enviarTextoSistema(
                                    "[aviso interno] O aplicativo está colocando a bolinha "
                                            + "na tela e confirma quando ela aparecer de "
                                            + "verdade. Diga só \"um instante\", sem confirmar "
                                            + "o modo flutuante ainda e sem chamar "
                                            + "ajustar_configuracao de novo.");
                        } else {
                            sessaoLive.enviarTextoSistema(
                                    "[aviso interno] O pedido de configuração dele já foi aplicado pelo "
                                            + "aplicativo: " + confirmacao + " Confirme a ele em uma frase "
                                            + "curta, sem chamar ajustar_configuracao de novo.");
                        }
                    }
                    return;
                }
            }
            if (PermissoesFluxo.querPermitirTudo(fala) && !fluxoPermitirTudoAtivo) {
                RegistroErros.evento(this, "permissoes",
                        "rede de segurança iniciou o \"permitir tudo\" (o modelo não chamou a função)");
                iniciarFluxoPermitirTudo();
                return;
            }
            CopiaTela.Pedido copia = CopiaTela.interpretarPedido(fala);
            if (copia.quer && !objetivoCopia) {
                RegistroErros.evento(this, "copia-tela",
                        "rede de segurança iniciou a cópia (o modelo não chamou a função)");
                alvoCopiaAtual = copia.alvo;
                descricaoCopiaAtual = copia.descricao;
                objetivoCopia = true;
                aguardandoSimOlharTela = true;
                olhandoTela = true;
                atualizarBolha();
                if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                        "[aviso interno] Ele pediu para copiar texto da tela. Pergunte: \""
                                + TelaVoz.PERGUNTA_COPIAR + "\" Se ele disser sim, chame "
                                + "copiar_texto_tela com confirmado=true; se não, com false.");
            }
        }, 1500);
    }

    // ---------- auto-atualização ----------

    private void verificarAtualizacao(RetornoTexto retorno) {
        if (!temInternet()) {
            retorno.pronto("Sem rede agora, Rosielson: o Android não encontrou Wi-Fi nem dados móveis. A verificação de atualização volta quando houver rede.");
            return;
        }
        mostrarStatus("Verificando atualização no GitHub...");
        new Thread(() -> {
            try {
                GitHubCliente.Release release = GitHubCliente.buscarUltimaRelease(
                        lerTokenGithub(), "jarvis-rosielson");
                String versaoNova = extrairVersao(release.tag);
                RegistroErros.evento(this, "atualizacao", "release no GitHub: tag=" + release.tag
                        + " asset=" + release.nomeAsset);
                runOnUiThread(() -> {
                    if (versaoNova != null && release.urlApk != null && !release.urlApk.isEmpty()
                            && GitHubCliente.compararVersoes(versaoNova, VERSAO_ATUAL) > 0) {
                        urlApkNova = release.urlApk;
                        urlAssetApiNova = release.urlAssetApi;
                        tagNova = versaoNova;
                        if (estadoAtualizacao != null) {
                            estadoAtualizacao.setText("Versão nova disponível: " + versaoNova
                                    + " (atual: " + VERSAO_ATUAL + ").");
                        }
                        retorno.pronto("Tem versão nova do Mix, Rosielson: a " + versaoNova
                                + ". Diz \"atualiza o aplicativo\" ou toca em Baixar e instalar.");
                    } else {
                        urlApkNova = null;
                        tagNova = null;
                        if (estadoAtualizacao != null) {
                            estadoAtualizacao.setText("Você está na versão mais nova (" + VERSAO_ATUAL + ").");
                        }
                        retorno.pronto("Você já está na versão mais nova do Mix, Rosielson: a "
                                + VERSAO_ATUAL + ".");
                    }
                });
            } catch (Exception e) {
                RegistroErros.registrar(this, "verificar atualização", e);
                runOnUiThread(() -> retorno.pronto(
                        "Não consegui verificar a atualização agora, Rosielson: " + e.getMessage()
                                + ". A Muse publica a versão nova no seu GitHub quando houver."));
            }
        }, "verificar-atualizacao").start();
    }

    private static String extrairVersao(String tag) {
        if (tag == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+\\.\\d+\\.\\d+)").matcher(tag);
        return m.find() ? m.group(1) : null;
    }

    private void confirmarAtualizarApp() {
        if (urlApkNova == null) {
            verificarAtualizacao(texto -> {
                mostrarStatus(texto);
                falar(texto);
                if (urlApkNova != null) confirmarAtualizarApp();
            });
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Atualizar o Mix?")
                .setMessage("Baixar e instalar a versão " + tagNova + " por cima da " + VERSAO_ATUAL
                        + "? Seus vídeos, chaves e lembretes continuam.")
                .setPositiveButton("Atualizar", (d, w) ->
                        baixarEInstalarAtualizacao(texto -> { mostrarStatus(texto); falar(texto); }))
                .setNegativeButton("Agora não", null)
                .show();
    }

    private void baixarEInstalarAtualizacao(RetornoTexto retorno) {
        if (urlApkNova == null) {
            verificarAtualizacao(texto -> {
                if (urlApkNova != null) baixarEInstalarAtualizacao(retorno);
                else retorno.pronto(texto);
            });
            return;
        }
        if (baixandoAtualizacao) {
            retorno.pronto("Já estou baixando a atualização, Rosielson.");
            return;
        }
        baixandoAtualizacao = true;
        mostrarProgresso(2, "Baixando a nova versão...");
        new Thread(() -> {
            try {
                File pasta = new File(getCacheDir(), "atualizacoes");
                pasta.mkdirs();
                File destino = new File(pasta, "jarvis-" + tagNova + ".apk");
                String token = lerTokenGithub();
                GitHubCliente.Release releaseBaixar = new GitHubCliente.Release();
                releaseBaixar.urlApk = urlApkNova;
                releaseBaixar.urlAssetApi = urlAssetApiNova;
                String urlDownload = GitHubCliente.urlDownloadApk(releaseBaixar, token);
                HttpURLConnection con = (HttpURLConnection) new URL(urlDownload).openConnection();
                con.setConnectTimeout(20000);
                con.setReadTimeout(60000);
                con.setRequestProperty("User-Agent", "Mix");
                if (urlDownload.startsWith("https://api.github.com/")) {
                    // Download autenticado do asset (repositório privado também).
                    con.setRequestProperty("Accept", "application/octet-stream");
                }
                if (token != null) con.setRequestProperty("Authorization", "Bearer " + token);
                int http = con.getResponseCode();
                if (http >= 400) throw new Exception("o GitHub respondeu com erro " + http);
                long total = con.getContentLengthLong();
                try (InputStream in = con.getInputStream();
                     OutputStream out = new FileOutputStream(destino)) {
                    byte[] buf = new byte[65536];
                    long lidos = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        lidos += n;
                        if (total > 0) mostrarProgresso((int) (lidos * 100 / total), "Baixando a nova versão...");
                    }
                }
                baixandoAtualizacao = false;
                runOnUiThread(() -> {
                    esconderProgresso();
                    instalarApk(destino, retorno);
                });
            } catch (Exception e) {
                baixandoAtualizacao = false;
                RegistroErros.registrar(this, "baixar atualização", e);
                runOnUiThread(() -> {
                    esconderProgresso();
                    retorno.pronto("Não consegui baixar a atualização, Rosielson: " + e.getMessage());
                });
            }
        }, "baixar-atualizacao").start();
    }

    private void instalarApk(File apk, RetornoTexto retorno) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                retorno.pronto("Falta liberar a instalação pelo Mix, Rosielson. "
                        + "Abri a tela de permissão: liga \"Permitir desta fonte\" e pede de novo.");
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(ProvedorArquivos.uriPara(this, apk),
                    "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            retorno.pronto("Instalador aberto, Rosielson. Confirma a instalação da versão "
                    + tagNova + " na tela.");
        } catch (Exception e) {
            RegistroErros.registrar(this, "instalar atualização", e);
            retorno.pronto("Não consegui abrir o instalador, Rosielson: " + e.getMessage());
        }
    }

    // ---------- comandos gerais no modo reserva (sem Live) ----------

    /** Tenta o parser de comandos gerais. Retorna true se reconheceu e tratou. */
    private boolean tentarComandoGeral(String pedido) {
        ComandoGeral.Resultado g = ComandoGeral.interpretar(pedido);
        if (g.acao == ComandoGeral.Acao.DESCONHECIDO) return false;
        RegistroErros.evento(this, "comando-geral", "caminho=reserva-geral: " + g.acao
                + " para \"" + resumir(pedido, 60) + "\"");
        if (g.precisaConfirmacao) {
            confirmarGeral(g);
        } else {
            executarGeral(g, texto -> { mostrarStatus(texto); falar(texto); });
        }
        return true;
    }

    private void confirmarGeral(ComandoGeral.Resultado g) {
        String pergunta = "Entendi: " + g.descricao + ". Posso fazer?";
        falar(pergunta);
        ignorarCancelamentoDialogo = false;
        dialogoConfirmacao = new AlertDialog.Builder(this)
                .setTitle("Mix")
                .setMessage(pergunta)
                .setPositiveButton("Fazer", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    executarGeral(g, texto -> { mostrarStatus(texto); falar(texto); });
                })
                .setNegativeButton("Cancelar", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    cancelarConfirmacao();
                })
                .setOnCancelListener(d -> {
                    if (!ignorarCancelamentoDialogo) cancelarConfirmacao();
                })
                .show();
    }

    private void executarGeral(ComandoGeral.Resultado g, RetornoTexto retorno) {
        switch (g.acao) {
            case ABRIR_APP: retorno.pronto(abrirAplicativo(g.aplicativo)); break;
            case CHAMAR_MUSE: retorno.pronto(chamarMuse()); break;
            case ENVIAR_MUSE:
                if (!permitirProgramar()) { retorno.pronto(avisoPermissaoDesligada("programar com a Muse")); break; }
                enviarParaMuse(g.texto);
                retorno.pronto("Pedido pronto na Muse, Rosielson. Confere e toca em enviar.");
                break;
            case LER_RESPOSTA_MUSE: lerRespostaMuse(retorno); break;
            case GITHUB_MUDANCAS: githubMudancas(g.repositorio, retorno); break;
            case GITHUB_ATUALIZACOES: githubAtualizacoes(retorno); break;
            case BUSCAR_WEB: buscarWeb(g.texto, retorno); break;
            case CLIMA: climaNoticias(false, retorno); break;
            case NOTICIAS: climaNoticias(true, retorno); break;
            case CRIAR_LEMBRETE: retorno.pronto(criarLembrete(g.texto, g.quando)); break;
            case LISTAR_LEMBRETES: retorno.pronto(listarLembretes()); break;
            case CANCELAR_LEMBRETE: cancelarLembrete(g.texto, retorno); break;
            case TIMER: retorno.pronto(definirTimer((int) Math.round(g.numero))); break;
            case ALARME: retorno.pronto(definirAlarme(g.hora, g.minuto)); break;
            case LANTERNA: retorno.pronto(lanterna(g.numero > 0)); break;
            case VOLUME: retorno.pronto(volume(g.texto)); break;
            case LER_ARQUIVO:
                retorno.pronto("Escolha o arquivo na tela, Rosielson.");
                escolherArquivoParaLer();
                break;
            case ACOMPANHAR_TELA:
                iniciarAcompanhamento("guiado".equals(g.texto));
                break;
            case PARAR_OLHAR_TELA: pararAcompanhamento(true); break;
            case LER_TELA: pedirTela(TelaVoz.Pedido.LER); break;
            case TRADUZIR_TELA: pedirTela(TelaVoz.Pedido.TRADUZIR); break;
            case EXPLICAR_TELA: pedirTela(TelaVoz.Pedido.EXPLICAR); break;
            case COMPARTILHAR_TEXTO:
                compartilharTexto(g.texto);
                retorno.pronto("Compartilhamento aberto na tela, Rosielson.");
                break;
            case VERIFICAR_ATUALIZACAO: verificarAtualizacao(retorno); break;
            case ATUALIZAR_APP: baixarEInstalarAtualizacao(retorno); break;
            default: retorno.pronto(Dialogo.naoEntendiFalado(g.texto)); break;
        }
    }

    /** Diálogo de confirmação na tela (reserva ao "sim" falado na conversa Live). */
    private void mostrarDialogoConfirmacaoLive(FerramentasLive.Roteado r) {
        fecharDialogoConfirmacao();
        String pergunta = "Entendi: " + r.descricao + ". Posso fazer?";
        ignorarCancelamentoDialogo = false;
        dialogoConfirmacao = new AlertDialog.Builder(this)
                .setTitle("Mix")
                .setMessage(pergunta + "\n\nPode responder falando: sim ou não.")
                .setPositiveButton("Fazer", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    executarPendenteLive();
                })
                .setNegativeButton("Cancelar", (d, w) -> {
                    ignorarCancelamentoDialogo = true;
                    cancelarPendenteLive();
                })
                .setOnCancelListener(d -> {
                    if (!ignorarCancelamentoDialogo) cancelarPendenteLive();
                })
                .show();
    }

    private void executarPendenteLive() {
        FerramentasLive.Pendente pendente = pendenteLive;
        if (pendente == null) return;
        pendenteLive = null;
        fecharDialogoConfirmacao();
        if (pendente.roteado != null && pendente.roteado.tipo == FerramentasLive.Tipo.EXTERNA) {
            if (sessaoLive != null) {
                sessaoLive.enviarTextoSistema("[aviso interno] O Rosielson confirmou na tela: "
                        + pendente.roteado.descricao + ". Avise que está fazendo.");
            }
            executarExterna(pendente.roteado, texto -> {
                if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                        "[aviso interno] " + texto + " Conte ao Rosielson em uma frase curta.");
            });
            return;
        }
        if (sessaoLive != null) {
            sessaoLive.enviarTextoSistema("[aviso interno] O Rosielson confirmou na tela e a edição "
                    + "começou: " + pendente.comando.descricao + ". Avise que está processando.");
        }
        executarComando(pendente.comando);
    }

    private void cancelarPendenteLive() {
        FerramentasLive.Pendente pendente = pendenteLive;
        pendenteLive = null;
        fecharDialogoConfirmacao();
        mostrarStatus("Cancelado. Pode pedir de outro jeito.");
        if (sessaoLive != null && pendente != null) {
            String oQue = pendente.roteado != null && !pendente.roteado.descricao.isEmpty()
                    ? pendente.roteado.descricao : pendente.comando.descricao;
            sessaoLive.enviarTextoSistema("[aviso interno] O Rosielson cancelou na tela o pedido ("
                    + oQue + "). Confirme o cancelamento em uma frase curta.");
        }
    }

    /** Rótulo do modo de inteligência em uso, sem deixar dúvida na tela. */
    private void atualizarEstadoLive() {
        if (estadoLive == null) return;
        runOnUiThread(() -> {
            String texto;
            String cor;
            if (liveAtivo && livePausado) {
                texto = "⏸️ Inteligência completa pausada (microfone desligado)";
                cor = "#FF5C7A";
            } else if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                texto = "🧠 Inteligência completa ativa — conversa igual à do PC (Gemini Live)";
                cor = "#38E1FF";
            } else if (liveAtivo) {
                texto = "🧠 Conectando à inteligência completa...";
                cor = "#8B7CFF";
            } else if (lerChave() == null) {
                texto = "Modo reserva: comandos básicos e conversa simples. "
                        + "Cole a chave do Google abaixo para a inteligência completa, igual à do PC.";
                cor = "#FFB23F";
            } else if (snapshotRede().semRedeConfirmado()) {
                texto = "Sem rede: modo reserva. O Android não encontrou Wi-Fi nem dados móveis.";
                cor = "#FFB23F";
            } else if (ultimoDiagnosticoLive != null && !ultimoDiagnosticoLive.sucesso) {
                texto = "A última ligação Live falhou: " + ultimoDiagnosticoLive.mensagemUsuario
                        + ". Toque em Testar a voz para ver a etapa exata.";
                cor = "#FFB23F";
            } else {
                texto = "Inteligência completa pronta: toque no personagem no topo para ligar (Gemini Live).";
                cor = "#38E1FF";
            }
            estadoLive.setText(texto);
            estadoLive.setTextColor(Color.parseColor(cor));
            if (botaoReconectarLive != null) {
                boolean mostrar = !liveAtivo && ultimoDiagnosticoLive != null
                        && !ultimoDiagnosticoLive.sucesso && lerChave() != null;
                botaoReconectarLive.setVisibility(mostrar ? View.VISIBLE : View.GONE);
            }
        });
    }

    /** Medidor do microfone na tela (atualiza no máximo a cada 100 ms). */
    private void atualizarMedidorMic(double nivel) {
        if (medidorMic == null) return;
        long agora = System.currentTimeMillis();
        if (agora - ultimoMedidorMs < 100) return;
        ultimoMedidorMs = agora;
        int valor = (int) Math.round(Math.max(0, Math.min(1, nivel)) * 100);
        runOnUiThread(() -> medidorMic.setProgress(valor));
    }

    private void ligarConversa() {
        if (!temPermissaoMic()) {
            pedirPermissaoMic(true);
            return;
        }
        if (!reconhecedorDisponivel()) {
            avisarReconhecedorIndisponivel();
            return;
        }
        jarvisLigadoPeloUsuario = true;
        conversa.ligar(System.currentTimeMillis());
        errosSeguidos = 0;
        falhasPronto = 0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        atualizarEstadoUI();
        RegistroErros.evento(this, "escuta", "modo conversa ligado (exigirNome=" + conversa.exigirNome() + ")");
        String motivoModo = motivoReservaAtual;
        if (motivoModo == null || motivoModo.trim().isEmpty()) {
            SnapshotRede foto = snapshotRede();
            motivoModo = lerChave() == null
                    ? "Estou no modo simples porque falta a chave do Google. "
                    : foto.semRedeConfirmado()
                            ? "Estou no modo simples porque o celular está sem rede agora: "
                                    + "o Android não encontrou Wi-Fi nem dados móveis. "
                            : "Estou no modo simples porque a ligação com o Google não confirmou agora. "
                                    + "Toque em Testar a voz para ver a etapa exata. ";
        }
        motivoReservaAtual = null;
        RegistroErros.evento(this, "modo", "conversa reserva ligada: " + motivoModo.trim());
        falar(motivoModo + (conversa.exigirNome()
                ? "Estou ouvindo, pode falar. Chame por Mix e peça, por exemplo: Mix, tira as pausas."
                : "Estou ouvindo, pode falar. Pode pedir direto, por exemplo: tira as pausas."));
    }

    private void desligarConversa() {
        jarvisLigadoPeloUsuario = false;
        geracaoRetryCota++; // ele desligou: cancela a tentativa automática da Live
        liveCaiuPorRede = false;
        geracaoReconexaoRede++;
        fecharDialogoConfirmacao();
        conversa.desligar();
        pararEscuta();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        atualizarEstadoUI();
        falar("Mix desligado. O microfone fechou.");
        mostrarStatus("Mix desligado. Toque no personagem no topo para conversar.");
    }

    private void alternarPausa() {
        RegistroErros.evento(this, "pausa", "motivo=toque (botão ou toque longo no personagem)");
        EstadoBolha.cancelarApontamento();
        if (liveAtivo) {
            if (pausaConversaLive) {
                pausaConversaLive = false;
                if (sessaoLive != null) sessaoLive.enviarTextoSistema(
                        "[aviso interno] O Rosielson voltou (tocou no botão). Diga \"Voltei, pode falar\".");
                mostrarStatus("Conversa retomada. Pode falar, Rosielson.");
                atualizarEstadoUI();
            } else if (livePausado) retomarLive();
            else pausarLive();
            return;
        }
        if (conversa.pausadoConversa()) {
            conversa.retomarConversa(System.currentTimeMillis());
            atualizarEstadoUI();
            falar("Voltei, Rosielson. Pode falar.");
        } else if (conversa.estado() == Conversa.Estado.PAUSADO) {
            conversa.retomar(System.currentTimeMillis());
            atualizarEstadoUI();
            falar("Voltei a ouvir. Pode falar.");
        } else if (conversa.ativa()) {
            pausarConversa();
        }
    }

    private void pausarConversa() {
        fecharDialogoConfirmacao();
        conversa.pausar();
        pararEscuta();
        atualizarEstadoUI();
        falar("Tá bom, parei de ouvir. Toque em Voltar a ouvir quando quiser.");
    }

    /** Área do vídeo só aparece quando há vídeo escolhido ou resultado. */
    private void atualizarAreaVideo() {
        if (areaVideo == null || toqueVideo == null) return;
        boolean temVideo = (videoAtual != null && videoAtual.exists()) || ultimoResultado != null;
        areaVideo.setVisibility(temVideo ? View.VISIBLE : View.GONE);
        toqueVideo.setVisibility(temVideo ? View.GONE : View.VISIBLE);
    }

    /** Executa a intenção que ele escolheu na pergunta de sugestão. */
    private void executarIntencaoEscolhida(Intencao.Tipo tipo) {
        ComandoVoz.Resultado r = new ComandoVoz.Resultado();
        switch (tipo) {
            case EDITAR_VIDEO:
                r.acao = ComandoVoz.Acao.EDITAR_SEM_LEGENDA;
                r.descricao = "Editar sem legenda (pausas + áudio) para você aprovar antes da legenda";
                break;
            case TIRAR_PAUSAS:
                r.acao = ComandoVoz.Acao.TIRAR_PAUSAS;
                r.descricao = "Tirar as pausas do vídeo";
                break;
            case MELHORAR_AUDIO:
                r.acao = ComandoVoz.Acao.MELHORAR_AUDIO;
                r.descricao = "Melhorar o áudio (volume equilibrado)";
                break;
            case LEGENDA:
                r.acao = ComandoVoz.Acao.COLOCAR_LEGENDA;
                r.descricao = "Colocar a legenda (branca ficando amarela na fala)";
                break;
            case TUDO:
                r.acao = ComandoVoz.Acao.TUDO;
                r.descricao = "Fazer tudo de uma vez: pausas, áudio e legenda";
                break;
            case PREVIA:
                r.acao = ComandoVoz.Acao.PREVIA;
                r.descricao = "Gerar a prévia leve (720p)";
                break;
            case ASSISTIR:
                r.acao = ComandoVoz.Acao.ASSISTIR;
                r.descricao = "Assistir o resultado";
                break;
            case COMPARTILHAR:
                r.acao = ComandoVoz.Acao.COMPARTILHAR;
                r.descricao = "Compartilhar o vídeo";
                break;
            case ESCOLHER_VIDEO:
                r.acao = ComandoVoz.Acao.ESCOLHER_VIDEO;
                r.descricao = "Escolher outro vídeo";
                break;
            case CORTAR:
                falar("Beleza. Me diz os tempos: corta de 10 a 20 segundos, por exemplo.");
                return;
            case HORAS:
                falar("Agora são " + horaAgoraFalada() + ", Rosielson.");
                return;
            case DIA:
                falar("Hoje é " + dataHojeFalada() + ", Rosielson.");
                return;
            case GITHUB:
                tentarComandoGeral("o que mudou no github");
                return;
            case ATUALIZAR:
                tentarComandoGeral("se atualiza");
                return;
            case MUSE_CHAMAR:
                tentarComandoGeral("chama a muse");
                return;
            case LANTERNA:
                tentarComandoGeral("liga a lanterna");
                return;
            case LER_TELA:
                tentarComandoGeral("le a tela");
                return;
            default:
                falar("Beleza, Rosielson. Me diz com mais detalhe o que você quer: "
                        + Intencao.nomeFalado(tipo) + "?");
                return;
        }
        executarAcaoRapidaConversa(r);
    }

    private void atualizarEstadoUI() {
        runOnUiThread(() -> {
            if (estadoConversa == null) return;
            String rotulo;
            String cor;
            if (liveAtivo) {
                if (pausaConversaLive) { rotulo = "●  PAUSADO — FALANDO COM OUTRA PESSOA"; cor = "#FFB23F"; }
                else if (livePausado) { rotulo = "●  PAUSADO — MICROFONE DESLIGADO"; cor = "#FF5C7A"; }
                else if (liveConectando || sessaoLive == null || !sessaoLive.conectada()) {
                    rotulo = "●  CONECTANDO..."; cor = "#8B7CFF";
                } else if (falandoLive) { rotulo = "●  FALANDO... PODE FALAR POR CIMA"; cor = "#FFB23F"; }
                else if (pendenteLive != null) { rotulo = "●  OUVINDO — DIZ SIM OU NÃO"; cor = "#38E1FF"; }
                else if (ocupado) { rotulo = "●  EDITANDO O VÍDEO..."; cor = "#8B7CFF"; }
                else { rotulo = "●  OUVINDO — PODE FALAR"; cor = "#38E1FF"; }
            } else if (pensandoTransitorio && conversa.podeOuvirAgora()) {
                rotulo = "●  PENSANDO...";
                cor = "#8B7CFF";
            } else {
                switch (conversa.estado()) {
                    case OUVINDO: rotulo = "●  OUVINDO — PODE FALAR"; cor = "#38E1FF"; break;
                    case AGUARDANDO_CONFIRMACAO: rotulo = "●  OUVINDO — DIZ SIM OU NÃO"; cor = "#38E1FF"; break;
                    case PENSANDO: rotulo = "●  PENSANDO..."; cor = "#8B7CFF"; break;
                    case EXECUTANDO: rotulo = "●  EDITANDO O VÍDEO... PODE FALAR"; cor = "#8B7CFF"; break;
                    case FALANDO: rotulo = "●  FALANDO... PODE FALAR POR CIMA"; cor = "#FFB23F"; break;
                    case PAUSADO: rotulo = "●  PAUSADO — MICROFONE DESLIGADO"; cor = "#FF5C7A"; break;
                    case PAUSADO_CONVERSA: rotulo = "●  PAUSADO — FALANDO COM OUTRA PESSOA"; cor = "#FFB23F"; break;
                    default: rotulo = "●  MODO CONVERSA DESLIGADO"; cor = "#8FA3BF"; break;
                }
            }
            estadoConversa.setText(rotulo);
            estadoConversa.setTextColor(Color.parseColor(cor));
            atualizarAreaVideo();
            if (medidorMic != null) {
                // Visível em toda escuta (Live, conversa e apertar-para-falar):
                // é a prova de que a voz dele está chegando ao microfone.
                medidorMic.setVisibility(liveAtivo || conversa.ativa() || ouvindoClassico
                        ? View.VISIBLE : View.GONE);
            }
            if (botaoPermissaoMic != null) {
                botaoPermissaoMic.setVisibility(temPermissaoMic() ? View.GONE : View.VISIBLE);
                if (!temPermissaoMic()) {
                    boolean podePedir = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                            || !getSharedPreferences("jarvisvideo", MODE_PRIVATE).getBoolean("mic_ja_pedido", false);
                    botaoPermissaoMic.setText(podePedir ? "🎤  Permitir o microfone" : "⚙️  Abrir Ajustes do app");
                }
            }
            if (liveAtivo) {
                botaoPausar.setVisibility(View.VISIBLE);
                botaoPausar.setText(pausaConversaLive ? "▶️  Voltar a conversa"
                        : livePausado ? "▶️  Voltar a ouvir" : "⏸️  Não perturbe");
                botaoFalar.setEnabled(false);
                botaoFalar.setAlpha(0.45f);
                mostrarDicaNome(false);
            } else if (conversa.ativa()) {
                botaoPausar.setVisibility(View.VISIBLE);
                botaoPausar.setText(conversa.pausadoConversa() ? "▶️  Voltar a conversa"
                        : conversa.estado() == Conversa.Estado.PAUSADO
                        ? "▶️  Voltar a ouvir" : "⏸️  Não perturbe");
                botaoFalar.setEnabled(false);
                botaoFalar.setAlpha(0.45f);
            } else {
                botaoPausar.setVisibility(View.GONE);
                botaoFalar.setEnabled(true);
                botaoFalar.setAlpha(1f);
                mostrarDicaNome(false);
            }
            atualizarOrb();
        });
    }

    /** O personagem da tela acompanha o estado: ouvindo/pensando/falando/pausado. */
    private void atualizarOrb() {
        atualizarBolha();
        // Estado do personagem da tela principal (mesma lógica da bolinha).
        boolean ligado = liveAtivo || conversa.ativa();
        boolean pausado = liveAtivo ? (livePausado || pausaConversaLive)
                : (conversa.estado() == Conversa.Estado.PAUSADO
                        || conversa.estado() == Conversa.Estado.PAUSADO_CONVERSA);
        boolean falando = liveAtivo ? falandoLive : falandoAgora;
        boolean conectando = liveAtivo
                && (liveConectando || sessaoLive == null || !sessaoLive.conectada());
        estadoTela = olhandoTela
                ? EstadoBolha.Estado.OLHANDO_TELA
                : EstadoBolha.deSessao(ligado, conectando, falando, pausado,
                        ocupado || pensandoTransitorio);
        if (orb == null) return;
        if (liveAtivo) {
            OrbAnimacao.EstadoVisual visual;
            if (livePausado) visual = OrbAnimacao.EstadoVisual.PAUSADO;
            else if (falandoLive) visual = OrbAnimacao.EstadoVisual.FALANDO;
            else if (pendenteLive != null) visual = OrbAnimacao.EstadoVisual.AGUARDANDO;
            else if (ocupado || liveConectando) visual = OrbAnimacao.EstadoVisual.PENSANDO;
            else visual = OrbAnimacao.EstadoVisual.OUVINDO;
            orb.definirEstadoVisual(visual);
            return;
        }
        orb.definirEstadoVisual(OrbAnimacao.estadoVisual(
                conversa.estado(), pensandoTransitorio, ouvindoClassico, falandoAgora, ocupado));
    }

    /** Imagem do personagem para a tela principal (assets/personagem.png). */
    private android.graphics.Bitmap carregarBitmapPersonagemTela() {
        return bitmapPoseTela(PersonagemFlutuante.Pose.BASE, false);
    }

    /** Sprites do personagem desenhado para a tela principal e o mini do topo. */
    private android.graphics.Bitmap bitmapPoseTela(PersonagemFlutuante.Pose pose,
                                                   boolean espelhado) {
        String arquivo = PersonagemFlutuante.arquivoPose(pose, espelhado);
        android.graphics.Bitmap pronto = spritesTela.get(arquivo);
        if (pronto != null) return pronto;
        try (java.io.InputStream entrada = getAssets().open(arquivo)) {
            pronto = android.graphics.BitmapFactory.decodeStream(entrada);
        } catch (Exception e) {
            pronto = null;
        }
        if (pronto == null && !arquivo.equals("personagem.png")) {
            pronto = bitmapPoseTela(PersonagemFlutuante.Pose.BASE, false);
        }
        if (pronto != null) spritesTela.put(arquivo, pronto);
        return pronto;
    }

    /** Sprite de um gesto de espera para a tela (null = só transformação). */
    private android.graphics.Bitmap bitmapEsperaTela(EsperaPersonagem.GestoEspera gesto) {
        String arquivo = EsperaPersonagem.arquivoSprite(gesto);
        if (arquivo == null) return null;
        android.graphics.Bitmap pronto = spritesTela.get(arquivo);
        if (pronto != null) return pronto;
        try (java.io.InputStream entrada = getAssets().open(arquivo)) {
            pronto = android.graphics.BitmapFactory.decodeStream(entrada);
        } catch (Exception e) {
            pronto = null; // asset ainda não entregue: transformação cobre
        }
        if (pronto != null) spritesTela.put(arquivo, pronto);
        return pronto;
    }

    /** Laço de animação do personagem da tela principal (50 ms). */
    private void iniciarAnimacaoTela() {
        if (corpoTela == null || animacaoTela != null) return;
        animacaoTela = new Runnable() {
            @Override public void run() {
                animarPersonagemTela();
                handler.postDelayed(this, 50);
            }
        };
        handler.post(animacaoTela);
    }

    private void pararAnimacaoTela() {
        if (animacaoTela != null) {
            handler.removeCallbacks(animacaoTela);
            animacaoTela = null;
        }
    }

    private void animarPersonagemTela() {
        if (corpoTela == null) return;
        long agora = System.currentTimeMillis();
        double t = (agora - inicioAnimacaoTelaMs) / 1000.0;
        PersonagemFlutuante.Expressao expressao = PersonagemFlutuante.expressao(estadoTela);
        // Espera natural (2.2.1): só ocioso de verdade; fala dele ou
        // do Mix cancela o gesto na hora (olhar de frente, atento).
        boolean conversaAtiva = estadoTela != EstadoBolha.Estado.OUVINDO;
        if (EstadoBolha.nivelMic() > 0.12 || EstadoBolha.amplitudeFala() > 0.04) {
            maquinaEsperaTela.registrarAtividade(agora);
        }
        EsperaPersonagem.GestoEspera gestoEspera =
                maquinaEsperaTela.atualizar(agora, conversaAtiva, false);
        if (gestoEspera != gestoEsperaTelaAnterior) {
            RegistroErros.evento(this, "espera",
                    "gesto de espera (tela): " + gestoEsperaTelaAnterior + " -> " + gestoEspera
                            + " (ocioso=" + (maquinaEsperaTela.ociosoMs(agora) / 1000) + "s)");
            gestoEsperaTelaAnterior = gestoEspera;
        }
        double[] transformEspera = EsperaPersonagem.transformacao(
                gestoEspera, maquinaEsperaTela.progresso(agora));
        double balanco = expressao.balancoAmpGraus
                * Math.sin(t * 2 * Math.PI * 1000.0 / expressao.balancoPeriodoMs);
        corpoTela.setRotation((float) (expressao.inclinacaoGraus + balanco + transformEspera[0]));
        double escala = 1.0 + expressao.respiracaoEscala * Math.sin(t * 2 * Math.PI / 3.4);
        corpoTela.setScaleX((float) escala);
        corpoTela.setScaleY((float) (escala * transformEspera[1]));
        corpoTela.setTranslationX((float) (transformEspera[3] * corpoTela.getWidth()));
        double amplitude = expressao.bocaAtiva ? EstadoBolha.amplitudeFala() : 0;
        aberturaBocaTela = PersonagemFlutuante.aberturaBoca(amplitude, aberturaBocaTela);
        if (bocaTela != null) bocaTela.definirAbertura(aberturaBocaTela);
        if (bocaTopo != null) bocaTopo.definirAbertura(aberturaBocaTela);
        // Gestos com os braços do desenho (2.1.9): troca o sprite
        // no centro e no mini do topo, no ritmo das frases. Na
        // espera, o sprite do gesto de espera tem prioridade.
        PersonagemFlutuante.Gesto gesto = PersonagemFlutuante.gestoPara(
                estadoTela, false, EstadoBolha.gestoEspecial());
        PersonagemFlutuante.Pose pose =
                PersonagemFlutuante.posePara(gesto, (t * 1.3) % 1.0, -1);
        android.graphics.Bitmap spriteEspera = bitmapEsperaTela(gestoEspera);
        String arquivoEspera = spriteEspera != null
                ? EsperaPersonagem.arquivoSprite(gestoEspera) : null;
        if (arquivoEspera != null) {
            if (!arquivoEspera.equals(spriteEsperaTelaAtual)) {
                spriteEsperaTelaAtual = arquivoEspera;
                if (imagemTelaPersonagem != null) {
                    imagemTelaPersonagem.setImageBitmap(spriteEspera);
                    imagemTelaPersonagem.setAlpha(0.82f);
                    imagemTelaPersonagem.animate().alpha(1f).setDuration(140).start();
                }
                if (imagemTopo != null) imagemTopo.setImageBitmap(spriteEspera);
            }
            PersonagemFlutuante.Pose poseEspera =
                    PersonagemFlutuante.poseParaEspera(gestoEspera);
            if (bocaTela != null) bocaTela.definirPose(poseEspera);
            if (bocaTopo != null) bocaTopo.definirPose(poseEspera);
        } else {
            if (spriteEsperaTelaAtual != null) {
                spriteEsperaTelaAtual = null;
                poseTelaAtual = null; // força voltar ao sprite da pose
            }
            if (pose != poseTelaAtual) {
                android.graphics.Bitmap sprite = bitmapPoseTela(pose, false);
                if (sprite != null) {
                    if (imagemTelaPersonagem != null) {
                        imagemTelaPersonagem.setImageBitmap(sprite);
                        imagemTelaPersonagem.setAlpha(0.82f);
                        imagemTelaPersonagem.animate().alpha(1f).setDuration(140).start();
                    }
                    if (imagemTopo != null) imagemTopo.setImageBitmap(sprite);
                }
                if (bocaTela != null) bocaTela.definirPose(pose);
                if (bocaTopo != null) bocaTopo.definirPose(pose);
                poseTelaAtual = pose;
            }
        }
        if (gesto == PersonagemFlutuante.Gesto.COMEMORANDO) {
            corpoTela.setTranslationY(
                    (float) (-Math.abs(Math.sin(t * Math.PI * 3)) * dp(8)));
        } else if (estadoTela == EstadoBolha.Estado.FALANDO) {
            corpoTela.setTranslationY((float) (Math.sin(t * 2 * Math.PI * 2.2) * dp(1)));
        } else {
            corpoTela.setTranslationY((float) (transformEspera[2] * corpoTela.getHeight()));
        }
    }

    // ---------- bolinha flutuante (2.1.4) ----------

    /**
     * Esfera-botão do topo (2.1.4): acesa e pulsando com o Mix ligado,
     * apagada e lenta com ele desligado. Toque liga/desliga de verdade
     * (microfone abre e a conversa começa).
     */
    private void atualizarBotaoTopo() {
        if (botaoTopo == null) return;
        boolean ligado = liveAtivo || conversa.ativa();
        boolean pausado = liveAtivo ? (livePausado || pausaConversaLive)
                : (conversa.estado() == Conversa.Estado.PAUSADO
                        || conversa.estado() == Conversa.Estado.PAUSADO_CONVERSA);
        android.graphics.drawable.GradientDrawable anel = new android.graphics.drawable.GradientDrawable();
        anel.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        anel.setColor(0xFF0B1220);
        anel.setStroke(dp(ligado ? 3 : 1), Color.parseColor(
                pausado ? "#FFB23F" : ligado ? "#38E1FF" : "#3A4A63"));
        botaoTopo.setBackground(anel);
        if (orbTopo != null) {
            orbTopo.definirEstadoVisual(!ligado ? OrbAnimacao.EstadoVisual.ESPERA
                    : pausado ? OrbAnimacao.EstadoVisual.PAUSADO
                    : (liveAtivo && falandoLive) || falandoAgora ? OrbAnimacao.EstadoVisual.FALANDO
                    : OrbAnimacao.EstadoVisual.OUVINDO);
            orbTopo.setAlpha(ligado ? 1f : 0.45f);
        }
        if (rotuloTopo != null) {
            rotuloTopo.setText(pausado ? "PAUSADO" : ligado ? "LIGADO" : "DESLIGADO");
            rotuloTopo.setTextColor(Color.parseColor(
                    pausado ? "#FFB23F" : ligado ? "#38E1FF" : "#8FA3BF"));
        }
    }

    /** A bolinha está habilitada nas configurações (voz ou tela)? */
    private boolean bolinhaHabilitada() {
        return getSharedPreferences("jarvisvideo", MODE_PRIVATE).getBoolean("bolinha_ativa", true);
    }

    /**
     * Mantém o serviço de microfone e a bolinha em sincronia (2.1.6):
     * o SERVIÇO de microfone segue o Mix LIGADO pelo usuário e só
     * para quando ele desliga — queda/reconexão da Live nunca derruba
     * o serviço (derrubar em segundo plano calava o microfone, e só
     * tocar na bolinha "acordava" a escuta). A bolinha VISUAL é
     * separada: aparece com a permissão de sobreposição + modo
     * flutuante habilitado.
     */
    private void atualizarBolha() {
        runOnUiThread(() -> {
            boolean ligado = liveAtivo || conversa.ativa();
            boolean pausado = liveAtivo ? (livePausado || pausaConversaLive)
                    : (conversa.estado() == Conversa.Estado.PAUSADO
                            || conversa.estado() == Conversa.Estado.PAUSADO_CONVERSA);
            boolean falando = liveAtivo ? falandoLive : falandoAgora;
            boolean conectando = liveAtivo
                    && (liveConectando || sessaoLive == null || !sessaoLive.conectada());
            EstadoBolha.definir(olhandoTela
                    ? EstadoBolha.Estado.OLHANDO_TELA
                    : EstadoBolha.deSessao(
                            ligado, conectando, falando, pausado, ocupado || pensandoTransitorio));
            EstadoBolha.definirFlutuanteHabilitado(bolinhaHabilitada());
            // Visual flutuante (2.1.8): personagem/bolinha, tamanho e sons.
            android.content.SharedPreferences prefsPersonagem =
                    getSharedPreferences("jarvisvideo", MODE_PRIVATE);
            EstadoBolha.definirEstiloPersonagem(
                    prefsPersonagem.getBoolean("flutuante_personagem", true));
            EstadoBolha.definirAlturaPersonagemDp(
                    prefsPersonagem.getInt("personagem_altura_dp",
                            PersonagemFlutuante.ALTURA_PADRAO_DP));
            EstadoBolha.definirSonsEfeito(prefsPersonagem.getBoolean("sons_efeito", true));
            boolean deveManterServico = EstadoBolha.deveManterServicoMic(jarvisLigadoPeloUsuario);
            // 2.1.7: a flag local segue o serviço de verdade — se o
            // FGS caiu na subida, ela não pode fingir que está vivo.
            if (bolhaAtiva && !ServicoBolha.estaRodando()) {
                bolhaAtiva = false;
                RegistroErros.evento(this, "bolha",
                        "serviço de microfone não está rodando (flag sincronizada)");
            }
            if (deveManterServico && !bolhaAtiva) {
                if (emPrimeiroPlano) {
                    bolhaAtiva = ServicoBolha.iniciar(this);
                    if (bolhaAtiva) {
                        pedirPermissaoNotificacoesSePreciso();
                        RegistroErros.evento(this, "bolha",
                                "serviço de microfone iniciado com o app em primeiro plano"
                                        + " (bolinha=" + (ServicoBolha.bolinhaVisivel()
                                                ? "visível" : "ainda não visível") + ")");
                    } else {
                        RegistroErros.evento(this, "bolha",
                                "serviço de microfone RECUSADO pelo Android ao ligar");
                    }
                } else {
                    // Não deveria acontecer (o serviço sobe ao ligar, em
                    // primeiro plano); se acontecer, o diagnóstico mostra.
                    RegistroErros.evento(this, "bolha",
                            "serviço de microfone parado com o Mix ligado em segundo plano");
                }
            }
            if (deveManterServico && bolhaAtiva) {
                // 2.1.7: com o serviço já rodando, ligar/desligar o
                // flutuante ou conceder a permissão tem que montar/
                // remover a janela NA HORA — sem isto a bolinha nunca
                // aparecia e a confirmação saía mesmo assim (2.1.6).
                EstadoBolha.solicitarSincroniaBolha();
            }
            if (!deveManterServico && acompanhamentoAtivo) {
                pararAcompanhamento(false);
            }
            if (!deveManterServico && bolhaAtiva) {
                bolhaAtiva = false;
                ServicoBolha.parar(this);
                RegistroErros.evento(this, "bolha",
                        "serviço de microfone parado (Mix desligado pelo usuário)");
            }
            if (ligado && bolinhaHabilitada() && !ServicoBolha.permissaoConcedida(this)
                    && !bolhaOferecida && emPrimeiroPlano && !destruida) {
                bolhaOferecida = true;
                oferecerPermissaoBolha();
            }
            atualizarBotaoBolha();
            atualizarBotaoTopo();
        });
    }

    /** Explica e pede a permissão de aparecer sobre outros aplicativos. */
    private void oferecerPermissaoBolha() {
        new AlertDialog.Builder(this)
                .setTitle("Personagem flutuante do Mix")
                .setMessage("Para eu continuar ouvindo quando você sair do aplicativo, "
                        + "preciso da permissão de aparecer sobre outros aplicativos. "
                        + "É o meu personagem flutuante, igual às bolinhas do Messenger: "
                        + "você conversa comigo por cima de qualquer tela.\n\n"
                        + "O microfone fica aberto enquanto o personagem estiver visível. "
                        + "Desligando o Mix, ele some e o microfone fecha.\n\n"
                        + "Na tela seguinte, ligue a chave \"Permitir exibição sobre outros "
                        + "aplicativos\" para o Mix e volte.")
                .setPositiveButton("Permitir o personagem", (d, w) -> abrirPermissaoBolha())
                .setNegativeButton("Agora não", null)
                .show();
    }

    private void abrirPermissaoBolha() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Exception ignorado) {}
        }
    }

    /**
     * Sai do aplicativo deixando só a bolinha visível (2.1.5/2.1.7):
     * só sai DEPOIS de confirmar que a janela está de verdade na tela
     * (ServicoBolha.bolinhaVisivel), e a confirmação falada sai junto
     * com essa prova. Se a bolinha não aparecer em ~3 s, ele fica no
     * aplicativo e ouve a verdade — nunca "ativei" sem bolinha.
     */
    private void sairParaModoFlutuante(ConfiguracaoVoz.AcaoBolha acao, boolean falarConfirmacao) {
        // 2.2.3: sempre na thread da tela — quem chama pode estar numa
        // thread de fundo (ferramentas da Live), onde o ValueAnimator
        // do pulo quebra e a saída nunca acontece.
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            runOnUiThread(() -> sairParaModoFlutuante(acao, falarConfirmacao));
            return;
        }
        // 2.1.9: o flutuante só aparece FORA do aplicativo (nunca os
        // dois personagens juntos). A sequência é: o personagem da
        // tela estala e PULA para fora do app; o app sai da frente;
        // o personagem flutuante aparece na outra tela já pousando
        // (estalo + pulo no serviço); a confirmação falada sai com a
        // prova de que ele está visível lá fora.
        EstadoBolha.definirPuloEntradaPendente(true);
        RegistroErros.evento(this, "bolha",
                "saída para o modo flutuante: pulando para fora do aplicativo");
        animarPuloSaidaTela(() -> {
            if (destruida) return;
            moveTaskToBack(true);
            aguardarFlutuanteVisivel(acao, falarConfirmacao);
        });
    }

    /** Pulo de saída do personagem da tela: prepara, pula e some para fora. */
    private void animarPuloSaidaTela(Runnable aoTerminar) {
        if (corpoTela == null) {
            aoTerminar.run();
            return;
        }
        android.animation.ValueAnimator animador =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        animador.setDuration(520);
        animador.addUpdateListener(animacao -> {
            float f = (Float) animacao.getAnimatedValue();
            if (corpoTela == null) return;
            if (f < 0.2f) {
                float preparo = f / 0.2f;
                corpoTela.setScaleY(1f - 0.12f * preparo);
                corpoTela.setScaleX(1f + 0.05f * preparo);
                corpoTela.setTranslationY(0f);
            } else {
                float voo = (f - 0.2f) / 0.8f;
                double arco = PersonagemFlutuante.arcoPulo(voo);
                corpoTela.setTranslationY((float) (-arco * dp(70)));
                float escala = 1f - 0.45f * voo;
                corpoTela.setScaleX(escala);
                corpoTela.setScaleY(escala);
                corpoTela.setAlpha(1f - 0.55f * voo);
            }
        });
        animador.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean terminou = false;
            private void concluir() {
                // 2.2.3: cancelar a animação NÃO cancela a saída — o
                // pulo é enfeite; sair para o flutuante é a função.
                if (terminou) return;
                terminou = true;
                aoTerminar.run();
            }
            @Override public void onAnimationCancel(android.animation.Animator a) {
                concluir();
            }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                concluir();
            }
        });
        try {
            animador.start();
        } catch (Exception e) {
            // Sem animação (thread sem Looper, view morta): sai direto.
            RegistroErros.registrar(this, "bolha: pulo de saída sem animação", e);
            aoTerminar.run();
        }
    }

    /** Pouso de volta: ao reabrir o app, o personagem aterrissa na tela. */
    private void animarPousoTela() {
        if (corpoTela == null) return;
        corpoTela.setAlpha(1f);
        android.animation.ValueAnimator animador =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        animador.setDuration(420);
        animador.addUpdateListener(animacao -> {
            float f = (Float) animacao.getAnimatedValue();
            if (corpoTela == null) return;
            float escala = 0.7f + 0.3f * f;
            corpoTela.setScaleX(escala);
            corpoTela.setScaleY((float) (escala * PersonagemFlutuante.quiquePouso(f)));
            corpoTela.setTranslationY((float) (-PersonagemFlutuante.arcoPulo(f) * dp(26)));
        });
        animador.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (corpoTela != null) {
                    corpoTela.setScaleX(1f);
                    corpoTela.setScaleY(1f);
                    corpoTela.setTranslationY(0f);
                    corpoTela.setAlpha(1f);
                }
            }
        });
        animador.start();
    }

    /**
     * Depois de sair, espera o personagem flutuante aparecer na
     * outra tela e só então confirma falando. Se ele não aparecer,
     * o aplicativo volta para a frente e ele ouve a verdade.
     */
    private void aguardarFlutuanteVisivel(ConfiguracaoVoz.AcaoBolha acao,
                                          boolean falarConfirmacao) {
        final long inicio = System.currentTimeMillis();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (destruida) return;
                if (ServicoBolha.bolinhaVisivel()) {
                    long levou = System.currentTimeMillis() - inicio;
                    RegistroErros.evento(MainActivity.this, "bolha",
                            "personagem flutuante visível fora do app em " + levou
                                    + "ms (pulo de saída concluído)");
                    String confirmacao = ConfiguracaoVoz.confirmacaoBolha(acao);
                    mostrarStatus(confirmacao);
                    if (falarConfirmacao) falarOuAvisarLive(confirmacao);
                    return;
                }
                if (System.currentTimeMillis() - inicio > 5000) {
                    RegistroErros.evento(MainActivity.this, "bolha",
                            "personagem flutuante NÃO apareceu fora do app em 5s:"
                                    + " sobreposição=" + ServicoBolha.permissaoConcedida(MainActivity.this)
                                    + " servicoRodando=" + ServicoBolha.estaRodando()
                                    + " flutuanteHabilitado=" + bolinhaHabilitada()
                                    + "; voltando para o aplicativo");
                    try {
                        Intent volta = new Intent(MainActivity.this, MainActivity.class);
                        volta.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                | Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(volta);
                    } catch (Exception ignorado) {}
                    String falha = ConfiguracaoVoz.falhaBolhaNaoApareceu();
                    mostrarStatus(falha);
                    if (falarConfirmacao) falarOuAvisarLive(falha);
                    return;
                }
                // 2.2.3: se o serviço caiu no caminho, tenta subir de
                // novo antes de desistir (a vigia só monta com ele vivo).
                if (!ServicoBolha.estaRodando() && jarvisLigadoPeloUsuario) {
                    bolhaAtiva = ServicoBolha.iniciar(MainActivity.this);
                }
                EstadoBolha.solicitarSincroniaBolha();
                handler.postDelayed(this, 150);
            }
        }, 200);
    }

    // ---------- fluxo guiado "permitir tudo" (2.1.5) ----------

    private PermissoesFluxo.Estado estadoPermissoesAtual() {
        boolean notificacoes = Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED;
        return new PermissoesFluxo.Estado(
                temPermissaoMic(),
                notificacoes,
                ServicoBolha.permissaoConcedida(this),
                ServicoCaptura.temToken());
    }

    private void atualizarPermissoesUI() {
        if (estadoPermissoesView == null) return;
        PermissoesFluxo.Estado e = estadoPermissoesAtual();
        StringBuilder sb = new StringBuilder();
        for (PermissoesFluxo.Permissao p : PermissoesFluxo.Permissao.values()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(PermissoesFluxo.linhaEstado(p, e.concedida(p)));
        }
        estadoPermissoesView.setText(sb.toString());
    }

    /** "Permitir tudo": conduz as permissões uma a uma, pulando as concedidas. */
    private void iniciarFluxoPermitirTudo() {
        if (fluxoPermitirTudoAtivo) return;
        fluxoPermitirTudoAtivo = true;
        RegistroErros.evento(this, "permissoes", "fluxo \"permitir tudo\" iniciado");
        falarOuAvisarLive("Vamos liberar tudo, Rosielson. O Android pede um toque seu em cada "
                + "permissão sensível — eu abro cada tela na sua frente, uma depois da outra, "
                + "e pulo o que já está liberado.");
        avancarFluxoPermitirTudo();
    }

    private void avancarFluxoPermitirTudo() {
        if (!fluxoPermitirTudoAtivo || destruida) return;
        PermissoesFluxo.Permissao proxima = PermissoesFluxo.proxima(estadoPermissoesAtual());
        etapaPermitirTudo = proxima;
        atualizarPermissoesUI();
        if (proxima == null) {
            concluirFluxoPermitirTudo();
            return;
        }
        RegistroErros.evento(this, "permissoes", "permitir tudo: pedindo " + proxima);
        falarOuAvisarLive(PermissoesFluxo.orientacao(proxima));
        switch (proxima) {
            case MICROFONE:
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                        COD_PERMISSAO_FLUXO_MIC);
                break;
            case NOTIFICACOES:
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        COD_PERMISSAO_FLUXO_NOTIF);
                break;
            case BOLINHA:
                abrirPermissaoBolha(); // o onResume avança o fluxo
                break;
            case TELA:
                try {
                    MediaProjectionManager mpm = (MediaProjectionManager)
                            getSystemService(MEDIA_PROJECTION_SERVICE);
                    if (mpm == null) throw new Exception("sem serviço de captura");
                    fluxoTelaPermitirTudo = true;
                    // 2.1.6: tela inteira preselecionada também no "permitir tudo".
                    Intent pedidoTela = CapturaLogica.usarConfigTelaInteira(
                                    android.os.Build.VERSION.SDK_INT)
                            ? mpm.createScreenCaptureIntent(
                                    android.media.projection.MediaProjectionConfig
                                            .createConfigForDefaultDisplay())
                            : mpm.createScreenCaptureIntent();
                    dialogoTelaAberto = true;
                    startActivityForResult(pedidoTela, COD_CAPTURA_TELA);
                } catch (Exception e) {
                    RegistroErros.registrar(this, "permitir tudo (tela)", e);
                    concluirFluxoPermitirTudo();
                }
                break;
        }
    }

    private void concluirFluxoPermitirTudo() {
        fluxoPermitirTudoAtivo = false;
        etapaPermitirTudo = null;
        fluxoTelaPermitirTudo = false;
        atualizarPermissoesUI();
        atualizarBolha();
        String resumo = PermissoesFluxo.resumoFalado(estadoPermissoesAtual());
        RegistroErros.evento(this, "permissoes", "permitir tudo concluído: " + resumo);
        mostrarStatus(resumo);
        falarOuAvisarLive(resumo);
    }

    /** Pedido local de "permitir tudo" por voz. True se reconheceu. */
    private boolean tentarPermitirTudo(String pedido) {
        if (!PermissoesFluxo.querPermitirTudo(pedido)) return false;
        iniciarFluxoPermitirTudo();
        return true;
    }

    private void atualizarBotaoBolha() {
        if (botaoBolha == null) return;
        boolean permitida = ServicoBolha.permissaoConcedida(this);
        botaoBolha.setText(permitida
                ? (bolinhaHabilitada() ? "🫧  Modo flutuante: ligado" : "🫧  Modo flutuante: desligado")
                : "🫧  Permitir o modo flutuante");
        android.content.SharedPreferences prefs =
                getSharedPreferences("jarvisvideo", MODE_PRIVATE);
        if (botaoPersonagem != null) {
            botaoPersonagem.setText(prefs.getBoolean("flutuante_personagem", true)
                    ? "🧍  Personagem flutuante: ligado (toque para a bolinha)"
                    : "🫧  Bolinha flutuante: ligada (toque para o personagem)");
        }
        if (botaoSons != null) {
            botaoSons.setText(prefs.getBoolean("sons_efeito", true)
                    ? "🔔  Sons de efeito: ligados"
                    : "🔕  Sons de efeito: desligados");
        }
    }

    // ---------- configurações por voz (2.1.4) ----------

    /** Tenta o parser de configurações por voz. True se reconheceu e aplicou. */
    private boolean tentarConfiguracaoVoz(String pedido) {
        ConfiguracaoVoz.Resultado c = ConfiguracaoVoz.interpretar(pedido);
        if (c.tipo == ConfiguracaoVoz.Tipo.DESCONHECIDO) return false;
        RegistroErros.evento(this, "config-voz", c.tipo + " -> " + c.valor
                + " para \"" + resumir(pedido, 60) + "\"");
        String confirmacao = aplicarConfiguracao(c);
        mostrarStatus(confirmacao);
        falar(confirmacao);
        return true;
    }

    /** Aplica a configuração e devolve a confirmação falada. */
    private String aplicarConfiguracao(ConfiguracaoVoz.Resultado c) {
        switch (c.tipo) {
            case BOLINHA: {
                boolean ligar = "ligar".equals(c.valor);
                boolean permissao = ServicoBolha.permissaoConcedida(this);
                // 2.1.7: "já ativa" é a JANELA visível, não o serviço
                // rodando — serviço vivo sem janela não é modo flutuante.
                ConfiguracaoVoz.AcaoBolha acao = ConfiguracaoVoz.acaoBolha(
                        ligar, permissao, ServicoBolha.bolinhaVisivel());
                getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                        .edit().putBoolean("bolinha_ativa", ligar).apply();
                switch (acao) {
                    case PEDIR_PERMISSAO:
                        // Sem permissão: pergunta o "sim" por voz; o sim abre
                        // direto a tela certa do sistema (sem caçar Ajustes).
                        bolhaOferecida = true;
                        aguardandoSimPermissaoBolha = true;
                        RegistroErros.evento(this, "bolha",
                                "modo flutuante pedido sem permissão: aguardando o sim por voz");
                        return ConfiguracaoVoz.confirmacaoBolha(acao);
                    case ATIVAR_E_SAIR:
                    case JA_ATIVA_SAIR:
                        atualizarBolha();
                        // A confirmação final só sai com a bolinha visível
                        // de verdade; aqui volta só a fala de espera.
                        sairParaModoFlutuante(acao, true);
                        return ConfiguracaoVoz.ativandoBolha();
                    case DESATIVAR:
                    default:
                        atualizarBolha();
                        return ConfiguracaoVoz.confirmacaoBolha(acao);
                }
            }
            case PERSONAGEM: {
                android.content.SharedPreferences prefs =
                        getSharedPreferences("jarvisvideo", MODE_PRIVATE);
                switch (c.valor) {
                    case "bolinha":
                        prefs.edit().putBoolean("flutuante_personagem", false).apply();
                        break;
                    case "personagem":
                        prefs.edit().putBoolean("flutuante_personagem", true).apply();
                        break;
                    case "menor":
                    case "maior": {
                        int atual = prefs.getInt("personagem_altura_dp",
                                PersonagemFlutuante.ALTURA_PADRAO_DP);
                        int novo = PersonagemFlutuante.tamanhoAjustado(
                                atual, "maior".equals(c.valor));
                        prefs.edit().putInt("personagem_altura_dp", novo).apply();
                        break;
                    }
                    case "sons_off":
                        prefs.edit().putBoolean("sons_efeito", false).apply();
                        break;
                    case "sons_on":
                        prefs.edit().putBoolean("sons_efeito", true).apply();
                        break;
                    default:
                        break;
                }
                atualizarBolha();
                EstadoBolha.solicitarSincroniaBolha();
                atualizarBotaoBolha();
                return ConfiguracaoVoz.confirmacaoPersonagem(
                        c.valor, ServicoBolha.personagemDisponivel(this));
            }
            case VOLUME: {
                SaidaVoz.Volume novo;
                switch (c.valor) {
                    case "aumentar": novo = ConfiguracaoVoz.passoVolume(volumeVoz, true); break;
                    case "diminuir": novo = ConfiguracaoVoz.passoVolume(volumeVoz, false); break;
                    default: novo = SaidaVoz.volumeDe(c.valor); break;
                }
                aplicarVolumeVoz(novo);
                return "Volume da minha voz em " + novo.chave + ", Rosielson.";
            }
            case VOZ: {
                String nova = VozGemini.vozSegura(c.valor);
                vozEscolhida = nova;
                getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                        .edit().putString("voz_gemini", nova).apply();
                if (seletorVoz != null) {
                    for (int i = 0; i < VozGemini.VOZES.length; i++) {
                        if (VozGemini.VOZES[i].equals(nova)) seletorVoz.setSelection(i);
                    }
                }
                atualizarEstadoVoz();
                if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                    sessaoLive.trocarVoz(nova);
                }
                return "Voz trocada para " + nova + ", Rosielson.";
            }
            case NAO_PERTURBE: {
                boolean ligar = "ligar".equals(c.valor);
                boolean pausadoAgora = liveAtivo ? (livePausado || pausaConversaLive)
                        : (conversa.estado() == Conversa.Estado.PAUSADO
                                || conversa.estado() == Conversa.Estado.PAUSADO_CONVERSA);
                if (ligar && !pausadoAgora) {
                    handler.postDelayed(() -> { if (!destruida) alternarPausa(); }, 2600);
                    return "Modo não perturbe ligado, Rosielson. Fico quieto aqui — "
                            + "é só falar \"Mix, voltei\" quando quiser conversar.";
                }
                if (!ligar && pausadoAgora) {
                    alternarPausa();
                    return "Modo não perturbe desligado. Voltei, pode falar.";
                }
                return ligar ? "O modo não perturbe já está ligado, Rosielson."
                        : "O modo não perturbe já está desligado, Rosielson.";
            }
            default:
                return Dialogo.naoEntendiFalado(c.valor);
        }
    }

    /** Converte os parâmetros da função Live em um ajuste de configuração. */
    private ConfiguracaoVoz.Resultado configuracaoDeLive(String tipo, String valor) {
        ConfiguracaoVoz.Resultado c = new ConfiguracaoVoz.Resultado();
        String t = tipo == null ? "" : tipo.trim().toLowerCase(java.util.Locale.ROOT);
        String v = valor == null ? "" : valor.trim();
        switch (t) {
            case "bolinha":
                c.tipo = ConfiguracaoVoz.Tipo.BOLINHA;
                c.valor = v.toLowerCase(java.util.Locale.ROOT).contains("deslig") ? "desligar" : "ligar";
                break;
            case "volume":
                c.tipo = ConfiguracaoVoz.Tipo.VOLUME;
                c.valor = v.toLowerCase(java.util.Locale.ROOT);
                break;
            case "voz":
                c.tipo = ConfiguracaoVoz.Tipo.VOZ;
                c.valor = v;
                break;
            case "nao_perturbe":
                c.tipo = ConfiguracaoVoz.Tipo.NAO_PERTURBE;
                c.valor = v.toLowerCase(java.util.Locale.ROOT).contains("deslig") ? "desligar" : "ligar";
                break;
            case "personagem":
                c.tipo = ConfiguracaoVoz.Tipo.PERSONAGEM;
                c.valor = v.toLowerCase(java.util.Locale.ROOT).trim();
                break;
            default:
                c.tipo = ConfiguracaoVoz.Tipo.DESCONHECIDO;
                break;
        }
        return c;
    }

    /** Aplica o volume da voz em todos os caminhos e sincroniza a tela. */
    private void aplicarVolumeVoz(SaidaVoz.Volume novo) {
        volumeVoz = novo;
        getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .edit().putString("volume_voz", novo.chave).apply();
        if (sessaoLive != null) sessaoLive.definirGanhoSaida(novo.ganho);
        if (seletorVolume != null) seletorVolume.setSelection(novo.ordinal());
        RegistroErros.evento(this, "voz", "volume da voz: " + novo.chave + " (ganho " + novo.ganho + "x)");
    }

    private void suspenderEscutaPorVideo() {
        if (liveAtivo) {
            escutaSuspensaVideo = true;
            if (sessaoLive != null) sessaoLive.definirMicSilenciado(true);
            return;
        }
        if (!conversa.ativa()) return;
        escutaSuspensaVideo = true;
        pararEscuta();
    }

    private void retomarEscutaAposVideo() {
        escutaSuspensaVideo = false;
        if (liveAtivo) {
            if (sessaoLive != null) sessaoLive.definirMicSilenciado(false);
            return;
        }
        if (conversa.ativa() && conversa.podeOuvirAgora()) agendarEscuta(300);
    }

    private final Runnable escutaRunnable = this::iniciarEscuta;

    private void agendarEscuta(long atrasoMs) {
        handler.removeCallbacks(escutaRunnable);
        handler.postDelayed(escutaRunnable, atrasoMs);
    }

    private void pararEscuta() {
        handler.removeCallbacks(escutaRunnable);
        handler.removeCallbacks(vigiaPronto);
        ouvindoAgora = false;
        pensandoTransitorio = false;
        esconderParcial();
        if (escutaLocal != null) escutaLocal.parar();
        usandoEscutaLocal = false;
        if (reconhecedorConversa != null) {
            try { reconhecedorConversa.cancel(); } catch (Exception ignored) {}
        }
    }

    private void destruirReconhecedor() {
        if (reconhecedorConversa != null) {
            try { reconhecedorConversa.destroy(); } catch (Exception ignored) {}
            reconhecedorConversa = null;
        }
    }

    private final Runnable vigiaPronto = () -> {
        // O reconhecedor aceitou o pedido mas nunca avisou "pronto para ouvir":
        // em alguns aparelhos ele morre em silêncio. Recria e tenta de novo.
        if (destruida || !ouvindoAgora || prontoRecebido) return;
        if (!conversa.ativa() || !conversa.podeOuvirAgora()) return;
        falhasPronto++;
        RegistroErros.evento(this, "escuta",
                "reconhecedor não respondeu em 3s (falha " + falhasPronto + "); recriando");
        ouvindoAgora = false;
        destruirReconhecedor();
        if (falhasPronto >= 3) {
            mostrarStatus("Não estou conseguindo ligar a escuta. Verifique a internet e o microfone; "
                    + "continuo tentando. Se persistir, copie o registro e mande para a Muse.");
            long agora = System.currentTimeMillis();
            if (agora - ultimoAvisoRedeMs > 30_000) {
                ultimoAvisoRedeMs = agora;
                falar("Não estou conseguindo ouvir agora. Verifique a internet e o microfone. Continuo tentando.");
            }
            agendarEscuta(5000);
        } else {
            agendarEscuta(600);
        }
    };

    /** A escuta pode rodar agora? Em primeiro plano, ou fora dele com o serviço de microfone vivo. */
    private boolean escutaPermitidaAgora() {
        return emPrimeiroPlano || (jarvisLigadoPeloUsuario && ServicoBolha.estaRodando());
    }

    private void iniciarEscuta() {
        if (destruida || ouvindoAgora || !escutaPermitidaAgora()) return;
        if (!conversa.ativa() || !conversa.podeOuvirAgora()) return;
        if (escutaSuspensaVideo) return; // editando não bloqueia: ele pode falar no meio
        if (!temPermissaoMic()) {
            conversa.pausar();
            pararEscuta();
            atualizarEstadoUI();
            mostrarSemPermissaoMic();
            return;
        }
        // Escuta local (Vosk) primeiro: transcreve no aparelho e não
        // depende do serviço do Android, que ouvia a voz mas devolvia
        // resultado vazio. Sem o modelo, usa o reconhecedor do Android
        // enquanto o modelo baixa em segundo plano.
        if (iniciarEscutaLocal()) return;
        dispararDownloadModeloEscuta();
        if (!reconhecedorDisponivel()) {
            conversa.pausar();
            pararEscuta();
            atualizarEstadoUI();
            avisarReconhecedorIndisponivel();
            return;
        }
        if (reconhecedorConversa == null) {
            reconhecedorConversa = criarReconhecedor();
            if (reconhecedorConversa == null) {
                avisarReconhecedorIndisponivel();
                return;
            }
            reconhecedorConversa.setRecognitionListener(ouvinteConversa);
        }
        try {
            ouvindoAgora = true;
            prontoRecebido = false;
            falouAlgo = false;
            ultimaParcialTexto = "";
            reconhecedorConversa.startListening(intentEscuta());
            handler.removeCallbacks(vigiaPronto);
            handler.postDelayed(vigiaPronto, 3000);
        } catch (Exception e) {
            ouvindoAgora = false;
            RegistroErros.registrar(this, "iniciar escuta (conversa)", e);
            destruirReconhecedor();
            agendarEscuta(800);
        }
    }

    private final RecognitionListener ouvinteConversa = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {
            prontoRecebido = true;
            falhasPronto = 0;
            pensandoTransitorio = false;
            atualizarEstadoUI();
            RegistroErros.evento(MainActivity.this, "escuta", "pronto para ouvir");
        }
        @Override public void onBeginningOfSpeech() {
            falouAlgo = true;
            mostrarParcial("...");
            RegistroErros.evento(MainActivity.this, "escuta", "começo de fala detectado");
        }
        @Override public void onRmsChanged(float rmsdB) {
            if (orb != null) orb.definirNivelMic(OrbAnimacao.normalizarRms(rmsdB));
            atualizarMedidorMic(OrbAnimacao.normalizarRms(rmsdB));
            if (rmsdB > 2f) falouAlgo = true;
        }
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {
            pensandoTransitorio = true;
            atualizarEstadoUI();
        }
        @Override public void onError(int error) {
            ouvindoAgora = false;
            pensandoTransitorio = false;
            handler.removeCallbacks(vigiaPronto);
            esconderParcial();
            RegistroErros.evento(MainActivity.this, "escuta",
                    "erro " + error + " (" + Conversa.nomeErro(error) + "), falou=" + falouAlgo
                            + ", errosSeguidos=" + errosSeguidos);
            if (destruida || !conversa.ativa() || !conversa.podeOuvirAgora()) return;
            errosSeguidos++;
            switch (Conversa.decidirAposErro(error, falouAlgo, errosSeguidos)) {
                case PARAR_SEM_PERMISSAO:
                    conversa.pausar();
                    atualizarEstadoUI();
                    mostrarSemPermissaoMic();
                    pedirPermissaoMic(true);
                    break;
                case RECRIAR_E_RELIGAR:
                    destruirReconhecedor();
                    agendarEscuta(Conversa.atrasoAposErro(error, errosSeguidos));
                    break;
                case FALAR_NAO_ENTENDI: {
                    if (conversa.estado() == Conversa.Estado.FALANDO
                            && ultimaParcialTexto.trim().isEmpty()) {
                        // Provável eco/ruído durante a fala do Mix: religa
                        // em silêncio, sem falar por cima da própria fala.
                        agendarEscuta(250);
                        break;
                    }
                    if (!ultimaParcialTexto.trim().isEmpty()) {
                        // O reconhecedor falhou no fim, mas já tinha captado palavras:
                        // processa o parcial (ex.: "você tá me ouvindo") em vez do
                        // "não entendi" seco.
                        String parcial = ultimaParcialTexto.trim();
                        ultimaParcialTexto = "";
                        RegistroErros.evento(MainActivity.this, "escuta",
                                "conversa: resgatando parcial \"" + parcial + "\"");
                        tratarDecisaoConversa(conversa.processarFala(parcial,
                                System.currentTimeMillis(), textoFaladoAtual));
                        break;
                    }
                    String aviso = Dialogo.naoEntendiFalado(ultimaParcialTexto);
                    mostrarStatus(aviso);
                    long agora = System.currentTimeMillis();
                    if (agora - ultimoAvisoNaoEntendiMs > 8000) {
                        ultimoAvisoNaoEntendiMs = agora;
                        falar(aviso);
                    } else {
                        agendarEscuta(250);
                    }
                    break;
                }
                case AVISAR_REDE_E_RELIGAR: {
                    // O reconhecedor relatou problema de rede, mas isso não prova
                    // falta de internet: só afirmamos com a foto da rede sem rede.
                    SnapshotRede foto = snapshotRede();
                    String avisoRede = foto.semRedeConfirmado()
                            ? "Estou sem rede para ouvir você: o Android não encontrou Wi-Fi nem dados móveis. Continuo tentando."
                            : "O serviço de voz não respondeu agora. Continuo tentando ouvir você.";
                    RegistroErros.evento(MainActivity.this, "escuta",
                            "reconhecedor relatou rede (erro " + error + "); foto=" + foto.status
                                    + " (" + foto.detalhe + ")");
                    mostrarStatus(avisoRede);
                    long agora = System.currentTimeMillis();
                    if (agora - ultimoAvisoRedeMs > 30_000) {
                        ultimoAvisoRedeMs = agora;
                        falar(avisoRede);
                    } else {
                        agendarEscuta(Conversa.atrasoAposErro(error, errosSeguidos));
                    }
                    break;
                }
                default:
                    agendarEscuta(Conversa.atrasoAposErro(error, errosSeguidos));
                    break;
            }
        }
        @Override public void onResults(Bundle results) {
            ouvindoAgora = false;
            pensandoTransitorio = false;
            errosSeguidos = 0;
            handler.removeCallbacks(vigiaPronto);
            esconderParcial();
            if (destruida || !conversa.ativa()) return;
            ArrayList<String> lista = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (lista == null || lista.isEmpty()) {
                RegistroErros.evento(MainActivity.this, "escuta", "resultado vazio (falou=" + falouAlgo
                        + ", parcial=\"" + ultimaParcialTexto + "\")");
                if (!ultimaParcialTexto.trim().isEmpty()) {
                    String parcial = ultimaParcialTexto.trim();
                    ultimaParcialTexto = "";
                    tratarDecisaoConversa(conversa.processarFala(parcial,
                            System.currentTimeMillis(), textoFaladoAtual));
                } else if (falouAlgo && conversa.estado() != Conversa.Estado.FALANDO) {
                    falar(Dialogo.naoEntendiFalado(ultimaParcialTexto));
                } else {
                    agendarEscuta(250);
                }
                return;
            }
            ultimaParcialTexto = "";
            String fala = escolherMelhorFala(lista);
            RegistroErros.evento(MainActivity.this, "escuta", "ouviu: " + Privacidade.resumo(fala)
                    + " [caminho=reserva, estado=" + conversa.estado() + "]");
            runOnUiThread(() -> ultimaFala.setText("Você: \"" + fala + "\""));
            tratarDecisaoConversa(conversa.processarFala(fala,
                    System.currentTimeMillis(), textoFaladoAtual));
        }
        @Override public void onPartialResults(Bundle partialResults) {
            ArrayList<String> lista = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (lista != null && !lista.isEmpty()) tratarParcialConversa(lista.get(0));
        }
        @Override public void onEvent(int eventType, Bundle params) {}
    };

    /** Parcial ao vivo da escuta (vale para o reconhecedor do Android e para o Vosk local). */
    private void tratarParcialConversa(String parcial) {
        if (parcial == null || parcial.trim().isEmpty()) return;
        falouAlgo = true;
        ultimaParcialTexto = parcial;
        mostrarParcial(parcial);
        // Barge-in rápido: parcial com conteúdo que não é eco da
        // própria voz para a fala do Mix na hora, sem esperar
        // o resultado final do reconhecedor.
        if (conversa.estado() == Conversa.Estado.FALANDO) {
            String parcialNorm = ComandoVoz.normalizar(parcial);
            String[] tokens = parcialNorm.split(" ");
            boolean confirmacaoCurta = conversa.temPendente() && tokens.length == 1
                    && (tokens[0].equals("sim") || tokens[0].equals("nao")
                    || tokens[0].equals("pode") || tokens[0].equals("cancela"));
            if ((tokens.length >= 2 || confirmacaoCurta)
                    && !Conversa.ehEcoDaPropriaFala(parcialNorm, textoFaladoAtual)) {
                RegistroErros.evento(MainActivity.this, "escuta",
                        "interrupção (barge-in) por parcial: \"" + parcial + "\"");
                pararFalaAtual();
                conversa.interrompeuFala(System.currentTimeMillis());
                atualizarEstadoUI();
            }
        }
    }

    // ---------- escuta local (Vosk): transcrição no aparelho, sem o serviço do Android ----------

    private final EscutaLocal.Ouvinte ouvinteEscutaLocal = new EscutaLocal.Ouvinte() {
        @Override public void aoPronto() {
            runOnUiThread(() -> {
                prontoRecebido = true;
                falhasPronto = 0;
                pensandoTransitorio = false;
                atualizarEstadoUI();
            });
        }

        @Override public void aoParcial(String texto) {
            runOnUiThread(() -> {
                if (destruida) return;
                if (escutaLocalClassica) {
                    ultimaParcialClassica = texto;
                    mostrarParcial(texto);
                    return;
                }
                if (!conversa.ativa()) return;
                tratarParcialConversa(texto);
            });
        }

        @Override public void aoFinal(String texto, boolean houveVoz, double pico, String fonte) {
            runOnUiThread(() -> {
                if (destruida) return;
                if (escutaLocalClassica) {
                    escutaLocalClassica = false;
                    ouvindoClassico = false;
                    esconderParcial();
                    atualizarEstadoUI();
                    String fala = texto == null ? "" : texto.trim();
                    RegistroErros.evento(MainActivity.this, "escuta",
                            "apertar-para-falar (Vosk): final=" + Privacidade.resumo(fala) + " houveVoz="
                                    + houveVoz + " pico=" + String.format(java.util.Locale.ROOT,
                                    "%.3f", pico) + " fonte=" + fonte);
                    if (!fala.isEmpty()) {
                        ultimaParcialClassica = "";
                        interpretarPedido(fala.toLowerCase(Locale.ROOT));
                    } else if (houveVoz) {
                        ditandoParaMuse = false;
                        String aviso = "Ouvi sua voz, mas não peguei as palavras. "
                                + "Fala mais perto do celular e tenta de novo.";
                        mostrarStatus(aviso);
                        falar(aviso);
                    } else {
                        ditandoParaMuse = false;
                        mostrarStatus("Não ouvi nada: o medidor não se mexeu. "
                                + "Toque em Falar com o Mix e fale perto do celular.");
                    }
                    return;
                }
                if (!conversa.ativa()) return;
                pensandoTransitorio = false;
                esconderParcial();
                String fala = texto == null ? "" : texto.trim();
                RegistroErros.evento(MainActivity.this, "escuta",
                        "escuta local: final=" + Privacidade.resumo(fala) + " houveVoz=" + houveVoz
                                + " pico=" + String.format(java.util.Locale.ROOT, "%.3f", pico)
                                + " fonte=" + fonte + " [caminho=reserva-vosk]");
                if (fala.isEmpty()) {
                    if (houveVoz && conversa.estado() != Conversa.Estado.FALANDO) {
                        long agora = System.currentTimeMillis();
                        String aviso = Dialogo.naoEntendiFalado("");
                        mostrarStatus(aviso);
                        if (agora - ultimoAvisoNaoEntendiMs > 8000) {
                            ultimoAvisoNaoEntendiMs = agora;
                            falar(aviso);
                        }
                    }
                    return;
                }
                ultimaParcialTexto = "";
                ultimaFala.setText("Você: \"" + fala + "\"");
                // 2.1.5: respostas pendentes de "sim" por voz primeiro.
                if (tratarRespostasPendentes(fala)) return;
                if (aguardandoConfirmacaoTela) {
                    Boolean sim = TelaVoz.confirmacaoSensivel(fala);
                    if (sim != null) {
                        resolverConfirmacaoTela(sim);
                        return;
                    }
                    falar("Não entendi: diz sim para eu olhar a tela, ou não para descartar.");
                    return;
                }
                tratarDecisaoConversa(conversa.processarFala(fala,
                        System.currentTimeMillis(), textoFaladoAtual));
            });
        }

        @Override public void aoNivel(double nivel) {
            if (orb != null) orb.definirNivelMic(nivel);
            atualizarMedidorMic(nivel);
            if (nivel > 0.15) falouAlgo = true;
        }

        @Override public void aoErro(String motivo) {
            RegistroErros.evento(MainActivity.this, "escuta", "escuta local falhou: " + motivo);
            // Modelo que não abre: apaga o quebrado e baixa de novo sozinho.
            if (vozLegenda != null && !vozLegenda.modeloPronto()) {
                vozLegenda.apagarModeloQuebrado();
                downloadModeloDisparado = false;
                dispararDownloadModeloEscuta();
            }
            runOnUiThread(() -> {
                usandoEscutaLocal = false;
                if (escutaLocal != null) escutaLocal.parar();
                if (escutaLocalClassica) {
                    escutaLocalClassica = false;
                    ouvindoClassico = false;
                    atualizarEstadoUI();
                    if (!destruida) {
                        mostrarStatus("O ouvido local falhou; usando o reconhecedor do Android.");
                        pedirPorVozAndroid();
                    }
                    return;
                }
                if (!destruida && conversa.ativa() && conversa.podeOuvirAgora()) {
                    mostrarStatus("A escuta local falhou; voltei para a escuta do Android.");
                    agendarEscuta(600);
                }
            });
        }

        @Override public void aoEvento(String descricao) {
            RegistroErros.evento(MainActivity.this, "escuta", descricao);
            if (descricao != null && descricao.startsWith("aviso-voz-baixa:")) {
                runOnUiThread(() -> mostrarStatus(
                        "Sua voz tá chegando baixa no microfone. Chega mais perto do celular."));
            }
        }
    };

    /** Liga a escuta local (Vosk). Devolve false se o modelo ainda não está no aparelho. */
    private boolean iniciarEscutaLocal() {
        if (vozLegenda == null || !vozLegenda.modeloPronto()) return false;
        if (escutaLocal == null) {
            escutaLocal = new EscutaLocal(ouvinteEscutaLocal, vozLegenda.pastaModelo());
        }
        usandoEscutaLocal = true;
        ouvindoAgora = true;
        prontoRecebido = false;
        falouAlgo = false;
        ultimaParcialTexto = "";
        escutaLocal.iniciar();
        RegistroErros.evento(this, "escuta", "escuta local (Vosk) ligada");
        return true;
    }

    /**
     * Baixa o modelo de português (32 MB, uma vez) com guia na tela:
     * porcentagem na barra de progresso e aviso quando o ouvido local
     * assume. Enquanto baixa, o reconhecedor do Android continua valendo.
     */
    private void dispararDownloadModeloEscuta() {
        if (downloadModeloDisparado || vozLegenda == null || vozLegenda.modeloPronto()) return;
        downloadModeloDisparado = true;
        mostrarStatus("Baixando o ouvido local (modelo de português, 32 MB, só desta vez). "
                + "Enquanto baixa, uso o reconhecedor do Android.");
        mostrarProgresso(0, "Baixando o ouvido local...");
        vozLegenda.garantirModelo(new VozLegenda.Retorno() {
            @Override public void progresso(int porcentagem, String etapa) {
                mostrarProgresso(Math.min(100, porcentagem * 100 / 60),
                        etapa != null ? etapa : "Baixando o ouvido local: "
                                + Math.min(100, porcentagem * 100 / 60) + "%");
            }
            @Override public void pronto(java.util.List<Legenda.Palavra> palavras) {}
            @Override public void erro(String mensagem) {
                downloadModeloDisparado = false;
                RegistroErros.evento(MainActivity.this, "escuta",
                        "download do modelo da escuta local falhou: " + mensagem);
                runOnUiThread(() -> {
                    esconderProgresso();
                    mostrarStatus("Não consegui baixar o ouvido local: " + mensagem
                            + " O reconhecedor do Android continua valendo; "
                            + "toque em Falar com o Mix para tentar de novo.");
                });
            }
        }, () -> runOnUiThread(() -> {
            esconderProgresso();
            RegistroErros.evento(MainActivity.this, "escuta",
                    "modelo da escuta local pronto; assumindo a escuta");
            mostrarStatus("Ouvido local pronto: agora eu transcrevo a sua voz no próprio celular.");
            if (!destruida && conversa.ativa() && conversa.podeOuvirAgora() && !liveAtivo) {
                pararEscuta();
                iniciarEscuta();
            }
        }));
    }

    /** Prefere a alternativa que chamou "Mix" (ajuda a palavra de ativação). */
    private String escolherMelhorFala(ArrayList<String> lista) {
        for (String s : lista) {
            if (s != null && Conversa.contemNome(ComandoVoz.normalizar(s).split(" "))) return s;
        }
        return lista.get(0);
    }

    private void tratarDecisaoConversa(Conversa.Decisao d) {
        RegistroErros.evento(this, "escuta", "decisão: " + d.tipo
                + (d.textoLimpo.isEmpty() ? "" : " (\"" + d.textoLimpo + "\")")
                + " [caminho=reserva" + (d.interrompeuFala ? ", interrompeu a fala" : "") + "]");
        if (d.interrompeuFala) {
            // Ele falou por cima: a fala atual para já (o parcial pode já ter parado).
            pararFalaAtual();
            mostrarStatus("Pode falar, Rosielson. Tô ouvindo.");
        }
        if (d.tipo != Conversa.TipoDecisao.SEM_NOME) mostrarDicaNome(false);
        atualizarEstadoUI();
        switch (d.tipo) {
            case IGNORAR:
                agendarEscuta(250);
                break;
            case SEM_NOME:
                // Ouviu a fala, mas sem chamar "Mix": retorno visual discreto.
                mostrarDicaNome(true);
                mostrarStatus("Ouvi você. Chame por \"Mix\" para eu responder.");
                agendarEscuta(250);
                break;
            case NAO_ENTENDI:
                tratarNaoEntendi(d);
                break;
            case OCUPADO_EDITANDO:
                mostrarStatus("Tô editando agora. Termino esta edição e já te aviso.");
                falar("Tô editando agora, Rosielson. Termino esta edição, te aviso, "
                        + "e aí você pede a próxima.");
                break;
            case PAUSAR:
                pausarConversa();
                break;
            case PAUSAR_CONVERSA:
                pararFalaAtual();
                mostrarStatus("Pausado. Diga \"Mix, voltei\" para retomar.");
                falar("Tá bom, fico quieto aqui. Me chama quando quiser continuar.");
                atualizarEstadoUI();
                agendarEscuta(400);
                break;
            case RETOMAR_CONVERSA:
                mostrarStatus("Conversa retomada. Pode falar, Rosielson.");
                falar("Voltei, Rosielson. Pode falar.");
                atualizarEstadoUI();
                break;
            case SO_CHAMOU:
                falar("Pois não, Rosielson? Pode falar.");
                break;
            case PEDIR_CONFIRMACAO:
                if (videoAtual == null || !videoAtual.exists()) {
                    conversa.cancelarPendente();
                    falar("Você ainda não escolheu um vídeo. Diz \"escolhe um vídeo\" ou toca em Escolher vídeo.");
                } else {
                    confirmarComando(d.resultado);
                }
                break;
            case CONFIRMACAO_SIM:
                fecharDialogoConfirmacao();
                mostrarStatus("Confirmado por voz. Fazendo...");
                executarComando(d.resultado);
                break;
            case CONFIRMACAO_NAO:
                fecharDialogoConfirmacao();
                mostrarStatus("Cancelado. Pode pedir de outro jeito.");
                falar("Cancelado. Pode pedir de outro jeito.");
                break;
            case REPETIR_PERGUNTA:
                falar("Não entendi. Diz sim pra fazer, ou não pra cancelar.");
                break;
            case COMANDO:
                executarAcaoRapidaConversa(d.resultado);
                break;
        }
        atualizarEstadoUI();
    }

    /**
     * Não caiu em comando: corrige, aprende, sugere — nunca um
     * "não sei esse comando" seco. Ordem: oferta de aprendizado
     * pendente (sim/não) → escolha de sugestão pendente → correção
     * ("não, eu quis dizer...") → frase já aprendida na sessão →
     * comando geral → tentativa de edição → conversa local → sem
     * chave: oferta de mandar pra Muse ou pergunta de sugestão →
     * conversa de verdade (Gemini por texto).
     */
    private void tratarNaoEntendi(Conversa.Decisao d) {
        String texto = d.textoLimpo;
        String f = ComandoVoz.normalizar(texto);

        if (pedidoAprendizadoPendente != null) {
            String pedido = pedidoAprendizadoPendente;
            pedidoAprendizadoPendente = null;
            if (f.equals("sim") || f.startsWith("sim ") || f.contains("pode mandar")
                    || f.contains("manda sim") || f.contains("pode enviar")) {
                falar("Beleza, mandando pra Muse. Quando ela publicar a versão nova, "
                        + "você diz \"se atualiza\" e eu aprendo.");
                enviarParaMuse(pedido);
                return;
            }
            falar("Beleza, deixo pra lá. Pode pedir outra coisa.");
            return;
        }

        if (sugestoesPendentes != null && !sugestoesPendentes.isEmpty()) {
            java.util.List<Intencao.Palpite> oferecidas = sugestoesPendentes;
            String falaOriginal = falaSugeridaOriginal;
            sugestoesPendentes = null;
            Intencao.Tipo escolha = Intencao.escolhaDaResposta(texto, oferecidas);
            if (escolha != null) {
                aprendizadoSessao.registrar(falaOriginal, escolha);
                RegistroErros.evento(this, "intencao", "aprendeu na sessão: "
                        + Privacidade.resumo(falaOriginal) + " -> " + escolha);
                executarIntencaoEscolhida(escolha);
                return;
            }
            if (f.equals("nao") || f.startsWith("nao ") || f.contains("nenhum")) {
                falar("Beleza, deixo pra lá. Pode pedir de outro jeito.");
                return;
            }
            // Resposta era outra coisa: segue o fluxo normal com ela.
        }

        String correcao = Intencao.correcaoDe(texto);
        if (correcao != null) {
            ComandoVoz.Resultado r = ComandoVoz.interpretar(correcao);
            if (r.acao != ComandoVoz.Acao.DESCONHECIDO) {
                falar("Beleza, entendi a correção.");
                executarAcaoRapidaConversa(r);
                return;
            }
            if (tentarPermitirTudo(correcao)) return;
            if (tentarCopiaTela(correcao)) return;
            if (tentarConfiguracaoVoz(correcao)) return;
            if (tentarComandoGeral(correcao)) return;
            responderConversa(correcao, correcao);
            return;
        }

        Intencao.Tipo aprendido = aprendizadoSessao.consultar(texto);
        if (aprendido != null) {
            executarIntencaoEscolhida(aprendido);
            return;
        }

        if (Dialogo.pareceTentativaDeEdicao(d.resultado)) {
            mostrarStatus(d.resultado.descricao);
            falar(d.resultado.descricao);
            return;
        }
        if (tentarPermitirTudo(texto)) return;
        if (tentarCopiaTela(texto)) return;
        if (tentarConfiguracaoVoz(texto)) return;
        if (tentarComandoGeral(texto)) return;

        String local = Dialogo.respostaLocal(texto, horaAgoraFalada(), dataHojeFalada(),
                videoAtual != null && videoAtual.exists(), ocupado);
        if (local != null) {
            responderConversa(texto, texto);
            return;
        }

        if (lerChave() == null) {
            String oferta = Dialogo.ofertaAprendizado(texto);
            if (oferta != null) {
                pedidoAprendizadoPendente = texto;
                mostrarStatus(oferta);
                falar(oferta);
                agendarEscuta(400);
                return;
            }
            java.util.List<Intencao.Palpite> sugestoes = Intencao.sugestoes(texto);
            if (!sugestoes.isEmpty()) {
                sugestoesPendentes = sugestoes;
                falaSugeridaOriginal = texto;
                String pergunta = "Ouvi você dizer \"" + texto + "\". "
                        + Intencao.perguntaSugestao(texto);
                mostrarStatus(pergunta);
                falar(pergunta);
                agendarEscuta(400);
                return;
            }
        }

        // Não é comando: conversa de verdade (local ou Gemini por texto).
        responderConversa(texto, texto);
    }

    private void executarAcaoRapidaConversa(ComandoVoz.Resultado r) {
        switch (r.acao) {
            case DESCONHECIDO:
                mostrarStatus(r.descricao);
                falar(r.descricao);
                break;
            case ASSISTIR:
                if (videoAtual == null && ultimoResultado == null) {
                    falar("Você ainda não escolheu um vídeo. Diz \"escolhe um vídeo\" ou toca em Escolher vídeo.");
                } else {
                    falar("Assistindo o resultado.");
                    assistirResultado();
                }
                break;
            case COMPARTILHAR:
                falar("Abrindo o compartilhamento.");
                compartilhar();
                break;
            case ESCOLHER_VIDEO:
                falar("Escolha o vídeo.");
                escolherVideo();
                break;
            default:
                confirmarComando(r);
                break;
        }
    }

    // ---------- fala do Mix (TTS) ----------
    private void iniciarTts() {
        tts = new TextToSpeech(this, statusTts -> {
            if (statusTts == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("pt", "BR"));
                ttsPronto = true;
                if (falaPendente != null) {
                    String t = falaPendente;
                    falaPendente = null;
                    // 2.1.4: é o item atual da fila — fala direto, sem re-enfileirar.
                    falarAndroid(t, geracaoFala);
                }
            } else {
                // Sem voz do Android: não deixa o modo conversa travado em "Falando".
                runOnUiThread(() -> {
                    falandoAgora = false;
                    falaPendente = null;
                    if (conversa.ativa() && conversa.estado() == Conversa.Estado.FALANDO) {
                        conversa.terminouDeFalar(System.currentTimeMillis());
                        atualizarEstadoUI();
                        if (conversa.podeOuvirAgora()) agendarEscuta(400);
                    }
                });
            }
        });
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String utteranceId) {}
            @Override public void onDone(String utteranceId) { aposFalar(); }
            @Override public void onError(String utteranceId) { aposFalar(); }
        });
    }

    private void aposFalar() {
        pararBoca();
        runOnUiThread(() -> {
            if (!falandoAgora && !filaFala.falando()) return;
            falandoAgora = false;
            textoFaladoAtual = "";
            if (destruida) return;
            // 2.1.4: fila única — a próxima fala só começa quando esta termina.
            String proxima = filaFala.concluirAtual();
            if (proxima != null) {
                falarAgora(proxima);
                return;
            }
            if (conversa.ativa()) {
                if (conversa.estado() == Conversa.Estado.FALANDO) {
                    conversa.terminouDeFalar(System.currentTimeMillis());
                }
                atualizarEstadoUI();
                if (conversa.podeOuvirAgora() && !escutaSuspensaVideo) {
                    agendarEscuta(300); // respiro curto; o eco é filtrado por texto
                }
            } else {
                atualizarEstadoUI();
            }
        });
    }

    /** Para a fala atual na hora (ele falou por cima — barge-in). */
    private void pararFalaAtual() {
        geracaoFala++;
        falandoAgora = false;
        textoFaladoAtual = "";
        falaPendente = null;
        filaFala.cancelarTudo();
        pararVozGemini();
        if (tts != null) try { tts.stop(); } catch (Exception ignored) {}
        atualizarOrb();
    }

    /**
     * Pede uma fala. 2.1.4 — fila única, uma voz de cada vez:
     * - Live conectada: quem fala é o modelo (aviso vira texto interno).
     * - Live conectando: o aviso espera e a Live diz ao conectar (nunca
     *   a voz do celular por cima da saudação).
     * - Sem Live: entra na fila e fala quando a anterior terminar.
     */
    private void falar(String textoFala) {
        runOnUiThread(() -> {
            String limpo = VozGemini.limparTextoFala(textoFala);
            if (limpo.isEmpty()) return;
            // Gesto positivo quando a fala confirma uma conquista (2.1.8).
            if (PersonagemFlutuante.gestoDoTexto(limpo) == PersonagemFlutuante.Gesto.POSITIVO) {
                EstadoBolha.definirGestoEspecial(PersonagemFlutuante.Gesto.POSITIVO, 1600);
            }
            if (liveAtivo && sessaoLive != null && sessaoLive.conectada()) {
                sessaoLive.enviarTextoSistema("[aviso interno] Diga ao Rosielson em uma frase curta: \""
                        + limpo + "\"");
                return;
            }
            if (liveAtivo) {
                pendentesLive.add(limpo);
                return;
            }
            String proxima = filaFala.enfileirar(limpo);
            if (proxima != null) falarAgora(proxima);
        });
    }

    /** Fala de fato (item atual da fila): voz do PC via Gemini ou voz do celular. */
    private void falarAgora(String limpo) {
        runOnUiThread(() -> {
            if (conversa.ativa() && conversa.estado() != Conversa.Estado.PAUSADO
                    && conversa.estado() != Conversa.Estado.DESLIGADO) {
                conversa.iniciouFala();
                atualizarEstadoUI();
                // Tempo real: o microfone continua aberto durante a fala
                // (barge-in). O eco da própria voz é filtrado por texto.
                if (!escutaSuspensaVideo) agendarEscuta(0);
            }
            if (limpo.isEmpty()) { aposFalar(); return; }
            falandoAgora = true;
            textoFaladoAtual = limpo;
            atualizarOrb();
            int geracao = ++geracaoFala;
            pararVozGemini();
            if (tts != null) try { tts.stop(); } catch (Exception ignored) {}

            String chave = lerChave();
            SnapshotRede foto = snapshotRede();
            VozGemini.Fonte fonte = VozGemini.decidirFonte(chave != null, foto.status);
            if (fonte == VozGemini.Fonte.GEMINI) {
                falarComGemini(chave, limpo, geracao);
            } else {
                if (chave != null && foto.semRedeConfirmado()) {
                    ultimoDiagnosticoVoz = DiagnosticoConexao.semRede(
                            DiagnosticoConexao.Etapa.REDE, foto.detalhe);
                    ultimoErroVozGemini = ultimoDiagnosticoVoz.mensagemUsuario;
                    RegistroErros.evento(this, "voz", "voz do PC não tentada: "
                            + ultimoDiagnosticoVoz.resumoTecnico());
                    mostrarStatus("Sem rede agora: usando a voz do celular. "
                            + "A voz do Mix do PC volta quando houver rede.");
                }
                atualizarEstadoVoz();
                falarAndroid(limpo, geracao);
            }
        });
    }

    /** Voz do celular (reserva): usada sem chave, sem internet ou se o Google falhar. */
    private void falarAndroid(String textoFala, int geracao) {
        if (tts == null || !ttsPronto) {
            falaPendente = textoFala;
            // Se a voz do Android ainda não ligou, não trava a conversa para sempre.
            handler.postDelayed(() -> {
                if (geracao == geracaoFala && falandoAgora && (tts == null || !ttsPronto)) aposFalar();
            }, 4000);
            return;
        }
        int r = tts.speak(textoFala, TextToSpeech.QUEUE_FLUSH, null, "jarvis-" + (++contadorFala));
        if (r == TextToSpeech.ERROR) aposFalar(); // não trava o ciclo de conversa
        // Boca do personagem: envelope estimado do texto, com pausas
        // nas vírgulas e pontos (a voz do celular não expõe amplitude).
        else iniciarBocaEnvelope(PersonagemFlutuante.envelopeTexto(textoFala, 50), 50, geracao);
    }

    /**
     * Alimenta a boca do personagem (flutuante e da tela principal)
     * com o envelope de amplitude da fala, janela a janela
     * ({@code janelaMs}: 40 ms no PCM, 50 ms no texto estimado).
     * Na Live a amplitude vem direto do que está tocando (aoNivelSaida).
     */
    private void iniciarBocaEnvelope(double[] envelope, int janelaMs, int geracao) {
        pararBoca();
        if (envelope == null || envelope.length == 0) return;
        final int minhaGeracao = ++bocaGeracao;
        final long inicio = System.currentTimeMillis();
        bocaLoop = new Runnable() {
            @Override public void run() {
                if (minhaGeracao != bocaGeracao || geracao != geracaoFala || destruida) return;
                int indice = (int) ((System.currentTimeMillis() - inicio) / janelaMs);
                if (indice >= envelope.length) {
                    EstadoBolha.definirAmplitudeFala(0);
                    return;
                }
                EstadoBolha.definirAmplitudeFala(envelope[indice]);
                handler.postDelayed(this, janelaMs);
            }
        };
        handler.post(bocaLoop);
    }

    private void pararBoca() {
        bocaGeracao++;
        if (bocaLoop != null) {
            handler.removeCallbacks(bocaLoop);
            bocaLoop = null;
        }
        EstadoBolha.definirAmplitudeFala(0);
    }

    /** Falha final da síntese, com o diagnóstico e o histórico de tentativas. */
    private static final class FalhaSinteseVoz extends Exception {
        final DiagnosticoConexao.Resultado diagnostico;
        final int tentativas;
        final int chavesTentadas;
        FalhaSinteseVoz(DiagnosticoConexao.Resultado diagnostico, int tentativas,
                        int chavesTentadas, Throwable causa) {
            super(diagnostico.mensagemUsuario, causa);
            this.diagnostico = diagnostico;
            this.tentativas = tentativas;
            this.chavesTentadas = chavesTentadas;
        }
    }

    /**
     * Sintetiza com repetição e rodízio antes de desistir: falha passageira
     * repete a mesma chave uma vez; chave recusada/cota/modelo gira para a
     * próxima chave. Cada tentativa fica no registro com etapa e código.
     */
    private File pastaCacheVoz() {
        File pasta = new File(getFilesDir(), "cache-voz");
        pasta.mkdirs();
        return pasta;
    }

    private VozGemini.Audio lerCacheVoz(String textoFala) {
        try {
            String chave = CacheVoz.chave(vozEscolhida, VozGemini.limparTextoFala(textoFala));
            File[] arquivos = pastaCacheVoz().listFiles(
                    (dir, nome) -> nome.startsWith(chave + "_") && nome.endsWith(".pcm"));
            if (arquivos == null || arquivos.length == 0) return null;
            File arquivo = arquivos[0];
            String nome = arquivo.getName();
            int taxa = Integer.parseInt(nome.substring(chave.length() + 1, nome.length() - 4));
            byte[] pcm = java.nio.file.Files.readAllBytes(arquivo.toPath());
            if (pcm.length == 0) return null;
            arquivo.setLastModified(System.currentTimeMillis());
            return new VozGemini.Audio(pcm, taxa);
        } catch (Exception e) {
            return null;
        }
    }

    private void salvarCacheVoz(String textoFala, VozGemini.Audio audio) {
        try {
            String chave = CacheVoz.chave(vozEscolhida, VozGemini.limparTextoFala(textoFala));
            File arquivo = new File(pastaCacheVoz(), chave + "_" + audio.taxa + ".pcm");
            java.nio.file.Files.write(arquivo.toPath(), audio.pcm);
            // Poda LRU: mantém o cache dentro dos limites.
            File[] todos = pastaCacheVoz().listFiles((dir, nome) -> nome.endsWith(".pcm"));
            if (todos != null) {
                java.util.List<CacheVoz.Item> itens = new java.util.ArrayList<>();
                for (File arq : todos) {
                    itens.add(new CacheVoz.Item(arq.getName(), arq.length(), arq.lastModified()));
                }
                for (String nome : CacheVoz.paraApagar(itens, arquivo.getName())) {
                    new File(pastaCacheVoz(), nome).delete();
                }
            }
        } catch (Exception ignored) {}
    }

    private VozGemini.Audio sintetizarComRodizio(String textoFala, int geracao)
            throws FalhaSinteseVoz {
        // Frase repetida sai do cache do aparelho: zero chamada à cota.
        VozGemini.Audio emCache = lerCacheVoz(textoFala);
        if (emCache != null) {
            RegistroErros.evento(this, "voz", "frase repetida servida do cache (sem gastar cota)");
            return emCache;
        }
        int tentativasCota = 0;
        int total = Math.max(1, lerChaves().size());
        int tentativasTotais = 0;
        int chavesTentadas = 0;
        DiagnosticoConexao.Resultado ultimoDiagnostico = null;
        Exception ultimaCausa = null;
        while (chavesTentadas < total) {
            String chave = lerChave();
            if (chave == null) break;
            int indiceAtual = indiceChaveAtual(total);
            chavesTentadas++;
            int tentativasNaChave = 0;
            while (true) {
                tentativasNaChave++;
                tentativasTotais++;
                try {
                    VozGemini.Audio audio = VozGemini.sintetizar(chave, textoFala, vozEscolhida,
                            snapshotRede().status);
                    if (geracao != geracaoFala || destruida) return null;
                    ultimoDiagnosticoVoz = null;
                    ultimoErroVozGemini = null;
                    avisoCotaVoz.registrarSucesso();
                    runOnUiThread(this::atualizarEstadoVoz);
                    RegistroErros.evento(this, "voz", "voz do PC (" + vozEscolhida + ") gerada com a "
                            + RodizioChaves.rotulo(indiceAtual, total)
                            + " (tentativa " + tentativasTotais + ")");
                    salvarCacheVoz(textoFala, audio);
                    return audio;
                } catch (Exception e) {
                    if (geracao != geracaoFala || destruida) return null;
                    ultimaCausa = e;
                    ultimoDiagnostico = diagnosticoDe(e, DiagnosticoConexao.Etapa.VOZ);
                    int chavesRestantes = total - chavesTentadas;
                    RegistroErros.evento(this, "voz", "falha na tentativa " + tentativasTotais
                            + " com a " + RodizioChaves.rotulo(indiceAtual, total) + ": "
                            + ultimoDiagnostico.resumoTecnico());
                    // Limite por minuto (429): espera 2-3 s e repete na mesma
                    // chave antes de trocar ou cair para a voz do celular.
                    if (ultimoDiagnostico.tipo == DiagnosticoConexao.Tipo.COTA
                            && CacheVoz.deveEsperarERepetir(tentativasCota)) {
                        tentativasCota++;
                        runOnUiThread(() -> mostrarStatus(
                                "Limite por minuto da voz atingido. Esperando um instante e repetindo..."));
                        dormirCurto(CacheVoz.ESPERA_COTA_MS);
                        continue;
                    }
                    DiagnosticoConexao.Acao acao = DiagnosticoConexao.acaoAposFalha(
                            ultimoDiagnostico, tentativasNaChave, chavesRestantes);
                    if (acao == DiagnosticoConexao.Acao.REPETIR_MESMA_CHAVE) {
                        String aviso = "A voz do PC falhou (" + ultimoDiagnostico.mensagemUsuario
                                + "). Tentando de novo...";
                        runOnUiThread(() -> mostrarStatus(aviso));
                        dormirCurto(700);
                        continue;
                    }
                    if (acao == DiagnosticoConexao.Acao.TROCAR_CHAVE
                            && avancarChave(DiagnosticoConexao.motivoTroca(ultimoDiagnostico))) {
                        break; // próxima chave do rodízio
                    }
                    throw new FalhaSinteseVoz(ultimoDiagnostico, tentativasTotais,
                            chavesTentadas, ultimaCausa);
                }
            }
        }
        if (ultimoDiagnostico == null) {
            ultimoDiagnostico = DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.VOZ, new Exception("sem a chave do Google salva"),
                    snapshotRede().status);
        }
        throw new FalhaSinteseVoz(ultimoDiagnostico, Math.max(1, tentativasTotais),
                Math.max(1, chavesTentadas), ultimaCausa);
    }

    /**
     * Pré-gera as frases de sistema no cache de voz (2.1.5): sintetiza
     * uma vez as falas mais repetidas para elas não gastarem cota a
     * cada uso. Para na primeira falha (429 inclusive) e só roda uma
     * vez por combinação de voz + número de chaves.
     */
    private void preGerarFrasesSistema() {
        if (lerChave() == null) return;
        String marca = vozEscolhida + "|" + lerChaves().size();
        if (marca.equals(preGeracaoFeita)) return;
        preGeracaoFeita = marca;
        new Thread(() -> {
            int geradas = 0;
            for (String frase : CacheVoz.FRASES_SISTEMA) {
                if (destruida) return;
                if (lerCacheVoz(frase) != null) continue;
                try {
                    VozGemini.Audio audio = sintetizarComRodizio(frase, geracaoFala);
                    if (audio == null) return;
                    geradas++;
                } catch (FalhaSinteseVoz falha) {
                    RegistroErros.evento(this, "voz", "pré-geração de frases parou: "
                            + falha.diagnostico.resumoTecnico());
                    return;
                }
            }
            RegistroErros.evento(this, "voz",
                    "frases de sistema pré-geradas no cache (" + geradas + " novas)");
        }, "pre-gerar-frases").start();
    }

    /** Voz do Mix do PC: pede o áudio ao Gemini (voz Charon) e toca no aparelho. */
    private void falarComGemini(String chaveInicial, String textoFala, int geracao) {
        new Thread(() -> {
            try {
                VozGemini.Audio audio = sintetizarComRodizio(textoFala, geracao);
                if (audio == null || geracao != geracaoFala || destruida) return;
                tocarPcm(audio, geracao);
            } catch (FalhaSinteseVoz falha) {
                RegistroErros.registrar(this, "voz do Gemini", falha);
                ultimoDiagnosticoVoz = falha.diagnostico;
                ultimoErroVozGemini = falha.diagnostico.mensagemUsuario;
                String avisoTela = DiagnosticoConexao.mensagemFallbackVoz(
                        falha.diagnostico, falha.tentativas, falha.chavesTentadas);
                RegistroErros.evento(this, "voz", "queda para a voz do celular: " + avisoTela
                        + " [" + falha.diagnostico.resumoTecnico() + "]");
                runOnUiThread(() -> {
                    if (geracao != geracaoFala || destruida) return;
                    mostrarStatus(avisoTela);
                    atualizarEstadoVoz();
                    // 2.1.5: cota 429 avisa uma vez por episódio (com a dica
                    // das 3 chaves do UNI); nas próximas frases, só o conteúdo.
                    String prefixo;
                    if (falha.diagnostico.tipo == DiagnosticoConexao.Tipo.COTA) {
                        prefixo = avisoCotaVoz.registrarFalhaCota()
                                ? CacheVoz.AvisoCota.TEXTO + " " : "";
                    } else {
                        prefixo = DiagnosticoConexao.avisoFaladoFallbackVoz(falha.diagnostico) + " ";
                    }
                    String falado = prefixo + textoFala;
                    textoFaladoAtual = VozGemini.limparTextoFala(falado);
                    falarAndroid(textoFaladoAtual, geracao);
                });
            }
        }, "voz-gemini").start();
    }

    /** Fala direto na voz do celular (avisos do teste de conexão e falhas). */
    private void falarReservaDireto(String texto) {
        // Aviso explícito (teste/falha): corta a fila e fala já, uma voz só.
        runOnUiThread(() -> {
            if (destruida) return;
            pararFalaAtual();
            falar(texto);
        });
    }

    private void tocarPcm(VozGemini.Audio audio, int geracao) {
        try {
            int minBuf = android.media.AudioTrack.getMinBufferSize(audio.taxa,
                    android.media.AudioFormat.CHANNEL_OUT_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            android.media.AudioTrack trilha = new android.media.AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC, audio.taxa,
                    android.media.AudioFormat.CHANNEL_OUT_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf, audio.pcm.length),
                    android.media.AudioTrack.MODE_STATIC);
            trilhaVoz = trilha;
            // 2.1.5: mesmo ponto único de ganho da Live — rampa de
            // ~150 ms na entrada da frase e o mesmo teto de pico, para
            // a voz de reserva nunca sair "altão" numa frase isolada.
            try { trilha.setVolume(1.0f); } catch (Exception ignored) {}
            SaidaVoz.RampaGanho rampa = new SaidaVoz.RampaGanho(
                    volumeVoz.ganho * 0.6,
                    SaidaVoz.amostrasRampa(SaidaVoz.RAMPA_MS, audio.taxa));
            rampa.definirAlvo(volumeVoz.ganho);
            byte[] amplificado = SaidaVoz.aplicarGanhoComRampa(audio.pcm, rampa);
            trilha.write(amplificado, 0, amplificado.length);
            trilha.play();
            // Boca do personagem: envelope real do PCM tocado (2.1.8).
            // 2.2.2: medido ANTES do ganho (a boca não muda com o volume
            // escolhido) e em janelas de 40 ms, como a Live.
            iniciarBocaEnvelope(PersonagemFlutuante.envelopePcm(audio.pcm, audio.taxa, 40), 40, geracao);
            long duracaoMs = (long) audio.pcm.length * 1000L / (audio.taxa * 2L) + 250;
            handler.postDelayed(() -> {
                if (geracao == geracaoFala) {
                    pararVozGemini();
                    aposFalar();
                }
            }, duracaoMs);
        } catch (Exception e) {
            RegistroErros.registrar(this, "tocar voz do Gemini", e);
            runOnUiThread(() -> { if (geracao == geracaoFala) aposFalar(); });
        }
    }

    private void pararVozGemini() {
        if (trilhaVoz != null) {
            try { trilhaVoz.stop(); } catch (Exception ignored) {}
            try { trilhaVoz.release(); } catch (Exception ignored) {}
            trilhaVoz = null;
        }
    }

    /** Foto do estado da rede segundo o Android (todas as redes, não só a ativa). */
    private static final class SnapshotRede {
        DiagnosticoConexao.StatusRede status = DiagnosticoConexao.StatusRede.INDETERMINADO;
        String detalhe = "";
        boolean podeTentar() { return DiagnosticoConexao.podeTentar(status); }
        boolean semRedeConfirmado() {
            return status == DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO;
        }
    }

    /**
     * Lê Wi-Fi, dados móveis e VPN de uma vez. A versão antiga olhava só a
     * rede ativa e transformava qualquer falha de leitura (inclusive a
     * permissão ACCESS_NETWORK_STATE que faltava no manifesto) em "sem
     * internet" — falso negativo com o WhatsApp funcionando. Agora a
     * leitura é só um indício: quem decide é a tentativa real no Google.
     */
    private SnapshotRede snapshotRede() {
        SnapshotRede foto = new SnapshotRede();
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) {
                foto.detalhe = "ConnectivityManager indisponível";
                return foto;
            }
            boolean existeRede = false;
            boolean algumaInternet = false;
            boolean algumaValidada = false;
            StringBuilder transportes = new StringBuilder();
            android.net.Network[] redes = cm.getAllNetworks();
            if (redes != null) {
                for (android.net.Network rede : redes) {
                    android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(rede);
                    if (caps == null) continue;
                    existeRede = true;
                    if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        algumaInternet = true;
                        if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                            algumaValidada = true;
                        }
                    }
                    if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                        transportes.append("wifi ");
                    }
                    if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        transportes.append("celular ");
                    }
                    if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) {
                        transportes.append("vpn ");
                    }
                }
            }
            if (!existeRede && cm.getActiveNetwork() != null) existeRede = true;
            foto.status = DiagnosticoConexao.classificarSnapshot(
                    false, existeRede, algumaInternet, algumaValidada);
            foto.detalhe = "redes=" + (redes == null ? 0 : redes.length)
                    + " transportes=" + transportes.toString().trim()
                    + " internet=" + algumaInternet + " validada=" + algumaValidada;
        } catch (Exception e) {
            foto.status = DiagnosticoConexao.StatusRede.INDETERMINADO;
            foto.detalhe = "leitura da rede falhou: " + e.getClass().getSimpleName();
        }
        return foto;
    }

    /** True quando vale tentar o Google (só a ausência confirmada de rede impede). */
    private boolean temInternet() {
        return snapshotRede().podeTentar();
    }

    /** Ajusta um diagnóstico com a foto da rede (ex.: DNS sem rede vira sem-rede). */
    private DiagnosticoConexao.Resultado ajustarDiagnosticoComRede(
            DiagnosticoConexao.Resultado diagnostico) {
        if (diagnostico == null || diagnostico.sucesso) return diagnostico;
        SnapshotRede foto = snapshotRede();
        if (foto.semRedeConfirmado()
                && (diagnostico.tipo == DiagnosticoConexao.Tipo.DNS
                || diagnostico.tipo == DiagnosticoConexao.Tipo.CONEXAO
                || diagnostico.tipo == DiagnosticoConexao.Tipo.REDE_NAO_CONFIRMADA)) {
            return DiagnosticoConexao.semRede(diagnostico.etapa,
                    diagnostico.resumoTecnico() + " | " + foto.detalhe);
        }
        return diagnostico;
    }

    /** Extrai o diagnóstico de qualquer exceção das chamadas ao Google. */
    private DiagnosticoConexao.Resultado diagnosticoDe(Exception e,
                                                       DiagnosticoConexao.Etapa etapa) {
        if (e instanceof VozGemini.ErroVoz) {
            return ajustarDiagnosticoComRede(((VozGemini.ErroVoz) e).diagnostico);
        }
        if (e instanceof DialogoGemini.ErroDialogo) {
            return ajustarDiagnosticoComRede(((DialogoGemini.ErroDialogo) e).diagnostico);
        }
        int http = httpDe(e);
        if (http > 0) {
            return DiagnosticoConexao.classificarHttp(etapa, http, e.getMessage());
        }
        return DiagnosticoConexao.classificarExcecao(etapa, e, snapshotRede().status);
    }

    private static void dormirCurto(long ms) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return;
        try { Thread.sleep(ms); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------- segredos guardados só no aparelho (cofre do Android) ----------
    private static final String ALIAS_CHAVE = "jarvisvideo_gemini";
    private static final String ALIAS_TOKEN_GITHUB = "jarvisvideo_github";

    private SecretKey chaveCofrePara(String alias) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(alias)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(alias, null)).getSecretKey();
        }
        KeyGenerator gerador = KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gerador.init(new android.security.keystore.KeyGenParameterSpec.Builder(alias,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                        | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return gerador.generateKey();
    }

    private void salvarSegredo(String alias, String chavePref, String valor) throws Exception {
        Cipher cifra = Cipher.getInstance("AES/GCM/NoPadding");
        cifra.init(Cipher.ENCRYPT_MODE, chaveCofrePara(alias));
        byte[] cifrado = cifra.doFinal(valor.getBytes(StandardCharsets.UTF_8));
        String guardado = Base64.getEncoder().encodeToString(cifra.getIV()) + ":"
                + Base64.getEncoder().encodeToString(cifrado);
        getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .edit().putString(chavePref, guardado).apply();
    }

    private String lerSegredo(String alias, String chavePref) {
        try {
            String guardado = getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                    .getString(chavePref, null);
            if (guardado == null || !guardado.contains(":")) return null;
            String[] partes = guardado.split(":", 2);
            Cipher cifra = Cipher.getInstance("AES/GCM/NoPadding");
            cifra.init(Cipher.DECRYPT_MODE, chaveCofrePara(alias),
                    new GCMParameterSpec(128, Base64.getDecoder().decode(partes[0])));
            String valor = new String(cifra.doFinal(Base64.getDecoder().decode(partes[1])),
                    StandardCharsets.UTF_8).trim();
            return valor.isEmpty() ? null : valor;
        } catch (Exception e) {
            return null;
        }
    }

    private void salvarChave(String chave) throws Exception {
        salvarSegredo(ALIAS_CHAVE, "gemini_chave_cifrada", chave);
    }

    /** Chave atual do rodízio (a que está em uso agora). */
    private String lerChave() {
        List<String> chaves = lerChaves();
        if (chaves.isEmpty()) return null;
        return chaves.get(indiceChaveAtual(chaves.size()));
    }

    private void apagarChave() {
        getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .edit().remove("gemini_chave_cifrada")
                .remove("gemini_chave2_cifrada")
                .remove("gemini_chave3_cifrada")
                .putInt("chave_atual_idx", 0).apply();
    }

    private String lerTokenGithub() {
        return lerSegredo(ALIAS_TOKEN_GITHUB, "github_token_cifrado");
    }

    private void apagarTokenGithub() {
        getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .edit().remove("github_token_cifrado").apply();
    }

    private void salvarTokenGithub() {
        String digitado = campoTokenGithub.getText().toString().trim();
        if (digitado.length() < 10) {
            Toast.makeText(this, "Cole o token completo do GitHub antes de salvar.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            salvarSegredo(ALIAS_TOKEN_GITHUB, "github_token_cifrado", digitado);
            campoTokenGithub.setText("");
            atualizarEstadoGithub();
            RegistroErros.evento(this, "github", "token salvo (só no aparelho)");
            Toast.makeText(this, "Token salvo. Testando o GitHub...", Toast.LENGTH_LONG).show();
            githubMudancas("todos", texto -> { mostrarStatus(texto); falar(texto); });
        } catch (Exception e) {
            RegistroErros.registrar(this, "salvar token GitHub", e);
            Toast.makeText(this, "Não consegui guardar o token neste aparelho. Tente de novo.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void atualizarEstadoGithub() {
        if (estadoGithub == null) return;
        boolean tem = lerTokenGithub() != null;
        estadoGithub.setText(tem
                ? "Token do GitHub salvo neste celular."
                : "Sem token do GitHub ainda. Cole um token de leitura abaixo.");
        estadoGithub.setTextColor(Color.parseColor(tem ? "#38E1FF" : "#FFB23F"));
    }

    /** Configuração guiada da chave: abre o Google AI Studio e volta para colar. */
    private void abrirConfiguracaoChave() {
        new AlertDialog.Builder(this)
                .setTitle("Configurar a voz e a inteligência")
                .setMessage("Para eu conversar igual ao Mix do computador, preciso da sua chave "
                        + "gratuita do Google. É rapidinho:\n\n"
                        + "1. Toque em \"Abrir o Google AI Studio\".\n"
                        + "2. Entre com sua conta do Google.\n"
                        + "3. Toque em \"Get API key\" (ou \"Criar chave de API\") e copie a chave.\n"
                        + "4. Volte para cá e toque em \"Já copiei, colar aqui\".\n\n"
                        + "Você pode colar as mesmas chaves que já usa no Assistência UNI para "
                        + "transcrição: são até 3, com rodízio automático quando uma atinge o limite. "
                        + "As chaves ficam guardadas só neste celular.")
                .setPositiveButton("Abrir o Google AI Studio", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://aistudio.google.com/apikey")));
                    } catch (Exception e) {
                        Toast.makeText(this, "Não consegui abrir o navegador. "
                                + "Abra aistudio.google.com/apikey no navegador.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("Já copiei, colar aqui", (d, w) -> colarChaveDaAreaDeTransferencia())
                .setNegativeButton("Agora não", null)
                .show();
    }

    private void colarChaveDaAreaDeTransferencia() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            CharSequence texto = null;
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                texto = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            }
            if (texto == null || texto.toString().trim().length() < 10) {
                Toast.makeText(this, "Não achei uma chave copiada. Copie a chave no Google AI Studio "
                        + "e toque de novo, ou cole no campo da chave.", Toast.LENGTH_LONG).show();
                campoChave.requestFocus();
                return;
            }
            campoChave.setText(texto.toString().trim());
            salvarChaveDaTela();
        } catch (Exception e) {
            RegistroErros.registrar(this, "colar chave", e);
            Toast.makeText(this, "Não consegui colar. Cole a chave no campo e toque em Salvar chave.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void salvarChaveDaTela() {
        String[] digitadas = {
                campoChave.getText().toString().trim(),
                campoChave2 != null ? campoChave2.getText().toString().trim() : "",
                campoChave3 != null ? campoChave3.getText().toString().trim() : ""};
        String[] prefsChaves = {"gemini_chave_cifrada", "gemini_chave2_cifrada", "gemini_chave3_cifrada"};
        int salvas = 0;
        try {
            for (int i = 0; i < digitadas.length; i++) {
                String digitada = digitadas[i];
                if (digitada.isEmpty()) continue; // campo vazio: mantém o que já está salvo
                if (!VozGemini.chavePareceValida(digitada)) {
                    Toast.makeText(this, "A chave " + (i + 1) + " parece incompleta (curta ou com espaços). "
                            + "Copie a chave inteira e cole de novo.", Toast.LENGTH_LONG).show();
                    return;
                }
                salvarSegredo(ALIAS_CHAVE, prefsChaves[i], digitada);
                salvas++;
            }
            if (salvas == 0 && lerChave() == null) {
                Toast.makeText(this, "Cole a chave completa do Google AI Studio antes de salvar. "
                        + "Pode usar as mesmas chaves do Assistência UNI.", Toast.LENGTH_LONG).show();
                return;
            }
            campoChave.setText("");
            if (campoChave2 != null) campoChave2.setText("");
            if (campoChave3 != null) campoChave3.setText("");
            ultimoErroVozGemini = null;
            ultimoDiagnosticoVoz = null;
            ultimoDiagnosticoLive = null;
            atualizarEstadoVoz();
            atualizarEstadoLive();
            RegistroErros.evento(this, "voz", "chaves salvas (" + lerChaves().size()
                    + " no rodízio); testando a voz do PC");
            Toast.makeText(this, "Chaves salvas (" + lerChaves().size() + " no rodízio). "
                    + "Testando a voz do Mix do PC...", Toast.LENGTH_LONG).show();
            testarVoz();
            preGerarFrasesSistema();
        } catch (Exception e) {
            RegistroErros.registrar(this, "salvar chaves Gemini", e);
            Toast.makeText(this, "Não consegui guardar as chaves neste aparelho. Tente de novo.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------- rodízio de chaves do Google (igual ao Assistência UNI) ----------

    private interface OperacaoComChave { String executar(String chave) throws Exception; }

    /** Todas as chaves salvas (1 a 3), na ordem. */
    private List<String> lerChaves() {
        List<String> lista = new ArrayList<>();
        String[] prefsChaves = {"gemini_chave_cifrada", "gemini_chave2_cifrada", "gemini_chave3_cifrada"};
        for (String pref : prefsChaves) {
            String chave = lerSegredo(ALIAS_CHAVE, pref);
            if (chave != null) lista.add(chave);
        }
        return lista;
    }

    private int indiceChaveAtual(int total) {
        if (total <= 0) return 0;
        int idx = getSharedPreferences("jarvisvideo", MODE_PRIVATE).getInt("chave_atual_idx", 0);
        return idx < 0 || idx >= total ? 0 : idx;
    }

    /** Avança para a próxima chave do rodízio. Retorna false se não há próxima. */
    private boolean avancarChave(RodizioChaves.MotivoTroca motivo) {
        List<String> chaves = lerChaves();
        int total = chaves.size();
        int proximo = RodizioChaves.proximoIndice(indiceChaveAtual(total), total);
        if (proximo < 0) return false;
        int de = indiceChaveAtual(total);
        getSharedPreferences("jarvisvideo", MODE_PRIVATE)
                .edit().putInt("chave_atual_idx", proximo).apply();
        String aviso = RodizioChaves.avisoTroca(de, proximo, total, motivo);
        RegistroErros.evento(this, "rodizio", aviso);
        runOnUiThread(() -> {
            mostrarStatus(aviso);
            atualizarEstadoVoz();
        });
        return true;
    }

    private static int httpDe(Exception e) {
        if (e instanceof DialogoGemini.ErroDialogo) return ((DialogoGemini.ErroDialogo) e).http;
        if (e instanceof VozGemini.ErroVoz) return ((VozGemini.ErroVoz) e).http;
        return 0;
    }

    /** Executa com repetição e rodízio diagnosticados (conversa e consultas). */
    private String executarComRodizio(OperacaoComChave operacao) throws Exception {
        return executarComRodizio(operacao, DiagnosticoConexao.Etapa.CONSULTA);
    }

    private String executarComRodizio(OperacaoComChave operacao,
                                      DiagnosticoConexao.Etapa etapa) throws Exception {
        List<String> chaves = lerChaves();
        if (chaves.isEmpty()) throw new Exception("sem a chave do Google salva");
        int total = chaves.size();
        int tentativasTotais = 0;
        int chavesTentadas = 0;
        DiagnosticoConexao.Resultado ultimoDiagnostico = null;
        Exception ultimaCausa = null;
        while (chavesTentadas < total) {
            String chave = lerChave();
            if (chave == null) break;
            int indiceAtual = indiceChaveAtual(total);
            chavesTentadas++;
            int tentativasNaChave = 0;
            while (true) {
                tentativasNaChave++;
                tentativasTotais++;
                try {
                    return operacao.executar(chave);
                } catch (Exception e) {
                    ultimaCausa = e;
                    ultimoDiagnostico = diagnosticoDe(e, etapa);
                    int chavesRestantes = total - chavesTentadas;
                    RegistroErros.evento(this, "rodizio", "falha na tentativa " + tentativasTotais
                            + " com a " + RodizioChaves.rotulo(indiceAtual, total) + ": "
                            + ultimoDiagnostico.resumoTecnico());
                    DiagnosticoConexao.Acao acao = DiagnosticoConexao.acaoAposFalha(
                            ultimoDiagnostico, tentativasNaChave, chavesRestantes);
                    if (acao == DiagnosticoConexao.Acao.REPETIR_MESMA_CHAVE) {
                        dormirCurto(700);
                        continue;
                    }
                    if (acao == DiagnosticoConexao.Acao.TROCAR_CHAVE
                            && avancarChave(DiagnosticoConexao.motivoTroca(ultimoDiagnostico))) {
                        break;
                    }
                    throw new Exception(ultimoDiagnostico.mensagemUsuario, ultimaCausa);
                }
            }
        }
        if (ultimoDiagnostico != null) {
            throw new Exception(ultimoDiagnostico.mensagemUsuario, ultimaCausa);
        }
        throw ultimaCausa != null ? ultimaCausa : new Exception("sem resposta do Google");
    }

    /** Mostra, sem deixar dúvida, qual voz está falando agora — e o motivo, se não for a do PC. */
    private void atualizarEstadoVoz() {
        if (estadoVoz == null) return;
        List<String> chaves = lerChaves();
        boolean temChave = !chaves.isEmpty();
        SnapshotRede foto = snapshotRede();
        String rotulo = VozGemini.rotuloFonteAtual(temChave, foto.status, vozEscolhida,
                ultimoDiagnosticoVoz);
        if (temChave) {
            rotulo += " · usando a " + RodizioChaves.rotulo(indiceChaveAtual(chaves.size()), chaves.size());
        }
        estadoVoz.setText(rotulo);
        boolean usandoPc = temChave && foto.podeTentar()
                && (ultimoDiagnosticoVoz == null || ultimoDiagnosticoVoz.sucesso);
        estadoVoz.setTextColor(Color.parseColor(usandoPc ? "#38E1FF" : "#FFB23F"));
    }

    /**
     * Botão "Testar a voz": testa em etapas — rede, chave e voz — e fala em
     * qual etapa parou, com o motivo exato. A etapa da voz usa a mesma
     * repetição + rodízio da fala normal.
     */
    private void testarVoz() {
        if (lerChave() == null) {
            String aviso = "Teste da voz parou na etapa da chave: falta salvar a chave do Google. "
                    + "Cole a chave e toque em Salvar a chave.";
            RegistroErros.evento(this, "teste-voz", "etapa=chave tipo=SEM_CHAVE");
            mostrarStatus(aviso);
            atualizarEstadoVoz();
            falarReservaDireto(aviso);
            return;
        }
        mostrarStatus("Testando a conexão em etapas: 1 rede, 2 chave, 3 voz...");
        RegistroErros.evento(this, "teste-voz", "teste iniciado (rede -> chave -> voz)");
        new Thread(() -> {
            // Etapa 1: rede (foto do Android + HTTPS real ao Google)
            SnapshotRede foto = snapshotRede();
            RegistroErros.evento(this, "teste-voz", "etapa rede: foto=" + foto.status
                    + " (" + foto.detalhe + ")");
            DiagnosticoConexao.Resultado rede = foto.semRedeConfirmado()
                    ? DiagnosticoConexao.semRede(DiagnosticoConexao.Etapa.REDE, foto.detalhe)
                    : VozGemini.sondarHttpsGoogle(foto.status);
            RegistroErros.evento(this, "teste-voz", "etapa rede: " + rede.resumoTecnico());
            if (!rede.sucesso) {
                ultimoDiagnosticoVoz = rede;
                ultimoErroVozGemini = rede.mensagemUsuario;
                String aviso = "Teste da voz parou na etapa da rede: " + rede.mensagemUsuario
                        + ". Detalhe guardado no registro de diagnóstico.";
                runOnUiThread(() -> {
                    mostrarStatus(aviso);
                    atualizarEstadoVoz();
                    falarReservaDireto(aviso);
                });
                return;
            }
            runOnUiThread(() -> mostrarStatus("Teste 1 de 3: rede respondeu ao Google. Testando a chave..."));

            // Etapa 2: chave (com rodízio se a atual for recusada/no limite)
            int total = Math.max(1, lerChaves().size());
            DiagnosticoConexao.Resultado chaveResultado = null;
            int chavesTestadas = 0;
            while (chavesTestadas < total) {
                String chave = lerChave();
                if (chave == null) break;
                chavesTestadas++;
                chaveResultado = VozGemini.testarChave(chave, snapshotRede().status);
                RegistroErros.evento(this, "teste-voz", "etapa chave ("
                        + RodizioChaves.rotulo(indiceChaveAtual(total), total) + "): "
                        + chaveResultado.resumoTecnico());
                if (chaveResultado.sucesso) break;
                int restantes = total - chavesTestadas;
                if (DiagnosticoConexao.acaoAposFalha(chaveResultado, 2, restantes)
                        == DiagnosticoConexao.Acao.TROCAR_CHAVE
                        && avancarChave(DiagnosticoConexao.motivoTroca(chaveResultado))) {
                    continue;
                }
                break;
            }
            if (chaveResultado == null || !chaveResultado.sucesso) {
                DiagnosticoConexao.Resultado falha = chaveResultado != null ? chaveResultado
                        : DiagnosticoConexao.classificarExcecao(DiagnosticoConexao.Etapa.CHAVE,
                                new Exception("sem a chave do Google salva"), foto.status);
                ultimoDiagnosticoVoz = falha;
                ultimoErroVozGemini = falha.mensagemUsuario;
                String aviso = "Teste da voz parou na etapa da chave: " + falha.mensagemUsuario
                        + ". A rede respondeu; confira a chave na seção Voz do Mix.";
                runOnUiThread(() -> {
                    mostrarStatus(aviso);
                    atualizarEstadoVoz();
                    falarReservaDireto(aviso);
                });
                return;
            }
            runOnUiThread(() -> mostrarStatus("Teste 2 de 3: chave aceita pelo Google. Testando a voz..."));

            // Etapa 3: voz
            if (liveAtivo) {
                if (sessaoLive != null && sessaoLive.conectada()) {
                    RegistroErros.evento(this, "teste-voz",
                            "etapa voz: sessão Live conectada; trocando para a voz " + vozEscolhida);
                    ultimoDiagnosticoVoz = null;
                    ultimoErroVozGemini = null;
                    runOnUiThread(() -> {
                        mostrarStatus("Teste completo: rede, chave e Live responderam. "
                                + "Trocando para a voz " + vozEscolhida + "...");
                        atualizarEstadoVoz();
                        sessaoLive.trocarVoz(vozEscolhida);
                    });
                    preGerarFrasesSistema();
                } else {
                    DiagnosticoConexao.Resultado falha = ultimoDiagnosticoLive != null
                            ? ultimoDiagnosticoLive
                            : DiagnosticoConexao.classificarExcecao(DiagnosticoConexao.Etapa.LIVE,
                                    new Exception("a sessão Live ainda não conectou"), foto.status);
                    ultimoDiagnosticoVoz = falha;
                    ultimoErroVozGemini = falha.mensagemUsuario;
                    String aviso = "Teste da voz parou na etapa da voz: rede e chave responderam, "
                            + "mas a sessão Live não conectou porque " + falha.mensagemUsuario + ".";
                    runOnUiThread(() -> {
                        mostrarStatus(aviso);
                        atualizarEstadoVoz();
                        falarReservaDireto(aviso);
                    });
                }
                return;
            }
            String frase = "Pronto, Rosielson. Teste completo: rede, chave e voz do PC responderam, "
                    + "na voz " + vozEscolhida + ". Pode falar.";
            int geracao = ++geracaoFala;
            try {
                VozGemini.Audio audio = sintetizarComRodizio(frase, geracao);
                if (audio == null || geracao != geracaoFala || destruida) return;
                RegistroErros.evento(this, "teste-voz", "etapa voz: sucesso (voz " + vozEscolhida + ")");
                preGerarFrasesSistema();
                runOnUiThread(() -> {
                    mostrarStatus("Teste completo: rede, chave e voz do PC responderam.");
                    // 2.1.4: o teste fala pela fila única (sem sobrepor outra fala).
                    pararFalaAtual();
                    String limpa = VozGemini.limparTextoFala(frase);
                    filaFala.enfileirar(limpa);
                    falandoAgora = true;
                    textoFaladoAtual = limpa;
                    if (conversa.ativa() && conversa.estado() != Conversa.Estado.PAUSADO
                            && conversa.estado() != Conversa.Estado.DESLIGADO) {
                        conversa.iniciouFala();
                        if (!escutaSuspensaVideo) agendarEscuta(0);
                    }
                    atualizarEstadoUI();
                    tocarPcm(audio, ++geracaoFala);
                });
            } catch (FalhaSinteseVoz falha) {
                ultimoDiagnosticoVoz = falha.diagnostico;
                ultimoErroVozGemini = falha.diagnostico.mensagemUsuario;
                String aviso = "Teste da voz parou na etapa da voz: rede e chave responderam, mas "
                        + falha.diagnostico.mensagemUsuario + ". "
                        + DiagnosticoConexao.mensagemFallbackVoz(
                                falha.diagnostico, falha.tentativas, falha.chavesTentadas);
                RegistroErros.evento(this, "teste-voz", "etapa voz: " + falha.diagnostico.resumoTecnico());
                runOnUiThread(() -> {
                    mostrarStatus(aviso);
                    atualizarEstadoVoz();
                    falarReservaDireto(aviso);
                });
            }
        }, "teste-conexao-voz").start();
    }

    // ---------- ciclo de vida ----------
    @Override
    protected void onPause() {
        super.onPause();
        emPrimeiroPlano = false;
        RegistroErros.evento(this, "ciclo",
                "app em SEGUNDO plano (jarvisLigado=" + jarvisLigadoPeloUsuario
                        + " servicoMic=" + ServicoBolha.estaRodando()
                        + " live=" + (sessaoLive != null && sessaoLive.conectada()) + ")");
        // 2.2.1: com o Mix ligado, o serviço de microfone tem que
        // estar de pé ANTES de sair da frente — se caiu, sobe agora
        // (ainda em transição de primeiro plano) e o microfone NUNCA
        // é silenciado por sair do app. Era o "flutuante não
        // responde": sem o serviço rodando, o onPause silenciava o
        // mic e só tocar na bolinha/abrir o app acordava a escuta.
        if (jarvisLigadoPeloUsuario && !ServicoBolha.estaRodando()) {
            bolhaAtiva = ServicoBolha.iniciar(this);
            RegistroErros.evento(this, "bolha",
                    "onPause: serviço de microfone " + (bolhaAtiva
                            ? "subiu na saída do app" : "RECUSADO na saída do app")
                            + " (mic segue aberto; vigia de mic mudo ativa)");
        }
        if (sessaoLive != null) {
            sessaoLive.definirEmSegundoPlano(true, ServicoBolha.estaRodando());
            if (jarvisLigadoPeloUsuario && !escutaSuspensaVideo) {
                sessaoLive.definirMicSilenciado(false);
            }
        }
        // 2.1.9: saiu do aplicativo de verdade — o personagem
        // flutuante aparece na outra tela com o pulo de entrada
        // (estalo + pulo + pouso). Com o app na frente ele nunca
        // aparece: fica só o personagem da tela principal.
        if (dialogoTelaAberto) {
            // 2.2.2 (regressão 9): o diálogo de compartilhar a tela do
            // Android cobre o Mix e dispara o onPause — não é saída do
            // app. O personagem flutuante NÃO aparece por cima do diálogo.
            RegistroErros.evento(this, "bolha",
                    "onPause pelo diálogo de tela do Android: personagem flutuante não aparece");
        } else {
            EstadoBolha.definirAppEmPrimeiroPlano(false);
            if (jarvisLigadoPeloUsuario && bolinhaHabilitada()
                    && ServicoBolha.permissaoConcedida(this)) {
                EstadoBolha.definirPuloEntradaPendente(true);
            }
            EstadoBolha.solicitarSincroniaBolha();
        }
        pararAnimacaoTela();
        if (jarvisLigadoPeloUsuario) {
            // Mix ligado: microfone e sessão continuam fora da tela —
            // sem precisar tocar na bolinha para "acordar" a escuta.
            if (orb != null) orb.pausarAnimacao();
            if (orbTopo != null) orbTopo.pausarAnimacao();
            return;
        }
        // Mix desligado: fora da tela o microfone desliga; volta
        // sozinho no onResume se a conversa estiver ligada.
        pararEscuta();
        if (sessaoLive != null) sessaoLive.definirMicSilenciado(true);
        if (orb != null) orb.pausarAnimacao();
        if (orbTopo != null) orbTopo.pausarAnimacao();
    }

    @Override
    protected void onResume() {
        super.onResume();
        emPrimeiroPlano = true;
        RegistroErros.evento(this, "ciclo",
                "app em PRIMEIRO plano (jarvisLigado=" + jarvisLigadoPeloUsuario
                        + " servicoMic=" + ServicoBolha.estaRodando()
                        + " live=" + (sessaoLive != null && sessaoLive.conectada()) + ")");
        if (sessaoLive != null) {
            sessaoLive.definirEmSegundoPlano(false, ServicoBolha.estaRodando());
        }
        // 2.1.9: voltou para o aplicativo — o flutuante some (pulo
        // de volta) e o personagem da tela aterrissa.
        boolean estavaFlutuando = ServicoBolha.bolinhaVisivel();
        EstadoBolha.definirAppEmPrimeiroPlano(true);
        EstadoBolha.solicitarSincroniaBolha();
        if (corpoTela != null) {
            corpoTela.setAlpha(1f);
            corpoTela.setScaleX(1f);
            corpoTela.setScaleY(1f);
            corpoTela.setTranslationY(0f);
        }
        if (estavaFlutuando) {
            handler.postDelayed(this::animarPousoTela, 250);
        }
        if (abrirCapturaAoVoltar) {
            abrirCapturaAoVoltar = false;
            RegistroErros.evento(this, "captura",
                    "app voltou ao primeiro plano: abrindo o diálogo de tela inteira");
            handler.postDelayed(this::pedirPermissaoTela, 300);
        }
        if (orb != null) orb.retomarAnimacao();
        if (orbTopo != null) orbTopo.retomarAnimacao();
        iniciarAnimacaoTela();
        atualizarBolha(); // ele pode ter concedido a permissão da bolinha agora
        atualizarPermissoesUI();
        // 2.1.5: voltou da tela de permissão da bolinha com o "sim" por voz:
        // ativa a bolinha e sai do aplicativo na hora.
        if (bolhaPendenteSair && ServicoBolha.permissaoConcedida(this) && bolinhaHabilitada()) {
            bolhaPendenteSair = false;
            atualizarBolha();
            // 2.1.7: a confirmação sai de dentro da verificação de
            // visibilidade — permissão concedida não é bolinha na tela.
            sairParaModoFlutuante(ConfiguracaoVoz.AcaoBolha.ATIVAR_E_SAIR, true);
        }
        // 2.1.5: voltou da permissão da bolinha dentro do "permitir tudo".
        if (fluxoPermitirTudoAtivo && etapaPermitirTudo == PermissoesFluxo.Permissao.BOLINHA) {
            avancarFluxoPermitirTudo();
        }
        if (sessaoLive != null && liveAtivo && !livePausado && !escutaSuspensaVideo) {
            sessaoLive.definirMicSilenciado(false);
        }
        atualizarEstadoUI();
        atualizarEstadoLive();
        verificarLembreteDisparado();
        if (conversa.ativa() && conversa.podeOuvirAgora() && !ocupado && !escutaSuspensaVideo) {
            agendarEscuta(400);
        }
    }

    @Override
    protected void onDestroy() {
        destruida = true;
        pararAcompanhamento(false);
        EstadoBolha.definirAoPedirReconexaoSessao(null);
        EstadoBolha.definirLiveEsperada(false);
        EstadoBolha.aoPedirPausa = null;
        EstadoBolha.definir(EstadoBolha.Estado.DESLIGADO);
        ServicoBolha.parar(this);
        geracaoReconexaoRede++;
        if (callbackRede != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(callbackRede);
            } catch (Exception ignored) {}
            callbackRede = null;
        }
        geracaoFala++;
        geracaoDialogo++;
        if (sessaoLive != null) sessaoLive.desconectar();
        pararVozGemini();
        if (orb != null) orb.pausarAnimacao();
        pararEscuta();
        if (escutaLocal != null) escutaLocal.liberar();
        destruirReconhecedor();
        if (reconhecedorClassico != null) {
            try { reconhecedorClassico.destroy(); } catch (Exception ignored) {}
            reconhecedorClassico = null;
        }
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) {}
            try { tts.shutdown(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean concedido = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        // 2.1.5: fluxo "permitir tudo" — cada resposta avança para a próxima.
        if (requestCode == COD_PERMISSAO_FLUXO_MIC || requestCode == COD_PERMISSAO_FLUXO_NOTIF) {
            RegistroErros.evento(this, "permissoes", "permitir tudo: "
                    + (requestCode == COD_PERMISSAO_FLUXO_MIC ? "microfone" : "notificações")
                    + " " + (concedido ? "concedida" : "negada"));
            atualizarPermissoesUI();
            avancarFluxoPermitirTudo();
            return;
        }
        if (requestCode == COD_NOTIFICACOES) {
            RegistroErros.evento(this, "lembretes", "permissão de notificações "
                    + (concedido ? "concedida" : "negada"));
            if (!concedido) {
                mostrarStatus("Sem a permissão de notificações, o lembrete não apita na hora. "
                        + "Ele fica salvo e eu falo quando você abrir o Mix.");
            }
            return;
        }
        RegistroErros.evento(this, "escuta", "permissão do microfone " + (concedido ? "concedida" : "negada"));
        atualizarEstadoUI();
        if (!concedido) {
            mostrarSemPermissaoMic();
            return;
        }
        if (requestCode == COD_MICROFONE) {
            pedirPorVoz();
        } else if (requestCode == COD_MICROFONE_CONVERSA) {
            if (conversa.estado() == Conversa.Estado.PAUSADO) {
                alternarPausa();
            } else if (!conversa.ativa() && !liveAtivo) {
                ligarConversaOuLive();
            } else {
                agendarEscuta(300);
            }
        }
    }
}
