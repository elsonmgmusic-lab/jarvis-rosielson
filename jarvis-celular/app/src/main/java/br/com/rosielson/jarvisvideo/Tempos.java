package br.com.rosielson.jarvisvideo;

import java.util.Locale;

/** Conversão de tempos digitados (mm:ss, m:ss, ss, 1:20) para segundos. */
public class Tempos {

    /** Retorna segundos ou -1 se inválido. Aceita "90", "1:30", "01:30", "1:02:03", "1.5". */
    public static double paraSegundos(String texto) {
        if (texto == null) return -1;
        String t = texto.trim().replace(',', '.');
        if (t.isEmpty()) return -1;
        try {
            if (!t.contains(":")) return Double.parseDouble(t);
            String[] partes = t.split(":");
            double total = 0;
            for (String p : partes) {
                if (p.isEmpty()) return -1;
                total = total * 60 + Double.parseDouble(p);
            }
            return total;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String formatar(double segundos) {
        if (segundos < 0) segundos = 0;
        long s = Math.round(segundos);
        long m = s / 60;
        long r = s % 60;
        return String.format(Locale.US, "%d:%02d", m, r);
    }
}
