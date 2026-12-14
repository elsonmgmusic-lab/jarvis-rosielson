package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gera legenda ASS em karaokê: texto branco que fica amarelo palavra a palavra
 * conforme a fala (efeito \k do ASS: a palavra começa na cor secundária/branca
 * e passa para a primária/amarela no seu tempo).
 */
public class Legenda {

    public static class Palavra {
        public String texto;
        public double inicio;
        public double fim;
        public Palavra(String texto, double inicio, double fim) {
            this.texto = texto; this.inicio = inicio; this.fim = fim;
        }
    }

    private static final int MAX_PALAVRAS_LINHA = 4;
    private static final double MAX_DURACAO_LINHA = 3.0;
    private static final double PAUSA_QUEBRA = 0.7;

    public static String gerarAss(List<Palavra> palavras, int largura, int altura) {
        int fonte = Math.max(28, altura / 16);
        int margemV = Math.max(24, altura / 10);
        StringBuilder sb = new StringBuilder();
        sb.append("[Script Info]\n");
        sb.append("Title: Mix Video\n");
        sb.append("ScriptType: v4.00+\n");
        sb.append("PlayResX: ").append(largura).append("\n");
        sb.append("PlayResY: ").append(altura).append("\n");
        sb.append("WrapStyle: 2\n\n");
        sb.append("[V4+ Styles]\n");
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n");
        // Primária = amarelo (palavra já falada), Secundária = branco (ainda não falada)
        sb.append(String.format(Locale.US,
                "Style: Karaoke,DejaVu Sans,%d,&H0000FFFF,&H00FFFFFF,&H00000000,&H64000000,-1,0,0,0,100,100,0,0,1,%d,1,2,30,30,%d,1\n\n",
                fonte, Math.max(2, fonte / 12), margemV));
        sb.append("[Events]\n");
        sb.append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");

        List<List<Palavra>> linhas = agrupar(palavras);
        for (List<Palavra> linha : linhas) {
            double inicio = linha.get(0).inicio;
            double fim = linha.get(linha.size() - 1).fim + 0.15;
            StringBuilder texto = new StringBuilder();
            for (int i = 0; i < linha.size(); i++) {
                Palavra p = linha.get(i);
                double proximo = (i + 1 < linha.size()) ? linha.get(i + 1).inicio : p.fim;
                long centis = Math.max(5, Math.round((proximo - p.inicio) * 100));
                if (i > 0) texto.append(" ");
                texto.append("{\\k").append(centis).append("}").append(escapar(p.texto.toUpperCase(Locale.ROOT)));
            }
            sb.append(String.format(Locale.US, "Dialogue: 0,%s,%s,Karaoke,,0,0,0,,%s\n",
                    tempoAss(inicio), tempoAss(fim), texto.toString()));
        }
        return sb.toString();
    }

    static List<List<Palavra>> agrupar(List<Palavra> palavras) {
        List<List<Palavra>> linhas = new ArrayList<>();
        List<Palavra> atual = new ArrayList<>();
        for (Palavra p : palavras) {
            if (p.texto == null || p.texto.trim().isEmpty()) continue;
            if (!atual.isEmpty()) {
                Palavra anterior = atual.get(atual.size() - 1);
                boolean quebra = atual.size() >= MAX_PALAVRAS_LINHA
                        || (p.fim - atual.get(0).inicio) > MAX_DURACAO_LINHA
                        || (p.inicio - anterior.fim) > PAUSA_QUEBRA;
                if (quebra) {
                    linhas.add(atual);
                    atual = new ArrayList<>();
                }
            }
            atual.add(p);
        }
        if (!atual.isEmpty()) linhas.add(atual);
        return linhas;
    }

    private static String escapar(String s) {
        return s.replace("\\", "").replace("{", "(").replace("}", ")").replace("\n", " ");
    }

    static String tempoAss(double segundos) {
        if (segundos < 0) segundos = 0;
        long centis = Math.round(segundos * 100);
        long h = centis / 360000;
        long m = (centis % 360000) / 6000;
        long s = (centis % 6000) / 100;
        long c = centis % 100;
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, c);
    }
}
