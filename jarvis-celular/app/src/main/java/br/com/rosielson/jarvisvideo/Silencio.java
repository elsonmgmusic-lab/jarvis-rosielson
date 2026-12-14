package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lógica pura (sem Android) da remoção de pausas:
 * interpreta a saída do silencedetect do ffmpeg e monta os trechos
 * que devem ser mantidos, com margem de segurança para não cortar fala.
 */
public class Silencio {

    public static class Trecho {
        public double inicio;
        public double fim;
        public Trecho(double inicio, double fim) { this.inicio = inicio; this.fim = fim; }
        public double duracao() { return Math.max(0, fim - inicio); }
    }

    private static final Pattern P_INICIO = Pattern.compile("silence_start:\\s*([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern P_FIM = Pattern.compile("silence_end:\\s*([0-9]+(?:\\.[0-9]+)?)");

    /** Extrai os silêncios do log do silencedetect. */
    public static List<Trecho> lerSilencios(String log, double duracaoTotal) {
        List<Trecho> silencios = new ArrayList<>();
        if (log == null) return silencios;
        Double aberto = null;
        for (String linha : log.split("\n")) {
            Matcher mi = P_INICIO.matcher(linha);
            Matcher mf = P_FIM.matcher(linha);
            if (mi.find()) {
                aberto = Double.parseDouble(mi.group(1));
            } else if (mf.find() && aberto != null) {
                double fim = Double.parseDouble(mf.group(1));
                if (fim > aberto) silencios.add(new Trecho(aberto, fim));
                aberto = null;
            }
        }
        if (aberto != null && duracaoTotal > aberto) {
            silencios.add(new Trecho(aberto, duracaoTotal));
        }
        return silencios;
    }

    /**
     * Converte silêncios nos trechos a manter.
     * Só remove silêncio com duração >= minimoSilencio; a região removida
     * encolhe "margem" segundos em cada borda para proteger o começo/fim da fala.
     */
    public static List<Trecho> trechosParaManter(List<Trecho> silencios, double duracaoTotal,
                                                 double margem, double minimoSilencio) {
        List<Trecho> remover = new ArrayList<>();
        for (Trecho s : silencios) {
            if (s.duracao() < minimoSilencio) continue;
            double ini = s.inicio + margem;
            double fim = s.fim - margem;
            if (fim - ini >= 0.05) remover.add(new Trecho(ini, fim));
        }
        List<Trecho> manter = new ArrayList<>();
        double cursor = 0;
        for (Trecho r : remover) {
            if (r.inicio > cursor) manter.add(new Trecho(cursor, r.inicio));
            cursor = Math.max(cursor, r.fim);
        }
        if (cursor < duracaoTotal) manter.add(new Trecho(cursor, duracaoTotal));
        // descarta trechos curtíssimos que só gerariam piscada
        List<Trecho> limpos = new ArrayList<>();
        for (Trecho t : manter) if (t.duracao() >= 0.08) limpos.add(t);
        return limpos;
    }

    public static double totalRemovido(List<Trecho> manter, double duracaoTotal) {
        double soma = 0;
        for (Trecho t : manter) soma += t.duracao();
        return Math.max(0, duracaoTotal - soma);
    }

    /** Monta o filter_complex de trim+concat para os trechos mantidos. */
    public static String filtroConcat(List<Trecho> manter) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < manter.size(); i++) {
            Trecho t = manter.get(i);
            sb.append(String.format(Locale.US,
                    "[0:v]trim=start=%.3f:end=%.3f,setpts=PTS-STARTPTS[v%d];", t.inicio, t.fim, i));
            sb.append(String.format(Locale.US,
                    "[0:a]atrim=start=%.3f:end=%.3f,asetpts=PTS-STARTPTS[a%d];", t.inicio, t.fim, i));
        }
        for (int i = 0; i < manter.size(); i++) sb.append("[v").append(i).append("][a").append(i).append("]");
        sb.append(String.format(Locale.US, "concat=n=%d:v=1:a=1[vout][aout]", manter.size()));
        return sb.toString();
    }
}
