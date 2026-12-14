package br.com.rosielson.jarvisvideo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Transforma as primeiras páginas de um PDF em imagens JPEG,
 * para o Gemini "ler" o documento (GeminiConsulta.lerImagem).
 * Usa o PdfRenderer do próprio Android — nenhuma biblioteca extra.
 */
public final class PdfPaginas {

    private PdfPaginas() {}

    private static final int LARGURA_PADRAO = 1024;
    private static final int QUALIDADE_JPEG = 80;

    /**
     * Renderiza até maxPaginas páginas do PDF apontado pela Uri.
     * Cada página vira um JPEG com largura próxima de larguraPx,
     * mantendo a proporção original. Fecha página, renderizador
     * e descritor de arquivo em todos os caminhos.
     */
    public static List<byte[]> renderizarPrimeirasPaginas(Context ctx, Uri uri,
                                                          int maxPaginas, int larguraPx) throws Exception {
        List<byte[]> paginas = new ArrayList<>();
        if (ctx == null || uri == null || maxPaginas <= 0) return paginas;
        int largura = larguraPx > 0 ? larguraPx : LARGURA_PADRAO;

        ParcelFileDescriptor descritor = null;
        PdfRenderer renderizador = null;
        try {
            descritor = ctx.getContentResolver().openFileDescriptor(uri, "r");
            if (descritor == null) throw new IOException("não consegui abrir o PDF");
            renderizador = new PdfRenderer(descritor);
            int total = Math.min(renderizador.getPageCount(), maxPaginas);
            for (int i = 0; i < total; i++) {
                paginas.add(renderizarPagina(renderizador, i, largura));
            }
            return paginas;
        } finally {
            if (renderizador != null) {
                try { renderizador.close(); } catch (Throwable ignored) {}
            }
            if (descritor != null) {
                try { descritor.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static byte[] renderizarPagina(PdfRenderer renderizador, int indice, int larguraPx) throws Exception {
        PdfRenderer.Page pagina = null;
        Bitmap bitmap = null;
        try {
            pagina = renderizador.openPage(indice);
            int larguraPagina = Math.max(1, pagina.getWidth());
            int alturaPagina = Math.max(1, pagina.getHeight());
            int alturaPx = Math.max(1, Math.round(alturaPagina * (larguraPx / (float) larguraPagina)));

            bitmap = Bitmap.createBitmap(larguraPx, alturaPx, Bitmap.Config.ARGB_8888);
            // Fundo branco: página de PDF é transparente e viraria preto no JPEG.
            new Canvas(bitmap).drawColor(Color.WHITE);
            pagina.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, QUALIDADE_JPEG, bos)) {
                throw new IOException("não consegui gerar a imagem da página " + (indice + 1));
            }
            return bos.toByteArray();
        } finally {
            if (bitmap != null) bitmap.recycle();
            if (pagina != null) {
                try { pagina.close(); } catch (Throwable ignored) {}
            }
        }
    }
}
