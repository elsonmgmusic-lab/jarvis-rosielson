package br.com.rosielson.jarvisvideo;

import java.util.Locale;

/**
 * Diagnóstico honesto das ligações com o Google.
 *
 * Regra central: o aplicativo só pode dizer "sem internet" quando o Android
 * não encontra rede alguma E a tentativa real de alcançar o Google falha
 * por falta de rota. Qualquer resposta HTTP do Google prova que DNS, rede
 * e TLS funcionaram; nesse caso o motivo é chave, cota, pedido, modelo ou
 * servidor — nunca "sem internet".
 *
 * Lógica pura (sem android.*) para ser testável na JVM.
 */
public final class DiagnosticoConexao {

    private DiagnosticoConexao() {}

    /** Etapa em que a ligação estava quando falhou (para tela, fala e registro). */
    public enum Etapa { REDE, CHAVE, VOZ, LIVE, CONVERSA, CONSULTA }

    /** O que o Android sabe da rede antes de qualquer tentativa real. */
    public enum StatusRede {
        /** Nenhuma rede encontrada (Wi-Fi e dados móveis fora do ar). */
        SEM_REDE_CONFIRMADO,
        /** Há rede, mas nenhuma com capacidade de internet declarada. */
        REDE_PRESENTE_SEM_INTERNET,
        /** Há rede com internet declarada, ainda sem confirmação do Android. */
        REDE_NAO_VALIDADA,
        /** O Android confirmou acesso à internet nesta rede. */
        REDE_VALIDADA,
        /** Não deu para ler o estado da rede (ex.: permissão/erro de leitura). */
        INDETERMINADO
    }

    public enum Tipo {
        OK,
        SEM_REDE_CONFIRMADO,
        REDE_NAO_CONFIRMADA,
        DNS,
        CONEXAO,
        TEMPO_ESGOTADO,
        TLS,
        CHAVE_RECUSADA,
        COTA,
        MODELO_INDISPONIVEL,
        PEDIDO_INVALIDO,
        SERVIDOR,
        RESPOSTA_INVALIDA,
        /** Falha interna ao enviar (thread errada etc.): nunca é "queda de rede". */
        ENVIO_LOCAL,
        DESCONHECIDO
    }

    /** O que fazer depois de uma falha: repetir, trocar de chave ou desistir. */
    public enum Acao { REPETIR_MESMA_CHAVE, TROCAR_CHAVE, DESISTIR }

    public static final class Resultado {
        public final Etapa etapa;
        public final Tipo tipo;
        public final int http;
        public final String codigoTecnico;
        public final String mensagemUsuario;
        public final String detalheTecnico;
        /** True quando algo respondeu (HTTP, TLS ou servidor), provando rede viva. */
        public final boolean redeRespondeu;
        public final boolean sucesso;

        Resultado(Etapa etapa, Tipo tipo, int http, String codigoTecnico,
                  String mensagemUsuario, String detalheTecnico,
                  boolean redeRespondeu, boolean sucesso) {
            this.etapa = etapa;
            this.tipo = tipo;
            this.http = http;
            this.codigoTecnico = codigoTecnico == null ? "" : codigoTecnico;
            this.mensagemUsuario = mensagemUsuario == null ? "" : mensagemUsuario;
            this.detalheTecnico = detalheTecnico == null ? "" : detalheTecnico;
            this.redeRespondeu = redeRespondeu;
            this.sucesso = sucesso;
        }

        /** Só o tipo SEM_REDE_CONFIRMADO autoriza afirmar falta de internet. */
        public boolean podeAfirmarSemInternet() {
            return tipo == Tipo.SEM_REDE_CONFIRMADO;
        }

        /** True quando a escada de modelos Live esgotou e o app deve cair para texto + voz. */
        public boolean liveEsgotada() {
            return "LIVE_ESGOTADA".equals(codigoTecnico);
        }

        /** Falha ligada à conta/chave: outra chave pode resolver. */
        public boolean deveTrocarChave() {
            return tipo == Tipo.CHAVE_RECUSADA || tipo == Tipo.COTA
                    || tipo == Tipo.MODELO_INDISPONIVEL;
        }

        /** Falha passageira de rede/servidor: vale tentar de novo. */
        public boolean transitorio() {
            switch (tipo) {
                case SEM_REDE_CONFIRMADO:
                case REDE_NAO_CONFIRMADA:
                case DNS:
                case CONEXAO:
                case TEMPO_ESGOTADO:
                case TLS:
                case SERVIDOR:
                case RESPOSTA_INVALIDA:
                case DESCONHECIDO:
                    return true;
                default:
                    return false;
            }
        }

        /** Linha técnica para o registro de diagnóstico (sem a chave). */
        public String resumoTecnico() {
            StringBuilder sb = new StringBuilder();
            sb.append("etapa=").append(nomeEtapa(etapa));
            sb.append(" tipo=").append(tipo.name());
            if (http > 0) sb.append(" http=").append(http);
            if (!codigoTecnico.isEmpty()) sb.append(" codigo=").append(codigoTecnico);
            sb.append(" redeRespondeu=").append(redeRespondeu ? "sim" : "nao");
            if (!detalheTecnico.isEmpty()) sb.append(" detalhe=").append(detalheTecnico);
            return sb.toString();
        }
    }

    // ---------- estado da rede segundo o Android ----------

    public static StatusRede classificarSnapshot(boolean leituraFalhou, boolean existeRede,
                                                 boolean algumaInternet, boolean algumaValidada) {
        if (leituraFalhou) return StatusRede.INDETERMINADO;
        if (!existeRede) return StatusRede.SEM_REDE_CONFIRMADO;
        if (algumaValidada) return StatusRede.REDE_VALIDADA;
        if (algumaInternet) return StatusRede.REDE_NAO_VALIDADA;
        return StatusRede.REDE_PRESENTE_SEM_INTERNET;
    }

    /** Sem rede confirmada é o único caso em que nem tentamos o Google. */
    public static boolean podeTentar(StatusRede status) {
        return status != StatusRede.SEM_REDE_CONFIRMADO;
    }

    public static String descricaoStatusRede(StatusRede status) {
        switch (status) {
            case SEM_REDE_CONFIRMADO:
                return "o Android não encontrou rede (Wi-Fi e dados móveis fora do ar)";
            case REDE_PRESENTE_SEM_INTERNET:
                return "o Android viu rede, mas nenhuma com saída para a internet declarada";
            case REDE_NAO_VALIDADA:
                return "há rede com internet declarada, ainda sem a confirmação final do Android";
            case REDE_VALIDADA:
                return "internet confirmada pelo Android";
            default:
                return "o Android não deixou confirmar o estado da rede";
        }
    }

    // ---------- resultados básicos ----------

    public static Resultado sucesso(Etapa etapa, int http, String detalhe) {
        return new Resultado(etapa, Tipo.OK, http, http > 0 ? "HTTP " + http : "",
                "ligação com o Google respondeu", detalhe, true, true);
    }

    public static Resultado semRede(Etapa etapa, String detalhe) {
        return new Resultado(etapa, Tipo.SEM_REDE_CONFIRMADO, 0, "SEM_REDE",
                "o celular está sem rede agora: o Android não encontrou Wi-Fi nem dados móveis",
                detalhe, false, false);
    }

    /**
     * Falha interna de envio do aplicativo (ex.: NetworkOnMainThreadException
     * ao escrever no socket). Não é queda de rede nem recusa do Google: a
     * escada avança e o teto total garante a queda para a conversa por voz,
     * sem reconectar no mesmo modelo em ciclo.
     */
    public static Resultado falhaEnvioLocal(String detalhe) {
        return new Resultado(Etapa.LIVE, Tipo.ENVIO_LOCAL, 0, "ENVIO_LOCAL",
                "falha interna do aplicativo ao enviar para a sessão Live "
                        + "(não é a sua internet nem a chave)",
                detalhe, false, false);
    }

    public static Resultado respostaInvalida(Etapa etapa, int http, String detalhe) {
        return new Resultado(etapa, Tipo.RESPOSTA_INVALIDA, http,
                http > 0 ? "HTTP " + http : "RESPOSTA_INVALIDA",
                "o Google respondeu, mas a resposta veio incompleta",
                detalhe, http > 0, false);
    }

    // ---------- classificação de respostas HTTP ----------

    /**
     * Classifica uma resposta HTTP do Google. Qualquer código HTTP prova que
     * a rede respondeu (DNS + conexão segura + servidor), então o resultado
     * nunca autoriza dizer "sem internet".
     */
    public static Resultado classificarHttp(Etapa etapa, int http, String corpoOuMensagem) {
        String corpo = corpoOuMensagem == null ? "" : corpoOuMensagem;
        String minusculo = corpo.toLowerCase(Locale.ROOT);
        String codigo = extrairCodigo(corpo, http);
        String detalhe = detalheHttp(http, corpo);
        if (http >= 200 && http < 300) return sucesso(etapa, http, detalhe);

        Tipo tipo;
        String mensagem;
        if (minusculo.contains("api_key_invalid") || minusculo.contains("api key not valid")
                || minusculo.contains("api key invalid") || minusculo.contains("invalid api key")) {
            tipo = Tipo.CHAVE_RECUSADA;
            mensagem = "o Google recusou a chave: ela não é válida (errada, apagada ou de outra conta)";
        } else if (http == 429 || minusculo.contains("resource_exhausted")
                || minusculo.contains("quota") || minusculo.contains("rate limit")) {
            tipo = Tipo.COTA;
            mensagem = "o Google respondeu que esta chave atingiu o limite de pedidos por agora";
        } else if (http == 401 || http == 403) {
            tipo = Tipo.CHAVE_RECUSADA;
            mensagem = "o Google recusou a chave (errada, apagada, bloqueada ou sem permissão para este serviço)";
        } else if (http == 404) {
            tipo = Tipo.MODELO_INDISPONIVEL;
            mensagem = "o Google respondeu, mas este modelo não está disponível para esta conta";
        } else if (http == 408) {
            tipo = Tipo.TEMPO_ESGOTADO;
            mensagem = "o Google demorou demais para responder ao pedido";
        } else if (http >= 500) {
            tipo = Tipo.SERVIDOR;
            mensagem = "o Google respondeu com erro interno (HTTP " + http + "); não é falta de internet";
        } else if (http == 400) {
            tipo = Tipo.PEDIDO_INVALIDO;
            mensagem = "o Google respondeu, mas não aceitou o pedido (HTTP 400)";
        } else if (http > 0) {
            tipo = Tipo.SERVIDOR;
            mensagem = "o Google respondeu de um jeito inesperado (HTTP " + http + ")";
        } else {
            tipo = Tipo.DESCONHECIDO;
            mensagem = "não consegui completar a ligação com o Google agora";
        }
        return new Resultado(etapa, tipo, http, codigo, mensagem, detalhe, http > 0, false);
    }

    // ---------- classificação de exceções (sem resposta HTTP) ----------

    public static Resultado classificarExcecao(Etapa etapa, Throwable erro, StatusRede statusRede) {
        if (statusRede == null) statusRede = StatusRede.INDETERMINADO;
        if (erro == null) {
            return new Resultado(etapa, Tipo.DESCONHECIDO, 0, "SEM_DETALHE",
                    "não consegui completar a ligação com o Google agora", "", false, false);
        }
        Throwable causa = causaRaiz(erro);
        String classe = causa.getClass().getSimpleName();
        String msg = causa.getMessage() == null ? "" : causa.getMessage();
        String minusculo = msg.toLowerCase(Locale.ROOT);
        String detalhe = classe + (msg.isEmpty() ? "" : ": " + truncar(msg, 180));

        int httpNaMensagem = extrairHttpDaMensagem(msg);
        if (httpNaMensagem > 0) return classificarHttp(etapa, httpNaMensagem, msg);

        if (classe.equals("UnknownHostException")) {
            if (statusRede == StatusRede.SEM_REDE_CONFIRMADO) return semRede(etapa, detalhe);
            return new Resultado(etapa, Tipo.DNS, 0, "DNS",
                    "não consegui resolver o endereço do Google (falha de DNS); a rede pode estar instável",
                    detalhe, false, false);
        }
        if (classe.equals("SocketTimeoutException") || minusculo.contains("timed out")
                || minusculo.contains("timeout")) {
            boolean leitura = minusculo.contains("read") || minusculo.contains("leitura")
                    || minusculo.contains("confirmou a abertura");
            return new Resultado(etapa, Tipo.TEMPO_ESGOTADO, 0, "TIMEOUT",
                    leitura ? "o Google demorou demais para responder"
                            : "a conexão com o Google demorou demais para abrir",
                    detalhe, leitura, false);
        }
        if (classe.contains("SSL") || classe.contains("Certificate")) {
            return new Resultado(etapa, Tipo.TLS, 0, "TLS",
                    "a rede respondeu, mas a conexão segura com o Google falhou",
                    detalhe, true, false);
        }
        if (classe.equals("ConnectException") || classe.equals("NoRouteToHostException")
                || classe.equals("SocketException") || classe.equals("PortUnreachableException")) {
            if (statusRede == StatusRede.SEM_REDE_CONFIRMADO) return semRede(etapa, detalhe);
            boolean recusada = minusculo.contains("refused") || minusculo.contains("recusada");
            return new Resultado(etapa, Tipo.CONEXAO, 0, "CONEXAO",
                    recusada ? "o Google recusou a conexão agora"
                            : "não consegui alcançar o Google agora; a rede pode estar instável",
                    detalhe, recusada, false);
        }
        if (classe.equals("SecurityException")) {
            return new Resultado(etapa, Tipo.REDE_NAO_CONFIRMADA, 0, "SEM_PERMISSAO_REDE",
                    "o Android não deixou confirmar o estado da rede; testo direto no Google",
                    detalhe, false, false);
        }
        if (minusculo.contains("servidor encerrou") || minusculo.contains("conexão fechou")
                || minusculo.contains("conexao fechou") || minusculo.contains("connection closed")) {
            return new Resultado(etapa, Tipo.SERVIDOR, 0, "CONEXAO_FECHADA",
                    "o Google encerrou a conexão antes de responder por completo",
                    detalhe, true, false);
        }
        return new Resultado(etapa, Tipo.DESCONHECIDO, 0, classe,
                "não consegui completar a ligação com o Google agora", detalhe, false, false);
    }

    /** Fechamento de WebSocket da sessão Live (código RFC 6455 + motivo). */
    public static Resultado classificarFechamentoLive(int codigoFechamento, String motivo) {
        String texto = motivo == null ? "" : motivo;
        String minusculo = texto.toLowerCase(Locale.ROOT);
        String detalhe = "fechamento=" + codigoFechamento
                + (texto.isEmpty() ? "" : " motivo=" + truncar(texto, 180));
        if (minusculo.contains("api key") || minusculo.contains("api_key")
                || minusculo.contains("unauthenticated") || minusculo.contains("permission")) {
            return new Resultado(Etapa.LIVE, Tipo.CHAVE_RECUSADA, 0, "WS " + codigoFechamento,
                    "o Google recusou a chave na sessão Live (errada, apagada ou bloqueada)",
                    detalhe, true, false);
        }
        if (minusculo.contains("quota") || minusculo.contains("resource_exhausted")
                || minusculo.contains("rate")) {
            return new Resultado(Etapa.LIVE, Tipo.COTA, 0, "WS " + codigoFechamento,
                    "o Google respondeu que esta chave atingiu o limite de pedidos por agora",
                    detalhe, true, false);
        }
        if (codigoFechamento == 1007 || minusculo.contains("invalid")
                || minusculo.contains("unknown field") || minusculo.contains("unsupported")
                || minusculo.contains("unrecognized") || minusculo.contains("invalid_argument")) {
            return new Resultado(Etapa.LIVE, Tipo.PEDIDO_INVALIDO, 0, "WS " + codigoFechamento,
                    "o Google recusou o formato de abertura da sessão Live",
                    detalhe, true, false);
        }
        if (minusculo.contains("not found") || minusculo.contains("model")) {
            return new Resultado(Etapa.LIVE, Tipo.MODELO_INDISPONIVEL, 0, "WS " + codigoFechamento,
                    "o Google respondeu, mas este modelo Live não está disponível para esta conta",
                    detalhe, true, false);
        }
        if (codigoFechamento == 1011 || codigoFechamento == 1012 || codigoFechamento == 1013) {
            return new Resultado(Etapa.LIVE, Tipo.SERVIDOR, 0, "WS " + codigoFechamento,
                    "o servidor do Google encerrou a sessão Live com erro interno",
                    detalhe, true, false);
        }
        if (codigoFechamento == 1008) {
            return new Resultado(Etapa.LIVE, Tipo.PEDIDO_INVALIDO, 0, "WS " + codigoFechamento,
                    "o Google encerrou a sessão Live recusando o pedido de abertura",
                    detalhe, true, false);
        }
        return new Resultado(Etapa.LIVE, Tipo.CONEXAO, 0, "WS " + codigoFechamento,
                "a sessão Live com o Google caiu antes de responder por completo",
                detalhe, codigoFechamento > 0, false);
    }

    /** Mensagem de erro JSON devolvida pelo servidor Live. */
    public static Resultado classificarMensagemServidorLive(String textoErro) {
        String texto = textoErro == null ? "" : textoErro;
        int http = extrairHttpDaMensagem(texto);
        if (http > 0) return classificarHttp(Etapa.LIVE, http, texto);
        String minusculo = texto.toLowerCase(Locale.ROOT);
        if (minusculo.contains("api key") || minusculo.contains("api_key")
                || minusculo.contains("unauthenticated") || minusculo.contains("permission_denied")) {
            return new Resultado(Etapa.LIVE, Tipo.CHAVE_RECUSADA, 0, "ERRO_SERVIDOR",
                    "o Google recusou a chave na sessão Live (errada, apagada ou bloqueada)",
                    truncar(texto, 180), true, false);
        }
        if (minusculo.contains("resource_exhausted") || minusculo.contains("quota")) {
            return new Resultado(Etapa.LIVE, Tipo.COTA, 0, "ERRO_SERVIDOR",
                    "o Google respondeu que esta chave atingiu o limite de pedidos por agora",
                    truncar(texto, 180), true, false);
        }
        if (minusculo.contains("invalid_argument") || minusculo.contains("invalid argument")
                || minusculo.contains("unknown field") || minusculo.contains("unsupported")
                || minusculo.contains("unrecognized")) {
            return new Resultado(Etapa.LIVE, Tipo.PEDIDO_INVALIDO, 0, "ERRO_SERVIDOR",
                    "o Google recusou o formato de abertura da sessão Live",
                    truncar(texto, 180), true, false);
        }
        if (minusculo.contains("not_found") || minusculo.contains("not found")) {
            return new Resultado(Etapa.LIVE, Tipo.MODELO_INDISPONIVEL, 0, "ERRO_SERVIDOR",
                    "o Google respondeu, mas este modelo Live não está disponível para esta conta",
                    truncar(texto, 180), true, false);
        }
        return new Resultado(Etapa.LIVE, Tipo.SERVIDOR, 0, "ERRO_SERVIDOR",
                "o Google respondeu com um erro na sessão Live",
                truncar(texto, 180), true, false);
    }

    // ---------- política de repetição e rodízio ----------

    /**
     * Depois de uma falha: repetir a mesma chave uma vez em falhas
     * passageiras; trocar de chave em falhas da conta (chave/cota/modelo)
     * e em erro de servidor persistente; desistir no resto.
     */
    public static Acao acaoAposFalha(Resultado resultado, int tentativasNaChave, int chavesRestantes) {
        if (resultado == null || resultado.sucesso) return Acao.DESISTIR;
        switch (resultado.tipo) {
            case CHAVE_RECUSADA:
            case COTA:
            case MODELO_INDISPONIVEL:
                return chavesRestantes > 0 ? Acao.TROCAR_CHAVE : Acao.DESISTIR;
            case PEDIDO_INVALIDO:
                return Acao.DESISTIR; // formatos/modelos já foram tentados na chamada
            case SERVIDOR:
            case RESPOSTA_INVALIDA:
                if (tentativasNaChave < 2) return Acao.REPETIR_MESMA_CHAVE;
                return chavesRestantes > 0 ? Acao.TROCAR_CHAVE : Acao.DESISTIR;
            case TEMPO_ESGOTADO:
            case DNS:
            case CONEXAO:
            case TLS:
            case SEM_REDE_CONFIRMADO:
            case REDE_NAO_CONFIRMADA:
            case DESCONHECIDO:
                return tentativasNaChave < 2 ? Acao.REPETIR_MESMA_CHAVE : Acao.DESISTIR;
            default:
                return Acao.DESISTIR;
        }
    }

    /**
     * A escada de modelos Live foi tentada inteira e nenhum aceitou a
     * abertura. O aplicativo cai para a conversa por texto + voz do PC
     * em vez de ficar preso em "conectando".
     */
    public static Resultado liveEsgotada(Resultado ultimo, String modelosTentados) {
        String motivo = ultimo == null ? "o Google não confirmou a abertura da sessão"
                : ultimo.mensagemUsuario;
        String detalhe = "modelosTentados=" + (modelosTentados == null ? "" : modelosTentados)
                + (ultimo == null ? "" : " ultimo=[" + ultimo.resumoTecnico() + "]");
        return new Resultado(Etapa.LIVE, Tipo.SERVIDOR, ultimo == null ? 0 : ultimo.http,
                "LIVE_ESGOTADA",
                "a conversa em tempo real não conectou (" + motivo + ")",
                detalhe, ultimo != null && ultimo.redeRespondeu, false);
    }

    /** Motivo de troca no vocabulário do rodízio de chaves. */
    public static RodizioChaves.MotivoTroca motivoTroca(Resultado resultado) {
        if (resultado == null) return RodizioChaves.MotivoTroca.NENHUM;
        switch (resultado.tipo) {
            case COTA: return RodizioChaves.MotivoTroca.COTA;
            case CHAVE_RECUSADA: return RodizioChaves.MotivoTroca.CHAVE_RECUSADA;
            case MODELO_INDISPONIVEL: return RodizioChaves.MotivoTroca.MODELO_INDISPONIVEL;
            default: return RodizioChaves.MotivoTroca.NENHUM;
        }
    }

    // ---------- textos para tela/fala ----------

    public static String nomeEtapa(Etapa etapa) {
        switch (etapa) {
            case REDE: return "rede";
            case CHAVE: return "chave";
            case VOZ: return "voz";
            case LIVE: return "Live";
            case CONVERSA: return "conversa";
            case CONSULTA: return "consulta";
            default: return "ligação";
        }
    }

    /** Aviso exato ao cair para a voz do celular (tela e registro). */
    public static String mensagemFallbackVoz(Resultado resultado, int tentativas, int chavesTentadas) {
        if (resultado == null) {
            return "A voz do PC falhou sem detalhe do Google. Usando a voz do celular desta vez.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("A voz do PC não respondeu depois de ").append(Math.max(1, tentativas))
                .append(tentativas == 1 ? " tentativa" : " tentativas");
        if (chavesTentadas > 1) sb.append(" em ").append(chavesTentadas).append(" chaves");
        sb.append(": ").append(resultado.mensagemUsuario).append(".");
        if (resultado.redeRespondeu) sb.append(" A internet respondeu; o problema foi no Google ou na chave.");
        sb.append(" Usando a voz do celular desta vez.");
        return sb.toString();
    }

    /** Frase curta para falar antes do conteúdo quando a voz do PC falha. */
    public static String avisoFaladoFallbackVoz(Resultado resultado) {
        if (resultado == null) return "A voz do PC falhou agora. Vou usar a voz do celular desta vez.";
        return "A voz do PC falhou porque " + resultado.mensagemUsuario
                + ". Vou usar a voz do celular desta vez.";
    }

    // ---------- ajudantes internos ----------

    private static Throwable causaRaiz(Throwable erro) {
        Throwable atual = erro;
        int voltas = 0;
        while (atual.getCause() != null && atual.getCause() != atual && voltas < 8) {
            atual = atual.getCause();
            voltas++;
        }
        return atual;
    }

    private static int extrairHttpDaMensagem(String texto) {
        if (texto == null) return 0;
        String minusculo = texto.toLowerCase(Locale.ROOT);
        int i = minusculo.indexOf("http");
        while (i >= 0) {
            int j = i + 4;
            while (j < texto.length() && !Character.isDigit(texto.charAt(j))) j++;
            int inicio = j;
            while (j < texto.length() && Character.isDigit(texto.charAt(j))) j++;
            if (j - inicio == 3) {
                try {
                    int http = Integer.parseInt(texto.substring(inicio, j));
                    if (http >= 100 && http <= 599) return http;
                } catch (NumberFormatException ignored) {}
            }
            i = minusculo.indexOf("http", i + 4);
        }
        return 0;
    }

    private static String extrairCodigo(String corpo, int http) {
        String status = extrairCampoJson(corpo, "status");
        if (status != null && !status.isEmpty()) {
            return (http > 0 ? "HTTP " + http + " " : "") + status;
        }
        return http > 0 ? "HTTP " + http : "";
    }

    private static String detalheHttp(int http, String corpo) {
        StringBuilder sb = new StringBuilder();
        if (http > 0) sb.append("HTTP ").append(http);
        String status = extrairCampoJson(corpo, "status");
        if (status != null && !status.isEmpty()) sb.append(" status=").append(status);
        String mensagem = extrairCampoJson(corpo, "message");
        if (mensagem != null && !mensagem.isEmpty()) {
            sb.append(" mensagem=").append(truncar(mensagem, 160));
        } else if (corpo != null && !corpo.trim().isEmpty()) {
            sb.append(" corpo=").append(truncar(corpo.trim(), 160));
        }
        return sb.toString();
    }

    private static String extrairCampoJson(String json, String campo) {
        if (json == null) return null;
        String chave = "\"" + campo + "\"";
        int i = json.indexOf(chave);
        if (i < 0) return null;
        int doisPontos = json.indexOf(':', i + chave.length());
        if (doisPontos < 0) return null;
        int abre = json.indexOf('"', doisPontos);
        if (abre < 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int j = abre + 1; j < json.length(); j++) {
            char c = json.charAt(j);
            if (c == '\\' && j + 1 < json.length()) {
                sb.append(json.charAt(++j));
            } else if (c == '"') {
                return sb.toString();
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String truncar(String texto, int maximo) {
        if (texto == null) return "";
        String limpo = texto.replaceAll("\\s+", " ").trim();
        return limpo.length() <= maximo ? limpo : limpo.substring(0, maximo) + "...";
    }
}
