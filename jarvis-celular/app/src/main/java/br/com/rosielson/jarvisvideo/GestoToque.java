package br.com.rosielson.jarvisvideo;

/**
 * Gesto do dedo sobre o personagem flutuante (2.2.2), lógica pura.
 *
 * Causa do "pausa sozinho / não responde" da 2.2.1: o toque longo era um
 * aviso agendado para 480 ms que nunca era cancelado quando o dedo saía, e
 * conferia a posição num evento de toque que o Android já tinha reciclado.
 * Um toque rápido podia virar "toque longo" e pausar (desligar) a Live.
 *
 * Aqui o gesto inteiro fica guardado: o toque longo só dispara se o dedo
 * AINDA estiver encostado, parado (deslocamento máximo do gesto inteiro
 * dentro do limite) e pelo tempo mínimo. Soltar, arrastar ou o sistema
 * cancelar o gesto desarma o toque longo de vez.
 */
public final class GestoToque {

    /** Tempo mínimo segurando para contar como toque longo (pausa). */
    public static final long LONGO_MS = 600;
    /** Toque curto (abre o Mix) precisa soltar antes disso. */
    public static final long CURTO_MS = 350;

    public enum Fim { TOQUE, ARRASTO, NADA }

    private final int limitePx;
    private boolean ativo;
    private boolean longoDisparado;
    private long inicioMs;
    private float x0, y0;
    private float maxDesloc;

    public GestoToque(int limitePx) {
        this.limitePx = Math.max(1, limitePx);
    }

    public void baixou(long agoraMs, float x, float y) {
        ativo = true;
        longoDisparado = false;
        inicioMs = agoraMs;
        x0 = x;
        y0 = y;
        maxDesloc = 0;
    }

    public void moveu(float x, float y) {
        if (!ativo) return;
        float d = Math.max(Math.abs(x - x0), Math.abs(y - y0));
        if (d > maxDesloc) maxDesloc = d;
    }

    /** O dedo já saiu do lugar (arrasto): o toque longo não vale mais. */
    public boolean arrastando() {
        return maxDesloc > limitePx;
    }

    /**
     * Chamado pelo aviso agendado: true UMA vez, só com o dedo ainda
     * encostado, parado e pelo tempo mínimo.
     */
    public boolean deveDispararLongo(long agoraMs) {
        if (!ativo || longoDisparado || arrastando()) return false;
        if (agoraMs - inicioMs < LONGO_MS) return false;
        longoDisparado = true;
        return true;
    }

    public boolean longoDisparado() {
        return longoDisparado;
    }

    public boolean ativo() {
        return ativo;
    }

    /** Dedo saiu: o que o gesto foi. */
    public Fim soltou(long agoraMs, float x, float y) {
        moveu(x, y);
        boolean estava = ativo;
        ativo = false;
        if (!estava || longoDisparado) return Fim.NADA;
        if (arrastando()) return Fim.ARRASTO;
        if (agoraMs - inicioMs < CURTO_MS) return Fim.TOQUE;
        return Fim.NADA;
    }

    /** O sistema cancelou o gesto (ACTION_CANCEL): nada acontece. */
    public void cancelou() {
        ativo = false;
    }
}
