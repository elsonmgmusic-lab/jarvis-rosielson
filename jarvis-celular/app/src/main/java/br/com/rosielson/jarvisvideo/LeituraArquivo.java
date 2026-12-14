package br.com.rosielson.jarvisvideo;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Leitura e classificação de arquivos compartilhados com o Mix
 * (texto colado de outro app, documento, foto, PDF).
 * Java puro, testável na JVM.
 */
public final class LeituraArquivo {

    private LeituraArquivo() {}

    private static final String[] EXTENSOES_TEXTO = {".txt", ".md", ".json", ".csv", ".log", ".xml"};
    private static final String[] EXTENSOES_IMAGEM = {".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".heic", ".heif"};

    /**
     * Lê um fluxo como texto UTF-8 até o limite de caracteres.
     * Para no limite sem ler o resto; quem chama continua dono do fluxo
     * (este método não fecha o InputStream).
     */
    public static String lerTexto(InputStream in, int maxCaracteres) throws Exception {
        if (in == null || maxCaracteres <= 0) return "";
        StringBuilder sb = new StringBuilder(Math.min(maxCaracteres, 8192));
        InputStreamReader leitor = new InputStreamReader(in, StandardCharsets.UTF_8);
        char[] buf = new char[4096];
        int n;
        while (sb.length() < maxCaracteres && (n = leitor.read(buf)) > 0) {
            int cabem = Math.min(n, maxCaracteres - sb.length());
            sb.append(buf, 0, cabem);
        }
        return sb.toString();
    }

    /** Texto puro: mime text/* (ou json/xml) ou extensão conhecida. */
    public static boolean ehTexto(String mime, String nome) {
        String m = mimeBase(mime);
        if (m.startsWith("text/")) return true;
        if (m.equals("application/json") || m.equals("application/xml")) return true;
        return temExtensao(nome, EXTENSOES_TEXTO);
    }

    /** Imagem: mime image/* ou extensão conhecida. */
    public static boolean ehImagem(String mime, String nome) {
        if (mimeBase(mime).startsWith("image/")) return true;
        return temExtensao(nome, EXTENSOES_IMAGEM);
    }

    /** PDF: mime application/pdf ou extensão .pdf. */
    public static boolean ehPdf(String mime, String nome) {
        if (mimeBase(mime).equals("application/pdf")) return true;
        return nomeMinusculo(nome).endsWith(".pdf");
    }

    // ---------- ajudantes ----------

    /** Mime sem parâmetros ("text/plain; charset=utf-8" -> "text/plain"), minúsculo. */
    private static String mimeBase(String mime) {
        if (mime == null) return "";
        String m = mime.trim().toLowerCase(Locale.ROOT);
        int pontoVirgula = m.indexOf(';');
        if (pontoVirgula >= 0) m = m.substring(0, pontoVirgula).trim();
        return m;
    }

    private static String nomeMinusculo(String nome) {
        return nome == null ? "" : nome.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean temExtensao(String nome, String[] extensoes) {
        String n = nomeMinusculo(nome);
        for (String ext : extensoes) {
            if (n.endsWith(ext)) return true;
        }
        return false;
    }
}
