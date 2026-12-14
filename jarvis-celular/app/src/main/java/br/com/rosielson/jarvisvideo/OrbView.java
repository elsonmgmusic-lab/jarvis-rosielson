package br.com.rosielson.jarvisvideo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;

/**
 * A esfera animada do Mix ("mente" viva), recriada em Canvas a partir
 * do visual "Esfera Holográfica" do Mix do PC (esfera.js): meridianos
 * girando em 3D, anéis de latitude, faixas giroscópio tracejadas,
 * filamentos de energia piscando, faíscas na casca e um olho central
 * que respira e pulsa com a voz.
 *
 * A View só desenha: os parâmetros de cada estado (agitação, cor,
 * brilho) vêm de OrbAnimacao e são suavizados quadro a quadro, então
 * as transições entre ouvindo/pensando/falando/pausado são suaves.
 * Animação leve: Choreographer, objetos pré-alocados, nada de alocação
 * no onDraw; a animação para quando a tela não está visível.
 */
public class OrbView extends View {

    private static final double R = 235;          // raio de referência (igual ao PC)
    private static final double GRAU = Math.PI / 180;
    private static final int NM = 18;             // meridianos (3 grupos x 6)
    private static final int NF = 26;             // filamentos
    private static final int NS = 120;            // faíscas
    private static final double[] GRUPO_GIRO = {0.32, -0.21, 0.12};
    private static final double[] GRUPO_DERIVA = {Math.PI * 2 / 44, -Math.PI * 2 / 68, Math.PI * 2 / 120};
    private static final double[] LATS = {-60, -35, -12, 12, 35, 60};
    private static final float[] TRACO_GIRO1 = {90, 18, 6, 18};
    private static final float[] TRACO_GIRO2 = {4, 8};
    private static final float[] TRACO_OLHO = {3, 5};

    private final Paint pincel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pincelPreenchimento = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path caminho = new Path();

    // geometria pré-gerada (mesma semente do PC: 77)
    private final float[] merOpac = new float[NM];
    private final float[] merLarg = new float[NM];
    private final float[] fil = new float[NF * 16];
    private final float[] filFase = new float[NF];
    private final float[] filVel = new float[NF];
    private final float[] fx = new float[NS], fy = new float[NS], fz = new float[NS];
    private final float[] fr = new float[NS], ff = new float[NS];
    private final byte[] fc = new byte[NS];

    // estado da animação
    private OrbAnimacao.EstadoVisual estadoVisual = OrbAnimacao.EstadoVisual.ESPERA;
    private OrbAnimacao.Parametros alvo = OrbAnimacao.parametros(estadoVisual);
    private double agitacao = alvo.agitacao, mistura = alvo.mistura, brilho = alvo.brilho;
    private double pulsoNivel = alvo.pulsoNivel, velResp = alvo.velocidadeRespiracao;
    private int corAcento = alvo.corAcento;
    private double nivelMic = 0;        // 0..1 já normalizado (vem do RMS)
    private double nivelSuave = 0;      // nível suavizado usado no desenho
    private double t = 0, giro = 0, deriva = 0, pisca = 0;
    private long ultimoQuadroNs = 0;
    private boolean animando = false;
    private boolean telaVisivel = true;

    private RadialGradient gradienteHalo;
    private RadialGradient gradienteOlho;
    private float gradienteRaio = -1;

    private final Choreographer.FrameCallback quadro = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            if (!animando) return;
            double dt = ultimoQuadroNs == 0 ? 0.016
                    : Math.max(0, Math.min(0.1, (frameTimeNanos - ultimoQuadroNs) / 1e9));
            ultimoQuadroNs = frameTimeNanos;
            avancar(dt);
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public OrbView(Context context) {
        super(context);
        gerarGeometria();
        pincel.setStyle(Paint.Style.STROKE);
        pincel.setStrokeCap(Paint.Cap.ROUND);
        pincel.setStrokeJoin(Paint.Join.ROUND);
        pincelPreenchimento.setStyle(Paint.Style.FILL);
        setContentDescription("Esfera animada do Mix");
    }

    // ---------- API pública ----------

    /** Define o estado visual (a transição é suavizada no desenho). */
    public void definirEstadoVisual(OrbAnimacao.EstadoVisual novo) {
        if (novo == null || novo == estadoVisual) return;
        estadoVisual = novo;
        alvo = OrbAnimacao.parametros(novo);
    }

    /** Nível do microfone 0..1 (já normalizado do RMS). */
    public void definirNivelMic(double nivel) {
        nivelMic = Math.max(0, Math.min(1, nivel));
    }

    /** Pausa a animação (tela fora de vista). */
    public void pausarAnimacao() {
        telaVisivel = false;
        pararLoop();
    }

    /** Retoma a animação se a View estiver anexada e visível. */
    public void retomarAnimacao() {
        telaVisivel = true;
        iniciarLoop();
    }

    // ---------- ciclo de vida ----------

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        iniciarLoop();
    }

    @Override protected void onDetachedFromWindow() {
        pararLoop();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) iniciarLoop(); else pararLoop();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) iniciarLoop(); else pararLoop();
    }

    private void iniciarLoop() {
        if (animando || !telaVisivel || getVisibility() != VISIBLE || !isAttachedToWindow()) return;
        animando = true;
        ultimoQuadroNs = 0;
        Choreographer.getInstance().postFrameCallback(quadro);
    }

    private void pararLoop() {
        animando = false;
        Choreographer.getInstance().removeFrameCallback(quadro);
    }

    // ---------- geometria (semente 77, igual ao PC) ----------

    private void gerarGeometria() {
        long[] semente = {77};
        java.util.function.DoubleSupplier rnd = () -> {
            semente[0] = (semente[0] * 1664525L + 1013904223L) & 0xFFFFFFFFL;
            return semente[0] / 4294967296.0;
        };
        for (int i = 0; i < NM; i++) {
            merOpac[i] = (float) (0.35 + rnd.getAsDouble() * 0.5);
            merLarg[i] = i % 3 == 0 ? 1.4f : 0.8f;
        }
        for (int i = 0; i < NF; i++) {
            double a = rnd.getAsDouble() * Math.PI * 2;
            double r0 = 40 + rnd.getAsDouble() * 80, r1 = 150 + rnd.getAsDouble() * (R - 150);
            for (int s = 0; s < 8; s++) {
                double rr = r0 + (r1 - r0) * s / 7;
                double aa = a + (rnd.getAsDouble() - 0.5) * 0.24 + s * 0.03;
                fil[i * 16 + s * 2] = (float) (Math.cos(aa) * rr);
                fil[i * 16 + s * 2 + 1] = (float) (Math.sin(aa) * rr);
            }
            filFase[i] = (float) rnd.getAsDouble();
            filVel[i] = (float) (1 / (2 + rnd.getAsDouble() * 2));
        }
        for (int i = 0; i < NS; i++) {
            double u = rnd.getAsDouble() * 2 - 1, th = rnd.getAsDouble() * Math.PI * 2;
            double rad = Math.sqrt(0.3 + rnd.getAsDouble() * 0.7);
            double sq = Math.sqrt(1 - u * u);
            fx[i] = (float) (Math.cos(th) * sq * rad);
            fy[i] = (float) (u * rad);
            fz[i] = (float) (Math.sin(th) * sq * rad);
            fr[i] = (float) (0.6 + rnd.getAsDouble() * 1.4);
            ff[i] = (float) (rnd.getAsDouble() * 6.28);
            fc[i] = (byte) (rnd.getAsDouble() < 0.4 ? 1 : 0);
        }
    }

    // ---------- avanço da animação ----------

    private void avancar(double dt) {
        t += dt;
        // transições suaves rumo aos parâmetros do estado atual
        agitacao = OrbAnimacao.suavizar(agitacao, alvo.agitacao, dt, 3.0);
        mistura = OrbAnimacao.suavizar(mistura, alvo.mistura, dt, 3.0);
        brilho = OrbAnimacao.suavizar(brilho, alvo.brilho, dt, 3.0);
        pulsoNivel = OrbAnimacao.suavizar(pulsoNivel, alvo.pulsoNivel, dt, 3.0);
        velResp = OrbAnimacao.suavizar(velResp, alvo.velocidadeRespiracao, dt, 3.0);
        corAcento = OrbAnimacao.misturarCor(corAcento, alvo.corAcento, 1 - Math.exp(-dt * 3.0));

        boolean falando = estadoVisual == OrbAnimacao.EstadoVisual.FALANDO;
        boolean ouvindo = estadoVisual == OrbAnimacao.EstadoVisual.OUVINDO
                || estadoVisual == OrbAnimacao.EstadoVisual.AGUARDANDO;
        double nivelAlvo = falando ? OrbAnimacao.pulsoFala(t) : (ouvindo ? nivelMic : 0);
        nivelSuave = OrbAnimacao.suavizarNivel(nivelSuave, nivelAlvo, dt);

        boolean pausado = estadoVisual == OrbAnimacao.EstadoVisual.PAUSADO;
        double velo = pausado ? 0.04 : 0.3 + agitacao * 1.7;
        giro += dt * velo;
        deriva += dt * (pausado ? 0.05 : 0.5 + agitacao);
        pisca += dt * (pausado ? 0.1 : 0.6 + agitacao * 1.4 + (falando ? nivelSuave * 1.5 : 0));
    }

    // ---------- desenho ----------

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        double esc = Math.min(w, h) / (2 * (R + 46));
        if (!(esc > 0)) return;
        float linhaMin = (float) (0.55 / esc);
        boolean falando = estadoVisual == OrbAnimacao.EstadoVisual.FALANDO;
        boolean pausado = estadoVisual == OrbAnimacao.EstadoVisual.PAUSADO;
        double brilhoAtual = brilho + (falando ? 0.10 * nivelSuave : 0);
        if (brilhoAtual > 1) brilhoAtual = 1;
        int corEsfera = OrbAnimacao.misturarCor(OrbAnimacao.AMBAR, corAcento, mistura * 0.65);
        int corOuro = OrbAnimacao.misturarCor(OrbAnimacao.OURO_CLARO, corAcento, mistura * 0.35);

        canvas.save();
        canvas.translate(w / 2f, h / 2f);
        canvas.scale((float) esc, (float) esc);

        // halo luminoso
        garantirGradientes((float) (R + 30));
        double alfaHalo = (pausado ? 0.12 : 0.30 + 0.15 * mistura) + (falando ? 0.25 * nivelSuave : 0.10 * nivelSuave);
        pincelPreenchimento.setShader(gradienteHalo);
        pincelPreenchimento.setAlpha((int) (Math.max(0, Math.min(1, alfaHalo)) * 255));
        canvas.drawCircle(0, 0, (float) (R + 30), pincelPreenchimento);
        pincelPreenchimento.setShader(null);

        // meridianos (grandes círculos girando em 3D)
        pincel.setColor(corEsfera);
        for (int g = 0; g < 3; g++) {
            double tauBase = g * 38 * GRAU + deriva * GRUPO_DERIVA[g];
            for (int k = 0; k < 6; k++) {
                int idx = g * 6 + k;
                double phi = (k * 30 + g * 10) * GRAU + giro * GRUPO_GIRO[g] * 3;
                double cphi = Math.cos(phi), sphi = Math.sin(phi);
                double rx = R * Math.abs(cphi);
                if (rx < 0.5) rx = 0.5;
                double tau = tauBase + k * 4 * GRAU;
                double ini = sphi * cphi >= 0 ? -90 : 90;
                pincel.setStrokeWidth(Math.max(merLarg[idx], linhaMin));
                canvas.save();
                canvas.rotate((float) (tau / GRAU));
                oval.set((float) -rx, (float) -R, (float) rx, (float) R);
                pincel.setAlpha(alpha(merOpac[idx] * brilhoAtual));
                canvas.drawArc(oval, (float) ini, 180, false, pincel);
                pincel.setAlpha(alpha(merOpac[idx] * brilhoAtual * 0.35));
                canvas.drawArc(oval, (float) (ini + 180), 180, false, pincel);
                canvas.restore();
            }
        }

        // anéis de latitude + contorno da casca
        pincel.setStrokeWidth(Math.max(0.7f, linhaMin));
        for (double latGraus : LATS) {
            double lat = latGraus * GRAU;
            double ly = R * Math.sin(lat);
            double lrx = R * Math.cos(lat);
            oval.set((float) -lrx, (float) (ly - lrx * 0.18), (float) lrx, (float) (ly + lrx * 0.18));
            pincel.setAlpha(alpha(0.45 * brilhoAtual));
            canvas.drawArc(oval, 0, 180, false, pincel);
            pincel.setAlpha(alpha(0.20 * brilhoAtual));
            canvas.drawArc(oval, 180, 180, false, pincel);
        }
        pincel.setStrokeWidth(Math.max(1.2f, linhaMin));
        pincel.setAlpha(alpha(0.55 * brilhoAtual));
        canvas.drawCircle(0, 0, (float) R, pincel);

        // faixas giroscópio tracejadas
        canvas.save();
        canvas.rotate((float) (-18 - deriva * (360 / 68.0)));
        pincel.setPathEffect(new DashPathEffect(TRACO_GIRO1, (float) (-giro * 40)));
        pincel.setColor(corOuro);
        oval.set((float) -(R + 18), -70, (float) (R + 18), 70);
        pincel.setStrokeWidth(8);
        pincel.setAlpha(alpha(0.18 * brilhoAtual));
        canvas.drawOval(oval, pincel);
        pincel.setStrokeWidth(2.4f);
        pincel.setAlpha(alpha(0.95 * brilhoAtual));
        canvas.drawOval(oval, pincel);
        canvas.restore();

        canvas.save();
        canvas.rotate((float) (32 + deriva * (360 / 44.0)));
        pincel.setPathEffect(new DashPathEffect(TRACO_GIRO2, (float) (giro * 25)));
        pincel.setColor(corEsfera);
        pincel.setStrokeWidth(1.8f);
        pincel.setAlpha(alpha(0.85 * brilhoAtual));
        oval.set((float) -(R - 30), -48, (float) (R - 30), 48);
        canvas.drawOval(oval, pincel);
        canvas.restore();
        pincel.setPathEffect(null);

        // anel de atenção pulsante (esperando "sim/não")
        if (estadoVisual == OrbAnimacao.EstadoVisual.AGUARDANDO) {
            double fase = (t * 0.7) % 1.0;
            pincel.setColor(corAcento);
            pincel.setStrokeWidth(2.2f);
            pincel.setAlpha(alpha((1 - fase) * 0.55 * brilhoAtual));
            canvas.drawCircle(0, 0, (float) (R + 8 + fase * 26), pincel);
        }

        // filamentos de energia
        canvas.save();
        canvas.rotate((float) (deriva * (360 / 120.0)));
        pincel.setColor(corOuro);
        double forca = pausado ? 0.25
                : falando ? 0.55 + 0.6 * nivelSuave
                : estadoVisual == OrbAnimacao.EstadoVisual.PENSANDO ? 0.95 : 0.7;
        for (int fi = 0; fi < NF; fi++) {
            double op = OrbAnimacao.piscar(pisca * filVel[fi] * 1.3 + filFase[fi]) * forca;
            if (op < 0.04) continue;
            int o = fi * 16;
            caminho.reset();
            caminho.moveTo(fil[o], fil[o + 1]);
            for (int s = 1; s < 8; s++) caminho.lineTo(fil[o + s * 2], fil[o + s * 2 + 1]);
            pincel.setAlpha(alpha(Math.min(1, op * 0.25)));
            pincel.setStrokeWidth(4.5f);
            canvas.drawPath(caminho, pincel);
            pincel.setAlpha(alpha(Math.min(1, op)));
            pincel.setStrokeWidth(Math.max(1.1f, linhaMin));
            canvas.drawPath(caminho, pincel);
        }
        canvas.restore();

        // faíscas na casca (rotação 3D em eixo inclinado)
        double ang = giro * 0.9;
        double ca = Math.cos(ang), sa = Math.sin(ang);
        double ct = Math.cos(0.35), st = Math.sin(0.35);
        for (int cor2 = 0; cor2 < 2; cor2++) {
            pincelPreenchimento.setColor(cor2 == 1 ? corOuro : corEsfera);
            for (int i = 0; i < NS; i++) {
                if (fc[i] != cor2) continue;
                double px = fx[i] * ca + fz[i] * sa;
                double pz = -fx[i] * sa + fz[i] * ca;
                double py = fy[i] * ct - pz * st;
                pz = fy[i] * st + pz * ct;
                double prof = 0.45 + 0.55 * (pz * 0.5 + 0.5);
                double bl = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(t * (2.6 + agitacao * 3) + ff[i]));
                pincelPreenchimento.setAlpha(alpha(bl * prof * brilhoAtual));
                canvas.drawCircle((float) (px * R), (float) (py * R),
                        (float) (fr[i] * (0.7 + 0.3 * prof)), pincelPreenchimento);
            }
        }

        // olho central (respira e pulsa com a voz)
        double resp = 1 + 0.06 * Math.sin(t * (Math.PI * 2 / 3) * velResp) + nivelSuave * pulsoNivel;
        canvas.save();
        canvas.scale((float) resp, (float) resp);
        pincelPreenchimento.setShader(gradienteOlho);
        pincelPreenchimento.setAlpha(alpha(pausado ? 0.5 : 0.9 + (falando ? 0.1 * nivelSuave : 0)));
        canvas.drawCircle(0, 0, 56, pincelPreenchimento);
        pincelPreenchimento.setShader(null);
        pincel.setPathEffect(new DashPathEffect(TRACO_OLHO, (float) (-giro * 12)));
        pincel.setColor(corAcento);
        pincel.setStrokeWidth(Math.max(1f, linhaMin));
        pincel.setAlpha(alpha(0.9 * brilhoAtual + 0.1));
        canvas.drawCircle(0, 0, 44, pincel);
        pincel.setPathEffect(null);
        pincel.setColor(corOuro);
        pincel.setAlpha(255);
        pincel.setStrokeWidth(2.4f);
        pincel.setShadowLayer((float) (10 * esc + (falando ? 8 * nivelSuave * esc : 0)), 0, 0, corEsfera);
        canvas.drawCircle(0, 0, 30, pincel);
        pincel.clearShadowLayer();
        pincelPreenchimento.setColor(corOuro);
        pincelPreenchimento.setAlpha(255);
        canvas.drawCircle(0, 0, 9, pincelPreenchimento);
        canvas.restore();

        canvas.restore();
    }

    private int alpha(double a) {
        if (a < 0) a = 0;
        if (a > 1) a = 1;
        return (int) Math.round(a * 255);
    }

    private void garantirGradientes(float raioHalo) {
        if (gradienteHalo != null && Math.abs(gradienteRaio - raioHalo) < 0.5f) return;
        gradienteRaio = raioHalo;
        int[] coresHalo = {
                OrbAnimacao.comAlfa(OrbAnimacao.OURO_CLARO, 0.9),
                OrbAnimacao.comAlfa(OrbAnimacao.AMBAR, 0.35),
                OrbAnimacao.comAlfa(OrbAnimacao.AMBAR, 0.0)};
        gradienteHalo = new RadialGradient(0, 0, raioHalo, coresHalo,
                new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP);
        gradienteOlho = new RadialGradient(0, 0, 56, coresHalo,
                new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP);
    }
}
