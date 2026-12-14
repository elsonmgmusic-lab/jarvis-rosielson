package br.com.rosielson.jarvisvideo;

import java.util.Calendar;

/**
 * Parser dos comandos gerais falados do Mix completo (modo reserva):
 * abrir aplicativos, programar com a Muse, GitHub, rotina (lembretes,
 * timer, alarme, lanterna, volume), busca, clima, notícias, leitura de
 * arquivos e da tela e auto-atualização.
 *
 * Não rouba comandos de vídeo: frases de edição ("tira as pausas",
 * "corta de 10 a 20", "compartilha o vídeo", "manda o vídeo") voltam
 * DESCONHECIDO aqui — quem trata é o ComandoVoz. "Manda" sozinho continua
 * sendo compartilhar vídeo; ENVIAR_MUSE só com "muse" explícito na frase.
 */
public class ComandoGeral {

    public enum Acao {
        ABRIR_APP, CHAMAR_MUSE, ENVIAR_MUSE, LER_RESPOSTA_MUSE,
        GITHUB_MUDANCAS, GITHUB_ATUALIZACOES, BUSCAR_WEB, CLIMA, NOTICIAS,
        CRIAR_LEMBRETE, LISTAR_LEMBRETES, CANCELAR_LEMBRETE, TIMER, ALARME,
        LANTERNA, VOLUME, LER_ARQUIVO, LER_TELA, TRADUZIR_TELA, EXPLICAR_TELA, ACOMPANHAR_TELA,
        PARAR_OLHAR_TELA, COMPARTILHAR_TEXTO,
        VERIFICAR_ATUALIZACAO, ATUALIZAR_APP, DESCONHECIDO
    }

    public static class Resultado {
        public Acao acao = Acao.DESCONHECIDO;
        public String texto = "";
        public String aplicativo = "";
        public String repositorio = "";
        public String quando = "";
        public double numero = -1;
        public int hora = -1;
        public int minuto = -1;
        public String descricao = "";
        public boolean precisaConfirmacao = false;
    }

    public static Resultado interpretar(String fraseOriginal) {
        Resultado r = new Resultado();
        if (fraseOriginal == null) return r;
        String f = semNome(ComandoVoz.normalizar(fraseOriginal));
        if (f.isEmpty()) return r;

        // --- Muse: enviar (só com "muse" explícito), chamar, ler resposta ---
        if (contem(f, "resposta da muse", "resposta do muse", "o que a muse respondeu",
                "o que a muse disse", "le a resposta", "ler a resposta")) {
            r.acao = Acao.LER_RESPOSTA_MUSE;
            r.descricao = "Ler a resposta da Muse";
            return r;
        }
        String pedidoMuse = trechoAposMuse(f);
        if (pedidoMuse != null) {
            if (!pedidoMuse.isEmpty()) {
                r.acao = Acao.ENVIAR_MUSE;
                r.texto = pedidoMuse;
                r.precisaConfirmacao = true;
                r.descricao = "Enviar para a Muse: " + pedidoMuse;
                return r;
            }
            r.acao = Acao.CHAMAR_MUSE;
            r.descricao = "Chamar a Muse";
            return r;
        }
        if (contem(f, "chama a muse", "chamar a muse", "abre a muse", "abrir a muse",
                "chama muse", "fala com a muse")) {
            r.acao = Acao.CHAMAR_MUSE;
            r.descricao = "Chamar a Muse";
            return r;
        }

        // --- GitHub ---
        if (contem(f, "atualizacoes do github", "atualizacao do github", "baixa do github",
                "puxa do github", "atualiza pelo github", "atualizacoes do git")) {
            r.acao = Acao.GITHUB_ATUALIZACOES;
            r.repositorio = repositorioDe(f);
            r.descricao = "Ver as atualizações do GitHub";
            return r;
        }
        if (contem(f, "o que mudou", "que mudou", "mudou no", "mudou alguma coisa",
                "mudancas no", "ultimos commits", "ultimo commit", "commits do",
                "o que tem de novo no projeto", "o que tem de novo no github")) {
            r.acao = Acao.GITHUB_MUDANCAS;
            r.repositorio = repositorioDe(f);
            r.descricao = "Ver o que mudou no GitHub ("
                    + ("todos".equals(r.repositorio) ? "todos os projetos" : r.repositorio) + ")";
            return r;
        }

        // --- Auto-atualização (antes de "tem atualização" genérico) ---
        if (contem(f, "atualiza o aplicativo", "atualiza o app", "atualizar o aplicativo",
                "atualizar o app", "baixa a atualizacao do aplicativo",
                "instala a atualizacao", "atualiza o jarvis")) {
            r.acao = Acao.ATUALIZAR_APP;
            r.precisaConfirmacao = true;
            r.descricao = "Atualizar o aplicativo";
            return r;
        }
        if (contem(f, "se atualiza", "tem atualizacao", "verifica atualizacao",
                "verificar atualizacao", "atualizacao do aplicativo", "atualizacao do app",
                "tem versao nova", "versao nova do aplicativo", "nova versao do aplicativo")) {
            r.acao = Acao.VERIFICAR_ATUALIZACAO;
            r.descricao = "Verificar se tem atualização do aplicativo";
            return r;
        }

        // --- Lembretes: cancelar, listar, criar (nessa ordem) ---
        if (contem(f, "cancela o lembrete", "cancelar o lembrete", "cancelar lembrete",
                "apaga o lembrete", "apagar o lembrete", "remove o lembrete",
                "exclui o lembrete", "cancela lembrete")) {
            r.acao = Acao.CANCELAR_LEMBRETE;
            r.texto = trechoApos(f, "lembrete");
            r.descricao = "Cancelar o lembrete" + (r.texto.isEmpty() ? "" : ": " + r.texto);
            return r;
        }
        if (contem(f, "quais lembretes", "meus lembretes", "que lembretes",
                "lista os lembretes", "listar lembretes", "listar os lembretes",
                "mostra os lembretes", "lembretes que eu tenho", "lembretes de hoje")) {
            r.acao = Acao.LISTAR_LEMBRETES;
            r.descricao = "Listar os lembretes";
            return r;
        }
        if (contem(f, "me lembra", "me lembre", "lembra me", "me avisa", "me avise",
                "cria um lembrete", "criar um lembrete", "cria lembrete", "lembrete para",
                "anota um lembrete", "poe um lembrete")) {
            Lembretes.Quando q = Lembretes.analisar(f, Calendar.getInstance());
            r.acao = Acao.CRIAR_LEMBRETE;
            r.texto = Lembretes.extrairTexto(fraseOriginal);
            r.quando = q.ok ? q.descricao : "";
            r.numero = q.ok ? (double) q.quandoMs : -1;
            r.descricao = "Criar lembrete: " + (r.texto.isEmpty() ? "(sem texto)" : r.texto)
                    + (q.ok ? " (" + q.descricao + ")" : " (falta dizer quando)");
            return r;
        }

        // --- Timer e alarme ---
        if (contem(f, "timer", "cronometro", "temporizador")) {
            r.acao = Acao.TIMER;
            r.numero = minutosDoTimer(f);
            r.descricao = r.numero > 0
                    ? "Timer de " + Lembretes.descreverDuracao((int) Math.round(r.numero))
                    : "Timer (falta dizer de quantos minutos)";
            return r;
        }
        if (contem(f, "alarme", "despertador", "me acorda", "acorda as", "acorda pras",
                "me desperta")) {
            r.acao = Acao.ALARME;
            Lembretes.Quando q = Lembretes.analisar(f, Calendar.getInstance());
            if (q.ok) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(q.quandoMs);
                r.hora = c.get(Calendar.HOUR_OF_DAY);
                r.minuto = c.get(Calendar.MINUTE);
                r.quando = q.descricao;
                r.numero = (double) q.quandoMs;
            }
            r.descricao = r.hora >= 0
                    ? "Alarme às " + Lembretes.descreverHora(r.hora, r.minuto)
                    : "Alarme (falta dizer para que horas)";
            return r;
        }

        // --- Lanterna e volume ---
        if (contem(f, "lanterna")) {
            r.acao = Acao.LANTERNA;
            r.numero = contem(f, "desliga", "apaga", "desligar", "apagar") ? 0 : 1;
            r.texto = r.numero == 1 ? "ligar" : "desligar";
            r.descricao = r.numero == 1 ? "Ligar a lanterna" : "Desligar a lanterna";
            return r;
        }
        if (contem(f, "tira o mudo", "volta o som", "restaura o volume", "som de volta",
                "desmuta")) {
            r.acao = Acao.VOLUME;
            r.texto = "restaurar";
            r.descricao = "Restaurar o volume";
            return r;
        }
        if (contem(f, "aumenta o volume", "sobe o volume", "mais volume", "volume mais alto",
                "aumenta o som", "som mais alto")) {
            r.acao = Acao.VOLUME;
            r.texto = "aumentar";
            r.descricao = "Aumentar o volume";
            return r;
        }
        if (contem(f, "diminui o volume", "baixa o volume", "abaixa o volume", "menos volume",
                "volume mais baixo", "diminui o som", "baixa o som")) {
            r.acao = Acao.VOLUME;
            r.texto = "diminuir";
            r.descricao = "Diminuir o volume";
            return r;
        }
        if (contem(f, "mudo", "silencia o som", "sem som", "cala o som")) {
            r.acao = Acao.VOLUME;
            r.texto = "mudo";
            r.descricao = "Deixar no mudo";
            return r;
        }

        // --- Clima, notícias, busca ---
        if (contem(f, "clima", "tempo hoje", "vai chover", "previsao do tempo",
                "como esta o tempo", "como ta o tempo", "tempo la fora", "chuva hoje",
                "temperatura hoje", "como esta la fora")) {
            r.acao = Acao.CLIMA;
            r.descricao = "Ver o clima";
            return r;
        }
        if (contem(f, "noticias", "noticia", "manchetes", "o que aconteceu hoje")) {
            r.acao = Acao.NOTICIAS;
            r.descricao = "Ver as notícias";
            return r;
        }
        String consulta = consultaBusca(f);
        if (consulta != null) {
            r.acao = Acao.BUSCAR_WEB;
            r.texto = consulta;
            r.descricao = "Buscar na internet: " + consulta;
            return r;
        }

        // --- Acompanhamento em tempo real (2.2.0) ---
        AcompanhamentoTela.Comando comandoAcompanhamento =
                AcompanhamentoTela.interpretar(fraseOriginal);
        if (comandoAcompanhamento == AcompanhamentoTela.Comando.DESLIGAR) {
            r.acao = Acao.PARAR_OLHAR_TELA;
            r.descricao = "Parar de olhar a tela";
            return r;
        }
        if (comandoAcompanhamento == AcompanhamentoTela.Comando.LIGAR
                || comandoAcompanhamento == AcompanhamentoTela.Comando.LIGAR_GUIADO) {
            r.acao = Acao.ACOMPANHAR_TELA;
            r.texto = comandoAcompanhamento == AcompanhamentoTela.Comando.LIGAR_GUIADO
                    ? "guiado" : "ligar";
            r.descricao = comandoAcompanhamento == AcompanhamentoTela.Comando.LIGAR_GUIADO
                    ? "Acompanhar a tela guiando" : "Acompanhar a tela em tempo real";
            return r;
        }

        // --- Ler arquivo e tela (2.1.4: ler, traduzir ou explicar a tela) ---
        TelaVoz.Pedido pedidoTela = TelaVoz.interpretar(fraseOriginal);
        if (pedidoTela == TelaVoz.Pedido.TRADUZIR) {
            r.acao = Acao.TRADUZIR_TELA;
            r.descricao = "Traduzir o que está na tela";
            return r;
        }
        if (pedidoTela == TelaVoz.Pedido.EXPLICAR) {
            r.acao = Acao.EXPLICAR_TELA;
            r.descricao = "Explicar o que está na tela";
            return r;
        }
        if (pedidoTela == TelaVoz.Pedido.LER
                || contem(f, "le a tela", "ler a tela", "le o que ta na tela", "le o que esta na tela",
                "o que ta na tela", "o que esta na tela", "o que tem na tela",
                "le a tela ai", "le isso na tela", "le a tela para mim", "le a tela pra mim")) {
            r.acao = Acao.LER_TELA;
            r.descricao = "Ler o que está na tela";
            return r;
        }
        if (contem(f, "le esse arquivo", "le um arquivo", "le o arquivo", "ler arquivo",
                "ler um arquivo", "le esse documento", "le o documento", "ler documento",
                "le um documento")) {
            r.acao = Acao.LER_ARQUIVO;
            r.descricao = "Ler um arquivo";
            return r;
        }

        // --- Compartilhar texto (vídeo continua com o ComandoVoz) ---
        if (contem(f, "compartilha o texto", "compartilhar o texto", "compartilha esse texto",
                "compartilhar esse texto", "manda o texto", "envia o texto",
                "compartilha texto")) {
            r.acao = Acao.COMPARTILHAR_TEXTO;
            r.texto = trechoApos(f, "texto");
            r.precisaConfirmacao = true;
            r.descricao = "Compartilhar o texto" + (r.texto.isEmpty() ? "" : ": " + r.texto);
            return r;
        }

        // --- Abrir aplicativos ---
        String app = aplicativoDe(f);
        if (app != null) {
            r.acao = Acao.ABRIR_APP;
            r.aplicativo = app;
            r.descricao = "Abrir " + nomeBonitoApp(app);
            return r;
        }

        r.descricao = "Não peguei esse comando geral, Rosielson. Tente: abre o Instagram, "
                + "me lembra amanhã às 9 de postar, o que mudou no GitHub, liga a lanterna.";
        return r;
    }

    // ---------- ajudantes ----------

    private static boolean contem(String f, String... trechos) {
        for (String t : trechos) if (f.contains(t)) return true;
        return false;
    }

    /** Tira o "Mix" inicial ("jarvis, abre..." -> "abre..."). */
    private static String semNome(String f) {
        String[] tokens = f.split(" ");
        int i = 0;
        while (i < tokens.length && (tokens[i].equals("jarvis") || tokens[i].equals("ei")
                || tokens[i].equals("oi") || tokens[i].equals("ola"))) i++;
        if (i == 0) return f;
        StringBuilder sb = new StringBuilder();
        for (int j = i; j < tokens.length; j++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(tokens[j]);
        }
        return sb.toString();
    }

    /**
     * Pedido depois de "manda/pede/fala/envia/pergunta pra Muse", ou null se a
     * frase não é um envio para a Muse. Sem "muse" explícito, nunca envia.
     */
    private static String trechoAposMuse(String f) {
        if (!f.contains("muse")) return null;
        boolean gatilho = contem(f, "manda pra muse", "manda para muse", "manda para a muse",
                "manda pra a muse", "envia pra muse", "envia para a muse",
                "pede pra muse", "pede para muse", "pede para a muse", "pede pra a muse",
                "fala pra muse", "fala para muse", "fala para a muse", "fala pra a muse",
                "pergunta pra muse", "pergunta para a muse", "diz pra muse", "diz para a muse",
                "manda muse", "pede muse", "fala muse");
        if (!gatilho) return null;
        int idx = f.indexOf("muse");
        String resto = f.substring(idx + 4).trim();
        while (resto.startsWith(":") || resto.startsWith(" ")) resto = resto.substring(1).trim();
        for (String conector : new String[]{"para ", "pra ", "que "}) {
            if (resto.startsWith(conector)) {
                resto = resto.substring(conector.length()).trim();
                break;
            }
        }
        return resto;
    }

    /** Trecho depois da primeira ocorrência da palavra (sem conectores iniciais). */
    private static String trechoApos(String f, String palavra) {
        int idx = f.indexOf(palavra);
        if (idx < 0) return "";
        String resto = f.substring(idx + palavra.length()).trim();
        while (resto.startsWith(":") || resto.startsWith(" ")) resto = resto.substring(1).trim();
        for (String conector : new String[]{"de ", "do ", "da ", "para ", "pra ", "que "}) {
            if (resto.startsWith(conector)) {
                resto = resto.substring(conector.length()).trim();
                break;
            }
        }
        return resto;
    }

    private static String repositorioDe(String f) {
        if (f.contains("assistencia")) return "assistencia-uni";
        if (f.contains("lvmotos") || f.contains("lv motos")) return "lvmotos-site";
        if (f.contains("lanmix")) return "lanmix-tv";
        if (f.contains("jarvis")) return "jarvis-rosielson";
        return "todos";
    }

    /** Consulta depois de "busca/pesquisa/procura", ou null se não é busca. */
    private static String consultaBusca(String f) {
        String[] gatilhos = {"busca na internet", "busca na web", "pesquisa na internet",
                "pesquisa na web", "procura na internet", "procura na web",
                "busca por", "pesquisa por", "procura por", "busca sobre",
                "pesquisa sobre", "procura sobre", "busca", "pesquisa", "procura"};
        for (String g : gatilhos) {
            int idx = f.indexOf(g);
            if (idx < 0) continue;
            String resto = f.substring(idx + g.length()).trim();
            for (String conector : new String[]{"na internet ", "na web ", "por ", "sobre "}) {
                if (resto.startsWith(conector)) {
                    resto = resto.substring(conector.length()).trim();
                    break;
                }
            }
            return resto;
        }
        return null;
    }

    /** Minutos do timer: "timer de 5 minutos", "cronômetro de 1 hora", "timer de 90 segundos". */
    private static double minutosDoTimer(String f) {
        String[] tokens = f.split(" ");
        java.util.List<String> lista = java.util.Arrays.asList(tokens);
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].equals("meia") && i + 1 < tokens.length && tokens[i + 1].startsWith("hora")) {
                return 30;
            }
            int fimNum = Lembretes.fimNumero(lista, i);
            if (fimNum == i) continue;
            Double n = Lembretes.lerNumero(tokens, i);
            if (n == null) continue;
            if (fimNum < tokens.length && tokens[fimNum].startsWith("hora")) {
                double total = n * 60;
                if (fimNum + 2 < tokens.length && tokens[fimNum + 1].equals("e")
                        && tokens[fimNum + 2].equals("meia")) total += 30;
                return total;
            }
            if (fimNum < tokens.length && tokens[fimNum].startsWith("minuto")) return n;
            if (fimNum < tokens.length && tokens[fimNum].startsWith("segundo")) return n / 60.0;
            // "timer de 5" (sem unidade): minutos
            if (i > 0 && (tokens[i - 1].equals("de") || tokens[i - 1].equals("timer")
                    || tokens[i - 1].equals("cronometro") || tokens[i - 1].equals("temporizador"))) {
                return n;
            }
        }
        return -1;
    }

    /** Aplicativo pedido com verbo de abrir, ou null. */
    private static String aplicativoDe(String f) {
        if (!contem(f, "abre", "abrir", "abra", "vai pro", "vai para o", "vai pra")) return null;
        if (f.contains("instagram") || f.contains("insta")) return "instagram";
        if (f.contains("whatsapp") || f.contains("whats") || f.contains("zap")) return "whatsapp";
        if (f.contains("capcut")) return "capcut";
        if (f.contains("youtube")) return "youtube";
        if (f.contains("camera")) return "camera";
        if (f.contains("galeria") || f.contains("fotos")) return "galeria";
        if (f.contains("navegador") || f.contains("chrome")) return "navegador";
        if (f.contains("github")) return "github";
        return null;
    }

    private static String nomeBonitoApp(String app) {
        switch (app) {
            case "instagram": return "o Instagram";
            case "whatsapp": return "o WhatsApp";
            case "capcut": return "o CapCut";
            case "youtube": return "o YouTube";
            case "camera": return "a câmera";
            case "galeria": return "a galeria";
            case "navegador": return "o navegador";
            case "github": return "o GitHub";
            default: return app;
        }
    }
}
