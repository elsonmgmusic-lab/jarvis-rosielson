package br.com.rosielson.jarvisvideo;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Configurações por voz (2.1.4): tudo que dá para configurar tocando na
 * tela também funciona falando — bolinha flutuante, volume da voz do
 * Mix, troca de voz e modo não perturbe. O parser entende a
 * intenção com variações coloquiais, não a frase decorada.
 *
 * No caminho Live quem chama é o modelo (função ajustar_configuracao);
 * este parser é o caminho reserva, sem Live.
 */
public final class ConfiguracaoVoz {

    private ConfiguracaoVoz() {}

    public enum Tipo { DESCONHECIDO, BOLINHA, VOLUME, VOZ, NAO_PERTURBE, PERSONAGEM }

    public static final class Resultado {
        public Tipo tipo = Tipo.DESCONHECIDO;
        /** ligar/desligar (bolinha, não perturbe) · aumentar/diminuir/alto/normal/baixo (volume) · nome da voz. */
        public String valor = "";
        public String descricao = "";
    }

    /** Vozes reconhecidas pelo nome falado (as mesmas do seletor). */
    private static final String[] NOMES_VOZES = {
            "charon", "puck", "kore", "fenrir", "aoede", "leda", "orus", "zephyr"};

    public static Resultado interpretar(String texto) {
        Resultado r = new Resultado();
        if (texto == null) return r;
        String f = normalizar(texto);
        if (f.isEmpty()) return r;

        // ----- personagem flutuante (2.1.8) -----
        // Antes da bolinha: "volta pra bolinha" é troca de visual, não ligar a bolinha.
        if (tem(f, "volta pra bolinha", "volta para a bolinha", "volta pra esfera",
                "usa a bolinha", "usa a esfera", "quero a bolinha", "quero a esfera",
                "troca pra bolinha", "troca para a bolinha", "muda pra bolinha")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "bolinha";
            r.descricao = "voltar para a bolinha flutuante";
            return r;
        }
        if (tem(f, "usa o personagem", "quero o personagem", "volta pro personagem",
                "volta para o personagem", "troca pro personagem", "mostra o personagem",
                "personagem flutuante", "seu personagem", "teu personagem")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "personagem";
            r.descricao = "usar o personagem flutuante";
            return r;
        }
        boolean falaTamanhoPersonagem = tem(f, "personagem", "flutuante", "bolinha")
                || tem(f, "fica menor", "fica maior", "fique menor", "fique maior");
        if (falaTamanhoPersonagem && tem(f, "menor", "diminui", "diminuir", "encolhe")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "menor";
            r.descricao = "diminuir o personagem flutuante";
            return r;
        }
        if (falaTamanhoPersonagem && tem(f, "maior", "aumenta", "aumentar", "cresce")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "maior";
            r.descricao = "aumentar o personagem flutuante";
            return r;
        }
        // sons discretos de efeito (estalo/pulo)
        if (tem(f, "sem sons de efeito", "sem som de efeito", "tira os sons de efeito",
                "desliga os sons de efeito", "sem efeitos sonoros", "sem o estalo")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "sons_off";
            r.descricao = "desligar os sons de efeito";
            return r;
        }
        if (tem(f, "liga os sons de efeito", "com sons de efeito", "volta os sons de efeito",
                "sons de efeito de volta")) {
            r.tipo = Tipo.PERSONAGEM;
            r.valor = "sons_on";
            r.descricao = "ligar os sons de efeito";
            return r;
        }

        // ----- bolinha flutuante -----
        boolean falaBolinha = tem(f, "bolinha", "flutuante", "modo flutuante",
                "por cima dos aplicativos", "por cima dos apps", "fora do aplicativo",
                "fora do app", "esfera flutuante");
        if (falaBolinha) {
            if (tem(f, "desliga", "desligar", "tira", "tirar", "remove", "remover",
                    "esconde", "esconder", "some", "sumir", "fecha", "fechar")) {
                r.tipo = Tipo.BOLINHA;
                r.valor = "desligar";
                r.descricao = "desligar a bolinha flutuante";
                return r;
            }
            if (tem(f, "liga", "ligar", "ativa", "ativar", "coloca", "colocar",
                    "mostra", "mostrar", "acende", "acender", "quero",
                    "entra", "entrar", "vai pro", "vai para", "vai pra",
                    "entra no", "entrar no")) {
                r.tipo = Tipo.BOLINHA;
                r.valor = "ligar";
                r.descricao = "ligar a bolinha flutuante";
                return r;
            }
        }

        // ----- modo não perturbe -----
        if (tem(f, "nao perturbe", "nao perturbar", "modo silencio", "fica quieto um pouco")) {
            r.tipo = Tipo.NAO_PERTURBE;
            if (tem(f, "desliga", "desligar", "tira", "tirar", "sai", "sair", "cancela", "cancelar")) {
                r.valor = "desligar";
                r.descricao = "desligar o modo não perturbe";
            } else {
                r.valor = "ligar";
                r.descricao = "ligar o modo não perturbe";
            }
            return r;
        }

        // ----- troca de voz -----
        String vozPedida = vozNoTexto(f);
        boolean pedeTrocaVoz = tem(f, "troca", "trocar", "muda", "mudar", "coloca", "colocar",
                "usa", "usar", "quero a voz", "voz do", "voz da", "voz pra", "voz para");
        if (vozPedida != null && (pedeTrocaVoz || tem(f, "voz"))) {
            r.tipo = Tipo.VOZ;
            r.valor = vozPedida;
            r.descricao = "trocar a voz para " + vozPedida;
            return r;
        }
        if (tem(f, "voz grave", "voz do filme", "voz do jarvis do filme", "voz mais grave")) {
            r.tipo = Tipo.VOZ;
            r.valor = "Charon";
            r.descricao = "trocar a voz para Charon (a grave, do PC)";
            return r;
        }

        // ----- volume da voz do Mix -----
        boolean falaVolumeMix = tem(f, "sua voz", "tua voz", "fala mais alto", "fala mais baixo",
                "falar mais alto", "falar mais baixo", "volume da sua voz", "volume da voz",
                "voz mais alta", "voz mais baixa", "ta baixo", "tá baixo", "ta muito baixo",
                "muito baixo", "nao to ouvindo direito", "não tô ouvindo direito");
        if (falaVolumeMix) {
            r.tipo = Tipo.VOLUME;
            if (tem(f, "mais baixo", "abaixa", "diminui", "diminuir", "baixo")) {
                // "baixo" sozinho pode ser o nível; "mais baixo" é diminuir um passo.
                r.valor = tem(f, "mais baixo", "abaixa", "diminui", "diminuir") ? "diminuir" : "baixo";
            } else if (tem(f, "normal", "medio", "médio")) {
                r.valor = "normal";
            } else if (tem(f, "no alto", "volume alto", "bem alto")) {
                r.valor = "alto";
            } else {
                r.valor = "aumentar";
            }
            r.descricao = "ajustar o volume da voz do Mix (" + r.valor + ")";
            return r;
        }
        if (tem(f, "volume alto", "volume normal", "volume baixo", "volume medio", "volume médio")
                && tem(f, "voz", "jarvis", "sua", "tua")) {
            r.tipo = Tipo.VOLUME;
            r.valor = tem(f, "alto") ? "alto" : tem(f, "baixo") ? "baixo" : "normal";
            r.descricao = "volume da voz do Mix em " + r.valor;
            return r;
        }

        return r;
    }

    // ---------- ação da bolinha: ativar sai do app na hora (2.1.5) ----------

    public enum AcaoBolha { ATIVAR_E_SAIR, JA_ATIVA_SAIR, PEDIR_PERMISSAO, DESATIVAR }

    /**
     * Decisão pura do comando de bolinha: ligar com permissão ativa a
     * bolinha E sai do aplicativo na hora (só a bolinha fica visível);
     * já visível na tela, confirma "já estou no modo flutuante" e sai
     * do mesmo jeito; sem permissão, pede o "sim" por voz para abrir
     * a tela de permissão do sistema; desligar esconde a bolinha e
     * fica no app. O terceiro parâmetro é a JANELA visível de verdade
     * (EstadoBolha.janelaVisivel), não o serviço rodando: serviço vivo
     * sem janela é o erro da 2.1.6 ("ativei" sem bolinha na tela).
     */
    public static AcaoBolha acaoBolha(boolean ligar, boolean permissaoConcedida,
                                      boolean bolinhaVisivel) {
        if (!ligar) return AcaoBolha.DESATIVAR;
        if (!permissaoConcedida) return AcaoBolha.PEDIR_PERMISSAO;
        return bolinhaVisivel ? AcaoBolha.JA_ATIVA_SAIR : AcaoBolha.ATIVAR_E_SAIR;
    }

    /** Fala de espera enquanto a bolinha é colocada na tela (antes da confirmação). */
    public static String ativandoBolha() {
        return "Um instante, Rosielson, estou pulando para o modo flutuante.";
    }

    /**
     * A bolinha não apareceu: ele NÃO confirma o modo flutuante nem
     * sai do aplicativo — diz a verdade e aponta o próximo passo.
     */
    public static String falhaBolhaNaoApareceu() {
        return "Rosielson, o personagem flutuante não apareceu na tela, então não vou fingir que "
                + "ativei o modo flutuante. Fica aqui no aplicativo comigo e tenta de "
                + "novo falando \"ativa o modo flutuante\". Se continuar assim, me manda "
                + "o registro de erros que eu vejo o motivo exato.";
    }

    /** Confirmação falada do modo flutuante (já com a bolinha na tela). */
    public static String confirmacaoBolha(AcaoBolha acao) {
        switch (acao) {
            case ATIVAR_E_SAIR:
                return "Pronto, pulei para o modo flutuante, Rosielson. Pode abrir o que quiser "
                        + "que eu continuo ouvindo — o microfone fica aberto enquanto eu "
                        + "estiver visível na tela.";
            case JA_ATIVA_SAIR:
                return "Já estou no modo flutuante, Rosielson.";
            case PEDIR_PERMISSAO:
                return "Para eu aparecer sobre os outros aplicativos, o Android pede "
                        + "uma permissão. Posso abrir a tela da permissão? Diz sim que eu abro "
                        + "direto nela.";
            case DESATIVAR:
            default:
                return "Modo flutuante desligado, Rosielson. O microfone fecha quando você sair do aplicativo.";
        }
    }

    /** Confirmações do personagem flutuante (2.1.8). */
    public static String confirmacaoPersonagem(String valor, boolean personagemDisponivel) {
        switch (valor) {
            case "bolinha":
                return "Pronto, Rosielson: voltei para a bolinha. "
                        + "É só falar \"usa o personagem\" para eu voltar a ser o personagem.";
            case "personagem":
                return personagemDisponivel
                        ? "Pronto: agora quem fica flutuando sou eu, o personagem. "
                                + "Pode me arrastar para onde quiser."
                        : "Rosielson, a imagem do personagem não veio nesta versão do "
                                + "aplicativo, então continuo como a bolinha por enquanto.";
            case "menor":
                return "Fiquei menor, Rosielson.";
            case "maior":
                return "Fiquei maior, Rosielson.";
            case "sons_off":
                return "Sons de efeito desligados, Rosielson. Pulo em silêncio agora.";
            case "sons_on":
                return "Sons de efeito ligados de novo, Rosielson.";
            default:
                return "Feito, Rosielson.";
        }
    }

    /** Nome da voz citada no texto (grafia oficial), ou null. */
    static String vozNoTexto(String f) {
        for (String nome : NOMES_VOZES) {
            if (f.contains(nome)) {
                return nome.substring(0, 1).toUpperCase(Locale.ROOT) + nome.substring(1);
            }
        }
        if (f.contains("xaron") || f.contains("charom") || f.contains("caron")) return "Charon";
        if (f.contains("paque") || f.contains("puk")) return "Puck";
        return null;
    }

    static String normalizar(String texto) {
        String limpo = Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return limpo;
    }

    private static boolean tem(String f, String... trechos) {
        for (String t : trechos) {
            if (f.contains(normalizar(t))) return true;
        }
        return false;
    }

    /** Próximo nível de volume ao aumentar/diminuir um passo. */
    public static SaidaVoz.Volume passoVolume(SaidaVoz.Volume atual, boolean aumentar) {
        int i = atual.ordinal() + (aumentar ? 1 : -1);
        i = Math.max(0, Math.min(SaidaVoz.Volume.values().length - 1, i));
        return SaidaVoz.Volume.values()[i];
    }
}
