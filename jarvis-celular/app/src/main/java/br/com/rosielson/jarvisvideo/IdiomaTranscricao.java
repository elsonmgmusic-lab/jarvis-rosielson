package br.com.rosielson.jarvisvideo;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Idioma da transcrição de entrada da Live (2.1.5), em lógica pura.
 *
 * Sintoma (teste real 13/12 ~22:52): turnos transcritos em chinês
 * ("那 就 播 啊 。") e espanhol ("¿A dónde?") enquanto ele fala
 * português — o texto errado ia para a tela e para as decisões do
 * aplicativo (pausa, eco). A correção principal é fixar pt-BR no
 * setup da Live (LiveProtocolo) e na persona; este detector é a
 * rede de segurança: transcrição que parece outro idioma é tratada
 * como ruído (não decide nada, não aparece na tela) e o Mix pede
 * para ele repetir.
 */
public final class IdiomaTranscricao {

    private IdiomaTranscricao() {}

    /** Código de idioma fixado no setup da Live (transcrição e voz). */
    public static final String IDIOMA = "pt-BR";

    /** Marcadores fortes de espanhol (texto normalizado, sem acento). */
    private static final String[] MARCADORES_ES = {
            "donde", "gracias", "hola", "buenas", "quiero", "puedo",
            "tambien", "entonces", "manana", "ahora", "usted", "estoy",
            "tengo", "hacer", "esto es", "que hora es", "como estas"};

    /** Marcadores fortes de inglês (texto normalizado). */
    private static final String[] MARCADORES_EN = {
            "the", "what", "how", "please", "thank", "yes", "you",
            "is a", "is the", "to the", "this is", "i am", "i want"};

    /** O texto tem caracteres de um alfabeto que não é o latino? */
    public static boolean temAlfabetoEstrangeiro(String texto) {
        if (texto == null) return false;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            // CJK, kana, hangul, cirílico, árabe, hebraico, thai,
            // devanagari, grego: ele fala português; isso é ruído.
            if ((c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF)
                    || (c >= 0x3040 && c <= 0x30FF) || (c >= 0xAC00 && c <= 0xD7AF)
                    || (c >= 0x0400 && c <= 0x04FF) || (c >= 0x0600 && c <= 0x06FF)
                    || (c >= 0x0590 && c <= 0x05FF) || (c >= 0x0E00 && c <= 0x0E7F)
                    || (c >= 0x0900 && c <= 0x097F) || (c >= 0x0370 && c <= 0x03FF)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A transcrição parece outro idioma (não português)? Alfabeto
     * estrangeiro ou pontuação invertida (¿ ¡) decidem na hora;
     * marcadores fortes de espanhol/inglês precisam de dois, ou de um
     * só num turno curto — português de verdade não tropeça nisso.
     */
    public static boolean pareceOutroIdioma(String texto) {
        if (texto == null || texto.trim().isEmpty()) return false;
        if (temAlfabetoEstrangeiro(texto)) return true;
        if (texto.contains("¿") || texto.contains("¡")) return true;
        String f = " " + normalizar(texto) + " ";
        int marcadores = 0;
        for (String m : MARCADORES_ES) if (f.contains(" " + m + " ") || f.contains(" " + m)) marcadores++;
        for (String m : MARCADORES_EN) if (f.contains(" " + m + " ") || f.contains(" " + m)) marcadores++;
        if (marcadores >= 2) return true;
        return marcadores == 1 && contarPalavras(f) <= 4;
    }

    /**
     * Transcrição duvidosa: outro idioma com confiança baixa para
     * decidir qualquer coisa. Turnos longos em português com uma
     * palavra estrangeira solta (nome de aplicativo, por exemplo)
     * não são duvidosos; alfabeto estrangeiro sempre é.
     */
    public static boolean ehDuvidosa(String texto) {
        if (texto == null || texto.trim().isEmpty()) return false;
        if (temAlfabetoEstrangeiro(texto)) return true;
        return pareceOutroIdioma(texto) && contarPalavras(texto) <= 8;
    }

    static int contarPalavras(String texto) {
        String f = normalizar(texto);
        if (f.isEmpty()) return 0;
        return f.split(" ").length;
    }

    static String normalizar(String texto) {
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
