package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Classificador de intenção por sinônimos e pontuação (lógica pura).
 *
 * Pedido do Rosielson: ele não quer decorar palavra-chave. "Vamos
 * editar um vídeo aí, rapidão", "bora mexer nesse vídeo", "dá uma
 * ajeitada nesse vídeo" têm que cair no fluxo de edição — mudou um A
 * e um B, o Mix entende mesmo assim. Cada intenção soma pontos de
 * palavras e frases coloquiais; pedidos compostos ("edita, tira as
 * pausas e já coloca a legenda") acendem várias intenções de uma vez.
 * Frase fora do mapa nunca vira "não sei esse comando": as intenções
 * mais prováveis viram uma pergunta ("Você quer que eu edite o vídeo
 * ou coloque a legenda?") e a escolha dele ensina a frase na sessão.
 */
public final class Intencao {

    private Intencao() {}

    public enum Tipo {
        EDITAR_VIDEO, TIRAR_PAUSAS, MELHORAR_AUDIO, LEGENDA, TUDO, PREVIA,
        CORTAR, ASSISTIR, COMPARTILHAR, ESCOLHER_VIDEO,
        HORAS, DIA, LEMBRETE, ABRIR_APP, BUSCAR, CLIMA, NOTICIAS,
        GITHUB, MUSE_ENVIAR, MUSE_CHAMAR, ATUALIZAR, LER_TELA, ACOMPANHAR_TELA,
        PARAR_OLHAR_TELA, LER_ARQUIVO,
        LANTERNA, TIMER, ALARME, VOLUME, CONVERSA
    }

    public static final class Palpite {
        public final Tipo tipo;
        public final int pontos;

        public Palpite(Tipo tipo, int pontos) {
            this.tipo = tipo;
            this.pontos = pontos;
        }
    }

    /** Pontuação mínima para uma intenção ser considerada de verdade. */
    public static final int LIMIAR = 3;

    private static void somar(Map<Tipo, Integer> pontos, Tipo tipo, int valor) {
        pontos.put(tipo, pontos.getOrDefault(tipo, 0) + valor);
    }

    private static boolean tem(String f, String... trechos) {
        for (String t : trechos) if (f.contains(t)) return true;
        return false;
    }

    private static boolean palavra(String[] tokens, String... palavras) {
        for (String t : tokens) {
            for (String p : palavras) if (t.equals(p)) return true;
        }
        return false;
    }

    /** Classifica a fala (já normalizada ou não) em intenções ordenadas. */
    public static List<Palpite> classificar(String falaOriginal) {
        Map<Tipo, Integer> pontos = new HashMap<>();
        if (falaOriginal == null) return new ArrayList<>();
        String f = ComandoVoz.normalizar(falaOriginal);
        if (f.isEmpty()) return new ArrayList<>();
        String[] tokens = f.split(" ");
        boolean video = tem(f, "video", "esse ai", "esse video", "nesse video");

        // --- edição de vídeo (o coração do pedido dele) ---
        if (palavra(tokens, "edita", "editar", "editando", "edicao", "ajeita", "ajeitar",
                "ajeitada", "mexe", "mexer", "mexida", "arruma", "arrumar", "arrumada",
                "prepara", "preparar", "monta", "montar", "montagem", "trabalha", "trabalhar")) {
            somar(pontos, Tipo.EDITAR_VIDEO, 4);
        }
        if (tem(f, "da um grau", "dar um grau", "deixa pronto", "deixar pronto",
                "pronto pra postar", "pronto para postar", "deixa o video pronto",
                "ajeita esse video", "mexe nesse video", "editar um video",
                "editar esse video", "bora editar", "vamos editar", "edita ai", "edita esse")) {
            somar(pontos, Tipo.EDITAR_VIDEO, 4);
        }
        if (video && palavra(tokens, "rapidao", "rapidinho", "rapido", "logo", "agora")) {
            somar(pontos, Tipo.EDITAR_VIDEO, 1);
        }
        if (palavra(tokens, "pausa", "pausas", "silencio", "silencios", "paradas", "parada")) {
            somar(pontos, Tipo.TIRAR_PAUSAS, 4);
        }
        if (tem(f, "tira as pausas", "tirar as pausas", "tira aqueles silencios",
                "tira os silencios", "sem pausas", "sem silencios", "corta os silencios")) {
            somar(pontos, Tipo.TIRAR_PAUSAS, 3);
        }
        if (palavra(tokens, "audio", "som", "voz", "chiado", "ruido", "volume")) {
            somar(pontos, Tipo.MELHORAR_AUDIO, 3);
        }
        if (tem(f, "melhora o audio", "melhorar o audio", "arruma o audio", "arruma o som",
                "voz mais alta", "voz mais clara", "tira o chiado", "tira o ruido",
                "audio mais alto", "som mais alto", "limpa o audio", "limpa a voz")) {
            somar(pontos, Tipo.MELHORAR_AUDIO, 3);
        }
        if (palavra(tokens, "legenda", "legendas", "letra", "letras", "texto")) {
            somar(pontos, Tipo.LEGENDA, 3);
        }
        if (tem(f, "coloca a legenda", "colocar legenda", "poe a legenda", "poe legenda",
                "legenda na tela", "texto na tela", "letras na tela", "escreve o que eu falo",
                "legenda karaoke", "legenda amarela")) {
            somar(pontos, Tipo.LEGENDA, 3);
        }
        if (palavra(tokens, "tudo", "completo", "completa", "inteiro")) {
            somar(pontos, Tipo.TUDO, 3);
        }
        if (tem(f, "faz tudo", "fazer tudo", "tudo de uma vez", "todas as etapas",
                "do comeco ao fim", "de uma vez so")) {
            somar(pontos, Tipo.TUDO, 3);
        }
        if (tem(f, "pronto pra postar", "pronto para postar", "prontinho pra postar",
                "deixa pronto", "deixar pronto", "pronto pra hoje")) {
            somar(pontos, Tipo.TUDO, 4);
        }
        if (palavra(tokens, "previa", "leve", "menor", "compacta")) {
            somar(pontos, Tipo.PREVIA, 5);
        }
        if (tem(f, "versao leve", "previa leve", "video leve", "pra mandar no whatsapp",
                "para mandar no whatsapp", "pra mandar", "para mandar")) {
            somar(pontos, Tipo.PREVIA, 2);
        }
        if (palavra(tokens, "corta", "cortar", "corte", "remove", "remover", "apaga", "apagar",
                "recorta", "recortar")) {
            somar(pontos, Tipo.CORTAR, 3);
        }
        if (palavra(tokens, "assiste", "assistir", "mostra", "mostrar", "play", "toca", "ver")) {
            somar(pontos, Tipo.ASSISTIR, 2);
        }
        if (tem(f, "assiste o resultado", "mostra o resultado", "ver o resultado",
                "toca o video", "quero ver", "deixa eu ver", "como ficou", "mostra como ficou",
                "ver como ficou")) {
            somar(pontos, Tipo.ASSISTIR, 3);
        }
        if (palavra(tokens, "compartilha", "compartilhar", "manda", "mandar", "envia", "enviar",
                "posta", "postar", "publica", "publicar")) {
            somar(pontos, Tipo.COMPARTILHAR, 3);
        }
        if (tem(f, "compartilha o video", "manda o video", "envia o video", "posta o video",
                "postar esse video", "manda pro whatsapp", "manda para o whatsapp",
                "pro whatsapp", "para o whatsapp", "no whatsapp", "pro instagram",
                "para o instagram", "no instagram")) {
            somar(pontos, Tipo.COMPARTILHAR, 3);
        }
        if (palavra(tokens, "escolhe", "escolher", "pega", "pegar", "abre", "abrir", "troca", "trocar")) {
            somar(pontos, Tipo.ESCOLHER_VIDEO, 2);
        }
        if (tem(f, "outro video", "escolhe um video", "escolher video", "pega um video",
                "abre outro", "troca o video", "trocar de video", "outro ai")) {
            somar(pontos, Tipo.ESCOLHER_VIDEO, 3);
        }

        // --- conversa e rotina ---
        if (tem(f, "que horas", "que hora", "horas sao", "sao que horas", "me fala as horas",
                "qual a hora", "hora agora")) {
            somar(pontos, Tipo.HORAS, 5);
        }
        if (tem(f, "que dia", "dia de hoje", "data de hoje", "dia e hoje", "hoje e que dia")) {
            somar(pontos, Tipo.DIA, 5);
        }
        if (palavra(tokens, "lembra", "lembrete", "lembretes", "avisa", "avisar", "anota", "anotar")) {
            somar(pontos, Tipo.LEMBRETE, 4);
        }
        if (palavra(tokens, "abre", "abrir", "entra", "entrar", "vai")) {
            somar(pontos, Tipo.ABRIR_APP, 2);
        }
        if (palavra(tokens, "abre", "abrir", "entra", "entrar", "vai")
                && tem(f, "instagram", "whatsapp", "capcut", "youtube", "camera", "galeria",
                "navegador", "chrome")) {
            somar(pontos, Tipo.ABRIR_APP, 4);
        }
        if (palavra(tokens, "busca", "buscar", "pesquisa", "pesquisar", "procura", "procurar",
                "preco", "quanto", "custa")) {
            somar(pontos, Tipo.BUSCAR, 3);
        }
        if (palavra(tokens, "clima", "tempo", "chuva", "chover", "sol", "temperatura", "previsao")) {
            somar(pontos, Tipo.CLIMA, 3);
        }
        if (palavra(tokens, "noticia", "noticias", "jornal", "manchete", "manchetes")) {
            somar(pontos, Tipo.NOTICIAS, 4);
        }
        if (tem(f, "o que mudou", "que mudou", "mudou no projeto", "mudou no github",
                "tem de novo no projeto", "ultimos commits", "commits")) {
            somar(pontos, Tipo.GITHUB, 5);
        }
        if (tem(f, "manda pra muse", "manda para a muse", "envia pra muse", "enviar para a muse",
                "fala pra muse", "pede pra muse", "pede para a muse")) {
            somar(pontos, Tipo.MUSE_ENVIAR, 6);
        }
        if (tem(f, "chama a muse", "chamar a muse", "abre a muse", "fala com a muse",
                "chama muse")) {
            somar(pontos, Tipo.MUSE_CHAMAR, 6);
        }
        if (tem(f, "se atualiza", "atualiza ai", "tem atualizacao", "versao nova",
                "atualizar o aplicativo", "atualiza o jarvis", "baixa a atualizacao")) {
            somar(pontos, Tipo.ATUALIZAR, 5);
        }
        if (tem(f, "le a tela", "ler a tela", "le o que ta na tela", "o que ta na tela",
                "o que esta na tela", "le essa tela", "leia a tela")) {
            somar(pontos, Tipo.LER_TELA, 5);
        }
        if (AcompanhamentoTela.interpretar(f) == AcompanhamentoTela.Comando.DESLIGAR) {
            somar(pontos, Tipo.PARAR_OLHAR_TELA, 7);
        } else if (AcompanhamentoTela.interpretar(f) != AcompanhamentoTela.Comando.NENHUM) {
            somar(pontos, Tipo.ACOMPANHAR_TELA, 7);
        }
        if (tem(f, "le esse arquivo", "ler arquivo", "le o arquivo", "le esse pdf",
                "ler o pdf", "le essa foto", "le a imagem")) {
            somar(pontos, Tipo.LER_ARQUIVO, 5);
        }
        if (palavra(tokens, "lanterna", "flash")) {
            somar(pontos, Tipo.LANTERNA, 5);
        }
        if (palavra(tokens, "timer", "cronometro", "temporizador")) {
            somar(pontos, Tipo.TIMER, 5);
        }
        if (palavra(tokens, "alarme", "despertador", "acorda")) {
            somar(pontos, Tipo.ALARME, 4);
        }
        if (tem(f, "volume mais", "volume menos", "aumenta o volume", "diminui o volume",
                "abaixa o volume", "som mais alto", "som mais baixo")) {
            somar(pontos, Tipo.VOLUME, 4);
        }

        List<Palpite> lista = new ArrayList<>();
        for (Map.Entry<Tipo, Integer> e : pontos.entrySet()) {
            if (e.getValue() > 0) lista.add(new Palpite(e.getKey(), e.getValue()));
        }
        lista.sort(Comparator.comparingInt((Palpite p) -> p.pontos).reversed());
        return lista;
    }

    /** Melhor intenção acima do limiar, ou null (conversa geral). */
    public static Palpite melhor(String falaOriginal) {
        List<Palpite> lista = classificar(falaOriginal);
        if (!lista.isEmpty() && lista.get(0).pontos >= LIMIAR) return lista.get(0);
        return null;
    }

    /** Intenções fortes da frase (pedido composto acende várias). */
    public static List<Palpite> fortes(String falaOriginal) {
        List<Palpite> saida = new ArrayList<>();
        for (Palpite p : classificar(falaOriginal)) {
            if (p.pontos >= LIMIAR) saida.add(p);
        }
        return saida;
    }

    /** Pedido composto de edição completa: editar + legenda (ou tudo). */
    public static boolean ehPedidoCompleto(List<Palpite> fortes) {
        boolean legenda = false;
        boolean edicao = false;
        boolean tudo = false;
        for (Palpite p : fortes) {
            if (p.tipo == Tipo.LEGENDA) legenda = true;
            if (p.tipo == Tipo.EDITAR_VIDEO || p.tipo == Tipo.TIRAR_PAUSAS
                    || p.tipo == Tipo.MELHORAR_AUDIO) edicao = true;
            if (p.tipo == Tipo.TUDO) tudo = true;
        }
        return tudo || (legenda && edicao);
    }

    /** Nome falado de cada intenção, para a pergunta de sugestão. */
    public static String nomeFalado(Tipo tipo) {
        switch (tipo) {
            case EDITAR_VIDEO: return "edite o vídeo";
            case TIRAR_PAUSAS: return "tire as pausas";
            case MELHORAR_AUDIO: return "melhore o áudio";
            case LEGENDA: return "coloque a legenda";
            case TUDO: return "faça tudo de uma vez";
            case PREVIA: return "gere a prévia leve";
            case CORTAR: return "corte um trecho";
            case ASSISTIR: return "mostre o resultado";
            case COMPARTILHAR: return "compartilhe o vídeo";
            case ESCOLHER_VIDEO: return "escolha outro vídeo";
            case HORAS: return "diga as horas";
            case DIA: return "diga o dia de hoje";
            case LEMBRETE: return "crie um lembrete";
            case ABRIR_APP: return "abra um aplicativo";
            case BUSCAR: return "busque na internet";
            case CLIMA: return "veja o clima";
            case NOTICIAS: return "veja as notícias";
            case GITHUB: return "veja o que mudou no GitHub";
            case MUSE_ENVIAR: return "mande um pedido pra Muse";
            case MUSE_CHAMAR: return "chame a Muse";
            case ATUALIZAR: return "verifique a atualização";
            case LER_TELA: return "leia a tela";
            case ACOMPANHAR_TELA: return "acompanhe a tela em tempo real";
            case PARAR_OLHAR_TELA: return "pare de olhar a tela";
            case LER_ARQUIVO: return "leia um arquivo";
            case LANTERNA: return "mexa na lanterna";
            case TIMER: return "ponha um timer";
            case ALARME: return "ponha um alarme";
            case VOLUME: return "mexa no volume";
            default: return "converse";
        }
    }

    /**
     * Pergunta de sugestão quando a frase não caiu em nenhuma intenção
     * forte, mas há palpites: "Você quer que eu edite o vídeo ou
     * coloque a legenda?" Devolve null se não há palpite nenhum.
     */
    public static String perguntaSugestao(String falaOriginal) {
        List<Palpite> lista = classificar(falaOriginal);
        List<Palpite> uteis = new ArrayList<>();
        for (Palpite p : lista) {
            if (p.pontos >= 2 && p.tipo != Tipo.CONVERSA) uteis.add(p);
            if (uteis.size() >= 3) break;
        }
        if (uteis.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("Você quer que eu ");
        for (int i = 0; i < uteis.size(); i++) {
            if (i > 0) sb.append(i == uteis.size() - 1 ? " ou " : ", ");
            sb.append(nomeFalado(uteis.get(i).tipo));
        }
        sb.append("?");
        return sb.toString();
    }

    /** Palpites úteis (para guardar e casar com a resposta dele). */
    public static List<Palpite> sugestoes(String falaOriginal) {
        List<Palpite> uteis = new ArrayList<>();
        for (Palpite p : classificar(falaOriginal)) {
            if (p.pontos >= 2 && p.tipo != Tipo.CONVERSA) uteis.add(p);
            if (uteis.size() >= 3) break;
        }
        return uteis;
    }

    /**
     * Casa a resposta dele com uma das sugestões oferecidas: pelo nome
     * da intenção, por "o primeiro/o segundo", ou por "sim" (a primeira).
     * Devolve a intenção escolhida ou null.
     */
    public static Tipo escolhaDaResposta(String resposta, List<Palpite> oferecidas) {
        if (resposta == null || oferecidas == null || oferecidas.isEmpty()) return null;
        String f = ComandoVoz.normalizar(resposta);
        String[] tokens = f.split(" ");
        if (f.contains("primeiro") || f.contains("primeira")) return oferecidas.get(0).tipo;
        if ((f.contains("segundo") || f.contains("segunda")) && oferecidas.size() > 1) {
            return oferecidas.get(1).tipo;
        }
        if ((f.contains("terceiro") || f.contains("terceira")) && oferecidas.size() > 2) {
            return oferecidas.get(2).tipo;
        }
        // Resposta que nomeia a intenção ("edita o vídeo", "a legenda"):
        Palpite melhor = melhor(resposta);
        if (melhor != null) {
            for (Palpite p : oferecidas) {
                if (p.tipo == melhor.tipo) return p.tipo;
            }
        }
        if (palavra(tokens, "sim", "pode", "isso", "esse", "essa", "vai", "bora")) {
            return oferecidas.get(0).tipo;
        }
        return null;
    }

    /**
     * Correção dele no meio da conversa: "não, eu quis dizer X" devolve
     * X para reprocessar; "o outro vídeo" devolve a intenção de trocar.
     * Devolve null se não é correção.
     */
    public static String correcaoDe(String falaOriginal) {
        if (falaOriginal == null) return null;
        String f = ComandoVoz.normalizar(falaOriginal);
        String[] marcadores = {"quis dizer", "queria dizer", "eu falei", "na verdade"};
        for (String m : marcadores) {
            int idx = f.indexOf(m);
            if (idx >= 0) {
                String resto = f.substring(idx + m.length()).trim();
                if (resto.contains("outro video")) return "escolhe outro video";
                if (!resto.isEmpty()) return resto;
            }
        }
        if (f.contains("o outro video") || f.contains("outro video ai")
                || f.contains("o outro ai")) {
            return "escolhe outro video";
        }
        return null;
    }

    /**
     * Aprendizado dentro da sessão: frase que ele confirmou vira mapa
     * direto (a mesma formulação não cai em "não entendi" de novo).
     */
    public static final class AprendizadoSessao {
        private final Map<String, Tipo> mapa = new HashMap<>();

        public void registrar(String falaOriginal, Tipo tipo) {
            if (falaOriginal == null || tipo == null) return;
            mapa.put(ComandoVoz.normalizar(falaOriginal), tipo);
        }

        public Tipo consultar(String falaOriginal) {
            if (falaOriginal == null) return null;
            return mapa.get(ComandoVoz.normalizar(falaOriginal));
        }

        public int tamanho() { return mapa.size(); }
    }
}
