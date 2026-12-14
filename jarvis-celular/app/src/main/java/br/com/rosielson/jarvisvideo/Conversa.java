package br.com.rosielson.jarvisvideo;

/**
 * Máquina de estados do modo conversa contínua (lógica pura, testável).
 *
 * Ciclo: OUVINDO -> (fala reconhecida) -> PENSANDO -> FALANDO ->
 * OUVINDO de novo, sem apertar botão. Edições pedem confirmação
 * (AGUARDANDO_CONFIRMACAO: ele responde "sim" ou "não" falando).
 * EXECUTANDO = edição rodando (o microfone CONTINUA aberto: ele pode
 * perguntar "e o vídeo?" no meio da edição).
 * PAUSADO = "não perturbe" (microfone desligado de verdade; volta no botão).
 *
 * CONVERSA EM TEMPO REAL (2.1.0, igual ao PC): o microfone fica aberto
 * também enquanto o Mix fala. Se ele falar por cima (barge-in), o
 * Mix para de falar na hora e processa a fala nova — o eco da própria
 * voz do Mix é filtrado por semelhança de texto (ehEcoDaPropriaFala),
 * para ele não se interromper sozinho.
 *
 * Palavra de ativação: com exigirNome ligado, comando só vale se ele
 * chamar "Mix" ou se estiver dentro da janela de conversa (45 s
 * depois que o Mix falou). Pedidos para parar de ouvir valem sempre,
 * mesmo sem o nome (privacidade).
 */
public class Conversa {

    public enum Estado {
        DESLIGADO, OUVINDO, PENSANDO, FALANDO, EXECUTANDO,
        AGUARDANDO_CONFIRMACAO, PAUSADO,
        // "Tô falando com outra pessoa": microfone aberto, mas ele fica
        // quieto e só escuta o comando de volta ("Mix, voltei").
        PAUSADO_CONVERSA
    }

    public enum TipoDecisao {
        IGNORAR, SO_CHAMOU, PEDIR_CONFIRMACAO, COMANDO,
        CONFIRMACAO_SIM, CONFIRMACAO_NAO, REPETIR_PERGUNTA, PAUSAR,
        // Fala ouvida, mas sem chamar "Mix" fora da janela: retorno visual
        // discreto na tela ("chame por Mix"), nunca silêncio absoluto.
        SEM_NOME,
        // Fala ouvida na conversa, mas o comando não foi entendido:
        // o Mix responde falando "Não entendi, pode repetir?".
        NAO_ENTENDI,
        // Pedido de edição enquanto uma edição já está rodando: o Mix
        // avisa falando que está editando e pede para aguardar.
        OCUPADO_EDITANDO,
        // "Tô falando com outra pessoa": entra na pausa de conversa
        // (quieto, só escutando o comando de volta).
        PAUSAR_CONVERSA,
        // "Mix, voltei": sai da pausa de conversa e retoma na hora.
        RETOMAR_CONVERSA,
        // Dúvida entre pausa e comando ("espera, corta..."): ele pergunta
        // "quer que eu fique quieto um pouco?" antes de decidir.
        PERGUNTAR_PAUSA
    }

    public static class Decisao {
        public TipoDecisao tipo = TipoDecisao.IGNORAR;
        public ComandoVoz.Resultado resultado; // comando (PEDIR_CONFIRMACAO/COMANDO/SIM)
        public String textoLimpo = "";         // fala sem a palavra de ativação
        public boolean chamouNome = false;
        /** Ele falou por cima da fala do Mix: parar a fala atual já. */
        public boolean interrompeuFala = false;
    }

    public static final long JANELA_CONVERSA_MS = 45_000;

    // Códigos de erro do SpeechRecognizer (valores da API do Android)
    public static final int ERRO_TEMPO_REDE = 1;
    public static final int ERRO_REDE = 2;
    public static final int ERRO_AUDIO = 3;
    public static final int ERRO_SERVIDOR = 4;
    public static final int ERRO_CLIENTE = 5;
    public static final int ERRO_TEMPO_FALA = 6;
    public static final int ERRO_SEM_CORRESPONDENCIA = 7;
    public static final int ERRO_OCUPADO = 8;
    public static final int ERRO_SEM_PERMISSAO = 9;

    private Estado estado = Estado.DESLIGADO;
    private boolean exigirNome = true;
    private long janelaAteMs = 0;
    private ComandoVoz.Resultado pendente = null;
    private int tentativasConfirmacao = 0;
    /** Perguntou "quer que eu fique quieto?" e espera o sim/não. */
    private boolean aguardandoConfirmacaoPausa = false;
    /** Fala ambígua guardada: se ele disser "não", ela vira comando normal. */
    private String falaAmbiguaPausa = "";

    public Estado estado() { return estado; }
    public boolean ativa() { return estado != Estado.DESLIGADO; }
    public boolean exigirNome() { return exigirNome; }
    public void definirExigirNome(boolean exigir) { this.exigirNome = exigir; }
    public boolean temPendente() { return pendente != null; }

    /**
     * O reconhecedor fica ligado nestes estados — inclusive FALANDO
     * (barge-in: ele pode interromper) e EXECUTANDO (ele pode perguntar
     * "e o vídeo?" no meio da edição). Só desliga em DESLIGADO/PAUSADO.
     */
    public boolean podeOuvirAgora() {
        return estado == Estado.OUVINDO || estado == Estado.AGUARDANDO_CONFIRMACAO
                || estado == Estado.FALANDO || estado == Estado.EXECUTANDO
                || estado == Estado.PAUSADO_CONVERSA;
    }

    /** Pausa de conversa: quieto, só escutando o comando de volta. */
    public void pausarConversa() {
        if (estado == Estado.DESLIGADO || estado == Estado.PAUSADO) return;
        estado = Estado.PAUSADO_CONVERSA;
        pendente = null;
        tentativasConfirmacao = 0;
        janelaAteMs = 0;
    }

    /** Volta da pausa de conversa ("Mix, voltei"). */
    public void retomarConversa(long agoraMs) {
        if (estado != Estado.PAUSADO_CONVERSA) return;
        estado = Estado.OUVINDO;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
    }

    public boolean pausadoConversa() { return estado == Estado.PAUSADO_CONVERSA; }

    /** Janela de conversa aberta (sem precisar chamar "Mix"). */
    public boolean janelaDeConversaAberta(long agoraMs) {
        return janelaAberta(agoraMs) || estado == Estado.FALANDO || estado == Estado.EXECUTANDO;
    }

    public boolean janelaAberta(long agoraMs) { return agoraMs <= janelaAteMs; }

    public void ligar(long agoraMs) {
        estado = Estado.OUVINDO;
        pendente = null;
        tentativasConfirmacao = 0;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS; // já pode falar sem chamar o nome
    }

    public void desligar() {
        estado = Estado.DESLIGADO;
        pendente = null;
        tentativasConfirmacao = 0;
        janelaAteMs = 0;
    }

    public void pausar() {
        if (estado == Estado.DESLIGADO) return;
        estado = Estado.PAUSADO;
        pendente = null;
        tentativasConfirmacao = 0;
        janelaAteMs = 0;
    }

    public void retomar(long agoraMs) {
        if (estado != Estado.PAUSADO) return;
        estado = Estado.OUVINDO;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
    }

    /**
     * O Mix começou a falar. O microfone CONTINUA aberto (barge-in);
     * durante uma edição o estado continua EXECUTANDO (a fala é só um
     * aviso por cima do trabalho).
     */
    public void iniciouFala() {
        if (estado == Estado.DESLIGADO || estado == Estado.PAUSADO
                || estado == Estado.PAUSADO_CONVERSA) return;
        if (estado == Estado.EXECUTANDO) return;
        estado = Estado.FALANDO;
    }

    /** O Mix terminou de falar: volta a ouvir e abre a janela de conversa. */
    public void terminouDeFalar(long agoraMs) {
        if (estado == Estado.DESLIGADO || estado == Estado.PAUSADO
                || estado == Estado.PAUSADO_CONVERSA) return;
        if (estado != Estado.FALANDO) return;
        estado = pendente != null ? Estado.AGUARDANDO_CONFIRMACAO : Estado.OUVINDO;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
    }

    /**
     * Ele interrompeu a fala do Mix (barge-in por parcial ao vivo):
     * a fala atual já foi parada por fora; aqui só reabre a escuta.
     */
    public void interrompeuFala(long agoraMs) {
        if (estado != Estado.FALANDO) return;
        estado = pendente != null ? Estado.AGUARDANDO_CONFIRMACAO : Estado.OUVINDO;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
    }

    public void iniciarExecucao() {
        if (estado == Estado.DESLIGADO || estado == Estado.PAUSADO) return;
        estado = Estado.EXECUTANDO;
        pendente = null;
        tentativasConfirmacao = 0;
    }

    /** A edição terminou: volta a ouvir normalmente (antes do "Pronto!"). */
    public void terminouExecucao(long agoraMs) {
        if (estado != Estado.EXECUTANDO) return;
        estado = Estado.OUVINDO;
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
    }

    /** Confirmação tocada na tela: consome o comando pendente. */
    public ComandoVoz.Resultado confirmarPorToque() {
        ComandoVoz.Resultado r = pendente;
        pendente = null;
        tentativasConfirmacao = 0;
        if (r != null && ativa() && estado != Estado.PAUSADO) estado = Estado.PENSANDO;
        return r;
    }

    public void cancelarPorToque() {
        pendente = null;
        tentativasConfirmacao = 0;
        if (estado == Estado.AGUARDANDO_CONFIRMACAO) estado = Estado.OUVINDO;
    }

    public void cancelarPendente() {
        pendente = null;
        tentativasConfirmacao = 0;
        if (estado == Estado.AGUARDANDO_CONFIRMACAO) estado = Estado.OUVINDO;
    }

    /**
     * Processa uma fala reconhecida e decide o que fazer.
     * Só deve ser chamado com o reconhecedor ligado (podeOuvirAgora);
     * nos outros estados devolve IGNORAR.
     */
    public Decisao processarFala(String falaBruta, long agoraMs) {
        return processarFala(falaBruta, agoraMs, "");
    }

    /**
     * Idem, sabendo o texto que o Mix está falando agora (para o filtro
     * de eco do barge-in: a própria voz do Mix não pode interrompê-lo).
     */
    public Decisao processarFala(String falaBruta, long agoraMs, String textoFaladoAtual) {
        Decisao d = new Decisao();
        if (!podeOuvirAgora() || falaBruta == null) return d;
        String f = ComandoVoz.normalizar(falaBruta);
        if (f.isEmpty()) return d;
        String[] tokens = f.split(" ");
        d.chamouNome = contemNome(tokens);

        // Pausa de conversa ("tô falando com outra pessoa"): ele fica
        // quieto e SÓ escuta o comando de volta. A conversa com a outra
        // pessoa é ignorada por completo (sem responder, sem executar).
        if (estado == Estado.PAUSADO_CONVERSA) {
            if (querRetomarConversa(f, tokens, d.chamouNome)
                    && !ehEcoDaPropriaFala(f, textoFaladoAtual)) {
                retomarConversa(agoraMs);
                d.tipo = TipoDecisao.RETOMAR_CONVERSA;
                d.textoLimpo = tirarNomeEFiller(tokens);
            }
            return d;
        }

        // Resposta à pergunta "quer que eu fique quieto um pouco?":
        // sim pausa; não devolve a fala guardada como comando normal.
        if (aguardandoConfirmacaoPausa) {
            aguardandoConfirmacaoPausa = false;
            if (ehConfirmacao(tokens)) {
                d.interrompeuFala = estado == Estado.FALANDO;
                pausarConversa();
                falaAmbiguaPausa = "";
                d.tipo = TipoDecisao.PAUSAR_CONVERSA;
                return d;
            }
            if (ehNegacao(tokens)) {
                String guardada = falaAmbiguaPausa;
                falaAmbiguaPausa = "";
                if (!guardada.isEmpty()) {
                    // Reprocessa a fala original sem cair na dúvida de novo:
                    // tira o "espera/segura" inicial e segue o fluxo normal.
                    String semEspera = guardada.replaceFirst(
                            "^(espera|segura|aguarda|perai|pera ai)\\b[ ,]*", "");
                    // A pergunta foi respondida: sai do estado de
                    // confirmação para o comando reprocessado fluir.
                    estado = Estado.OUVINDO;
                    return processarFala(semEspera, agoraMs, textoFaladoAtual);
                }
                d.tipo = TipoDecisao.IGNORAR;
                return d;
            }
            // Nem sim nem não: trata como fala nova (a pergunta expira).
            falaAmbiguaPausa = "";
        }

        // Parar de ouvir vale sempre, mesmo sem chamar o nome.
        if (querPararDeOuvir(f, tokens, d.chamouNome)) {
            pausar();
            d.tipo = TipoDecisao.PAUSAR;
            return d;
        }

        // Pedido de pausa de conversa por INTENÇÃO (não frase exata):
        // vale chamando o nome ou dentro da conversa em andamento.
        // Na dúvida entre pausa e comando ("espera, corta de 10 a 20
        // segundos"), pergunta antes em vez de pausar por engano.
        boolean janela = janelaDeConversaAberta(agoraMs);
        if (pausaAmbigua(f, tokens, d.chamouNome, janela)) {
            aguardandoConfirmacaoPausa = true;
            falaAmbiguaPausa = f;
            d.interrompeuFala = estado == Estado.FALANDO;
            // AGUARDANDO_CONFIRMACAO: o microfone continua aberto para
            // ele responder "sim" ou "não" à pergunta.
            if (estado != Estado.EXECUTANDO) estado = Estado.AGUARDANDO_CONFIRMACAO;
            d.tipo = TipoDecisao.PERGUNTAR_PAUSA;
            d.textoLimpo = tirarNomeEFiller(tokens);
            return d;
        }
        if (querPausarConversa(f, tokens, d.chamouNome, janela)) {
            d.interrompeuFala = estado == Estado.FALANDO;
            pausarConversa();
            d.tipo = TipoDecisao.PAUSAR_CONVERSA;
            d.textoLimpo = tirarNomeEFiller(tokens);
            return d;
        }

        // BARGE-IN: ele falou por cima da fala do Mix. Eco da própria
        // voz do Mix é ignorado (ele continua falando); fala de verdade
        // interrompe na hora e segue o fluxo normal. "Sim"/"não" durante a
        // pergunta de confirmação falada vale como confirmação.
        if (estado == Estado.FALANDO) {
            boolean respostaConfirmacao = pendente != null
                    && (ehConfirmacao(tokens) || ehNegacao(tokens));
            if (!respostaConfirmacao && ehEcoDaPropriaFala(f, textoFaladoAtual)) {
                return d; // IGNORAR: é o eco da voz do próprio Mix
            }
            d.interrompeuFala = true;
            estado = pendente != null ? Estado.AGUARDANDO_CONFIRMACAO : Estado.OUVINDO;
            janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
        }

        // Resposta de confirmação ("sim"/"não") de uma edição pendente.
        if (estado == Estado.AGUARDANDO_CONFIRMACAO) {
            if (agoraMs > janelaAteMs) {
                // Confirmação venceu: cancela e trata a fala como pedido novo.
                pendente = null;
                tentativasConfirmacao = 0;
                estado = Estado.OUVINDO;
            } else {
                if (ehNegacao(tokens)) {
                    pendente = null;
                    tentativasConfirmacao = 0;
                    estado = Estado.PENSANDO;
                    d.tipo = TipoDecisao.CONFIRMACAO_NAO;
                    return d;
                }
                if (ehConfirmacao(tokens)) {
                    d.resultado = pendente;
                    pendente = null;
                    tentativasConfirmacao = 0;
                    estado = Estado.PENSANDO;
                    d.tipo = TipoDecisao.CONFIRMACAO_SIM;
                    return d;
                }
                tentativasConfirmacao++;
                estado = Estado.PENSANDO;
                if (tentativasConfirmacao >= 2) {
                    pendente = null;
                    tentativasConfirmacao = 0;
                    d.tipo = TipoDecisao.CONFIRMACAO_NAO;
                } else {
                    d.tipo = TipoDecisao.REPETIR_PERGUNTA;
                }
                return d;
            }
        }

        // Portão da palavra de ativação: sem chamar "Mix" fora da janela,
        // não executa nada, mas devolve SEM_NOME para a tela mostrar a dica
        // "chame por Mix" — nunca silêncio absoluto. Enquanto o Mix
        // fala ou edita, a janela está aberta (conversa em andamento).
        if (exigirNome && !d.chamouNome && !janelaDeConversaAberta(agoraMs)) {
            d.textoLimpo = tirarNomeEFiller(tokens);
            d.tipo = TipoDecisao.SEM_NOME;
            return d;
        }

        // Conversa fluida: fala aceita renova a janela (não precisa
        // chamar "Mix" a cada frase enquanto a conversa está ligada).
        janelaAteMs = agoraMs + JANELA_CONVERSA_MS;
        d.textoLimpo = tirarNomeEFiller(tokens);
        if (d.textoLimpo.isEmpty()) {
            if (estado != Estado.EXECUTANDO) estado = Estado.PENSANDO;
            d.tipo = TipoDecisao.SO_CHAMOU;
            return d;
        }

        ComandoVoz.Resultado r = ComandoVoz.interpretar(d.textoLimpo);
        d.resultado = r;

        // Editando agora: pedido de edição novo espera a edição atual;
        // conversa e perguntas ("e o vídeo?") respondem normalmente.
        if (estado == Estado.EXECUTANDO) {
            d.tipo = r.acao == ComandoVoz.Acao.DESCONHECIDO
                    ? TipoDecisao.NAO_ENTENDI : TipoDecisao.OCUPADO_EDITANDO;
            return d;
        }

        estado = Estado.PENSANDO;
        if (r.acao == ComandoVoz.Acao.DESCONHECIDO) {
            // Ouviu a fala (chamou pelo nome ou está na janela da conversa),
            // mas não entendeu o comando: responde falando, nunca em silêncio.
            d.tipo = TipoDecisao.NAO_ENTENDI;
        } else if (ehAcaoRapida(r.acao)) {
            d.tipo = TipoDecisao.COMANDO;
        } else {
            pendente = r;
            tentativasConfirmacao = 0;
            d.tipo = TipoDecisao.PEDIR_CONFIRMACAO;
        }
        return d;
    }

    /**
     * A fala ouvida é só o eco da voz do próprio Mix (o microfone
     * captando o alto-falante)? Compara os tokens: se a maior parte do que
     * foi ouvido está no texto que o Mix está falando, é eco — ele não
     * pode se interromper sozinho. Fala curta e diferente não é eco.
     */
    public static boolean ehEcoDaPropriaFala(String falaNormalizada, String textoFaladoAtual) {
        if (falaNormalizada == null || falaNormalizada.isEmpty()) return true;
        if (textoFaladoAtual == null || textoFaladoAtual.trim().isEmpty()) return false;
        String falado = ComandoVoz.normalizar(textoFaladoAtual);
        if (falado.isEmpty()) return false;
        java.util.Set<String> tokensFalado = new java.util.HashSet<>(
                java.util.Arrays.asList(falado.split(" ")));
        String[] tokensFala = falaNormalizada.split(" ");
        int dentro = 0;
        for (String t : tokensFala) if (tokensFalado.contains(t)) dentro++;
        if (tokensFala.length == 1) {
            // Uma palavra só: eco apenas se for uma palavra longa do texto falado
            // (palavras curtas como "sim"/"oi" são ele falando).
            return tokensFalado.contains(tokensFala[0]) && tokensFala[0].length() > 4;
        }
        return dentro >= Math.ceil(tokensFala.length * 0.6);
    }

    private static boolean ehAcaoRapida(ComandoVoz.Acao a) {
        return a == ComandoVoz.Acao.ASSISTIR
                || a == ComandoVoz.Acao.COMPARTILHAR
                || a == ComandoVoz.Acao.ESCOLHER_VIDEO;
    }

    // ---------- palavra de ativação e respostas curtas ----------

    public static boolean contemNome(String[] tokens) {
        for (String t : tokens) if (ehNome(t)) return true;
        return false;
    }

    private static boolean ehNome(String t) {
        // "Mix" é o nome atual; "Jarvis" continua aceito como apelido
        // para não quebrar o costume dele. Inclui jeitos comuns de o
        // reconhecedor pt-BR escrever os nomes ("Javes" é o mais
        // comum no POCO dele).
        return t.equals("mix") || t.equals("mics") || t.equals("miks")
                || t.equals("jarvis") || t.equals("javis") || t.equals("jarves")
                || t.equals("jarviz") || t.equals("jarvisz") || t.equals("javes")
                || t.equals("jarvins") || t.equals("jarvin") || t.equals("jarv");
    }

    private static String tirarNomeEFiller(String[] tokens) {
        // Saudação sozinha ("oi", "oi Mix") é conversa, não filler:
        // mantém para o Dialogo responder a saudação.
        java.util.List<String> semNome = new java.util.ArrayList<>();
        for (String t : tokens) if (!ehNome(t)) semNome.add(t);
        boolean soSaudacao = !semNome.isEmpty();
        for (String t : semNome) {
            // "ei"/"então" são só chamada ("ei Mix" = pois não), não saudação.
            if (!t.equals("oi") && !t.equals("ola") && !t.equals("bom")
                    && !t.equals("opa") && !t.equals("eae") && !t.equals("salve")) {
                soSaudacao = false;
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        boolean comecou = false;
        for (String t : tokens) {
            if (ehNome(t)) continue;
            if (!soSaudacao && !comecou && (t.equals("ei") || t.equals("oi") || t.equals("ola")
                    || t.equals("entao") || t.equals("bom"))) continue;
            comecou = true;
            if (sb.length() > 0) sb.append(' ');
            sb.append(t);
        }
        return sb.toString().trim();
    }

    private static boolean temAlgum(String[] tokens, String... palavras) {
        for (String t : tokens) {
            for (String p : palavras) if (t.equals(p)) return true;
        }
        return false;
    }

    private static boolean temVerboComando(String[] tokens) {
        return temAlgum(tokens, "corta", "cortar", "tira", "tirar", "coloca", "colocar",
                "edita", "editar", "faz", "fazer", "melhora", "melhorar", "gera", "gerar",
                "compartilha", "compartilhar", "abre", "abrir", "busca", "buscar",
                "lembra", "lembrar", "assiste", "assistir", "escolhe", "escolher",
                "manda", "mandar", "liga", "ligar", "desliga", "desligar");
    }

    /**
     * Contexto claro de OUTRA PESSOA presente na conversa: "outra
     * pessoa", "alguém", "com ele/ela", "com o pessoal". É o sinal
     * que autoriza a pausa mesmo se a frase também falar com o Mix.
     */
    public static boolean temContextoOutraPessoa(String f, String[] tokens) {
        if (f == null || tokens == null) return false;
        return f.contains("outra pessoa") || f.contains("outro pessoa")
                || f.contains("com ele") || f.contains("com ela")
                || f.contains("com o pessoal") || f.contains("com a pessoa")
                || temAlgum(tokens, "alguem");
    }

    /**
     * A fala é dirigida AO JARVIS (pergunta ou conversa com ele)?
     * "Deixa eu te perguntar uma coisa", "tô te falando aqui", "me
     * fala uma coisa", "você tá me ouvindo?" — isso é conversa com o
     * Mix, nunca pausa. Correção do teste real 13/12 22:51: a
     * frase "Deixa eu te perguntar uma coisa, porque eu tô te falando
     * aqui" pausou por engano (o "aqui" contava como outra pessoa e
     * o "te" era ignorado).
     */
    public static boolean ehFalaDirigidaAoMix(String f, String[] tokens) {
        if (f == null || tokens == null) return false;
        // Pergunta para o Mix: "te perguntar", "tenho uma pergunta"...
        if (temAlgum(tokens, "perguntar", "pergunta")) return true;
        // Falando COM o Mix: "te falando", "te falar", "te contar".
        if (temAlgum(tokens, "te")
                && temAlgum(tokens, "falar", "falando", "contar", "dizer", "mostrar")) {
            return true;
        }
        // "com você"/"contigo" sem negação: conversa com o Mix.
        if ((f.contains("com voce") || f.contains("contigo"))
                && !temAlgum(tokens, "nao")) return true;
        // Pedindo para o Mix falar/responder: "me fala", "me diz"...
        if (f.contains("me fala") || f.contains("me diz") || f.contains("me conta")
                || f.contains("me responde") || f.contains("me explica")
                || f.contains("me ajuda") || f.contains("me mostra")
                || f.contains("me passa") || f.contains("me ouvindo")
                || f.contains("me ouve")) return true;
        // Pergunta direta: "você sabe...?", "você consegue...?", "você tá...?"
        if (temAlgum(tokens, "voce")
                && temAlgum(tokens, "sabe", "consegue", "ta", "esta", "quer")) return true;
        return false;
    }

    /**
     * Intenção de pausar a conversa, em qualquer formulação natural —
     * não exige frase exata. Padrões por palavras-chave e sinônimos,
     * tolerando ordem e palavras extras:
     * "tô falando com outra pessoa aqui", "espera que eu tô conversando
     * aqui", "não é com você não", "segura aí um minuto", "deixa eu
     * falar aqui rapidinho". Exige o nome ou a conversa em andamento,
     * para a conversa ambiente não pausar sozinha. Comando de edição
     * na mesma frase ("espera, corta...") NÃO pausa aqui — vira dúvida
     * (pausaAmbigua) e ele pergunta antes.
     *
     * 2.1.5: a pausa exige contexto de outra pessoa ou um "espera"
     * claro; fala dirigida ao Mix (pergunta, "te falando") nunca
     * pausa. Na dúvida, não pausa.
     */
    public static boolean querPausarConversa(String f, String[] tokens,
                                             boolean chamouNome, boolean janelaAberta) {
        if (f == null || tokens == null) return false;
        if (!chamouNome && !janelaAberta) return false;
        if (temVerboComando(tokens)) return false; // dúvida: pergunta antes
        boolean outraPessoa = temContextoOutraPessoa(f, tokens);
        // Falando COM o Mix (pergunta, "te falando aqui"): nunca pausa,
        // a menos que haja outra pessoa explícita na frase.
        if (ehFalaDirigidaAoMix(f, tokens) && !outraPessoa) return false;

        boolean falandoComAlguem = temAlgum(tokens, "falando", "conversando", "falar", "conversar")
                && (outraPessoa
                || (temAlgum(tokens, "aqui") && !temAlgum(tokens, "te", "voce", "contigo")));
        boolean naoEComVoce = temAlgum(tokens, "nao")
                && temAlgum(tokens, "voce", "contigo", "ti")
                && (f.contains("nao e com") || f.contains("nao to falando")
                || f.contains("nao estou falando") || f.contains("nao e pra voce")
                || f.contains("nao e contigo") || f.contains("nao falei com voce"));
        boolean deixaEuFalar = temAlgum(tokens, "deixa", "deixe")
                && temAlgum(tokens, "falar", "conversar", "fala")
                && temAlgum(tokens, "aqui", "rapidinho", "rapido", "pouco", "minuto")
                && !temAlgum(tokens, "te");
        boolean esperaCurta = temAlgum(tokens, "espera", "segura", "aguarda", "aguenta", "perai")
                && temAlgum(tokens, "ai", "pouco", "minuto", "minutinho", "rapidinho",
                "instante", "momento", "que", "eu");
        boolean soUmMinuto = (f.contains("um minuto") || f.contains("um minutinho")
                || f.contains("um instante") || f.contains("um momento"))
                && temAlgum(tokens, "so", "espera", "segura", "aguarda", "da", "deixa");
        boolean paraUmPouco = temAlgum(tokens, "para", "parar")
                && temAlgum(tokens, "pouco", "minuto", "ai");
        return falandoComAlguem || naoEComVoce || deixaEuFalar
                || esperaCurta || soUmMinuto || paraUmPouco;
    }

    /**
     * Dúvida entre pausa e comando: palavra de espera junto de um
     * comando ("espera, corta de 10 a 20 segundos") ou "espera" solto.
     * Nesses casos ele pergunta "quer que eu fique quieto um pouco?"
     * em vez de pausar (ou executar) por engano.
     */
    public static boolean pausaAmbigua(String f, String[] tokens,
                                       boolean chamouNome, boolean janelaAberta) {
        if (f == null || tokens == null) return false;
        if (!chamouNome && !janelaAberta) return false;
        boolean palavraEspera = temAlgum(tokens, "espera", "segura", "aguarda", "perai", "aguenta");
        if (!palavraEspera) return false;
        if (temVerboComando(tokens)) return true;
        // "espera" sozinho (sem complemento de pausa) também é dúvida.
        String limpo = tirarNomeEFiller(tokens);
        return limpo.equals("espera") || limpo.equals("segura") || limpo.equals("aguarda");
    }

    /**
     * Comando de volta da pausa de conversa, em formulações naturais:
     * "voltei", "pronto, pode falar", "continua", "fala aí", "tô de
     * volta", "cheguei". "Voltei"/"de volta"/"cheguei" valem sozinhos;
     * "continua"/"fala aí"/"pode falar" pedem o nome ou um "pronto",
     * para a conversa com a outra pessoa não retomar sozinha.
     */
    public static boolean querRetomarConversa(String f, String[] tokens, boolean chamouNome) {
        if (f == null || tokens == null) return false;
        if (temAlgum(tokens, "voltei", "cheguei")) return true;
        if (f.contains("to de volta") || f.contains("estou de volta")
                || f.contains("de volta")) return true;
        if (f.contains("volta a conversa") || f.contains("voltar a conversa")
                || f.contains("volta a falar") || f.contains("pode voltar")
                || f.contains("volta ai") || f.contains("retoma")
                || f.contains("retomar")) return true;
        boolean pronto = temAlgum(tokens, "pronto", "pronta");
        if ((pronto || chamouNome) && (f.contains("pode falar") || f.contains("pode continuar")
                || temAlgum(tokens, "continua", "continuar"))) return true;
        if (chamouNome && (temAlgum(tokens, "volta", "continua")
                || f.contains("fala ai"))) return true;
        return false;
    }

    private static boolean querPararDeOuvir(String f, String[] tokens, boolean chamouNome) {
        // Configuração por voz não é parar de ouvir: "desliga a bolinha"
        // e "liga o modo não perturbe" são ajustes (ConfiguracaoVoz),
        // não o desligamento do microfone.
        if (ConfiguracaoVoz.interpretar(f).tipo != ConfiguracaoVoz.Tipo.DESCONHECIDO) {
            return false;
        }
        if (f.contains("para de ouvir") || f.contains("parar de ouvir")
                || f.contains("para de escutar") || f.contains("parar de escutar")
                || f.contains("para de me ouvir") || f.contains("nao perturbe")
                || f.contains("desliga o microfone") || f.contains("desliga a escuta")
                || f.contains("desliga o modo conversa")) return true;
        if (chamouNome) {
            for (String t : tokens) if (t.equals("desliga")) return true;
        }
        return false;
    }

    private static boolean ehConfirmacao(String[] tokens) {
        for (String t : tokens) {
            if (t.equals("sim") || t.equals("pode") || t.equals("faz") || t.equals("fazer")
                    || t.equals("confirma") || t.equals("confirmo") || t.equals("confirmado")
                    || t.equals("isso") || t.equals("ok") || t.equals("beleza")
                    || t.equals("vai") || t.equals("manda") || t.equals("quero")
                    || t.equals("bora") || t.equals("executa") || t.equals("continua")) return true;
        }
        return false;
    }

    private static boolean ehNegacao(String[] tokens) {
        for (String t : tokens) {
            if (t.equals("nao") || t.equals("cancela") || t.equals("cancelar")
                    || t.equals("cancelado") || t.equals("para") || t.equals("espera")
                    || t.equals("deixa") || t.equals("nunca") || t.equals("nem")
                    || t.equals("esquece")) return true;
        }
        return false;
    }

    // ---------- erros do reconhecedor (reinício sem travar) ----------

    /** Espera antes de religar a escuta depois de um erro do reconhecedor. */
    public static long atrasoAposErro(int codigoErro, int errosSeguidos) {
        switch (codigoErro) {
            case ERRO_SEM_CORRESPONDENCIA:
            case ERRO_TEMPO_FALA:
                return 250; // silêncio ou fala não entendida: religa já
            case ERRO_OCUPADO:
                return 700;
            case ERRO_AUDIO:
            case ERRO_CLIENTE:
                return 500;
            case ERRO_REDE:
            case ERRO_TEMPO_REDE:
            case ERRO_SERVIDOR: {
                int nivel = Math.max(0, Math.min(errosSeguidos, 4));
                return Math.min(1000L << nivel, 15_000L); // 1s, 2s, 4s, 8s, 15s
            }
            default:
                return 1000;
        }
    }

    /** Erros em que vale destruir e recriar o reconhecedor. */
    public static boolean precisaRecriar(int codigoErro) {
        return codigoErro == ERRO_AUDIO || codigoErro == ERRO_CLIENTE;
    }

    /** Erro que não adianta repetir: falta permissão de microfone. */
    public static boolean erroFatal(int codigoErro) {
        return codigoErro == ERRO_SEM_PERMISSAO;
    }

    /** Nome amigável do erro do reconhecedor (tela e registro de diagnóstico). */
    public static String nomeErro(int codigoErro) {
        switch (codigoErro) {
            case ERRO_TEMPO_REDE: return "tempo de rede esgotado";
            case ERRO_REDE: return "sem rede";
            case ERRO_AUDIO: return "erro de áudio/microfone";
            case ERRO_SERVIDOR: return "erro no servidor de voz";
            case ERRO_CLIENTE: return "erro do reconhecedor";
            case ERRO_TEMPO_FALA: return "ninguém falou (silêncio)";
            case ERRO_SEM_CORRESPONDENCIA: return "fala não reconhecida";
            case ERRO_OCUPADO: return "reconhecedor ocupado";
            case ERRO_SEM_PERMISSAO: return "sem permissão de microfone";
            default: return "erro " + codigoErro;
        }
    }

    /** O que fazer depois de um erro do reconhecedor (nunca ficar mudo). */
    public enum AcaoErro {
        RELIGAR,                    // religa a escuta em silêncio (ninguém falou)
        FALAR_NAO_ENTENDI,          // ele falou, mas não deu para entender: avisa falando
        RECRIAR_E_RELIGAR,          // destrói e recria o reconhecedor, depois religa
        AVISAR_REDE_E_RELIGAR,      // problema de internet: avisa na tela e religa devagar
        PARAR_SEM_PERMISSAO         // falta permissão: para e pede a permissão
    }

    /**
     * Decide a reação a um erro do reconhecedor.
     * falouAlgo = houve sinal de voz nesta escuta (começo de fala, parcial ou volume).
     */
    public static AcaoErro decidirAposErro(int codigoErro, boolean falouAlgo, int errosSeguidos) {
        if (codigoErro == ERRO_SEM_PERMISSAO) return AcaoErro.PARAR_SEM_PERMISSAO;
        if (precisaRecriar(codigoErro)) return AcaoErro.RECRIAR_E_RELIGAR;
        if (codigoErro == ERRO_REDE || codigoErro == ERRO_TEMPO_REDE || codigoErro == ERRO_SERVIDOR) {
            return errosSeguidos >= 3 ? AcaoErro.AVISAR_REDE_E_RELIGAR : AcaoErro.RELIGAR;
        }
        if ((codigoErro == ERRO_SEM_CORRESPONDENCIA || codigoErro == ERRO_TEMPO_FALA) && falouAlgo) {
            return AcaoErro.FALAR_NAO_ENTENDI;
        }
        return AcaoErro.RELIGAR;
    }

    /** Rótulo do texto parcial ao vivo ("Ouvindo: ..."), curto para caber na tela. */
    public static String rotuloParcial(String parcial) {
        if (parcial == null) return "";
        String p = parcial.trim().replaceAll("\\s+", " ");
        if (p.isEmpty()) return "";
        if (p.length() > 90) p = "…" + p.substring(p.length() - 89);
        return "Ouvindo: \"" + p + "\"";
    }

    /** Rótulo curto do estado para a tela. */
    public String textoEstado() {
        switch (estado) {
            case OUVINDO: return "Ouvindo... pode falar";
            case AGUARDANDO_CONFIRMACAO: return "Ouvindo... diz sim ou não";
            case PENSANDO: return "Pensando...";
            case FALANDO: return "Falando... pode falar por cima";
            case EXECUTANDO: return "Editando o vídeo... pode falar comigo";
            case PAUSADO: return "Pausado (não perturbe)";
            default: return "Modo conversa desligado";
        }
    }
}
