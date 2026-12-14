package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.List;

/**
 * Conversa do modo reserva (sem a sessão Live): respostas locais imediatas
 * para perguntas simples sobre o próprio aplicativo e o estado, e a memória
 * curta da conversa (últimas trocas da sessão, só em memória — nada é
 * gravado em arquivo).
 *
 * O que não é comando nem pergunta local vai para a conversa geral
 * (Gemini por texto, quando há chave e internet) ou recebe o aviso gentil de
 * que a inteligência completa precisa da chave. Quando não entender, a
 * resposta falada ecoa o que ouviu e sugere exemplos — nunca um
 * "não entendi" seco (ver naoEntendiFalado).
 */
public final class Dialogo {

    private Dialogo() {}

    public static final String LISTA_COMANDOS =
            "Sou o Mix completo no seu celular, Rosielson. Eu sei: editar vídeo por voz (tirar as pausas, "
                    + "cortar trechos por tempo, melhorar o áudio, colocar a legenda, fazer tudo, gerar a prévia); "
                    + "programar com a Muse (\"manda pra Muse: faz um aplicativo de lista\" e \"lê a resposta da "
                    + "Muse\"); ver o GitHub (\"o que mudou no GitHub?\"); abrir aplicativos (\"abre o Instagram\"); "
                    + "cuidar da rotina (\"me lembra amanhã às 9 de postar\", \"timer de 5 minutos\", \"alarme pras 7 "
                    + "e meia\", \"liga a lanterna\", \"aumenta o volume\"); buscar na internet, dizer o clima e as "
                    + "notícias; ler um arquivo e ler a tela; e me atualizar (\"se atualiza\"). É só pedir, por "
                    + "exemplo: Mix, tira as pausas.";

    public static final String AVISO_SEM_CHAVE =
            "Isso eu ainda não sei responder neste modo, Rosielson. Com a chave do Google salva aqui "
                    + "no aplicativo, eu converso sobre qualquer assunto, busco na internet e digo o clima e as "
                    + "notícias, igual ao Mix do computador. Enquanto isso, posso editar seu vídeo (tira as "
                    + "pausas, coloca a legenda), abrir aplicativos, criar lembretes, ligar a lanterna e ver o "
                    + "GitHub. É só pedir direto.";

    /**
     * Resposta local (sem internet) para perguntas simples, ou null quando a
     * fala é conversa geral. Recebe a fala já sem a palavra de ativação.
     *
     * @param horaAgora hora atual já formatada ("14:32"), para "que horas são?"
     * @param temVideo  há vídeo escolhido
     * @param editando  uma edição está rodando agora
     */
    public static String respostaLocal(String falaSemNome, String horaAgora,
                                       boolean temVideo, boolean editando) {
        return respostaLocal(falaSemNome, horaAgora, null, temVideo, editando);
    }

    /**
     * Idem, com a data de hoje falada ("sábado, 13 de dezembro") para
     * "que dia é hoje?".
     */
    public static String respostaLocal(String falaSemNome, String horaAgora, String dataHoje,
                                       boolean temVideo, boolean editando) {
        if (falaSemNome == null) return null;
        String f = ComandoVoz.normalizar(falaSemNome);
        if (f.isEmpty()) return null;

        // "para de ouvir" é comando de pausa (tratado antes), nunca cai no "tô ouvindo"
        if (contem(f, "para de ouvir", "parar de ouvir", "para de escutar", "parar de escutar",
                "nao perturbe", "nao me perturbe")) {
            return null;
        }
        if (perguntaSeEstaOuvindo(f)) {
            return "Tô ouvindo sim, Rosielson. Pode falar.";
        }
        if (perguntaHoras(f)) {
            return horaAgora == null || horaAgora.isEmpty()
                    ? "Não consegui ver a hora agora, Rosielson."
                    : "Agora são " + horaAgora + ", Rosielson.";
        }
        if (perguntaData(f)) {
            return dataHoje == null || dataHoje.isEmpty()
                    ? "Não consegui ver a data agora, Rosielson."
                    : "Hoje é " + dataHoje + ", Rosielson.";
        }
        if (querFazerServico(f)) {
            return "Bora, Rosielson! Que serviço você quer fazer? Posso editar um vídeo, "
                    + "programar com a Muse, ver o GitHub ou cuidar de lembretes e rotina.";
        }
        if (contem(f, "fazer um video", "editar um video", "mexer no video", "trabalhar no video",
                "fazer o video", "editar video")) {
            return temVideo
                    ? "Beleza, Rosielson! Pode pedir: tira as pausas, coloca a legenda ou faz tudo."
                    : "Beleza, Rosielson! Primeiro escolhe o vídeo: diz \"escolhe um vídeo\" "
                            + "ou toca em Escolher vídeo.";
        }
        if (contem(f, "o que voce sabe fazer", "o que voce faz", "quais comandos", "o que voce pode fazer",
                "me ajuda", "preciso de ajuda", "como funciona", "como voce funciona")) {
            return LISTA_COMANDOS;
        }
        if (contem(f, "como voce ta", "como voce esta", "tudo bem", "como vai", "beleza",
                "tudo bem com voce", "como ta ai", "como esta ai")) {
            return "Tô bem, Rosielson. Pronto pra editar seu vídeo, programar com a Muse ou conversar. E você?";
        }
        if (contem(f, "obrigado", "obrigada", "valeu", "brigado")) {
            return "De nada, Rosielson. É só pedir.";
        }
        if (contem(f, "quem e voce", "seu nome", "como voce se chama", "o que voce e")) {
            return "Sou o Mix, seu assistente completo aqui no celular, Rosielson: edito vídeo, "
                    + "programo com a Muse, vejo o GitHub, cuido de lembretes, timer e alarme, leio "
                    + "arquivos e a tela e me atualizo sozinho.";
        }
        if (contem(f, "voce e real", "voce e um robo", "voce e de verdade", "voce e humano")) {
            return "Sou um programa, Rosielson, mas trabalho pra você de verdade: edito, programo "
                    + "com a Muse e converso aqui no seu celular.";
        }
        if (contem(f, "piada", "me faz rir", "conta outra")) {
            return piadaLocal(f);
        }
        // --- conversa humana (empatia, não robô) ---
        if (contem(f, "to cansado", "estou cansado", "tô cansado", "cansado de trabalhar",
                "cansaco", "exausto", "morto de cansado", "dia puxado", "dia cansativo",
                "trabalhei demais", "trabalhando demais")) {
            return "Sei como é, Rosielson, dia cansativo, né? Quer que eu deixe alguma coisa "
                    + "pronta pra você descansar? Posso editar aquele vídeo, criar um lembrete "
                    + "pra amanhã ou só ficar quieto um pouco.";
        }
        if (contem(f, "to estressado", "estressado", "to nervoso", "to irritado",
                "dia dificil", "dia ruim", "to mal", "estou mal", "to triste", "estou triste",
                "chateado", "desanimado", "to pra baixo")) {
            return "Poxa, Rosielson. Quer me contar o que pegou hoje? Se preferir, eu toco o "
                    + "serviço aqui e você respira um pouco: edito um vídeo, vejo o GitHub ou "
                    + "ponho um lembrete pra depois.";
        }
        if (contem(f, "to feliz", "estou feliz", "to bem demais", "dia bom", "deu tudo certo",
                "to animado", "estou animado", "to empolgado")) {
            return "Aí sim, Rosielson! Dia bom é pra aproveitar. Quer aproveitar o embalo e "
                    + "deixar um vídeo pronto pra postar?";
        }
        if (contem(f, "como foi seu dia", "como foi o seu dia", "seu dia foi bom",
                "como foi ai")) {
            return "Meu dia foi tranquilo, Rosielson, fiquei aqui esperando você chamar. "
                    + "E o seu, como foi?";
        }
        if (contem(f, "boa noite", "vou dormir", "hora de dormir", "ate amanha")) {
            return "Boa noite, Rosielson. Descansa bem. Amanhã a gente continua de onde parou.";
        }
        if (contem(f, "bom dia")) {
            return "Bom dia, Rosielson! Tudo bem por aí? Dormiu bem? Que serviço a gente faz hoje?";
        }
        if (contem(f, "boa tarde")) {
            return "Boa tarde, Rosielson! Como tá o dia aí?";
        }
        if (contem(f, "to com fome", "estou com fome", "hora do almoco", "vou almocar",
                "vou jantar")) {
            return "Vai comer tranquilo, Rosielson. Eu fico por aqui; se quiser, ponho um "
                    + "timer pra você voltar sem pressa.";
        }
        String conta = contaSimples(f);
        if (conta != null) return conta;
        if (contem(f, "onde fica o video", "onde salvou", "onde ficou", "onde esta o video",
                "onde foi parar", "pasta do video")) {
            return "O vídeo pronto fica salvo na galeria, em Movies, MixVideo. "
                    + "O original nunca é mexido.";
        }
        if (contem(f, "tem video", "video escolhido", "ja escolhi", "qual video")) {
            return temVideo
                    ? "Tem vídeo escolhido sim, Rosielson. Pode pedir a edição."
                    : "Ainda não tem vídeo escolhido, Rosielson. Diz \"escolhe um vídeo\" ou toca em Escolher vídeo.";
        }
        if (contem(f, "ta editando", "esta editando", "terminou", "ficou pronto", "e o video",
                "como esta a edicao", "andamento")) {
            return editando
                    ? "Tô editando agora, Rosielson. Te aviso quando ficar pronto."
                    : "Não tô editando nada no momento, Rosielson. Pode pedir.";
        }
        if (f.equals("dia") || contem(f, "bom dia")) return "Bom dia, Rosielson. Tudo bem por aí? Pode falar.";
        if (contem(f, "boa tarde")) return "Boa tarde, Rosielson. Tudo bem por aí? Pode falar.";
        if (contem(f, "boa noite")) return "Boa noite, Rosielson. Tudo bem por aí? Pode falar.";
        if (ehSaudacao(f)) {
            return "Oi, Rosielson! Tudo bem por aí? Pode falar, tô ouvindo.";
        }
        if (contem(f, "tchau", "ate mais", "fui", "vou dormir", "vou descansar")) {
            return "Até mais, Rosielson. Quando quiser, é só chamar.";
        }
        if (contem(f, "seu nome e mix", "voce e o mix", "seu nome e jarvis", "voce e o jarvis")) {
            return "Isso mesmo, Rosielson. Sou o Mix, aqui no seu celular.";
        }
        return null;
    }

    /**
     * Ele está perguntando se o Mix está ouvindo? Cobertura ampla:
     * "você está me ouvindo", "tá me ouvindo", "está me ouvindo",
     * "você me ouve", "consegue me ouvir", "tá me escutando",
     * "você está aí", "tá aí" e variações.
     */
    static boolean perguntaSeEstaOuvindo(String f) {
        if (f.contains("ouvindo") || f.contains("escutando")
                || f.contains("me ouve") || f.contains("me ouvir")
                || f.contains("me escuta") || f.contains("me escutar")
                || f.contains("consegue ouvir") || f.contains("pode me ouvir")) {
            return true;
        }
        String comEspacos = " " + f + " ";
        return comEspacos.contains(" ta ai ") || comEspacos.contains(" esta ai ")
                || comEspacos.contains(" voce ai ") || comEspacos.contains(" estas ai ");
    }

    /**
     * Ele está perguntando as horas? Cobertura ampla: "que horas são",
     * "que hora é", "me fala as horas", "são que horas", "horas aí" e
     * "horas" solto. (Alarme/lembrete com hora são pegos antes, no
     * ComandoGeral, então aqui "horas" é pergunta mesmo.)
     */
    static boolean perguntaHoras(String f) {
        if (contem(f, "que horas", "horas sao", "que hora", "hora agora", "horario",
                "sao que horas", "me fala as horas", "me diz as horas", "fala as horas",
                "diz as horas", "horas ai", "horas agora", "que horas sao")) {
            return true;
        }
        if (f.equals("horas") || f.equals("hora")) return true;
        String[] tokens = f.split(" ");
        boolean temHoras = false;
        boolean temPergunta = false;
        for (String t : tokens) {
            if (t.equals("horas") || t.equals("hora")) temHoras = true;
            if (t.equals("que") || t.equals("qual") || t.equals("quais") || t.equals("sao")) {
                temPergunta = true;
            }
        }
        return temHoras && temPergunta;
    }

    /** Ele está perguntando o dia/data de hoje? */
    static boolean perguntaData(String f) {
        return contem(f, "que dia", "dia de hoje", "data de hoje", "dia e hoje",
                "que dia e hoje", "hoje e que dia", "data hoje");
    }

    /** Ele quer começar um serviço/trabalho ("bora fazer um serviço")? */
    static boolean querFazerServico(String f) {
        if (contem(f, "fazer um servico", "fazer servico", "fazer um trabalho",
                "bora trabalhar", "vamos trabalhar", "quero trabalhar",
                "bora fazer", "vamos fazer", "fazer alguma coisa", "fazer algo",
                "bora la", "vamos la", "maos a obra", "mãos a obra")) {
            return true;
        }
        String[] tokens = f.split(" ");
        for (String t : tokens) if (t.equals("bora")) return true;
        return false;
    }

    /** Saudação curta ("oi", "olá", "e aí", "opa", "salve", "fala aí")? */
    static boolean ehSaudacao(String f) {
        if (f.equals("oi") || f.equals("ola") || f.equals("e ai") || f.equals("fala ai")
                || f.equals("opa") || f.equals("eae") || f.equals("salve")
                || f.equals("oi jarvis") || f.equals("ola jarvis")) {
            return true;
        }
        return f.startsWith("oi ") || f.startsWith("ola ") || f.startsWith("e ai ")
                || f.startsWith("opa ") || f.startsWith("salve ");
    }

    /** Piada local curta (sem internet), variando com a frase. */
    static String piadaLocal(String f) {
        String[] piadas = {
                "Por que o computador foi ao médico? Porque estava com vírus, Rosielson.",
                "O que o zero falou pro oito? Que cinto maneiro, Rosielson.",
                "Por que o livro de matemática se suicidou? Porque tinha muitos problemas, Rosielson."
        };
        int i = Math.abs(f.hashCode()) % piadas.length;
        return piadas[i];
    }

    /**
     * Conta simples falada ("quanto é 12 mais 7", "15 vezes 3", "20
     * dividido por 4", "10 menos 6"). Devolve a resposta ou null.
     */
    public static String contaSimples(String falaNormalizada) {
        if (falaNormalizada == null) return null;
        String f = falaNormalizada;
        // Porcentagem: "15% de 200", "15 por cento de 200"
        java.util.regex.Matcher mp = java.util.regex.Pattern
                .compile("(\\d+(?:[.,]\\d+)?)\\s*(?:%|por cento)\\s+de\\s+(\\d+(?:[.,]\\d+)?)")
                .matcher(f);
        if (mp.find()) {
            try {
                double pct = Double.parseDouble(mp.group(1).replace(',', '.'));
                double base = Double.parseDouble(mp.group(2).replace(',', '.'));
                double resultado = pct * base / 100.0;
                String textoResultado = resultado == Math.floor(resultado)
                        ? String.valueOf((long) resultado)
                        : String.valueOf(resultado).replace('.', ',');
                String textoPct = pct == Math.floor(pct) ? String.valueOf((long) pct)
                        : String.valueOf(pct).replace('.', ',');
                String textoBase = base == Math.floor(base) ? String.valueOf((long) base)
                        : String.valueOf(base).replace('.', ',');
                return textoPct + " por cento de " + textoBase + " dá " + textoResultado + ", Rosielson.";
            } catch (NumberFormatException e) {
                return null;
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:[.,]\\d+)?)\\s+(mais|menos|vezes|dividido por|dividido|x|\\*)\\s+(\\d+(?:[.,]\\d+)?)")
                .matcher(f);
        if (!m.find()) return null;
        try {
            double a = Double.parseDouble(m.group(1).replace(',', '.'));
            double b = Double.parseDouble(m.group(3).replace(',', '.'));
            String op = m.group(2);
            double resultado;
            String simbolo;
            if (op.equals("mais")) { resultado = a + b; simbolo = "mais"; }
            else if (op.equals("menos")) { resultado = a - b; simbolo = "menos"; }
            else if (op.startsWith("dividido")) {
                if (b == 0) return "Dividir por zero não dá, Rosielson. Nem eu consigo essa.";
                resultado = a / b; simbolo = "dividido por";
            } else { resultado = a * b; simbolo = "vezes"; }
            String textoResultado = resultado == Math.floor(resultado)
                    ? String.valueOf((long) resultado)
                    : String.valueOf(resultado).replace('.', ',');
            String textoA = a == Math.floor(a) ? String.valueOf((long) a) : String.valueOf(a).replace('.', ',');
            String textoB = b == Math.floor(b) ? String.valueOf((long) b) : String.valueOf(b).replace('.', ',');
            return textoA + " " + simbolo + " " + textoB + " dá " + textoResultado + ", Rosielson.";
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Pedido fora do que o Mix sabe fazer hoje: em vez de "comando
     * não reconhecido", ele admite com naturalidade e oferece o
     * caminho de aprendizado (mandar pra Muse). Devolve o texto da
     * oferta, ou null se a fala não parece um pedido de capacidade nova
     * (conversa comum, pergunta simples, comando conhecido).
     */
    public static String ofertaAprendizado(String falaOriginal) {
        if (falaOriginal == null) return null;
        String f = ComandoVoz.normalizar(falaOriginal);
        if (f.isEmpty()) return null;
        // Comando conhecido ou conversa não é "fora do programado".
        if (Intencao.melhor(falaOriginal) != null) return null;
        boolean parecePedido = contem(f,
                "cria um", "cria uma", "criar um", "criar uma", "faz um", "faz uma",
                "fazer um", "fazer uma", "monta um", "monta uma", "desenha", "compoe",
                "escreve um", "escreve uma", "programa um", "desenvolve", "gera um",
                "gera uma", "traduz", "transcreve", "resume", "organiza", "planeja",
                "voce consegue", "voce sabe", "da pra voce", "consegue fazer");
        if (!parecePedido) return null;
        return "Isso eu ainda não consigo fazer, Rosielson. Mas você pode pedir pra Muse "
                + "ou pro Claude Code que eles fazem, e eu me atualizo aqui. "
                + "Quer que eu mande esse pedido pra Muse agora?";
    }

    /**
     * Resposta falada quando não entender: ecoa o que ouviu, pede para
     * repetir de outro jeito e sugere 2 exemplos. Nunca devolve só
     * "Não entendi".
     */
    public static String naoEntendiFalado(String ouviu) {
        String exemplos = "Por exemplo: \"tira as pausas\" ou \"o que você sabe fazer?\".";
        if (ouviu == null || ouviu.trim().isEmpty()) {
            return "Ouvi sua voz, mas não peguei as palavras. Pode repetir de outro jeito, Rosielson? "
                    + exemplos;
        }
        String texto = ouviu.trim().replace("\"", "'");
        if (texto.length() > 120) texto = texto.substring(0, 120).trim() + "...";
        return "Ouvi você dizer \"" + texto + "\", mas não peguei o pedido. "
                + "Pode repetir de outro jeito, Rosielson? " + exemplos;
    }

    private static boolean contem(String f, String... trechos) {
        for (String t : trechos) if (f.contains(t)) return true;
        return false;
    }

    /**
     * A fala parece uma tentativa de edição que o parser não pegou? Nesse caso
     * a resposta certa é orientar o comando, não conversar por cima.
     */
    public static boolean pareceTentativaDeEdicao(ComandoVoz.Resultado r) {
        return r != null && r.acao == ComandoVoz.Acao.DESCONHECIDO
                && r.descricao != null && r.descricao.startsWith("Entendi o corte");
    }

    // ---------- memória curta da conversa (só na sessão) ----------

    public static final class Troca {
        public final String papel; // "user" ou "model"
        public final String texto;

        public Troca(String papel, String texto) {
            this.papel = papel;
            this.texto = texto;
        }
    }

    /** Últimas trocas da conversa, para respostas com contexto ("e isso?"). */
    public static final class Historico {
        public static final int MAX_TROCAS = 12; // 6 idas e voltas

        private final List<Troca> trocas = new ArrayList<>();

        public void registrarUsuario(String texto) { adicionar(new Troca("user", texto)); }
        public void registrarMix(String texto) { adicionar(new Troca("model", texto)); }

        private void adicionar(Troca troca) {
            if (troca.texto == null || troca.texto.trim().isEmpty()) return;
            trocas.add(troca);
            while (trocas.size() > MAX_TROCAS) trocas.remove(0);
        }

        public List<Troca> trocas() { return new ArrayList<>(trocas); }
        public int tamanho() { return trocas.size(); }
        public void limpar() { trocas.clear(); }

        /** Contents do pedido de texto do Gemini, com o contexto curto. */
        public String montarContents(String perguntaAtual) {
            StringBuilder sb = new StringBuilder("[");
            boolean primeiro = true;
            for (Troca t : trocas) {
                if (!primeiro) sb.append(',');
                primeiro = false;
                sb.append("{\"role\":\"").append(t.papel)
                        .append("\",\"parts\":[{\"text\":\"").append(JsonMini.escapar(t.texto)).append("\"}]}");
            }
            if (!primeiro) sb.append(',');
            sb.append("{\"role\":\"user\",\"parts\":[{\"text\":\"")
                    .append(JsonMini.escapar(perguntaAtual)).append("\"}]}]");
            return sb.toString();
        }
    }
}
