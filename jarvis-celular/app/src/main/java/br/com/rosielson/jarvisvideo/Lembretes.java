package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Interpretação do "quando" falado para lembretes e alarmes (lógica pura).
 * Entende frases como "em 20 minutos", "daqui a 2 horas", "amanhã às 9",
 * "hoje às 18 e meia", "segunda às 9", "às sete e meia" e "às 9 da noite",
 * e extrai o texto a lembrar da frase completa ("me lembra amanhã às 9 de
 * postar o story" -> "postar o story").
 */
public final class Lembretes {

    private Lembretes() {}

    public static class Quando {
        public boolean ok = false;
        public long quandoMs = 0;
        public String descricao = "";
    }

    /** Analisa o trecho do quando; "agora" é a referência (injetável nos testes). */
    public static Quando analisar(String fraseQuando, Calendar agora) {
        Quando q = new Quando();
        if (fraseQuando == null || agora == null) return q;
        String f = ComandoVoz.normalizar(fraseQuando);
        if (f.isEmpty()) return q;
        String[] tokens = f.split(" ");

        // 1) relativo: "em 20 minutos", "daqui a 2 horas", "em meia hora"
        Long relativoMin = minutosRelativos(tokens);
        if (relativoMin != null && relativoMin > 0) {
            Calendar c = (Calendar) agora.clone();
            c.add(Calendar.MINUTE, relativoMin.intValue());
            q.ok = true;
            q.quandoMs = c.getTimeInMillis();
            q.descricao = "daqui a " + descreverDuracao(relativoMin.intValue());
            return q;
        }

        // 2) hora absoluta: "às 9", "18:30", "sete e meia", "meio dia"...
        int[] horaMin = extrairHoraMinuto(tokens);
        boolean temDia = contemToken(tokens, "amanha") || contemToken(tokens, "hoje")
                || diaDaSemana(tokens) >= 0;
        if (horaMin == null) {
            if (!temDia) return q;
            horaMin = new int[]{9, 0}; // "amanhã" sozinho: 9 da manhã
        }
        int hora = horaMin[0];
        int minuto = horaMin[1];
        if (hora < 0 || hora > 23 || minuto < 0 || minuto > 59) return q;

        Calendar c = (Calendar) agora.clone();
        c.set(Calendar.HOUR_OF_DAY, hora);
        c.set(Calendar.MINUTE, minuto);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);

        String rotuloDia;
        int dow = diaDaSemana(tokens);
        if (dow >= 0) {
            int delta = (dow - agora.get(Calendar.DAY_OF_WEEK) + 7) % 7;
            c.add(Calendar.DAY_OF_YEAR, delta);
            if (c.getTimeInMillis() <= agora.getTimeInMillis()) c.add(Calendar.DAY_OF_YEAR, 7);
            rotuloDia = "na " + nomeDia(dow);
        } else if (contemToken(tokens, "amanha")) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            rotuloDia = "amanhã";
        } else if (contemToken(tokens, "hoje")) {
            rotuloDia = "hoje";
        } else if (c.getTimeInMillis() <= agora.getTimeInMillis()) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            rotuloDia = "amanhã";
        } else {
            rotuloDia = "hoje";
        }

        q.ok = true;
        q.quandoMs = c.getTimeInMillis();
        q.descricao = rotuloDia + " às " + descreverHora(hora, minuto);
        return q;
    }

    /**
     * Tira o gatilho ("me lembra de/que", "lembrete"...) e o trecho do quando
     * da frase completa, devolvendo só o que deve ser lembrado.
     */
    public static String extrairTexto(String fraseCompleta) {
        if (fraseCompleta == null) return "";
        String f = ComandoVoz.normalizar(fraseCompleta);
        List<String> tokens = new ArrayList<>();
        for (String t : f.split(" ")) if (!t.isEmpty() && !t.equals(":")) tokens.add(t);

        // gatilhos no começo
        removerSequenciaInicial(tokens, "me", "lembra", "de");
        removerSequenciaInicial(tokens, "me", "lembra", "que");
        removerSequenciaInicial(tokens, "me", "lembra");
        removerSequenciaInicial(tokens, "me", "lembre", "de");
        removerSequenciaInicial(tokens, "me", "lembre");
        removerSequenciaInicial(tokens, "lembra", "me", "de");
        removerSequenciaInicial(tokens, "me", "avisa", "para");
        removerSequenciaInicial(tokens, "me", "avisa", "de");
        removerSequenciaInicial(tokens, "me", "avisa");
        removerSequenciaInicial(tokens, "me", "avise");
        removerSequenciaInicial(tokens, "cria", "um", "lembrete");
        removerSequenciaInicial(tokens, "criar", "um", "lembrete");
        removerSequenciaInicial(tokens, "cria", "lembrete");
        removerSequenciaInicial(tokens, "lembrete", "para");
        removerSequenciaInicial(tokens, "lembrete", "de");
        removerSequenciaInicial(tokens, "lembrete");
        tokens.removeIf(t -> t.equals("lembrete"));

        // trechos do quando, em qualquer posição
        removerQuando(tokens);

        // conectores soltos nas pontas
        while (!tokens.isEmpty() && ehConector(tokens.get(0))) tokens.remove(0);
        while (!tokens.isEmpty() && ehConector(tokens.get(tokens.size() - 1))) {
            tokens.remove(tokens.size() - 1);
        }
        return String.join(" ", tokens).trim();
    }

    private static boolean ehConector(String t) {
        return t.equals("de") || t.equals("que") || t.equals("para") || t.equals("pra")
                || t.equals("a") || t.equals("e");
    }

    private static void removerSequenciaInicial(List<String> tokens, String... sequencia) {
        if (tokens.size() < sequencia.length) return;
        for (int i = 0; i < sequencia.length; i++) {
            if (!tokens.get(i).equals(sequencia[i])) return;
        }
        tokens.subList(0, sequencia.length).clear();
    }

    /** Remove os trechos que dizem o quando (relativo, dia, hora). */
    private static void removerQuando(List<String> tokens) {
        int i = 0;
        while (i < tokens.size()) {
            String t = tokens.get(i);
            int fim = -1;
            if (t.equals("amanha") || t.equals("hoje")) {
                fim = i + 1;
            } else if (diaDaSemanaToken(t) >= 0) {
                fim = i + 1;
                if (fim < tokens.size() && tokens.get(fim).equals("feira")) fim++;
            } else if (t.equals("meio") && prox(tokens, i, "dia")) {
                fim = i + 2;
            } else if (t.equals("meia") && prox(tokens, i, "noite")) {
                fim = i + 2;
            } else if (t.equals("daqui") || t.equals("em") || t.equals("depois")) {
                int j = i + 1;
                if (j < tokens.size() && (tokens.get(j).equals("a") || tokens.get(j).equals("de"))) j++;
                int fimRel = fimRelativo(tokens, j);
                if (fimRel > j) fim = fimRel;
            } else if (t.equals("as") || t.equals("pras") || t.equals("para")) {
                int j = i + 1;
                if (t.equals("para") && j < tokens.size() && tokens.get(j).equals("as")) j++;
                int fimHora = fimHora(tokens, j);
                if (fimHora > j) fim = fimHora;
            } else if (ehNumeroOuDoisPontos(t)) {
                // hora solta no fim: "postar o story 9 horas" não é comum; só "e meia"
                int fimHora = fimHora(tokens, i);
                if (fimHora > i && temEmeiaOuHoras(tokens, i, fimHora)) fim = fimHora;
            }
            if (fim > i) {
                tokens.subList(i, fim).clear();
            } else {
                i++;
            }
        }
    }

    private static boolean prox(List<String> tokens, int i, String palavra) {
        return i + 1 < tokens.size() && tokens.get(i + 1).equals(palavra);
    }

    private static boolean temEmeiaOuHoras(List<String> tokens, int ini, int fim) {
        for (int i = ini; i < fim; i++) {
            String t = tokens.get(i);
            if (t.equals("meia") || t.startsWith("hora")) return true;
        }
        return false;
    }

    /** Fim (exclusivo) de um trecho relativo começando em j, ou j se não houver. */
    private static int fimRelativo(List<String> tokens, int j) {
        if (j >= tokens.size()) return j;
        if (tokens.get(j).equals("meia") && prox(tokens, j, "hora")) return j + 2;
        int fimNum = fimNumero(tokens, j);
        if (fimNum == j || fimNum >= tokens.size()) return j;
        String unidade = tokens.get(fimNum);
        if (!unidade.startsWith("minuto") && !unidade.startsWith("hora")) return j;
        int fim = fimNum + 1;
        if (unidade.startsWith("hora") && fim + 1 < tokens.size()
                && tokens.get(fim).equals("e") && tokens.get(fim + 1).equals("meia")) fim += 2;
        return fim;
    }

    /** Fim (exclusivo) de uma hora começando em j ("9", "18:30", "sete e meia"...), ou j. */
    private static int fimHora(List<String> tokens, int j) {
        if (j >= tokens.size()) return j;
        String t = tokens.get(j);
        int fim;
        if (t.matches("\\d{1,2}:\\d{2}")) {
            fim = j + 1;
        } else {
            fim = fimNumero(tokens, j);
            if (fim == j) return j;
        }
        if (fim < tokens.size() && tokens.get(fim).startsWith("hora")) fim++;
        if (fim + 1 < tokens.size() && tokens.get(fim).equals("e")
                && (tokens.get(fim + 1).equals("meia") || ehNumeroOuDoisPontos(tokens.get(fim + 1)))) {
            fim += 2;
        }
        if (fim + 1 < tokens.size() && tokens.get(fim).equals("da")
                && (tokens.get(fim + 1).equals("manha") || tokens.get(fim + 1).equals("noite")
                || tokens.get(fim + 1).equals("tarde"))) {
            fim += 2;
        }
        return fim;
    }

    // ---------- leitura de números e horas ----------

    /** Minutos de um trecho relativo ("em 20 minutos", "daqui a 2 horas"), ou null. */
    static Long minutosRelativos(String[] tokens) {
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i];
            if (!t.equals("em") && !t.equals("daqui") && !t.equals("depois")) continue;
            int j = i + 1;
            if (j < tokens.length && (tokens[j].equals("a") || tokens[j].equals("de"))) j++;
            if (j + 1 < tokens.length && tokens[j].equals("meia") && tokens[j + 1].startsWith("hora")) {
                return 30L;
            }
            long total = 0;
            boolean achou = false;
            int k = j;
            while (k < tokens.length) {
                int fimNum = fimNumero(java.util.Arrays.asList(tokens), k);
                if (fimNum == k || fimNum >= tokens.length) break;
                Double n = lerNumero(tokens, k);
                String unidade = tokens[fimNum];
                if (n == null) break;
                if (unidade.startsWith("hora")) {
                    total += Math.round(n * 60);
                    achou = true;
                    k = fimNum + 1;
                    if (k + 1 < tokens.length && tokens[k].equals("e") && tokens[k + 1].equals("meia")) {
                        total += 30;
                        k += 2;
                    }
                } else if (unidade.startsWith("minuto")) {
                    total += Math.round(n);
                    achou = true;
                    k = fimNum + 1;
                } else {
                    break;
                }
                if (k < tokens.length && tokens[k].equals("e")) k++;
            }
            if (achou) return total;
        }
        return null;
    }

    /** Hora e minuto absolutos da frase, ou null. */
    static int[] extrairHoraMinuto(String[] tokens) {
        List<String> lista = java.util.Arrays.asList(tokens);
        // "meio dia" / "meia noite"
        for (int i = 0; i + 1 < tokens.length; i++) {
            if (tokens[i].equals("meio") && tokens[i + 1].equals("dia")) return new int[]{12, 0};
            if (tokens[i].equals("meia") && tokens[i + 1].equals("noite")) return new int[]{0, 0};
        }
        // "18:30"
        for (String t : tokens) {
            if (t.matches("\\d{1,2}:\\d{2}")) {
                String[] p = t.split(":");
                return ajustarPeriodo(tokens, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
            }
        }
        // "às 9", "pras 7 e meia", "para as 18 e 30"
        for (int i = 0; i < tokens.length; i++) {
            if (!tokens[i].equals("as") && !tokens[i].equals("pras")) continue;
            int[] hm = horaComecandoEm(lista, i + 1);
            if (hm != null) return ajustarPeriodo(tokens, hm[0], hm[1]);
        }
        // "sete e meia", "7 e 30" soltos
        for (int i = 0; i < tokens.length; i++) {
            int fimNum = fimNumero(lista, i);
            if (fimNum == i) continue;
            if (fimNum + 1 < tokens.length && tokens[fimNum].equals("e")
                    && (tokens[fimNum + 1].equals("meia") || ehNumeroOuDoisPontos(tokens[fimNum + 1]))) {
                int[] hm = horaComecandoEm(lista, i);
                if (hm != null) return ajustarPeriodo(tokens, hm[0], hm[1]);
            }
            if (fimNum < tokens.length && tokens[fimNum].startsWith("hora")) {
                Double n = lerNumero(tokens, i);
                if (n != null) return ajustarPeriodo(tokens, n.intValue(), 0);
            }
        }
        return null;
    }

    /** Lê "9", "9 e meia", "9 e 15", "nove horas" a partir de j. */
    private static int[] horaComecandoEm(List<String> tokens, int j) {
        if (j >= tokens.size()) return null;
        String t = tokens.get(j);
        if (t.matches("\\d{1,2}:\\d{2}")) {
            String[] p = t.split(":");
            return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
        }
        Double n = lerNumero(tokens.toArray(new String[0]), j);
        if (n == null) return null;
        int fim = fimNumero(tokens, j);
        int minuto = 0;
        if (fim < tokens.size() && tokens.get(fim).startsWith("hora")) fim++;
        if (fim + 1 < tokens.size() && tokens.get(fim).equals("e")) {
            if (tokens.get(fim + 1).equals("meia")) {
                minuto = 30;
            } else {
                Double m = lerNumero(tokens.toArray(new String[0]), fim + 1);
                if (m != null && m < 60) minuto = m.intValue();
            }
        }
        return new int[]{n.intValue(), minuto};
    }

    /** "9 da noite" -> 21; "1 da tarde" -> 13; "12 da noite" -> 0. */
    private static int[] ajustarPeriodo(String[] tokens, int hora, int minuto) {
        for (int i = 0; i + 1 < tokens.length; i++) {
            if (!tokens[i].equals("da")) continue;
            String p = tokens[i + 1];
            if (p.equals("noite")) {
                if (hora == 12) hora = 0;
                else if (hora < 12) hora += 12;
            } else if (p.equals("tarde")) {
                if (hora < 12) hora += 12;
            } else if (p.equals("manha")) {
                if (hora == 12) hora = 0;
            }
        }
        return new int[]{hora, minuto};
    }

    static boolean ehNumeroOuDoisPontos(String t) {
        return t.matches("\\d+") || t.matches("\\d{1,2}:\\d{2}") || valorPalavra(t) != null;
    }

    /** Número (dígitos ou por extenso) a partir de i, ou null. */
    static Double lerNumero(String[] tokens, int i) {
        if (i >= tokens.length) return null;
        if (tokens[i].matches("\\d+")) return Double.parseDouble(tokens[i]);
        double total = 0;
        boolean achou = false;
        int j = i;
        while (j < tokens.length) {
            Integer v = valorPalavra(tokens[j]);
            if (v == null) break;
            total += v;
            achou = true;
            j++;
            if (j < tokens.length && tokens[j].equals("e")
                    && j + 1 < tokens.length && valorPalavra(tokens[j + 1]) != null) j++;
        }
        return achou ? total : null;
    }

    /** Índice logo depois do número que começa em i (ou i, se não há número). */
    static int fimNumero(List<String> tokens, int i) {
        if (i >= tokens.size()) return i;
        if (tokens.get(i).matches("\\d+")) return i + 1;
        int j = i;
        boolean achou = false;
        while (j < tokens.size()) {
            if (valorPalavra(tokens.get(j)) == null) break;
            achou = true;
            j++;
            if (j < tokens.size() && tokens.get(j).equals("e")
                    && j + 1 < tokens.size() && valorPalavra(tokens.get(j + 1)) != null) j++;
        }
        return achou ? j : i;
    }

    private static Integer valorPalavra(String t) {
        switch (t) {
            case "zero": return 0;
            case "um": case "uma": return 1;
            case "dois": case "duas": return 2;
            case "tres": return 3;
            case "quatro": return 4;
            case "cinco": return 5;
            case "seis": return 6;
            case "sete": return 7;
            case "oito": return 8;
            case "nove": return 9;
            case "dez": return 10;
            case "onze": return 11;
            case "doze": return 12;
            case "treze": return 13;
            case "quatorze": case "catorze": return 14;
            case "quinze": return 15;
            case "dezesseis": return 16;
            case "dezessete": return 17;
            case "dezoito": return 18;
            case "dezenove": return 19;
            case "vinte": return 20;
            case "trinta": return 30;
            case "quarenta": return 40;
            case "cinquenta": return 50;
            case "sessenta": return 60;
            case "setenta": return 70;
            case "oitenta": return 80;
            case "noventa": return 90;
            case "cem": case "cento": return 100;
            default: return null;
        }
    }

    // ---------- dias da semana e descrições faladas ----------

    private static boolean contemToken(String[] tokens, String palavra) {
        for (String t : tokens) if (t.equals(palavra)) return true;
        return false;
    }

    private static int diaDaSemanaToken(String t) {
        switch (t) {
            case "domingo": return Calendar.SUNDAY;
            case "segunda": return Calendar.MONDAY;
            case "terca": return Calendar.TUESDAY;
            case "quarta": return Calendar.WEDNESDAY;
            case "quinta": return Calendar.THURSDAY;
            case "sexta": return Calendar.FRIDAY;
            case "sabado": return Calendar.SATURDAY;
            default: return -1;
        }
    }

    private static int diaDaSemana(String[] tokens) {
        for (String t : tokens) {
            int d = diaDaSemanaToken(t);
            if (d >= 0) return d;
        }
        return -1;
    }

    private static String nomeDia(int dow) {
        switch (dow) {
            case Calendar.SUNDAY: return "domingo";
            case Calendar.MONDAY: return "segunda";
            case Calendar.TUESDAY: return "terça";
            case Calendar.WEDNESDAY: return "quarta";
            case Calendar.THURSDAY: return "quinta";
            case Calendar.FRIDAY: return "sexta";
            default: return "sábado";
        }
    }

    static String descreverHora(int hora, int minuto) {
        if (minuto == 0) return hora + (hora == 1 ? " hora" : " horas");
        if (minuto == 30) return hora + " e meia";
        return hora + " horas e " + minuto + (minuto == 1 ? " minuto" : " minutos");
    }

    static String descreverDuracao(int minutos) {
        if (minutos == 30) return "meia hora";
        if (minutos < 60) return minutos + (minutos == 1 ? " minuto" : " minutos");
        int h = minutos / 60;
        int m = minutos % 60;
        String base = h + (h == 1 ? " hora" : " horas");
        if (m == 0) return base;
        if (m == 30) return base + " e meia";
        return base + " e " + m + (m == 1 ? " minuto" : " minutos");
    }
}
