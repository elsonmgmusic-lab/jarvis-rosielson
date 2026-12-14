package br.com.rosielson.jarvisvideo;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Captura de UM quadro da tela, somente sob pedido explícito do usuário
 * ("Mix, lê minha tela"). Fluxo:
 *
 * 1. A MainActivity pede a permissão com MediaProjectionManager.createScreenCaptureIntent()
 *    (o Android mostra o aviso do sistema a cada sessão de captura).
 * 2. Com o resultado aprovado, chama ServicoCaptura.capturar(...).
 * 3. Este serviço sobe em primeiro plano (obrigatório no Android 14 ANTES de
 *    obter a MediaProjection), cria o VirtualDisplay, aguarda o primeiro
 *    quadro, converte para JPEG e entrega ao ouvinte. Depois libera tudo
 *    e se encerra — não fica capturando em segundo plano.
 *
 * Os retornos do ouvinte chegam na thread principal.
 */
public class ServicoCaptura extends Service {

    public interface Ouvinte {
        void aoCapturar(byte[] jpeg);
        void aoFalhar(String motivo);

        /** Falha com código de etapa (2.1.6): a tela decide repetir com consentimento novo. */
        default void aoFalhar(String motivo, String codigo) { aoFalhar(motivo); }

        /** Modo de projeção concedido: tela inteira ou só um aplicativo. */
        default void aoModoProjecao(boolean telaInteira) {}
    }

    private static final String CANAL = "captura_tela";
    private static final int ID_NOTIFICACAO = 7001;
    private static final long TIMEOUT_MS = 8000;
    private static final int LARGURA_MAXIMA = 1280;
    private static final int QUALIDADE_JPEG = 80;

    // Pedido pendente: guardado entre o capturar() e o onStartCommand().
    private static volatile Ouvinte ouvintePendente;
    private static volatile int codigoPendente;
    private static volatile Intent dadosPendentes;

    private final Handler principal = new Handler(Looper.getMainLooper());
    private final AtomicBoolean entregue = new AtomicBoolean(false);
    private final AtomicBoolean liberado = new AtomicBoolean(false);

    private Ouvinte ouvinte;
    private MediaProjection projecao;
    private VirtualDisplay telaVirtual;
    private ImageReader leitorImagem;
    private HandlerThread threadCaptura;
    private Handler tratadorCaptura;
    private Runnable aoEsgotarTempo;
    private int larguraTela;
    private int alturaTela;
    /** Tamanho real do VirtualDisplay (a 2ª tentativa pode reduzir). */
    private int larguraCaptura;
    private int alturaCaptura;
    private long inicioCapturaMs = 0;

    /**
     * Cria ImageReader + VirtualDisplay. Tentativa 1 no tamanho da
     * tela; se o Android recusar (null/exceção), a tentativa 2 reduz
     * a largura para 720 — com a bolinha sobreposta alguns aparelhos
     * recusam VD em resolução cheia.
     */
    private boolean criarVirtualDisplay(int densidade, int tentativa) {
        int[] tamanho = CapturaLogica.tamanhoVirtualDisplay(larguraTela, alturaTela, tentativa);
        try {
            if (telaVirtual != null) {
                try { telaVirtual.release(); } catch (Throwable ignored) {}
                telaVirtual = null;
            }
            if (leitorImagem != null) {
                try { leitorImagem.close(); } catch (Throwable ignored) {}
                leitorImagem = null;
            }
            larguraCaptura = tamanho[0];
            alturaCaptura = tamanho[1];
            leitorImagem = ImageReader.newInstance(larguraCaptura, alturaCaptura,
                    PixelFormat.RGBA_8888, 2);
            leitorImagem.setOnImageAvailableListener(this::aoQuadroDisponivel, tratadorCaptura);
            telaVirtual = projecao.createVirtualDisplay(
                    "MixCaptura", larguraCaptura, alturaCaptura, densidade,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    leitorImagem.getSurface(), null, tratadorCaptura);
            if (telaVirtual == null) {
                RegistroErros.evento(this, "captura",
                        "VirtualDisplay recusado (null) tentativa=" + tentativa
                                + " tamanho=" + larguraCaptura + "x" + alturaCaptura);
                return false;
            }
            RegistroErros.evento(this, "captura",
                    "VirtualDisplay criado tentativa=" + tentativa
                            + " tamanho=" + larguraCaptura + "x" + alturaCaptura);
            return true;
        } catch (Throwable t) {
            RegistroErros.registrar(this, "captura: createVirtualDisplay tentativa=" + tentativa, t);
            return false;
        }
    }

    /** Um quadro chegou: quadro preto (transição) espera o próximo; quadro real entrega. */
    private void aoQuadroDisponivel(ImageReader leitor) {
        if (entregue.get()) return;
        Image imagem = null;
        try {
            imagem = leitor.acquireLatestImage();
            if (imagem == null) return;
            if (quadroPreto(imagem)
                    && System.currentTimeMillis() - inicioCapturaMs < TIMEOUT_MS - 500) {
                RegistroErros.evento(this, "captura",
                        "quadro preto (transição de tela): aguardando o próximo");
                return; // fecha no finally e espera o próximo quadro
            }
            byte[] jpeg = converterParaJpeg(imagem);
            if (jpeg != null) entregar(jpeg);
            else falhar("não consegui montar a imagem da tela", CapturaLogica.COD_CONVERSAO);
        } catch (Throwable t) {
            RegistroErros.registrar(ServicoCaptura.this, "captura: converter quadro", t);
            falhar("não consegui montar a imagem da tela", CapturaLogica.COD_CONVERSAO);
        } finally {
            if (imagem != null) {
                try { imagem.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /** Amostra 9 pontos do quadro: todos pretos = transição/conteúdo não desenhado. */
    private boolean quadroPreto(Image imagem) {
        try {
            Image.Plane plano = imagem.getPlanes()[0];
            ByteBuffer buffer = plano.getBuffer();
            int pixelStride = plano.getPixelStride();
            int rowStride = plano.getRowStride();
            int[] amostras = new int[9];
            int idx = 0;
            for (int fy = 1; fy <= 3; fy++) {
                for (int fx = 1; fx <= 3; fx++) {
                    int x = larguraCaptura * fx / 4;
                    int y = alturaCaptura * fy / 4;
                    int pos = y * rowStride + x * pixelStride;
                    if (pos + 3 >= buffer.capacity()) {
                        amostras[idx++] = 0xFF101010; // fora: não é preto
                        continue;
                    }
                    int r = buffer.get(pos) & 0xFF;
                    int g = buffer.get(pos + 1) & 0xFF;
                    int b = buffer.get(pos + 2) & 0xFF;
                    amostras[idx++] = (r << 16) | (g << 8) | b;
                }
            }
            return CapturaLogica.ehQuadroPreto(amostras);
        } catch (Throwable t) {
            return false;
        }
    }

    private volatile boolean modoAppUnico = false;
    private volatile boolean modoAvisado = false;

    private final MediaProjection.Callback retornoProjecao = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            // O sistema (ou o usuário, pelo aviso) encerrou a projeção.
            if (!entregue.get()) {
                falhar("a leitura da tela foi interrompida",
                        CapturaLogica.COD_PROJECAO_ENCERRADA);
            }
            liberarRecursos();
        }

        /**
         * Android 14: conteúdo redimensionado = ele compartilhou só UM
         * aplicativo (o seletor), não a tela inteira. Registra o modo
         * e avisa — com app único, trocar de app encerra a projeção.
         */
        @Override
        public void onCapturedContentResize(int largura, int altura) {
            modoAppUnico = true;
            RegistroErros.evento(ServicoCaptura.this, "captura",
                    "projeção: APP ÚNICO (conteúdo " + largura + "x" + altura
                            + "); tela inteira veria qualquer tela");
            avisarModo();
        }
    };

    private void avisarModo() {
        if (modoAvisado) return;
        modoAvisado = true;
        final Ouvinte destino = ouvinte;
        if (destino != null) {
            final boolean inteira = !modoAppUnico;
            principal.post(() -> destino.aoModoProjecao(inteira));
        }
    }

    // Token de captura guardado pelo fluxo "permitir tudo" (2.1.5): a
    // permissão concedida ali vale para a próxima leitura de tela, sem
    // abrir o diálogo de novo. O Android aceita um VirtualDisplay por
    // token; depois do uso, o token é descartado.
    private static volatile int codigoGuardado = 0;
    private static volatile Intent dadosGuardados;

    /** Guarda o token de captura concedido (fluxo "permitir tudo"). */
    public static void guardarToken(int codigoResultado, Intent dados) {
        codigoGuardado = codigoResultado;
        dadosGuardados = dados;
    }

    /** Há token de captura guardado (próxima leitura sem diálogo)? */
    public static boolean temToken() {
        return dadosGuardados != null;
    }

    /** Captura usando o token guardado (consome o token). */
    public static void capturarComTokenGuardado(Activity atividade, Ouvinte ouvinte) {
        int codigo = codigoGuardado;
        Intent dados = dadosGuardados;
        codigoGuardado = 0;
        dadosGuardados = null;
        capturar(atividade, codigo, dados, ouvinte);
    }

    /**
     * Inicia a captura de um quadro. codigoResultado e dados são o resultado
     * aprovado de createScreenCaptureIntent() recebido no onActivityResult.
     */
    public static void capturar(Activity atividade, int codigoResultado, Intent dados, Ouvinte ouvinte) {
        if (ouvinte == null) return;
        if (atividade == null || dados == null) {
            ouvinte.aoFalhar("permissão de leitura da tela não concedida",
                    CapturaLogica.COD_SEM_PERMISSAO);
            return;
        }
        ouvintePendente = ouvinte;
        codigoPendente = codigoResultado;
        dadosPendentes = dados;
        try {
            Intent servico = new Intent(atividade, ServicoCaptura.class);
            atividade.startForegroundService(servico);
        } catch (Throwable t) {
            ouvintePendente = null;
            dadosPendentes = null;
            RegistroErros.registrar(atividade, "captura: iniciar serviço", t);
            ouvinte.aoFalhar("não consegui iniciar a leitura da tela",
                    CapturaLogica.COD_SERVICO);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ouvinte = ouvintePendente;
        int codigo = codigoPendente;
        Intent dados = dadosPendentes;
        ouvintePendente = null;
        dadosPendentes = null;

        try {
            // Android 14: o serviço em primeiro plano do tipo mediaProjection
            // precisa estar rodando ANTES de obter a MediaProjection.
            criarCanal();
            startForeground(ID_NOTIFICACAO, montarNotificacao(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);

            if (ouvinte == null || dados == null) {
                stopSelf();
                return START_NOT_STICKY;
            }

            MediaProjectionManager gerente =
                    (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            try {
                projecao = gerente.getMediaProjection(codigo, dados);
            } catch (SecurityException se) {
                // Android 14+: token de consentimento já usado/expirado.
                RegistroErros.registrar(this, "captura: getMediaProjection", se);
                falhar("a permissão de tela venceu", CapturaLogica.COD_TOKEN_INVALIDO);
                return START_NOT_STICKY;
            }
            if (projecao == null) {
                falhar("o Android não liberou a leitura da tela",
                        CapturaLogica.COD_TOKEN_INVALIDO);
                return START_NOT_STICKY;
            }
            // Android 14 exige o callback registrado antes do VirtualDisplay.
            projecao.registerCallback(retornoProjecao, principal);

            DisplayMetrics medidas = getResources().getDisplayMetrics();
            larguraTela = Math.max(1, medidas.widthPixels);
            alturaTela = Math.max(1, medidas.heightPixels);
            int densidade = Math.max(1, medidas.densityDpi);
            RegistroErros.evento(this, "captura",
                    "projeção obtida: tela=" + larguraTela + "x" + alturaTela
                            + " densidade=" + densidade);

            threadCaptura = new HandlerThread("jarvis-captura");
            threadCaptura.start();
            tratadorCaptura = new Handler(threadCaptura.getLooper());
            inicioCapturaMs = System.currentTimeMillis();

            if (!criarVirtualDisplay(densidade, 1) && !criarVirtualDisplay(densidade, 2)) {
                falhar("o Android não abriu a captura", CapturaLogica.COD_VD_FALHOU);
                return START_NOT_STICKY;
            }

            aoEsgotarTempo = () -> falhar("a tela não respondeu a tempo",
                    CapturaLogica.COD_TIMEOUT_QUADRO);
            tratadorCaptura.postDelayed(aoEsgotarTempo, TIMEOUT_MS);
        } catch (Throwable t) {
            RegistroErros.registrar(this, "captura: onStartCommand", t);
            falhar("não consegui ler a tela agora", CapturaLogica.COD_SERVICO);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (!entregue.get() && ouvinte != null) {
            // Serviço encerrado antes do quadro chegar.
            entregue.set(true);
            final Ouvinte destino = ouvinte;
            principal.post(() -> destino.aoFalhar("a leitura da tela foi interrompida",
                    CapturaLogica.COD_PROJECAO_ENCERRADA));
        }
        liberarRecursos();
        super.onDestroy();
    }

    // ---------- conversão do quadro ----------

    private byte[] converterParaJpeg(Image imagem) {
        Image.Plane plano = imagem.getPlanes()[0];
        ByteBuffer buffer = plano.getBuffer();
        int pixelStride = plano.getPixelStride();
        int rowStride = plano.getRowStride();
        // A linha pode ter preenchimento no fim (rowStride > pixelStride * largura).
        int preenchimento = rowStride - pixelStride * larguraCaptura;
        int larguraComPreenchimento = larguraCaptura + (pixelStride > 0 ? preenchimento / pixelStride : 0);

        Bitmap bitmap = Bitmap.createBitmap(larguraComPreenchimento, alturaCaptura, Bitmap.Config.ARGB_8888);
        try {
            bitmap.copyPixelsFromBuffer(buffer);
            Bitmap recortado = bitmap;
            if (preenchimento > 0) {
                recortado = Bitmap.createBitmap(bitmap, 0, 0, larguraCaptura, alturaCaptura);
            }
            Bitmap finalBitmap = recortado;
            if (finalBitmap.getWidth() > LARGURA_MAXIMA) {
                int novaAltura = Math.max(1,
                        Math.round(finalBitmap.getHeight() * (LARGURA_MAXIMA / (float) finalBitmap.getWidth())));
                Bitmap reduzido = Bitmap.createScaledBitmap(finalBitmap, LARGURA_MAXIMA, novaAltura, true);
                if (reduzido != finalBitmap) finalBitmap.recycle();
                finalBitmap = reduzido;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            boolean ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, QUALIDADE_JPEG, bos);
            finalBitmap.recycle();
            return ok ? bos.toByteArray() : null;
        } finally {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    // ---------- entrega e limpeza ----------

    private void entregar(byte[] jpeg) {
        if (!entregue.compareAndSet(false, true)) return;
        RegistroErros.evento(this, "captura",
                "quadro entregue (" + jpeg.length + " bytes, modo="
                        + (modoAppUnico ? "app-unico" : "tela-inteira") + ")");
        avisarModo();
        final Ouvinte destino = ouvinte;
        if (destino != null) principal.post(() -> destino.aoCapturar(jpeg));
        encerrar();
    }

    private void falhar(String motivo) {
        falhar(motivo, CapturaLogica.COD_SERVICO);
    }

    private void falhar(String motivo, String codigo) {
        if (!entregue.compareAndSet(false, true)) return;
        RegistroErros.evento(this, "captura",
                "falhou etapa=captura codigo=" + codigo + " motivo=" + motivo
                        + " modo=" + (modoAppUnico ? "app-unico" : "tela-inteira"));
        final Ouvinte destino = ouvinte;
        if (destino != null) principal.post(() -> destino.aoFalhar(motivo, codigo));
        encerrar();
    }

    private void encerrar() {
        liberarRecursos();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void liberarRecursos() {
        if (!liberado.compareAndSet(false, true)) return;
        if (tratadorCaptura != null && aoEsgotarTempo != null) {
            tratadorCaptura.removeCallbacks(aoEsgotarTempo);
        }
        if (telaVirtual != null) {
            try { telaVirtual.release(); } catch (Throwable ignored) {}
            telaVirtual = null;
        }
        if (leitorImagem != null) {
            try { leitorImagem.setOnImageAvailableListener(null, null); } catch (Throwable ignored) {}
            try { leitorImagem.close(); } catch (Throwable ignored) {}
            leitorImagem = null;
        }
        if (projecao != null) {
            try { projecao.unregisterCallback(retornoProjecao); } catch (Throwable ignored) {}
            try { projecao.stop(); } catch (Throwable ignored) {}
            projecao = null;
        }
        if (threadCaptura != null) {
            threadCaptura.quitSafely();
            threadCaptura = null;
        }
    }

    // ---------- notificação do serviço em primeiro plano ----------

    private void criarCanal() {
        NotificationManager gerente = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (gerente.getNotificationChannel(CANAL) == null) {
            NotificationChannel canal = new NotificationChannel(
                    CANAL, "Leitura de tela", NotificationManager.IMPORTANCE_LOW);
            canal.setDescription("Aviso discreto enquanto o Mix lê a tela uma única vez");
            gerente.createNotificationChannel(canal);
        }
    }

    private Notification montarNotificacao() {
        return new Notification.Builder(this, CANAL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Mix está lendo a tela")
                .setContentText("Capturando a tela uma única vez…")
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }
}
