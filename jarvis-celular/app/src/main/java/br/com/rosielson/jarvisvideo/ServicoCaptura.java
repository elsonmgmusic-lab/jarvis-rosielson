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

    /**
     * Acompanhamento em tempo real (2.2.0): a projeção fica viva e o
     * serviço avisa quando a tela muda de forma relevante (detecção
     * local). Os retornos chegam na thread principal; quadros nunca
     * são salvos.
     */
    public interface OuvinteContinuo {
        /** A tela mudou de forma relevante: quadro atual para atualizar o contexto. */
        void aoMudancaRelevante(byte[] jpeg);
        /** O Android encerrou a projeção (o Mix avisa e pede o consentimento de novo). */
        void aoProjecaoEncerrada();
        /** Falha ao abrir a sessão contínua. */
        void aoFalharContinuo(String motivo, String codigo);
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

    // Acompanhamento contínuo (2.2.0): sessão viva entre quadros.
    private static volatile OuvinteContinuo ouvinteContinuoPendente;
    private static volatile ServicoCaptura instanciaContinua;
    private boolean modoContinuo = false;
    private OuvinteContinuo ouvinteContinuo;
    private int[] assinaturaReferencia;
    private int mudancasSuavesSeguidas = 0;
    private long ultimaAmostraMs = 0;
    private long ultimaEntregaAnaliseMs = 0;
    private Ouvinte pedidoQuadroAtual;
    private long pedidoQuadroAtualMs = 0;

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
        if (modoContinuo) {
            aoQuadroContinuo(leitor);
            return;
        }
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

    /**
     * Quadro do acompanhamento contínuo: amostragem leve (a cada
     * ~2,5 s) com detecção local de mudança. Só mudança relevante
     * vira JPEG para a análise de contexto; o resto morre aqui,
     * sem sair do aparelho e sem ser salvo.
     */
    private void aoQuadroContinuo(ImageReader leitor) {
        Image imagem = null;
        try {
            imagem = leitor.acquireLatestImage();
            if (imagem == null) return;
            long agora = System.currentTimeMillis();
            boolean pedidoAtual = pedidoQuadroAtual != null;
            if (!pedidoAtual && agora - ultimaAmostraMs < AcompanhamentoTela.INTERVALO_AMOSTRA_MS) {
                return; // amostra cedo demais: fecha e espera a próxima
            }
            if (quadroPreto(imagem)) {
                if (pedidoAtual && agora - pedidoQuadroAtualMs > 4000) {
                    entregarQuadroAtual(null);
                }
                return; // transição: espera o próximo quadro
            }
            ultimaAmostraMs = agora;
            Bitmap bitmap = bitmapDeImagem(imagem);
            if (bitmap == null) return;
            try {
                if (pedidoAtual) {
                    entregarQuadroAtual(jpegDeBitmap(bitmap));
                    return;
                }
                int[] assinatura = assinaturaDeBitmap(bitmap);
                double diferenca = AcompanhamentoTela.diferenca(assinaturaReferencia, assinatura);
                if (diferenca >= AcompanhamentoTela.LIMIAR_MUDANCA_SUAVE
                        && diferenca < AcompanhamentoTela.LIMIAR_MUDANCA) {
                    mudancasSuavesSeguidas++;
                } else if (diferenca < AcompanhamentoTela.LIMIAR_MUDANCA_SUAVE) {
                    mudancasSuavesSeguidas = 0;
                }
                boolean relevante = assinaturaReferencia == null
                        || AcompanhamentoTela.mudancaRelevante(diferenca, mudancasSuavesSeguidas);
                if (!relevante) return;
                if (!AcompanhamentoTela.podeAnalisar(agora, ultimaEntregaAnaliseMs)
                        && assinaturaReferencia != null) {
                    return; // segura a cota: a próxima amostra reavalia
                }
                byte[] jpeg = jpegDeBitmap(bitmap);
                if (jpeg == null) return;
                assinaturaReferencia = assinatura;
                mudancasSuavesSeguidas = 0;
                ultimaEntregaAnaliseMs = agora;
                final OuvinteContinuo destino = ouvinteContinuo;
                if (destino != null) {
                    RegistroErros.evento(this, "acompanhamento",
                            "mudança relevante detectada (dif="
                                    + String.format(java.util.Locale.ROOT, "%.3f", diferenca)
                                    + "); atualizando contexto");
                    principal.post(() -> destino.aoMudancaRelevante(jpeg));
                }
            } finally {
                bitmap.recycle();
            }
        } catch (Throwable t) {
            RegistroErros.registrar(this, "acompanhamento: quadro", t);
        } finally {
            if (imagem != null) {
                try { imagem.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /** Entrega o quadro pedido "agora" (pergunta sobre a tela atual). */
    private void entregarQuadroAtual(byte[] jpeg) {
        Ouvinte destino = pedidoQuadroAtual;
        pedidoQuadroAtual = null;
        if (destino == null) return;
        principal.post(() -> {
            if (jpeg != null) destino.aoCapturar(jpeg);
            else destino.aoFalhar("a tela não respondeu a tempo",
                    CapturaLogica.COD_TIMEOUT_QUADRO);
        });
    }

    /** Assinatura pequena do quadro: tons de cinza 32x18 (só números). */
    private int[] assinaturaDeBitmap(Bitmap bitmap) {
        Bitmap pequeno = Bitmap.createScaledBitmap(bitmap,
                AcompanhamentoTela.ASSINATURA_LARGURA,
                AcompanhamentoTela.ASSINATURA_ALTURA, true);
        int[] pixels = new int[AcompanhamentoTela.ASSINATURA_LARGURA
                * AcompanhamentoTela.ASSINATURA_ALTURA];
        pequeno.getPixels(pixels, 0, AcompanhamentoTela.ASSINATURA_LARGURA, 0, 0,
                AcompanhamentoTela.ASSINATURA_LARGURA, AcompanhamentoTela.ASSINATURA_ALTURA);
        if (pequeno != bitmap) pequeno.recycle();
        int[] cinzas = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            cinzas[i] = (r * 299 + g * 587 + b * 114) / 1000;
        }
        return AcompanhamentoTela.assinaturaDeCinzas(cinzas);
    }

    /** Bitmap do quadro (com o recorte do preenchimento da linha). */
    private Bitmap bitmapDeImagem(Image imagem) {
        Image.Plane plano = imagem.getPlanes()[0];
        ByteBuffer buffer = plano.getBuffer();
        int pixelStride = plano.getPixelStride();
        int rowStride = plano.getRowStride();
        int preenchimento = rowStride - pixelStride * larguraCaptura;
        int larguraComPreenchimento = larguraCaptura
                + (pixelStride > 0 ? preenchimento / pixelStride : 0);
        Bitmap bitmap = Bitmap.createBitmap(larguraComPreenchimento, alturaCaptura,
                Bitmap.Config.ARGB_8888);
        bitmap.copyPixelsFromBuffer(buffer);
        if (preenchimento > 0) {
            Bitmap recortado = Bitmap.createBitmap(bitmap, 0, 0, larguraCaptura, alturaCaptura);
            bitmap.recycle();
            return recortado;
        }
        return bitmap;
    }

    /** JPEG do quadro para a análise (máx. 960 px no contínuo, 1280 no avulso). */
    private byte[] jpegDeBitmap(Bitmap bitmap) {
        int maximo = modoContinuo ? 960 : LARGURA_MAXIMA;
        Bitmap finalBitmap = bitmap;
        if (finalBitmap.getWidth() > maximo) {
            int novaAltura = Math.max(1, Math.round(
                    finalBitmap.getHeight() * (maximo / (float) finalBitmap.getWidth())));
            finalBitmap = Bitmap.createScaledBitmap(bitmap, maximo, novaAltura, true);
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        boolean ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG,
                modoContinuo ? 70 : QUALIDADE_JPEG, bos);
        if (finalBitmap != bitmap) finalBitmap.recycle();
        return ok ? bos.toByteArray() : null;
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
            if (modoContinuo) {
                RegistroErros.evento(ServicoCaptura.this, "acompanhamento",
                        "projeção encerrada pelo Android");
                final OuvinteContinuo destino = ouvinteContinuo;
                liberarRecursos();
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                if (destino != null) principal.post(destino::aoProjecaoEncerrada);
                return;
            }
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
        final boolean inteira = !modoAppUnico;
        final Ouvinte destino = ouvinte;
        if (destino != null) {
            principal.post(() -> destino.aoModoProjecao(inteira));
        }
        final OuvinteContinuo destinoContinuo = ouvinteContinuo;
        if (destinoContinuo != null) {
            principal.post(() -> destinoContinuo.aoModoProjecao(inteira));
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

    /** Inicia o acompanhamento usando o token guardado (consome o token). */
    public static void iniciarAcompanhamentoComTokenGuardado(Activity atividade,
                                                             OuvinteContinuo ouvinte) {
        int codigo = codigoGuardado;
        Intent dados = dadosGuardados;
        codigoGuardado = 0;
        dadosGuardados = null;
        iniciarAcompanhamento(atividade, codigo, dados, ouvinte);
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

    /**
     * Inicia o acompanhamento em tempo real: um consentimento de
     * tela inteira mantém a projeção viva; trocar de aplicativo ou
     * de aba não pede novo compartilhamento.
     */
    public static void iniciarAcompanhamento(Activity atividade, int codigoResultado,
                                             Intent dados, OuvinteContinuo ouvinte) {
        if (ouvinte == null) return;
        if (atividade == null || dados == null) {
            ouvinte.aoFalharContinuo("permissão de leitura da tela não concedida",
                    CapturaLogica.COD_SEM_PERMISSAO);
            return;
        }
        ouvinteContinuoPendente = ouvinte;
        codigoPendente = codigoResultado;
        dadosPendentes = dados;
        try {
            Intent servico = new Intent(atividade, ServicoCaptura.class);
            atividade.startForegroundService(servico);
        } catch (Throwable t) {
            ouvinteContinuoPendente = null;
            dadosPendentes = null;
            RegistroErros.registrar(atividade, "acompanhamento: iniciar serviço", t);
            ouvinte.aoFalharContinuo("não consegui iniciar o acompanhamento da tela",
                    CapturaLogica.COD_SERVICO);
        }
    }

    /** O acompanhamento em tempo real está ativo? */
    public static boolean acompanhamentoAtivo() {
        ServicoCaptura instancia = instanciaContinua;
        return instancia != null && instancia.modoContinuo && instancia.projecao != null;
    }

    /** Encerra o acompanhamento na hora ("para de olhar"). */
    public static void pararAcompanhamento() {
        ServicoCaptura instancia = instanciaContinua;
        if (instancia != null) instancia.encerrar();
    }

    /** Quadro atual da sessão contínua (pergunta sobre a tela de agora). */
    public static void capturarAgora(Ouvinte ouvinte) {
        ServicoCaptura instancia = instanciaContinua;
        if (instancia == null || !instancia.modoContinuo || instancia.projecao == null) {
            if (ouvinte != null) {
                ouvinte.aoFalhar("o acompanhamento da tela não está ativo",
                        CapturaLogica.COD_PROJECAO_ENCERRADA);
            }
            return;
        }
        instancia.pedidoQuadroAtual = ouvinte;
        instancia.pedidoQuadroAtualMs = System.currentTimeMillis();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ouvinte = ouvintePendente;
        ouvinteContinuo = ouvinteContinuoPendente;
        modoContinuo = ouvinteContinuo != null;
        int codigo = codigoPendente;
        Intent dados = dadosPendentes;
        ouvintePendente = null;
        ouvinteContinuoPendente = null;
        dadosPendentes = null;

        try {
            // Android 14: o serviço em primeiro plano do tipo mediaProjection
            // precisa estar rodando ANTES de obter a MediaProjection.
            criarCanal();
            startForeground(ID_NOTIFICACAO, montarNotificacao(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);

            if ((ouvinte == null && ouvinteContinuo == null) || dados == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (modoContinuo) instanciaContinua = this;

            MediaProjectionManager gerente =
                    (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            try {
                projecao = gerente.getMediaProjection(codigo, dados);
            } catch (SecurityException se) {
                // Android 14+: token de consentimento já usado/expirado.
                RegistroErros.registrar(this, "captura: getMediaProjection", se);
                if (modoContinuo) {
                    falharContinuo("a permissão de tela venceu", CapturaLogica.COD_TOKEN_INVALIDO);
                } else {
                    falhar("a permissão de tela venceu", CapturaLogica.COD_TOKEN_INVALIDO);
                }
                return START_NOT_STICKY;
            }
            if (projecao == null) {
                if (modoContinuo) {
                    falharContinuo("o Android não liberou a leitura da tela",
                            CapturaLogica.COD_TOKEN_INVALIDO);
                } else {
                    falhar("o Android não liberou a leitura da tela",
                            CapturaLogica.COD_TOKEN_INVALIDO);
                }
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
                if (modoContinuo) {
                    falharContinuo("o Android não abriu a captura", CapturaLogica.COD_VD_FALHOU);
                } else {
                    falhar("o Android não abriu a captura", CapturaLogica.COD_VD_FALHOU);
                }
                return START_NOT_STICKY;
            }

            if (modoContinuo) {
                // Sessão viva: sem prazo de quadro único; a amostragem
                // leve roda no ouvinte de quadros (2,5 s + mudança local).
                avisarModo();
                RegistroErros.evento(this, "acompanhamento",
                        "sessão de tela em tempo real iniciada (tela inteira="
                                + !modoAppUnico + ")");
                return START_STICKY;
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
        if (instanciaContinua == this) instanciaContinua = null;
        if (modoContinuo) {
            liberarRecursos();
            super.onDestroy();
            return;
        }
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
        Bitmap bitmap = bitmapDeImagem(imagem);
        if (bitmap == null) return null;
        try {
            return jpegDeBitmap(bitmap);
        } finally {
            bitmap.recycle();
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
        if (instanciaContinua == this) instanciaContinua = null;
        liberarRecursos();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void falharContinuo(String motivo, String codigo) {
        RegistroErros.evento(this, "acompanhamento",
                "falhou etapa=inicio codigo=" + codigo + " motivo=" + motivo);
        final OuvinteContinuo destino = ouvinteContinuo;
        if (destino != null) principal.post(() -> destino.aoFalharContinuo(motivo, codigo));
        encerrar();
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
                .setContentTitle(modoContinuo ? "Mix está vendo sua tela" : "Mix está lendo a tela")
                .setContentText(modoContinuo
                        ? "Acompanhamento em tempo real ativo. Diga \"para de olhar\" para encerrar."
                        : "Capturando a tela uma única vez…")
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }
}
