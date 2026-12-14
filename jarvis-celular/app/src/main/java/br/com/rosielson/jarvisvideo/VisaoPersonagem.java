package br.com.rosielson.jarvisvideo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.EnumMap;
import java.util.Map;

/**
 * Desenhos do personagem flutuante (2.1.8): a boca animada sobre o
 * recorte e o marcador luminoso que aponta o elemento da tela.
 *
 * 2.2.1: a boca é um sprite de canvas inteiro (boca_fechada/leve/
 * media/aberta/o.png) desenhado sobre o personagem na mesma caixa,
 * escolhido pelo SeletorBoca a partir da amplitude suavizada. Sem
 * os assets de boca no build, cai para o desenho oval discreto no
 * ponto medido da imagem (reserva, sem quebrar nada).
 */
public final class VisaoPersonagem {

    private VisaoPersonagem() {}

    /** Sprites de boca carregados dos assets (cache único; pode vir vazio). */
    private static Map<PersonagemFlutuante.Boca, Bitmap> spritesBocaCache;
    private static boolean spritesBocaTentados = false;

    /**
     * Carrega os sprites de boca de canvas inteiro dos assets.
     * Asset faltando = forma sem sprite (a reserva oval cobre);
     * nenhum asset = mapa vazio e a boca segue no desenho oval.
     */
    public static Map<PersonagemFlutuante.Boca, Bitmap> spritesBoca(
            android.content.res.AssetManager assets) {
        return spritesBocaParaPose(assets, null);
    }

    /** Sprites de boca da pose (alongar/agachar têm variantes próprias). */
    private static final java.util.Map<PersonagemFlutuante.Pose,
            Map<PersonagemFlutuante.Boca, Bitmap>> spritesPorPose =
            new EnumMap<>(PersonagemFlutuante.Pose.class);

    public static Map<PersonagemFlutuante.Boca, Bitmap> spritesBocaParaPose(
            android.content.res.AssetManager assets, PersonagemFlutuante.Pose pose) {
        if (!PersonagemFlutuante.BOCA_POR_SPRITES) {
            // 2.2.2: sprites desligados — nem carrega (sem gastar memória).
            return new EnumMap<>(PersonagemFlutuante.Boca.class);
        }
        if (pose == null || pose == PersonagemFlutuante.Pose.BASE
                || pose == PersonagemFlutuante.Pose.APONTAR
                || pose == PersonagemFlutuante.Pose.EXPLICAR
                || pose == PersonagemFlutuante.Pose.POSITIVO
                || pose == PersonagemFlutuante.Pose.ESPERA_CRUZAR) {
            if (!spritesBocaTentados) {
                spritesBocaTentados = true;
                spritesBocaCache = carregarBocas(assets, null);
            }
            return spritesBocaCache;
        }
        Map<PersonagemFlutuante.Boca, Bitmap> cache = spritesPorPose.get(pose);
        if (cache == null) {
            cache = carregarBocas(assets, pose);
            // variante faltando: cai para a boca padrão da forma
            Map<PersonagemFlutuante.Boca, Bitmap> padrao = spritesBocaParaPose(assets, null);
            for (PersonagemFlutuante.Boca boca : PersonagemFlutuante.Boca.values()) {
                if (!cache.containsKey(boca) && padrao.containsKey(boca)) {
                    cache.put(boca, padrao.get(boca));
                }
            }
            spritesPorPose.put(pose, cache);
        }
        return cache;
    }

    private static Map<PersonagemFlutuante.Boca, Bitmap> carregarBocas(
            android.content.res.AssetManager assets, PersonagemFlutuante.Pose pose) {
        Map<PersonagemFlutuante.Boca, Bitmap> mapa =
                new EnumMap<>(PersonagemFlutuante.Boca.class);
        if (assets != null) {
            for (PersonagemFlutuante.Boca boca : PersonagemFlutuante.Boca.values()) {
                try (java.io.InputStream entrada = assets.open(boca.arquivoParaPose(pose))) {
                    Bitmap bitmap = BitmapFactory.decodeStream(entrada);
                    if (bitmap != null) mapa.put(boca, bitmap);
                } catch (Exception ignorado) {
                    // asset faltando: reserva oval nesta forma
                }
            }
        }
        return mapa;
    }

    public static final class BocaView extends View {
        private final Paint interior = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lingua = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labioInferior = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linhaSuperior = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sombra = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pincelSprite = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final PersonagemFlutuante.SeletorBoca seletor =
                new PersonagemFlutuante.SeletorBoca();
        private Map<PersonagemFlutuante.Boca, Bitmap> sprites;
        private Map<PersonagemFlutuante.Boca, Bitmap> spritesPose;
        private PersonagemFlutuante.Pose pose = PersonagemFlutuante.Pose.BASE;
        private android.content.res.AssetManager assetsBoca;
        private PersonagemFlutuante.Boca bocaAtual = PersonagemFlutuante.Boca.FECHADA;
        private double abertura = 0;
        private boolean espelhado = false;

        /** Sprites de boca (canvas inteiro); null/vazio = desenho oval de reserva. */
        public void definirSprites(Map<PersonagemFlutuante.Boca, Bitmap> novos) {
            sprites = novos;
            invalidate();
        }

        /** Assets para carregar as variantes de boca por pose (alongar/agachar). */
        public void definirAssets(android.content.res.AssetManager assets) {
            assetsBoca = assets;
            spritesPose = null;
            invalidate();
        }

        /** Pose atual: troca a variante/âncora da boca (alongar/agachar). */
        public void definirPose(PersonagemFlutuante.Pose nova) {
            PersonagemFlutuante.Pose destino = nova != null ? nova : PersonagemFlutuante.Pose.BASE;
            if (destino != pose) {
                pose = destino;
                spritesPose = null;
                invalidate();
            }
        }

        private Bitmap spriteAtual() {
            if (!PersonagemFlutuante.BOCA_POR_SPRITES) return null; // 2.2.2: boca desenhada
            if (assetsBoca != null
                    && (pose == PersonagemFlutuante.Pose.ALONGAR
                            || pose == PersonagemFlutuante.Pose.AGACHAR)) {
                if (spritesPose == null) spritesPose = spritesBocaParaPose(assetsBoca, pose);
                Bitmap variante = spritesPose.get(bocaAtual);
                if (variante != null) return variante;
            }
            return sprites != null ? sprites.get(bocaAtual) : null;
        }

        /** A forma de boca atual (diagnóstico/teste). */
        public PersonagemFlutuante.Boca bocaAtual() { return bocaAtual; }

        public BocaView(Context contexto) {
            super(contexto);
            // Tons naturais do personagem desenhado (nada de borrão
            // preto): interior rosado escuro, língua clara, lábios
            // no tom da boca do desenho.
            interior.setColor(Color.argb(242, 108, 54, 50));
            lingua.setColor(Color.argb(210, 198, 118, 106));
            labioInferior.setColor(Color.argb(235, 182, 116, 100));
            linhaSuperior.setStyle(Paint.Style.STROKE);
            linhaSuperior.setStrokeCap(Paint.Cap.ROUND);
            linhaSuperior.setColor(Color.argb(190, 152, 90, 80));
            sombra.setColor(Color.argb(38, 60, 30, 26));
            setWillNotDraw(false);
        }

        public void definirAbertura(double nova) {
            double limitada = Math.max(0, Math.min(1, nova));
            PersonagemFlutuante.Boca forma =
                    seletor.atualizarAbertura(limitada, System.currentTimeMillis());
            if (forma != bocaAtual || Math.abs(limitada - abertura) > 0.015) {
                bocaAtual = forma;
                abertura = limitada;
                invalidate();
            }
        }

        /** Sprite espelhado (apontando para o outro lado): boca acompanha. */
        public void definirEspelhado(boolean novo) {
            if (novo != espelhado) {
                espelhado = novo;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            // Sprite de boca de canvas inteiro (2.2.1): mesma caixa do
            // personagem, com escala de visibilidade ~1,3x nas formas
            // abertas em torno da âncora da pose (centro preservado);
            // espelhado acompanha o sprite apontando (x 0.508 -> 0.492).
            Bitmap sprite = spriteAtual();
            if (sprite != null) {
                canvas.save();
                if (espelhado) {
                    canvas.scale(-1, 1, getWidth() / 2f, getHeight() / 2f);
                }
                double[] ret = PersonagemFlutuante.retanguloBocaEscalado(
                        getWidth(), getHeight(), pose, false, bocaAtual);
                canvas.drawBitmap(sprite, null,
                        new RectF((float) ret[0], (float) ret[1],
                                (float) ret[2], (float) ret[3]), pincelSprite);
                canvas.restore();
                return;
            }
            if (bocaAtual == PersonagemFlutuante.Boca.FECHADA) return;
            double visual = PersonagemFlutuante.aberturaVisual(abertura);
            // Boca fechada/ouvindo: nada por cima — fica a boca
            // desenhada do personagem, discreta.
            if (visual <= 0) return;
            double[] boca = PersonagemFlutuante.posicaoBocaPx(
                    getWidth(), getHeight(), pose, espelhado);
            float cx = (float) boca[0];
            float cy = (float) boca[1];
            float largura = (float) PersonagemFlutuante.larguraAberturaPx(getWidth(), abertura);
            float altura = (float) PersonagemFlutuante.alturaBocaPx(getWidth(), abertura);
            // A abertura nasce da linha da boca: o lábio superior
            // quase não se move; quem desce é o lábio inferior.
            float topo = cy - altura * 0.22f;
            float base = cy + altura * 0.78f;
            // sombra mínima sob o lábio inferior (profundidade sem borrão)
            canvas.drawOval(cx - largura * 0.40f, base - altura * 0.12f,
                    cx + largura * 0.40f, base + altura * 0.30f, sombra);
            // interior da boca
            canvas.drawOval(cx - largura * 0.50f, topo, cx + largura * 0.50f, base, interior);
            // língua (só nas aberturas maiores)
            if (visual > 0.5) {
                canvas.drawOval(cx - largura * 0.30f, base - altura * 0.34f,
                        cx + largura * 0.30f, base - altura * 0.02f, lingua);
            }
            // lábio inferior (crescente fino abaixo da abertura)
            canvas.drawOval(cx - largura * 0.38f, base - altura * 0.10f,
                    cx + largura * 0.38f, base + altura * 0.26f, labioInferior);
            // linha do lábio superior, acompanhando o sorriso do desenho
            linhaSuperior.setStrokeWidth(Math.max(1.2f, largura * 0.045f));
            canvas.drawArc(cx - largura * 0.52f, topo - altura * 0.30f,
                    cx + largura * 0.52f, topo + altura * 0.55f, 195f, 150f, false, linhaSuperior);
        }
    }

    /**
     * Braços desenhados sobre o recorte (2.1.8): mangas na cor do
     * moletom com mãos simples, animadas pelos ângulos de
     * PersonagemFlutuante.angulosBracos. Em repouso ficam sobre os
     * braços da foto; nos gestos, acompanham a fala (explicando),
     * apontam, fazem polegar, mão no queixo e comemoração.
     */
    public static final class BracosView extends View {
        private final Paint manga = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mao = new Paint(Paint.ANTI_ALIAS_FLAG);
        private PersonagemFlutuante.Gesto gesto = PersonagemFlutuante.Gesto.NENHUM;
        private double fase = 0;
        private int lado = -1;

        public BracosView(Context contexto) {
            super(contexto);
            manga.setColor(Color.rgb(27, 42, 74));
            manga.setStrokeCap(Paint.Cap.ROUND);
            mao.setColor(Color.rgb(232, 184, 150));
            setWillNotDraw(false);
        }

        public void definirGesto(PersonagemFlutuante.Gesto novo, double novaFase, int novoLado) {
            gesto = novo;
            fase = novaFase;
            lado = novoLado;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (gesto == PersonagemFlutuante.Gesto.NENHUM) return;
            double[] angulos = PersonagemFlutuante.angulosBracos(gesto, fase, lado);
            float w = getWidth();
            float h = getHeight();
            float comprimento = (float) (PersonagemFlutuante.COMPRIMENTO_BRACO * h);
            manga.setStrokeWidth(w * 0.105f);
            desenharBraco(canvas, (float) (PersonagemFlutuante.OMBROS[0] * w),
                    (float) (PersonagemFlutuante.OMBROS[1] * h),
                    comprimento, angulos[0], angulos[1], -1);
            desenharBraco(canvas, (float) (PersonagemFlutuante.OMBROS[2] * w),
                    (float) (PersonagemFlutuante.OMBROS[3] * h),
                    comprimento, angulos[2], angulos[3], 1);
        }

        /** direcao: -1 braço esquerdo da imagem, +1 direito. Ângulos em graus (0=baixo). */
        private void desenharBraco(Canvas canvas, float ombroX, float ombroY,
                                   float comprimento, double angBraco, double angAntebraco,
                                   int direcao) {
            float braco = comprimento * 0.55f;
            float antebraco = comprimento * 0.45f;
            double radBraco = Math.toRadians(angBraco);
            float cotoveloX = ombroX + direcao * (float) (Math.sin(radBraco) * braco);
            float cotoveloY = ombroY + (float) (Math.cos(radBraco) * braco);
            double radAnte = Math.toRadians(angBraco - angAntebraco);
            float maoX = cotoveloX + direcao * (float) (Math.sin(radAnte) * antebraco);
            float maoY = cotoveloY + (float) (Math.cos(radAnte) * antebraco);
            canvas.drawLine(ombroX, ombroY, cotoveloX, cotoveloY, manga);
            canvas.drawLine(cotoveloX, cotoveloY, maoX, maoY, manga);
            float raioMao = getWidth() * 0.045f;
            canvas.drawCircle(maoX, maoY, raioMao, mao);
            if (gesto == PersonagemFlutuante.Gesto.POSITIVO && direcao > 0) {
                // polegar para cima
                canvas.drawLine(maoX, maoY, maoX, maoY - raioMao * 1.7f, mao);
            }
        }
    }

    /**
     * Marcador luminoso sobre o elemento explicado: anel pulsante com
     * seta do lado do personagem. Fica numa janela separada, sem
     * capturar toque (o Rosielson toca no elemento de verdade).
     */
    public static final class MarcadorView extends View {
        private final Paint anel = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint brilho = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint seta = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double pulso = 0;
        /** -1: personagem à esquerda (seta aponta para a direita); +1: à direita. */
        private int lado = -1;

        public MarcadorView(Context contexto) {
            super(contexto);
            anel.setStyle(Paint.Style.STROKE);
            anel.setColor(Color.rgb(56, 225, 255));
            brilho.setStyle(Paint.Style.STROKE);
            brilho.setColor(Color.argb(90, 56, 225, 255));
            seta.setColor(Color.rgb(255, 201, 77));
            setWillNotDraw(false);
        }

        public void definirLado(int novoLado) {
            lado = novoLado < 0 ? -1 : 1;
            invalidate();
        }

        public void avancarPulso(double fase) {
            pulso = fase;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float raio = Math.min(getWidth(), getHeight()) * 0.30f
                    * (float) (1.0 + 0.10 * Math.sin(pulso * Math.PI * 2));
            brilho.setStrokeWidth(raio * 0.55f);
            canvas.drawCircle(cx, cy, raio, brilho);
            anel.setStrokeWidth(Math.max(3f, raio * 0.16f));
            canvas.drawCircle(cx, cy, raio, anel);
            // seta do lado do personagem apontando para o anel
            float baseX = lado < 0 ? cx - raio * 1.9f : cx + raio * 1.9f;
            float pontaX = lado < 0 ? cx - raio * 1.15f : cx + raio * 1.15f;
            android.graphics.Path caminho = new android.graphics.Path();
            caminho.moveTo(pontaX, cy);
            caminho.lineTo(baseX, cy - raio * 0.45f);
            caminho.lineTo(baseX, cy + raio * 0.45f);
            caminho.close();
            canvas.drawPath(caminho, seta);
        }
    }
}
