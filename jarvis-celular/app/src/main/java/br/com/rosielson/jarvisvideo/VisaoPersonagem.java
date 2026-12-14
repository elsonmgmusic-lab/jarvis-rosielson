package br.com.rosielson.jarvisvideo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/**
 * Desenhos do personagem flutuante (2.1.8): a boca animada sobre o
 * recorte e o marcador luminoso que aponta o elemento da tela.
 *
 * A boca é desenhada no ponto medido da imagem (PersonagemFlutuante
 * .posicaoBocaPx): fechada, nada é desenhado (fica a boca da foto);
 * aberta, desenha o interior escuro da boca com o lábio inferior,
 * com altura conforme a amplitude da fala — abre nas sílabas, fecha
 * nas pausas, como se ele estivesse falando de verdade.
 */
public final class VisaoPersonagem {

    private VisaoPersonagem() {}

    public static final class BocaView extends View {
        private final Paint interior = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labio = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sombra = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double abertura = 0;

        public BocaView(Context contexto) {
            super(contexto);
            interior.setColor(Color.rgb(62, 26, 24));
            labio.setColor(Color.rgb(146, 84, 76));
            sombra.setColor(Color.argb(70, 40, 20, 18));
            setWillNotDraw(false);
        }

        public void definirAbertura(double nova) {
            double limitada = Math.max(0, Math.min(1, nova));
            if (Math.abs(limitada - abertura) > 0.02) {
                abertura = limitada;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (abertura <= 0.03) return;
            double[] boca = PersonagemFlutuante.posicaoBocaPx(getWidth(), getHeight());
            float cx = (float) boca[0];
            float cy = (float) boca[1];
            float largura = (float) boca[2];
            float altura = (float) (largura * 0.62 * abertura);
            // sombra suave sob o lábio inferior (dá profundidade)
            canvas.drawOval(cx - largura * 0.42f, cy - altura * 0.10f,
                    cx + largura * 0.42f, cy + altura * 0.95f, sombra);
            // interior da boca
            canvas.drawOval(cx - largura * 0.40f, cy - altura * 0.42f,
                    cx + largura * 0.40f, cy + altura * 0.58f, interior);
            // lábio inferior
            canvas.drawOval(cx - largura * 0.30f, cy + altura * 0.28f,
                    cx + largura * 0.30f, cy + altura * 0.62f, labio);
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
