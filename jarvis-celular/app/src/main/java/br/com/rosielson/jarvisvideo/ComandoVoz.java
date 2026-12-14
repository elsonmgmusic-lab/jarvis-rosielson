package br.com.rosielson.jarvisvideo;

import java.util.Locale;

/**
 * Parser de comandos falados em português (lógica pura, testável).
 * Mapeia frases naturais para as ações do Mix Vídeo, incluindo
 * cortes por tempo falado ("corta de 10 a 20 segundos",
 * "remove de um minuto e vinte até dois minutos").
 */
public class ComandoVoz {

    public enum Acao {
        TIRAR_PAUSAS, MELHORAR_AUDIO, EDITAR_SEM_LEGENDA, COLOCAR_LEGENDA,
        TUDO, PREVIA, CORTAR_REMOVER, CORTAR_MANTER, ASSISTIR, COMPARTILHAR,
        ESCOLHER_VIDEO, DESCONHECIDO
    }

    public static class Resultado {
        public Acao acao = Acao.DESCONHECIDO;
        public double inicio = -1;
        public double fim = -1;
        public String descricao = "";
    }

    public static Resultado interpretar(String fraseOriginal) {
        Resultado r = new Resultado();
        if (fraseOriginal == null) return r;
        String f = normalizar(fraseOriginal);

        // Cortes por tempo têm prioridade (contêm números)
        double[] tempos = extrairDoisTempos(f);
        boolean querManter = contem(f, "manter", "mantem", "fica so", "deixa so", "so esse trecho", "so o trecho", "so de");
        boolean querCortar = contem(f, "corta", "cortar", "remove", "remover", "tira o trecho",
                "apaga o trecho", "corta fora") || querManter;
        if (querCortar && tempos != null) {
            r.inicio = tempos[0];
            r.fim = tempos[1];
            r.acao = querManter ? Acao.CORTAR_MANTER : Acao.CORTAR_REMOVER;
            r.descricao = (querManter ? "Manter só o trecho de " : "Remover o trecho de ")
                    + Tempos.formatar(r.inicio) + " a " + Tempos.formatar(r.fim);
            return r;
        }
        if (querCortar) {
            // "corta as paradas" é tirar pausas, não corte por tempo: só
            // reclama dos tempos quando a frase é mesmo de trecho.
            java.util.List<Intencao.Palpite> palpites = Intencao.fortes(fraseOriginal);
            boolean outraIntencaoVideo = !palpites.isEmpty()
                    && palpites.get(0).tipo != Intencao.Tipo.CORTAR
                    && ehIntencaoDeVideo(palpites.get(0).tipo);
            if (!outraIntencaoVideo) {
                r.acao = Acao.DESCONHECIDO;
                r.descricao = "Entendi o corte, mas não peguei os tempos. Diga assim: corta de 10 a 20 segundos.";
                return r;
            }
        }

        // Classificador de intenção (sinônimos coloquiais + pontuação):
        // "bora mexer nesse vídeo" e "dá uma ajeitada" caem em edição
        // sem ele decorar palavra-chave. Pedido composto vira TUDO.
        boolean semLegenda = contem(f, "sem legenda", "sem a legenda", "legenda depois", "legenda no final");
        java.util.List<Intencao.Palpite> fortes = Intencao.fortes(fraseOriginal);
        if (!fortes.isEmpty()) {
            Intencao.Palpite melhor = fortes.get(0);
            // Intenção geral mais forte que qualquer vídeo (ex.: "manda
            // pra Muse", "aumenta o volume") não é comando de vídeo.
            if (!ehIntencaoDeVideo(melhor.tipo)) {
                r.descricao = "";
                return r;
            }
            if (!semLegenda && Intencao.ehPedidoCompleto(fortes)) {
                r.acao = Acao.TUDO;
                r.descricao = "Fazer tudo de uma vez: pausas, áudio e legenda";
                return r;
            }
            switch (melhor.tipo) {
                case TUDO:
                    r.acao = Acao.TUDO;
                    r.descricao = "Fazer tudo de uma vez: pausas, áudio e legenda";
                    return r;
                case LEGENDA:
                    r.acao = semLegenda ? Acao.EDITAR_SEM_LEGENDA : Acao.COLOCAR_LEGENDA;
                    r.descricao = semLegenda
                            ? "Editar sem legenda (pausas + áudio) para você aprovar antes da legenda"
                            : "Colocar a legenda (branca ficando amarela na fala)";
                    return r;
                case TIRAR_PAUSAS:
                    r.acao = Acao.TIRAR_PAUSAS;
                    r.descricao = "Tirar as pausas do vídeo";
                    return r;
                case MELHORAR_AUDIO:
                    r.acao = Acao.MELHORAR_AUDIO;
                    r.descricao = "Melhorar o áudio (volume equilibrado)";
                    return r;
                case EDITAR_VIDEO:
                    r.acao = Acao.EDITAR_SEM_LEGENDA;
                    r.descricao = "Editar sem legenda (pausas + áudio) para você aprovar antes da legenda";
                    return r;
                case PREVIA:
                    r.acao = Acao.PREVIA;
                    r.descricao = "Gerar a prévia leve (720p)";
                    return r;
                case ASSISTIR:
                    r.acao = Acao.ASSISTIR;
                    r.descricao = "Assistir o resultado";
                    return r;
                case COMPARTILHAR:
                    r.acao = Acao.COMPARTILHAR;
                    r.descricao = "Compartilhar o vídeo";
                    return r;
                case ESCOLHER_VIDEO:
                    r.acao = Acao.ESCOLHER_VIDEO;
                    r.descricao = "Escolher outro vídeo";
                    return r;
                default:
                    break;
            }
        }
        r.descricao = "Não entendi, pode repetir? Tente: tira as pausas, coloca a legenda, "
                + "corta de 10 a 20 segundos, edita esse vídeo, faz tudo.";
        return r;
    }

    private static boolean contem(String f, String... trechos) {
        for (String t : trechos) if (f.contains(t)) return true;
        return false;
    }

    private static boolean ehIntencaoDeVideo(Intencao.Tipo tipo) {
        switch (tipo) {
            case EDITAR_VIDEO: case TIRAR_PAUSAS: case MELHORAR_AUDIO:
            case LEGENDA: case TUDO: case PREVIA: case CORTAR:
            case ASSISTIR: case COMPARTILHAR: case ESCOLHER_VIDEO:
                return true;
            default:
                return false;
        }
    }

    static String normalizar(String s) {
        String t = s.toLowerCase(Locale.ROOT).trim();
        t = t.replace("á", "a").replace("à", "a").replace("ã", "a").replace("â", "a")
                .replace("é", "e").replace("ê", "e")
                .replace("í", "i")
                .replace("ó", "o").replace("ô", "o").replace("õ", "o")
                .replace("ú", "u").replace("ç", "c");
        t = t.replaceAll("[^a-z0-9: ]", " ");
        t = t.replaceAll("\\s+", " ").trim();
        return t;
    }

    /**
     * Extrai dois tempos da frase: "de 10 a 20 segundos",
     * "de 1:20 até 2:05", "de um minuto e vinte a dois minutos".
     * Retorna {inicio, fim} em segundos ou null.
     */
    static double[] extrairDoisTempos(String f) {
        // formato com dois pontos: 1:20 a 2:05
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2}):(\\d{2})\\D+(\\d{1,2}):(\\d{2})").matcher(f);
        if (m.find()) {
            double a = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
            double b = Integer.parseInt(m.group(3)) * 60 + Integer.parseInt(m.group(4));
            if (b > a) return new double[]{a, b};
        }
        // procura "de X a Y" / "de X ate Y" com números ou palavras
        String[] partes = f.split("\\b(?:a|ate)\\b");
        if (partes.length >= 2) {
            Double a = ultimoTempo(partes[0]);
            Double b = primeiroTempo(partes[1]);
            if (a != null && b != null && b > a) return new double[]{a, b};
        }
        return null;
    }

    /** Último tempo mencionado num trecho (ex.: "corta de um minuto e vinte" -> 80). */
    private static Double ultimoTempo(String trecho) {
        String[] tokens = trecho.trim().split(" ");
        Double melhor = null;
        int melhorFim = -1;
        for (int i = 0; i < tokens.length; i++) {
            double[] lido = tempoComecandoEm(tokens, i);
            if (lido != null && (int) lido[1] > melhorFim) {
                melhor = lido[0];
                melhorFim = (int) lido[1];
            }
        }
        return melhor;
    }

    private static Double primeiroTempo(String trecho) {
        String[] tokens = trecho.trim().split(" ");
        for (int i = 0; i < tokens.length; i++) {
            double[] lido = tempoComecandoEm(tokens, i);
            if (lido != null) return lido[0];
        }
        return null;
    }

    /**
     * Lê um tempo a partir do token i: "90", "90 segundos", "2 minutos",
     * "um minuto e vinte (segundos)". Retorna {segundos, próximoÍndice} ou null.
     */
    private static double[] tempoComecandoEm(String[] tokens, int i) {
        if (i >= tokens.length) return null;
        double n;
        int j;
        if (tokens[i].matches("\\d+")) {
            n = Double.parseDouble(tokens[i]);
            j = i + 1;
        } else {
            Double v = numeroPalavra(tokens, i);
            if (v == null) return null;
            n = v;
            j = i + tamanhoNumero(tokens, i);
        }
        if (j < tokens.length && tokens[j].startsWith("minuto")) {
            double total = n * 60;
            int fim = j + 1;
            // "2 minutos e 30" / "um minuto e vinte"
            if (j + 2 < tokens.length && tokens[j + 1].equals("e")) {
                double[] seg = tempoComecandoEm(tokens, j + 2);
                if (seg != null && seg[0] < 60) {
                    total += seg[0];
                    fim = (int) seg[1];
                }
            }
            return new double[]{total, fim};
        }
        if (j < tokens.length && tokens[j].startsWith("segundo")) j++;
        return new double[]{n, j}; // segundos por padrão
    }

    /** Número por extenso em português (0 a 999) a partir do token i. */
    static Double numeroPalavra(String[] tokens, int i) {
        if (i >= tokens.length) return null;
        double total = 0;
        boolean achou = false;
        int j = i;
        while (j < tokens.length) {
            String t = tokens[j];
            if (t.equals("e") && achou) { j++; continue; }
            Integer v = valorPalavra(t);
            if (v == null) break;
            total += v;
            achou = true;
            j++;
        }
        return achou ? total : null;
    }

    private static int tamanhoNumero(String[] tokens, int i) {
        int j = i;
        boolean achou = false;
        while (j < tokens.length) {
            String t = tokens[j];
            if (t.equals("e") && achou) { j++; continue; }
            if (valorPalavra(t) == null) break;
            achou = true;
            j++;
        }
        return j - i;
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
            case "duzentos": return 200;
            case "trezentos": return 300;
            case "quatrocentos": return 400;
            case "quinhentos": return 500;
            case "seiscentos": return 600;
            case "setecentos": return 700;
            case "oitocentos": return 800;
            case "novecentos": return 900;
            default: return null;
        }
    }
}
