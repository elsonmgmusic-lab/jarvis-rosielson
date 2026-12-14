package br.com.rosielson.jarvisvideo;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Serviço em primeiro plano da bolinha flutuante (2.1.4).
 *
 * Mantém o processo (e com ele o microfone e a sessão Live da
 * MainActivity) vivo quando ele sai do aplicativo — sem isto o Android
 * restringe rede e microfone em segundo plano, a sessão cai (o erro de
 * DNS ao sair da tela) e a voz despenca para a do celular.
 *
 * A bolinha é a esfera dourada em miniatura, arrastável, com os mesmos
 * estados da esfera grande. Toque abre o Mix; toque longo pausa ou
 * retoma a conversa. Desligar o Mix para o serviço: a bolinha some
 * e o microfone fecha.
 *
 * Vigia da bolinha (2.1.7): enquanto o modo flutuante estiver ativo e
 * o Mix ligado, uma verificação periódica garante que a janela
 * existe, está anexada, visível, com layout e dentro da tela — se o
 * sistema remover a janela (permissão revogada, troca de tela) ou ela
 * ficar fora da tela (rotação), a vigia remonta/reposiciona. A
 * confirmação "estou no modo flutuante" só sai com
 * EstadoBolha.janelaVisivel() true. Na 2.1.6 a bolinha sumia porque:
 * (1) com o serviço já rodando, ligar o flutuante só mudava uma flag
 * e ninguém mandava montar a janela; (2) addView que falhava deixava
 * a referência da view viva, bloqueando qualquer nova tentativa;
 * (3) a confirmação usava "serviço rodando" como se fosse "bolinha
 * visível".
 */
public class ServicoBolha extends Service {

    private static final String CANAL = "jarvis_ouvindo";
    private static final int ID_NOTIFICACAO = 4214;
    private static final long INTERVALO_VIGIA_MS = 1500;

    private WindowManager janela;
    private FrameLayout bolha;
    private OrbView esfera;
    private WindowManager.LayoutParams parametros;
    /** addView deu certo e a janela está no WindowManager. */
    private boolean bolhaMontada = false;
    /** Ciclos seguidos com a janela anexada mas ainda sem layout (largura 0). */
    private int ciclosSemLayout = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pulsoMic;
    private Runnable vigia;
    /** CPU acordada com o Mix ligado: mic/sessão não dormem em segundo plano. */
    private android.os.PowerManager.WakeLock travaCpu;
    private long ultimaForcadaSessaoMs = 0;
    private BroadcastReceiver receptorTela;

    // ----- personagem flutuante (2.1.8) -----
    /** Visual atual da janela: personagem (true) ou esfera (false). */
    private boolean visualPersonagem = false;
    private int alturaPersonagemAtualDp = 0;
    private int larguraJanela = 0;
    private int alturaJanela = 0;
    private FrameLayout corpoPersonagem;
    private ImageView imagemPersonagem;
    private VisaoPersonagem.BocaView bocaPersonagem;
    private PersonagemFlutuante.Pose poseAtual = PersonagemFlutuante.Pose.BASE;
    private boolean espelhadoAtual = false;
    private android.widget.TextView seloOlhando;
    private boolean seloOlhandoVisivel = false;
    private double aberturaBocaAtual = 0;
    private long inicioAnimacaoMs = 0;
    /** Máquina de espera (2.2.1): vida natural quando parado. */
    private final EsperaPersonagem.Maquina maquinaEspera = new EsperaPersonagem.Maquina();
    private EsperaPersonagem.GestoEspera gestoEsperaAnterior = EsperaPersonagem.GestoEspera.NENHUM;
    private String spriteEsperaAtual = null;
    private ValueAnimator animadorPulo;
    private android.media.SoundPool sons;
    private int somEstalo = 0;
    private int somPulo = 0;
    /** Posição preservada ao remontar por troca de visual/tamanho. */
    private int[] posicaoPreservada = null;
    private static Bitmap bitmapPersonagemCache = null;
    private static boolean bitmapPersonagemTentado = false;

    // marcador + caminhada até o ponto explicado
    private VisaoPersonagem.MarcadorView marcador;
    private WindowManager.LayoutParams parametrosMarcador;
    private boolean marcadorMontado = false;
    private ValueAnimator animadorCaminhada;
    private java.util.List<ApontarTela.Ponto> sequenciaApontamento;
    private int indiceApontamento = 0;
    private int casaX = -1;
    private int casaY = -1;
    private int ladoApontamento = -1;
    private boolean apontando = false;
    private Runnable proximoPassoApontamento;

    /** O serviço de microfone está rodando? (diagnóstico da sessão) */
    private static volatile boolean rodando = false;

    public static boolean estaRodando() { return rodando; }

    /** A bolinha está de verdade na tela agora? (janela anexada e visível) */
    public static boolean bolinhaVisivel() { return EstadoBolha.janelaVisivel(); }

    public static boolean permissaoConcedida(Context contexto) {
        return Settings.canDrawOverlays(contexto);
    }

    /**
     * Sobe o serviço de microfone. Tem que ser chamado com o app em
     * primeiro plano (regra do Android 14 para FGS de microfone): a
     * MainActivity chama ao LIGAR o Mix, nunca em segundo plano.
     * Devolve false (sem derrubar o app) se o sistema recusar.
     */
    public static boolean iniciar(Context contexto) {
        try {
            Intent i = new Intent(contexto, ServicoBolha.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                contexto.startForegroundService(i);
            } else {
                contexto.startService(i);
            }
            return true;
        } catch (Throwable t) {
            RegistroErros.registrar(contexto, "bolha: iniciar serviço", t);
            return false;
        }
    }

    public static void parar(Context contexto) {
        contexto.stopService(new Intent(contexto, ServicoBolha.class));
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        criarCanal();
        if (!subirPrimeiroPlano()) {
            stopSelf();
            return;
        }
        rodando = true;
        adquirirTravaCpu();
        EstadoBolha.definirOuvinte(estado -> handler.post(() -> {
            aplicarEstado(estado);
            atualizarNotificacao(estado);
        }));
        EstadoBolha.definirAoSincronizar(
                () -> handler.post(() -> sincronizarBolha("pedido da tela")));
        EstadoBolha.definirExecutorApontamento(new EstadoBolha.ExecutorApontamento() {
            @Override public void apontar(java.util.List<ApontarTela.Ponto> pontos) {
                handler.post(() -> iniciarApontamento(pontos));
            }
            @Override public void cancelar() {
                handler.post(() -> cancelarApontamento("cancelado pela tela"));
            }
        });
        // 2.2.2: na foto de uma pergunta sobre a tela, o personagem some
        // por um instante (não cobre o que ele quer mostrar) e volta.
        EstadoBolha.definirOcultadorCaptura(new EstadoBolha.OcultadorCaptura() {
            @Override public void ocultar(long prazoMs) {
                handler.post(() -> {
                    definirOcultoCaptura(true);
                    handler.removeCallbacks(restaurarAposCaptura);
                    handler.postDelayed(restaurarAposCaptura, Math.max(300, prazoMs));
                });
            }
            @Override public void mostrar() {
                handler.post(restaurarAposCaptura);
            }
        });
        registrarReceptorTela();
        carregarSons();
        sincronizarBolha("criação do serviço");
        aplicarEstado(EstadoBolha.atual());
        iniciarPulsoMic();
        iniciarVigia();
        RegistroErros.evento(this, "bolha",
                "serviço de microfone iniciado (FGS microphone; sobreposição="
                        + (permissaoConcedida(this) ? "permitida" : "NÃO permitida")
                        + " flutuante=" + (EstadoBolha.flutuanteHabilitado() ? "ligado" : "desligado")
                        + " bolinha=" + (EstadoBolha.janelaVisivel() ? "visível" : "oculta") + ")");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // startForegroundService exige startForeground a cada chamada;
        // repetir é inofensivo e mantém o contrato do Android 14.
        subirPrimeiroPlano();
        sincronizarBolha("onStartCommand");
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration novaConfig) {
        super.onConfigurationChanged(novaConfig);
        // Rotação/troca de tela: a vigia reposiciona a bolinha na hora.
        sincronizarBolha("mudança de configuração (rotação/tela)");
    }

    @Override
    public void onDestroy() {
        rodando = false;
        liberarTravaCpu();
        EstadoBolha.definirOuvinte(null);
        EstadoBolha.definirAoSincronizar(null);
        EstadoBolha.definirExecutorApontamento(null);
        EstadoBolha.definirOcultadorCaptura(null);
        handler.removeCallbacks(restaurarAposCaptura);
        cancelarApontamento("serviço encerrado");
        removerMarcador();
        if (animadorPulo != null) animadorPulo.cancel();
        if (sons != null) { sons.release(); sons = null; }
        if (pulsoMic != null) handler.removeCallbacks(pulsoMic);
        if (vigia != null) handler.removeCallbacks(vigia);
        if (receptorTela != null) {
            try { unregisterReceiver(receptorTela); } catch (Exception ignored) {}
            receptorTela = null;
        }
        removerBolha("serviço encerrado");
        RegistroErros.evento(this, "bolha", "serviço da bolinha encerrado");
        super.onDestroy();
    }

    private boolean subirPrimeiroPlano() {
        try {
            Notification notificacao = montarNotificacao(EstadoBolha.atual());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID_NOTIFICACAO, notificacao,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(ID_NOTIFICACAO, notificacao);
            }
            return true;
        } catch (Throwable t) {
            // Sem FGS de microfone o Android cala a captura em segundo
            // plano: registra o motivo exato em vez de fingir que subiu.
            RegistroErros.registrar(this, "bolha: startForeground microfone", t);
            return false;
        }
    }

    /** Bloquear/desbloquear a tela pode derrubar a janela: confere na hora. */
    private void registrarReceptorTela() {
        receptorTela = new BroadcastReceiver() {
            @Override
            public void onReceive(Context contexto, Intent intent) {
                sincronizarBolha("tela ligou/desbloqueou");
            }
        };
        IntentFilter filtro = new IntentFilter();
        filtro.addAction(Intent.ACTION_SCREEN_ON);
        filtro.addAction(Intent.ACTION_USER_PRESENT);
        try {
            registerReceiver(receptorTela, filtro);
        } catch (Exception e) {
            RegistroErros.registrar(this, "bolha: receptor de tela", e);
            receptorTela = null;
        }
    }

    // ---------- notificação ----------

    private void criarCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel canal = new NotificationChannel(CANAL, "Mix ouvindo",
                NotificationManager.IMPORTANCE_LOW);
        canal.setDescription("Mantém o Mix ouvindo enquanto ele estiver ligado");
        canal.setShowBadge(false);
        nm.createNotificationChannel(canal);
    }

    private Notification montarNotificacao(EstadoBolha.Estado estado) {
        Intent abrir = new Intent(this, MainActivity.class);
        abrir.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent toque = PendingIntent.getActivity(this, 0, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CANAL)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_notificacao)
                .setContentTitle(EstadoBolha.textoNotificacao(estado))
                // 2.2.2: o texto falava em "bolinha" (o flutuante agora é
                // o personagem) e o microfone fica aberto com o Mix
                // ligado, não só com o flutuante na tela.
                .setContentText("Microfone aberto enquanto o Mix estiver ligado. "
                        + "Toque para abrir o Mix.")
                .setContentIntent(toque)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void atualizarNotificacao(EstadoBolha.Estado estado) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(ID_NOTIFICACAO, montarNotificacao(estado));
    }

    // ---------- bolinha + vigia (2.1.7) ----------

    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }

    private void iniciarVigia() {
        vigia = new Runnable() {
            @Override public void run() {
                sincronizarBolha("vigia");
                vigiarSessao();
                handler.postDelayed(this, INTERVALO_VIGIA_MS);
            }
        };
        handler.postDelayed(vigia, INTERVALO_VIGIA_MS);
    }

    /**
     * Vigia da sessão Live (2.2.1): o serviço é quem fica vivo em
     * segundo plano; se a Live era esperada e ficou sem conexão tempo
     * demais, cobra a reconexão da MainActivity — sem depender de
     * tocar na bolinha. Transições relevantes vão ao diagnóstico.
     */
    private void vigiarSessao() {
        long agora = System.currentTimeMillis();
        long semConexao = EstadoBolha.msSemConexao(agora);
        long desdeForcada = ultimaForcadaSessaoMs == 0
                ? Long.MAX_VALUE : agora - ultimaForcadaSessaoMs;
        if (RedeReconexao.deveForcarReconexao(true, EstadoBolha.liveEsperada(),
                EstadoBolha.sessaoConectada(), semConexao, desdeForcada)) {
            ultimaForcadaSessaoMs = agora;
            RegistroErros.evento(this, "bolha",
                    "vigia de sessão: Live sem conexão há " + (semConexao / 1000)
                            + "s; pedindo reconexão à tela (serviço="
                            + (rodando ? "ativo" : "inativo") + ")");
            EstadoBolha.pedirReconexaoSessao();
        }
    }

    private void adquirirTravaCpu() {
        try {
            android.os.PowerManager pm =
                    (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            travaCpu = pm.newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK, "mix:servico-mic");
            travaCpu.setReferenceCounted(false);
            travaCpu.acquire();
            RegistroErros.evento(this, "bolha",
                    "trava de CPU adquirida (sessão quente em segundo plano)");
        } catch (Exception e) {
            RegistroErros.registrar(this, "bolha: trava de CPU", e);
            travaCpu = null;
        }
    }

    private void liberarTravaCpu() {
        if (travaCpu != null) {
            try {
                if (travaCpu.isHeld()) travaCpu.release();
            } catch (Exception ignored) {}
            travaCpu = null;
        }
    }

    /**
     * Garante o estado certo da janela: monta se devia estar visível e
     * não está, remonta se o sistema removeu/quebrou, reposiciona se
     * saiu da tela, remove se o flutuante foi desligado ou a permissão
     * caiu. Toda decisão e falha vai para o diagnóstico.
     */
    private void sincronizarBolha(String origem) {
        boolean permissao = permissaoConcedida(this);
        // 2.1.9: com o aplicativo na frente o flutuante NÃO aparece
        // (quem aparece é o personagem da tela principal) — nunca
        // dois personagens ao mesmo tempo.
        boolean deveMostrar = EstadoBolha.deveMostrarBolha(
                true, EstadoBolha.flutuanteHabilitado(), permissao,
                EstadoBolha.appEmPrimeiroPlano());
        boolean temJanela = bolha != null && bolhaMontada;
        boolean anexada = bolha != null && bolha.isAttachedToWindow();
        boolean visivel = bolha != null && bolha.getVisibility() == View.VISIBLE;
        int largura = bolha != null ? bolha.getWidth() : 0;
        if (temJanela && anexada && largura <= 0) ciclosSemLayout++;
        else ciclosSemLayout = 0;
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        boolean posicaoOk = parametros != null && EstadoBolha.posicaoDentroDaTelaWH(
                parametros.x, parametros.y, m.widthPixels, m.heightPixels,
                larguraJanela > 0 ? larguraJanela : dp(72),
                alturaJanela > 0 ? alturaJanela : dp(72));
        EstadoBolha.AcaoVigia acao = EstadoBolha.acaoVigia(
                deveMostrar, temJanela, anexada, visivel, largura, ciclosSemLayout, posicaoOk);
        // Troca de visual (personagem <-> bolinha) ou de tamanho: remonta
        // na mesma posição, sem esperar a janela quebrar.
        boolean visualDesejado = EstadoBolha.estiloPersonagem() && bitmapPersonagem() != null;
        if (acao == EstadoBolha.AcaoVigia.NADA && temJanela
                && (visualDesejado != visualPersonagem
                        || (visualPersonagem
                                && EstadoBolha.alturaPersonagemDp() != alturaPersonagemAtualDp))) {
            acao = EstadoBolha.AcaoVigia.REMONTAR;
            if (parametros != null) posicaoPreservada = new int[]{parametros.x, parametros.y};
            RegistroErros.evento(this, "bolha",
                    "vigia (" + origem + "): troca de visual/tamanho pedida; remontando");
        }
        switch (acao) {
            case MONTAR: {
                boolean ok = montarBolha();
                RegistroErros.evento(this, "bolha",
                        "vigia (" + origem + "): montar bolinha -> " + (ok ? "visível" : "FALHOU")
                                + " (sobreposição=" + permissao + ")");
                break;
            }
            case REMONTAR: {
                RegistroErros.evento(this, "bolha",
                        "vigia (" + origem + "): bolinha sumiu/quebrou (anexada=" + anexada
                                + " visível=" + visivel + " largura=" + largura
                                + " ciclosSemLayout=" + ciclosSemLayout + "); remontando");
                removerBolha("vigia: janela quebrada");
                boolean ok = montarBolha();
                RegistroErros.evento(this, "bolha",
                        "vigia (" + origem + "): remontagem -> " + (ok ? "visível" : "FALHOU"));
                break;
            }
            case REPOSICIONAR: {
                int[] pos = EstadoBolha.limitarPosicaoWH(
                        parametros.x, parametros.y, m.widthPixels, m.heightPixels,
                        larguraJanela > 0 ? larguraJanela : dp(72),
                        alturaJanela > 0 ? alturaJanela : dp(72));
                parametros.x = pos[0];
                parametros.y = pos[1];
                try {
                    janela.updateViewLayout(bolha, parametros);
                    RegistroErros.evento(this, "bolha",
                            "vigia (" + origem + "): bolinha reposicionada para dentro da tela ("
                                    + pos[0] + "," + pos[1] + ")");
                } catch (Exception e) {
                    RegistroErros.registrar(this, "bolha: reposicionar", e);
                    removerBolha("vigia: reposicionar falhou");
                    montarBolha();
                }
                break;
            }
            case REMOVER:
                removerBolha(permissao
                        ? "modo flutuante desligado" : "permissão de sobreposição removida");
                RegistroErros.evento(this, "bolha",
                        "vigia (" + origem + "): bolinha oculta (sobreposição=" + permissao
                                + " flutuante=" + EstadoBolha.flutuanteHabilitado()
                                + "); microfone continua");
                break;
            default:
                break;
        }
        EstadoBolha.definirJanelaVisivel(
                deveMostrar && bolhaMontada && bolha != null
                        && bolha.isAttachedToWindow() && bolha.getVisibility() == View.VISIBLE);
    }

    /** Monta a janela da bolinha. True só com addView confirmado. */
    private boolean montarBolha() {
        if (!permissaoConcedida(this)) {
            RegistroErros.evento(this, "bolha",
                    "montar bolinha: sem permissão de sobreposição (canDrawOverlays=false)");
            return false;
        }
        if (!EstadoBolha.flutuanteHabilitado()) return false;
        janela = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (janela == null) {
            RegistroErros.evento(this, "bolha", "montar bolinha: WindowManager indisponível");
            return false;
        }

        // Visual (2.1.8): personagem do Rosielson em pé, ou a esfera
        // (reserva quando a imagem não está no build ou ele pede a bolinha).
        Bitmap bitmap = bitmapPersonagem();
        boolean personagem = EstadoBolha.estiloPersonagem() && bitmap != null;
        if (EstadoBolha.estiloPersonagem() && bitmap == null) {
            RegistroErros.evento(this, "bolha",
                    "personagem pedido, mas a imagem não está no build: usando a bolinha");
        }
        FrameLayout nova = new FrameLayout(this);
        OrbView novaEsfera = null;
        FrameLayout novoCorpo = null;
        ImageView novaImagem = null;
        VisaoPersonagem.BocaView novaBoca = null;
        int largura;
        int altura;
        if (personagem) {
            altura = dp(EstadoBolha.alturaPersonagemDp());
            largura = PersonagemFlutuante.larguraParaAltura(altura);
            novoCorpo = new FrameLayout(this);
            novaImagem = new ImageView(this);
            novaImagem.setImageBitmap(bitmap);
            novaImagem.setScaleType(ImageView.ScaleType.FIT_XY);
            novoCorpo.addView(novaImagem, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            // 2.1.9: os braços são os do próprio desenho (sprites por
            // gesto); por cima só a boca animada.
            novaBoca = new VisaoPersonagem.BocaView(this);
            novaBoca.definirSprites(VisaoPersonagem.spritesBoca(getAssets()));
            novaBoca.definirAssets(getAssets());
            novoCorpo.addView(novaBoca, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            // Indicador visível do acompanhamento em tempo real (2.2.0).
            seloOlhando = new android.widget.TextView(this);
            seloOlhando.setText("👁 vendo sua tela");
            seloOlhando.setTextSize(9);
            seloOlhando.setTextColor(0xFFFFFFFF);
            seloOlhando.setGravity(Gravity.CENTER);
            GradientDrawable fundoSelo = new GradientDrawable();
            fundoSelo.setShape(GradientDrawable.RECTANGLE);
            fundoSelo.setCornerRadius(dp(10));
            fundoSelo.setColor(0xCC0B3D2E);
            fundoSelo.setStroke(dp(1), 0xFF2EE6A8);
            seloOlhando.setBackground(fundoSelo);
            seloOlhando.setPadding(dp(6), dp(2), dp(6), dp(2));
            FrameLayout.LayoutParams lpSelo = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            lpSelo.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            seloOlhando.setLayoutParams(lpSelo);
            seloOlhando.setVisibility(EstadoBolha.acompanhandoTela() ? View.VISIBLE : View.GONE);
            seloOlhandoVisivel = EstadoBolha.acompanhandoTela();
            novoCorpo.addView(seloOlhando);
            nova.addView(novoCorpo, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            nova.setElevation(dp(8));
        } else {
            largura = dp(72);
            altura = dp(72);
            GradientDrawable fundo = new GradientDrawable();
            fundo.setShape(GradientDrawable.OVAL);
            fundo.setColor(0xE60B1220);
            fundo.setStroke(dp(2), 0xFF38E1FF);
            nova.setBackground(fundo);
            nova.setElevation(dp(8));
            novaEsfera = new OrbView(this);
            FrameLayout.LayoutParams lpEsfera = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            lpEsfera.setMargins(dp(6), dp(6), dp(6), dp(6));
            nova.addView(novaEsfera, lpEsfera);
            novaEsfera.retomarAnimacao();
        }

        WindowManager.LayoutParams novos = new WindowManager.LayoutParams(
                largura, altura,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        novos.gravity = Gravity.TOP | Gravity.START;
        android.util.DisplayMetrics metricas = getResources().getDisplayMetrics();
        int baseX = posicaoPreservada != null ? posicaoPreservada[0]
                : metricas.widthPixels - largura - dp(12);
        int baseY = posicaoPreservada != null ? posicaoPreservada[1] : dp(160);
        posicaoPreservada = null;
        int[] pos = EstadoBolha.limitarPosicaoWH(
                baseX, baseY, metricas.widthPixels, metricas.heightPixels, largura, altura);
        novos.x = pos[0];
        novos.y = pos[1];

        nova.setOnTouchListener(new ToqueBolha());
        try {
            janela.addView(nova, novos);
        } catch (Exception e) {
            // Sem zumbi: referência limpa para a vigia tentar de novo.
            RegistroErros.registrar(this, "bolha: addView falhou (sobreposição="
                    + permissaoConcedida(this) + " pos=" + novos.x + "," + novos.y
                    + " tamanho=" + largura + "x" + altura + ")", e);
            bolha = null;
            esfera = null;
            corpoPersonagem = null;
            imagemPersonagem = null;
            bocaPersonagem = null;
            parametros = null;
            bolhaMontada = false;
            EstadoBolha.definirJanelaVisivel(false);
            return false;
        }
        bolha = nova;
        esfera = novaEsfera;
        corpoPersonagem = novoCorpo;
        imagemPersonagem = novaImagem;
        bocaPersonagem = novaBoca;
        poseAtual = PersonagemFlutuante.Pose.BASE;
        espelhadoAtual = false;
        visualPersonagem = personagem;
        alturaPersonagemAtualDp = personagem ? EstadoBolha.alturaPersonagemDp() : 0;
        larguraJanela = largura;
        alturaJanela = altura;
        parametros = novos;
        bolhaMontada = true;
        ciclosSemLayout = 0;
        inicioAnimacaoMs = System.currentTimeMillis();
        EstadoBolha.definirJanelaVisivel(true);
        aplicarEstado(EstadoBolha.atual());
        if (personagem && EstadoBolha.consumirPuloEntradaPendente()) {
            animarPuloEntrada();
        }
        RegistroErros.evento(this, "bolha",
                (personagem ? "personagem montado e visível" : "bolinha montada e visível")
                        + " (pos=" + novos.x + "," + novos.y
                        + " tamanho=" + largura + "x" + altura + " tela=" + metricas.widthPixels
                        + "x" + metricas.heightPixels + ")");
        return true;
    }

    /** Imagem do personagem (assets/personagem.png), carregada uma vez. */
    private Bitmap bitmapPersonagem() {
        if (!bitmapPersonagemTentado) {
            bitmapPersonagemTentado = true;
            try (java.io.InputStream entrada = getAssets().open("personagem.png")) {
                bitmapPersonagemCache = BitmapFactory.decodeStream(entrada);
            } catch (Exception e) {
                bitmapPersonagemCache = null;
                RegistroErros.registrar(this, "bolha: carregar personagem.png", e);
            }
        }
        return bitmapPersonagemCache;
    }

    /** Sprites por pose (2.1.9): os braços desenhados de verdade. */
    private final java.util.Map<String, Bitmap> spritesCache = new java.util.HashMap<>();

    private Bitmap bitmapPose(PersonagemFlutuante.Pose pose, boolean espelhado) {
        String arquivo = PersonagemFlutuante.arquivoPose(pose, espelhado);
        Bitmap pronto = spritesCache.get(arquivo);
        if (pronto != null) return pronto;
        try (java.io.InputStream entrada = getAssets().open(arquivo)) {
            pronto = BitmapFactory.decodeStream(entrada);
        } catch (Exception e) {
            pronto = null;
        }
        if (pronto == null) pronto = bitmapPersonagem();
        if (pronto != null) spritesCache.put(arquivo, pronto);
        return pronto;
    }

    /** Sprite de um gesto de espera (null = só transformação). */
    private Bitmap bitmapEspera(EsperaPersonagem.GestoEspera gesto) {
        String arquivo = EsperaPersonagem.arquivoSprite(gesto);
        if (arquivo == null) return null;
        Bitmap pronto = spritesCache.get(arquivo);
        if (pronto != null) return pronto;
        try (java.io.InputStream entrada = getAssets().open(arquivo)) {
            pronto = BitmapFactory.decodeStream(entrada);
        } catch (Exception e) {
            pronto = null; // asset ainda não entregue: transformação cobre
        }
        if (pronto != null) spritesCache.put(arquivo, pronto);
        return pronto;
    }

    /** Troca o sprite com fade curto (sem salto entre poses). */
    private void aplicarSpriteComFade(Bitmap sprite) {
        if (imagemPersonagem == null || sprite == null) return;
        imagemPersonagem.setImageBitmap(sprite);
        imagemPersonagem.setAlpha(0.82f);
        imagemPersonagem.animate().alpha(1f).setDuration(140).start();
    }

    /** A imagem do personagem está disponível neste build? */
    public static boolean personagemDisponivel(Context contexto) {
        try (java.io.InputStream entrada = contexto.getAssets().open("personagem.png")) {
            return entrada != null;
        } catch (Exception e) {
            return false;
        }
    }

    private void removerBolha(String motivo) {
        if (janela != null && bolha != null && bolhaMontada) {
            try { janela.removeView(bolha); } catch (Exception ignored) {}
        }
        bolha = null;
        esfera = null;
        corpoPersonagem = null;
        imagemPersonagem = null;
        bocaPersonagem = null;
        seloOlhando = null;
        parametros = null;
        bolhaMontada = false;
        ciclosSemLayout = 0;
        EstadoBolha.definirJanelaVisivel(false);
        RegistroErros.evento(this, "bolha", "bolinha removida: " + motivo);
    }

    private void aplicarEstado(EstadoBolha.Estado estado) {
        if (esfera != null) esfera.definirEstadoVisual(EstadoBolha.visual(estado));
    }

    /**
     * Laço de animação (50 ms): a esfera pulsa com o microfone; o
     * personagem respira, balança conforme o estado, mexe a boca com a
     * amplitude da fala e o marcador pulsa enquanto aponta.
     */
    private void iniciarPulsoMic() {
        pulsoMic = new Runnable() {
            @Override public void run() {
                animarQuadro();
                handler.postDelayed(this, 50);
            }
        };
        handler.post(pulsoMic);
    }

    private void animarQuadro() {
        if (esfera != null) esfera.definirNivelMic(EstadoBolha.nivelMic());
        if (seloOlhando != null && EstadoBolha.acompanhandoTela() != seloOlhandoVisivel) {
            seloOlhandoVisivel = EstadoBolha.acompanhandoTela();
            seloOlhando.setVisibility(seloOlhandoVisivel ? View.VISIBLE : View.GONE);
        }
        if (marcador != null && marcadorMontado) {
            marcador.avancarPulso((System.currentTimeMillis() % 1200) / 1200.0);
        }
        if (corpoPersonagem == null) return;
        long agora = System.currentTimeMillis();
        double t = (agora - inicioAnimacaoMs) / 1000.0;
        EstadoBolha.Estado estado = EstadoBolha.atual();
        PersonagemFlutuante.Expressao expressao = PersonagemFlutuante.expressao(estado);
        boolean andando = animadorCaminhada != null && animadorCaminhada.isRunning();
        double inclinacao = apontando
                ? PersonagemFlutuante.inclinacaoApontando(ladoApontamento)
                : expressao.inclinacaoGraus;
        double balanco = expressao.balancoAmpGraus
                * Math.sin(t * 2 * Math.PI * 1000.0 / expressao.balancoPeriodoMs);
        // Espera natural (2.2.1): só ocioso de verdade — fala dele
        // ou do Mix, pensamento, tela e apontamento bloqueiam; ser
        // chamado cancela o gesto na hora.
        boolean conversaAtiva = estado != EstadoBolha.Estado.OUVINDO;
        if (EstadoBolha.nivelMic() > 0.12 || EstadoBolha.amplitudeFala() > 0.04) {
            maquinaEspera.registrarAtividade(agora);
        }
        EsperaPersonagem.GestoEspera gestoEspera =
                maquinaEspera.atualizar(agora, conversaAtiva, apontando || andando);
        if (gestoEspera != gestoEsperaAnterior) {
            RegistroErros.evento(this, "espera",
                    "gesto de espera: " + gestoEsperaAnterior + " -> " + gestoEspera
                            + " (ocioso=" + (maquinaEspera.ociosoMs(agora) / 1000) + "s)");
            gestoEsperaAnterior = gestoEspera;
        }
        double[] transformEspera = EsperaPersonagem.transformacao(
                gestoEspera, maquinaEspera.progresso(agora));
        corpoPersonagem.setRotation((float) (inclinacao + balanco + transformEspera[0]));
        double escala = 1.0 + expressao.respiracaoEscala * Math.sin(t * 2 * Math.PI / 3.4);
        corpoPersonagem.setScaleX((float) escala);
        corpoPersonagem.setScaleY((float) (escala * transformEspera[1]));
        if (!andando) {
            // falando: leve sobe-e-desce acompanhando a fala
            double sobe = estado == EstadoBolha.Estado.FALANDO
                    ? Math.sin(t * 2 * Math.PI * 2.2) * dp(1) : 0;
            corpoPersonagem.setTranslationY((float) (sobe
                    + transformEspera[2] * alturaJanela));
            corpoPersonagem.setTranslationX((float) (transformEspera[3] * larguraJanela));
        }
        // boca: amplitude real da fala (Live/Gemini) ou envelope do texto
        double amplitude = expressao.bocaAtiva ? EstadoBolha.amplitudeFala() : 0;
        aberturaBocaAtual = PersonagemFlutuante.aberturaBoca(amplitude, aberturaBocaAtual);
        if (bocaPersonagem != null) bocaPersonagem.definirAbertura(aberturaBocaAtual);
        // Gestos com os braços do desenho (2.1.9): troca o sprite
        // conforme o gesto — explicando alterna no ritmo das frases.
        if (imagemPersonagem != null) {
            PersonagemFlutuante.Gesto gesto = PersonagemFlutuante.gestoPara(
                    estado, apontando, EstadoBolha.gestoEspecial());
            double fase = (t * 1.3) % 1.0;
            PersonagemFlutuante.Pose pose =
                    PersonagemFlutuante.posePara(gesto, fase, ladoApontamento);
            boolean espelhado = PersonagemFlutuante.espelhadoPara(gesto, ladoApontamento);
            Bitmap spriteEspera = bitmapEspera(gestoEspera);
            String arquivoEspera = spriteEspera != null
                    ? EsperaPersonagem.arquivoSprite(gestoEspera) : null;
            if (arquivoEspera != null) {
                if (!arquivoEspera.equals(spriteEsperaAtual)) {
                    aplicarSpriteComFade(spriteEspera);
                    spriteEsperaAtual = arquivoEspera;
                }
                if (bocaPersonagem != null) {
                    bocaPersonagem.definirEspelhado(false);
                    // boca na âncora/variante da pose de espera (alongar/agachar)
                    bocaPersonagem.definirPose(
                            PersonagemFlutuante.poseParaEspera(gestoEspera));
                }
            } else {
                if (spriteEsperaAtual != null) {
                    spriteEsperaAtual = null;
                    poseAtual = null; // força voltar ao sprite da pose
                }
                if (pose != poseAtual || espelhado != espelhadoAtual) {
                    Bitmap sprite = bitmapPose(pose, espelhado);
                    if (sprite != null) aplicarSpriteComFade(sprite);
                    if (bocaPersonagem != null) {
                        bocaPersonagem.definirEspelhado(espelhado);
                        bocaPersonagem.definirPose(pose);
                    }
                    poseAtual = pose;
                    espelhadoAtual = espelhado;
                }
            }
            if (gesto == PersonagemFlutuante.Gesto.COMEMORANDO && !andando) {
                corpoPersonagem.setTranslationY(
                        (float) (-Math.abs(Math.sin(t * Math.PI * 3)) * dp(6)));
            }
        }
    }

    // ---------- sons discretos + pulos (2.1.8) ----------

    private void carregarSons() {
        try {
            sons = new android.media.SoundPool.Builder().setMaxStreams(2).build();
            somEstalo = sons.load(this, R.raw.estalo, 1);
            somPulo = sons.load(this, R.raw.pulo, 1);
        } catch (Exception e) {
            RegistroErros.registrar(this, "bolha: carregar sons de efeito", e);
            sons = null;
        }
    }

    private void tocarSom(int som) {
        if (sons == null || som == 0 || !EstadoBolha.sonsEfeito()) return;
        try { sons.play(som, 0.5f, 0.5f, 1, 0, 1f); } catch (Exception ignored) {}
    }

    /**
     * Entrada com estilo: estala os dedos e pula do aplicativo para a
     * tela — prepara (encolhe), pula em arco e aterrissa com quique.
     */
    private void animarPuloEntrada() {
        if (corpoPersonagem == null) return;
        tocarSom(somEstalo);
        if (animadorPulo != null) animadorPulo.cancel();
        animadorPulo = ValueAnimator.ofFloat(0f, 1f);
        animadorPulo.setDuration(720);
        animadorPulo.addUpdateListener(animacao -> {
            float f = (Float) animacao.getAnimatedValue();
            if (corpoPersonagem == null) return;
            if (f < 0.18f) {
                // prepara: encolhe um pouco
                float preparo = f / 0.18f;
                corpoPersonagem.setScaleY(1f - 0.12f * preparo);
                corpoPersonagem.setScaleX(1f + 0.05f * preparo);
                corpoPersonagem.setTranslationY(0f);
            } else if (f < 0.75f) {
                // pula em arco, crescendo até o tamanho final
                float voo = (f - 0.18f) / 0.57f;
                double arco = PersonagemFlutuante.arcoPulo(voo);
                corpoPersonagem.setTranslationY((float) (-arco * dp(56)));
                float escala = 0.55f + 0.45f * voo;
                corpoPersonagem.setScaleX(escala);
                corpoPersonagem.setScaleY(escala);
                if (voo > 0.05f && voo < 0.12f) tocarSom(somPulo);
            } else {
                // aterrissa com quique
                float pouso = (f - 0.75f) / 0.25f;
                corpoPersonagem.setTranslationY(0f);
                corpoPersonagem.setScaleX(1f);
                corpoPersonagem.setScaleY((float) PersonagemFlutuante.quiquePouso(pouso));
            }
        });
        animadorPulo.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (corpoPersonagem != null) {
                    corpoPersonagem.setScaleX(1f);
                    corpoPersonagem.setScaleY(1f);
                    corpoPersonagem.setTranslationY(0f);
                }
                maquinaEspera.pousoDePulo(System.currentTimeMillis(),
                        EstadoBolha.atual() != EstadoBolha.Estado.OUVINDO, apontando);
            }
        });
        animadorPulo.start();
    }

    /** Pouso ao soltar depois de arrastar: pulinho curto com quique. */
    private void animarPouso() {
        if (corpoPersonagem == null) return;
        tocarSom(somPulo);
        if (animadorPulo != null) animadorPulo.cancel();
        animadorPulo = ValueAnimator.ofFloat(0f, 1f);
        animadorPulo.setDuration(340);
        animadorPulo.addUpdateListener(animacao -> {
            float f = (Float) animacao.getAnimatedValue();
            if (corpoPersonagem == null) return;
            corpoPersonagem.setTranslationY(
                    (float) (-PersonagemFlutuante.arcoPulo(f) * dp(10)));
            corpoPersonagem.setScaleY((float) PersonagemFlutuante.quiquePouso(f));
        });
        animadorPulo.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (corpoPersonagem != null) {
                    corpoPersonagem.setScaleY(1f);
                    corpoPersonagem.setTranslationY(0f);
                }
                maquinaEspera.pousoDePulo(System.currentTimeMillis(),
                        EstadoBolha.atual() != EstadoBolha.Estado.OUVINDO, apontando);
            }
        });
        animadorPulo.start();
    }

    /** Pulo de volta para dentro do aplicativo (toque no personagem). */
    private void animarVoltaAoApp(Runnable aoTerminar) {
        if (corpoPersonagem == null || parametros == null) {
            aoTerminar.run();
            return;
        }
        tocarSom(somPulo);
        if (animadorPulo != null) animadorPulo.cancel();
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        final int inicioX = parametros.x;
        final int inicioY = parametros.y;
        final int destinoX = (m.widthPixels - larguraJanela) / 2;
        final int destinoY = (m.heightPixels - alturaJanela) / 2;
        animadorPulo = ValueAnimator.ofFloat(0f, 1f);
        animadorPulo.setDuration(420);
        animadorPulo.setInterpolator(new AccelerateDecelerateInterpolator());
        animadorPulo.addUpdateListener(animacao -> {
            float f = (Float) animacao.getAnimatedValue();
            if (parametros == null || bolha == null) return;
            parametros.x = Math.round(inicioX + (destinoX - inicioX) * f);
            parametros.y = Math.round(inicioY + (destinoY - inicioY) * f
                    - (float) (PersonagemFlutuante.arcoPulo(f) * dp(40)));
            try { janela.updateViewLayout(bolha, parametros); } catch (Exception ignored) {}
            if (corpoPersonagem != null) {
                float escala = 1f - 0.6f * f;
                corpoPersonagem.setScaleX(escala);
                corpoPersonagem.setScaleY(escala);
                corpoPersonagem.setAlpha(1f - 0.5f * f);
            }
        });
        animadorPulo.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelado = false;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelado = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!cancelado) aoTerminar.run();
            }
        });
        animadorPulo.start();
    }

    // ---------- caminhada + apontamento (2.1.8) ----------

    /** Anda/desliza até (x,y) com balanço de passos; avisa ao chegar. */
    private void andarPara(int destinoX, int destinoY, Runnable aoChegar) {
        if (parametros == null || bolha == null) {
            if (aoChegar != null) aoChegar.run();
            return;
        }
        if (animadorCaminhada != null) animadorCaminhada.cancel();
        final int inicioX = parametros.x;
        final int inicioY = parametros.y;
        int distancia = PersonagemFlutuante.distancia(inicioX, inicioY, destinoX, destinoY);
        if (distancia < dp(6)) {
            parametros.x = destinoX;
            parametros.y = destinoY;
            try { janela.updateViewLayout(bolha, parametros); } catch (Exception ignored) {}
            if (aoChegar != null) aoChegar.run();
            return;
        }
        float densidade = getResources().getDisplayMetrics().density;
        long duracao = PersonagemFlutuante.duracaoMovimentoMs(distancia, densidade);
        final int passos = Math.max(2, (int) (duracao / 180));
        animadorCaminhada = ValueAnimator.ofFloat(0f, 1f);
        animadorCaminhada.setDuration(duracao);
        animadorCaminhada.setInterpolator(new AccelerateDecelerateInterpolator());
        animadorCaminhada.addUpdateListener(animacao -> {
            float fracao = (Float) animacao.getAnimatedValue();
            parametros.x = Math.round(inicioX + (destinoX - inicioX) * fracao);
            parametros.y = Math.round(inicioY + (destinoY - inicioY) * fracao);
            try { janela.updateViewLayout(bolha, parametros); } catch (Exception ignored) {}
            if (corpoPersonagem != null) {
                // passos: sobe e desce curtinho, inclinado na direção
                double passo = Math.abs(Math.sin(fracao * Math.PI * passos));
                corpoPersonagem.setTranslationY((float) (-passo * dp(3)));
                corpoPersonagem.setRotation(destinoX >= inicioX ? 4f : -4f);
            }
        });
        animadorCaminhada.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelado = false;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelado = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (corpoPersonagem != null) corpoPersonagem.setTranslationY(0f);
                if (!cancelado && aoChegar != null) aoChegar.run();
            }
        });
        animadorCaminhada.start();
    }

    /** Mostra o marcador luminoso sobre o ponto (px,py) da tela. */
    private void mostrarMarcador(int px, int py, int lado) {
        removerMarcador();
        if (janela == null) janela = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (janela == null) return;
        int tamanho = dp(120);
        marcador = new VisaoPersonagem.MarcadorView(this);
        marcador.definirLado(lado);
        parametrosMarcador = new WindowManager.LayoutParams(
                tamanho, tamanho,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        parametrosMarcador.gravity = Gravity.TOP | Gravity.START;
        parametrosMarcador.x = px - tamanho / 2;
        parametrosMarcador.y = py - tamanho / 2;
        try {
            janela.addView(marcador, parametrosMarcador);
            marcadorMontado = true;
            // 2.2.2: px/py são coordenadas da TELA (o quadro capturado é
            // a tela inteira). A janela pode começar abaixo da barra de
            // status/recorte: depois de posicionada, confere onde ela
            // ficou de verdade e corrige a diferença.
            final int alvoX = px - tamanho / 2;
            final int alvoY = py - tamanho / 2;
            handler.postDelayed(() -> corrigirMarcador(alvoX, alvoY), 60);
        } catch (Exception e) {
            RegistroErros.registrar(this, "bolha: addView do marcador", e);
            marcador = null;
            marcadorMontado = false;
        }
    }

    /** Ajusta o marcador para a posição de TELA pedida (barra de status, recorte). */
    private void corrigirMarcador(int alvoX, int alvoY) {
        if (marcador == null || parametrosMarcador == null || !marcadorMontado || janela == null) return;
        int[] loc = new int[2];
        try { marcador.getLocationOnScreen(loc); } catch (Exception e) { return; }
        int dx = alvoX - loc[0];
        int dy = alvoY - loc[1];
        if (Math.abs(dx) < 2 && Math.abs(dy) < 2) return;
        parametrosMarcador.x += dx;
        parametrosMarcador.y += dy;
        try { janela.updateViewLayout(marcador, parametrosMarcador); } catch (Exception ignored) {}
        RegistroErros.evento(this, "bolha", "marcador ajustado em (" + dx + "," + dy
                + ") px para cair no ponto certo da tela");
    }

    /**
     * Deslocamento da janela do personagem (tela − janela): a origem da
     * janela pode ficar abaixo da barra de status. Serve para converter
     * um ponto da TELA em posição da janela.
     */
    private int[] deslocamentoJanela() {
        if (bolha == null || parametros == null || !bolha.isAttachedToWindow()) return new int[]{0, 0};
        int[] loc = new int[2];
        try { bolha.getLocationOnScreen(loc); } catch (Exception e) { return new int[]{0, 0}; }
        return new int[]{
                Math.round(loc[0] - bolha.getTranslationX()) - parametros.x,
                Math.round(loc[1] - bolha.getTranslationY()) - parametros.y};
    }

    private final Runnable restaurarAposCaptura = () -> definirOcultoCaptura(false);

    /** Some (ou volta) com o personagem e o marcador na hora da foto da tela. */
    private void definirOcultoCaptura(boolean oculto) {
        float alfa = oculto ? 0f : 1f;
        if (bolha != null) bolha.setAlpha(alfa);
        if (marcador != null) marcador.setAlpha(alfa);
    }

    private void removerMarcador() {
        if (janela != null && marcador != null && marcadorMontado) {
            try { janela.removeView(marcador); } catch (Exception ignored) {}
        }
        marcador = null;
        parametrosMarcador = null;
        marcadorMontado = false;
    }

    /**
     * Sequência de apontamento: o personagem anda até cada ponto da
     * explicação, para ao lado sem cobrir o elemento, o marcador fica
     * sobre o ponto enquanto aquela frase é falada, e no fim ele volta
     * para onde estava. Arrastar o personagem cancela (ele fica onde o
     * Rosielson deixar).
     */
    /** Nova tentativa de apontar enquanto o personagem ainda não está na tela. */
    private Runnable retentarApontamento;
    private long apontamentoEsperandoDesdeMs = 0;

    private void iniciarApontamento(java.util.List<ApontarTela.Ponto> pontos) {
        if (pontos == null || pontos.isEmpty()) return;
        if (retentarApontamento != null) {
            handler.removeCallbacks(retentarApontamento);
            retentarApontamento = null;
        }
        if (!bolhaMontada || parametros == null || bolha == null) {
            // 2.2.2: antes os pontos eram jogados fora se a janela ainda
            // não estava montada ("o apontar some"). Agora esperam o
            // personagem aparecer, por até 8 s.
            long agora = System.currentTimeMillis();
            if (apontamentoEsperandoDesdeMs == 0) {
                apontamentoEsperandoDesdeMs = agora;
                RegistroErros.evento(this, "bolha",
                        "apontamento esperando o personagem aparecer na tela");
            }
            if (agora - apontamentoEsperandoDesdeMs > EstadoBolha.VALIDADE_PENDENTE_MS) {
                apontamentoEsperandoDesdeMs = 0;
                RegistroErros.evento(this, "bolha",
                        "apontamento descartado: o personagem não apareceu em "
                                + (EstadoBolha.VALIDADE_PENDENTE_MS / 1000) + "s");
                return;
            }
            retentarApontamento = () -> iniciarApontamento(pontos);
            handler.postDelayed(retentarApontamento, 300);
            return;
        }
        apontamentoEsperandoDesdeMs = 0;
        cancelarApontamento("nova sequência");
        sequenciaApontamento = pontos;
        indiceApontamento = 0;
        casaX = parametros.x;
        casaY = parametros.y;
        apontando = true;
        RegistroErros.evento(this, "bolha",
                "apontamento: " + pontos.size() + " ponto(s) para explicar");
        passoApontamento();
    }

    private void passoApontamento() {
        if (!apontando || sequenciaApontamento == null
                || indiceApontamento >= sequenciaApontamento.size()) {
            terminarApontamento();
            return;
        }
        ApontarTela.Ponto ponto = sequenciaApontamento.get(indiceApontamento);
        // 2.2.2: o ponto vem do quadro da TELA INTEIRA — mede a tela real
        // (com as barras) e converte para a posição da janela do
        // personagem. Antes usava a medida que desconta as barras: o
        // personagem parava alto/baixo demais e o marcador errava o alvo.
        int[] real = ServicoCaptura.tamanhoRealTela(this);
        int px = (int) Math.round(ponto.x * real[0]);
        int py = (int) Math.round(ponto.y * real[1]);
        int[] desloc = deslocamentoJanela();
        int[] destino = PersonagemFlutuante.destinoAoLado(
                px - desloc[0], py - desloc[1], real[0], real[1] - desloc[1],
                larguraJanela, alturaJanela, dp(10));
        ladoApontamento = destino[2];
        andarPara(destino[0], destino[1], () -> {
            if (!apontando) return;
            mostrarMarcador(px, py, ladoApontamento);
            long espera = ApontarTela.duracaoFraseMs(ponto.frase);
            proximoPassoApontamento = () -> {
                indiceApontamento++;
                passoApontamento();
            };
            handler.postDelayed(proximoPassoApontamento, espera);
        });
    }

    private void terminarApontamento() {
        apontando = false;
        sequenciaApontamento = null;
        removerMarcador();
        if (casaX >= 0 && parametros != null) {
            andarPara(casaX, casaY, null);
        }
        casaX = -1;
        casaY = -1;
    }

    private void cancelarApontamento(String motivo) {
        if (retentarApontamento != null) {
            handler.removeCallbacks(retentarApontamento);
            retentarApontamento = null;
            apontamentoEsperandoDesdeMs = 0;
        }
        if (!apontando && sequenciaApontamento == null) return;
        apontando = false;
        sequenciaApontamento = null;
        if (proximoPassoApontamento != null) {
            handler.removeCallbacks(proximoPassoApontamento);
            proximoPassoApontamento = null;
        }
        if (animadorCaminhada != null) animadorCaminhada.cancel();
        removerMarcador();
        casaX = -1;
        casaY = -1;
        RegistroErros.evento(this, "bolha", "apontamento cancelado: " + motivo);
    }

    private void abrirMix() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
    }

    private void vibrarCurto() {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(40);
            }
        } catch (Exception ignored) {}
    }

    /**
     * Arrastar move; toque abre o Mix; toque longo pausa/retoma.
     *
     * 2.2.2: o toque longo fica num aviso que é CANCELADO ao soltar, ao
     * arrastar e quando o sistema cancela o gesto; a decisão usa o gesto
     * guardado em {@link GestoToque} (nunca o evento já reciclado). Na 2.2.1
     * um toque rápido podia virar pausa e desligar a Live.
     */
    private final class ToqueBolha implements View.OnTouchListener {
        private int xInicial, yInicial;
        private float toqueX, toqueY;
        private GestoToque gesto;
        private final Runnable avisoLongo = () -> {
            if (gesto == null || !gesto.deveDispararLongo(System.currentTimeMillis())) return;
            vibrarCurto();
            RegistroErros.evento(ServicoBolha.this, "bolha",
                    "pausa/retomada pelo toque longo no personagem");
            Runnable pausa = EstadoBolha.aoPedirPausa;
            if (pausa != null) pausa.run();
        };

        @Override
        public boolean onTouch(View v, MotionEvent evento) {
            if (parametros == null || bolha == null) return false;
            if (gesto == null) gesto = new GestoToque(dp(12));
            switch (evento.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    maquinaEspera.cancelar(System.currentTimeMillis());
                    xInicial = parametros.x;
                    yInicial = parametros.y;
                    toqueX = evento.getRawX();
                    toqueY = evento.getRawY();
                    gesto.baixou(System.currentTimeMillis(), toqueX, toqueY);
                    handler.removeCallbacks(avisoLongo);
                    handler.postDelayed(avisoLongo, GestoToque.LONGO_MS + 20);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    gesto.moveu(evento.getRawX(), evento.getRawY());
                    int dx = Math.round(evento.getRawX() - toqueX);
                    int dy = Math.round(evento.getRawY() - toqueY);
                    if (gesto.arrastando()) {
                        handler.removeCallbacks(avisoLongo);
                        // Ele PEGOU o personagem (arrasto de verdade, não um
                        // esbarrão): cancela a caminhada/apontamento e o
                        // personagem fica onde ele deixar. 2.2.2: antes 8 dp
                        // de tremida já cancelavam o apontamento.
                        cancelarApontamento("arrastado pelo Rosielson");
                    } else if (apontando) {
                        return true; // esbarrão durante o apontamento: não mexe
                    }
                    android.util.DisplayMetrics m = getResources().getDisplayMetrics();
                    int[] pos = EstadoBolha.limitarPosicaoWH(
                            xInicial + dx, yInicial + dy, m.widthPixels, m.heightPixels,
                            larguraJanela > 0 ? larguraJanela : dp(72),
                            alturaJanela > 0 ? alturaJanela : dp(72));
                    parametros.x = pos[0];
                    parametros.y = pos[1];
                    try { janela.updateViewLayout(bolha, parametros); } catch (Exception ignored) {}
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(avisoLongo);
                    GestoToque.Fim fim = gesto.soltou(
                            System.currentTimeMillis(), evento.getRawX(), evento.getRawY());
                    if (fim == GestoToque.Fim.TOQUE && apontando) {
                        // 2.2.2: toque durante o apontamento é tratado como
                        // acidental — abrir o app tiraria o personagem da
                        // tela e a explicação sumiria no meio.
                        RegistroErros.evento(ServicoBolha.this, "bolha",
                                "toque durante o apontamento ignorado (explicação continua)");
                    } else if (fim == GestoToque.Fim.TOQUE) {
                        // pulo de volta para dentro do aplicativo
                        animarVoltaAoApp(() -> {
                            // 2.1.9: ao abrir, o app vai para a frente e
                            // a sincronia remove o flutuante (pulo de volta).
                            abrirMix();
                        });
                    } else if (fim == GestoToque.Fim.ARRASTO) {
                        // soltou depois de arrastar: pouso com quique
                        animarPouso();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(avisoLongo);
                    gesto.cancelou();
                    return true;
                default:
                    return false;
            }
        }
    }
}
