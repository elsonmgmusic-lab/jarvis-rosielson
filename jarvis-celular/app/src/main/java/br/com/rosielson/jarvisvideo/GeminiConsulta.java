package br.com.rosielson.jarvisvideo;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Consultas pontuais ao Gemini (generateContent) fora da conversa:
 * busca no Google (clima, notícias, fatos atuais), leitura de imagem
 * (foto, página de PDF, captura de tela) e resumo de texto longo.
 *
 * Java puro (java.util.Base64, sem android.*) para ser testável na JVM.
 * Usa os mesmos modelos e o mesmo padrão de erro/fallback do
 * DialogoGemini: tenta o modelo principal e cai para o reserva,
 * exceto quando a chave é recusada (401/403), que repetir não resolve.
 * Todas as respostas já vêm curtas e prontas para falar.
 */
public final class GeminiConsulta {

    private GeminiConsulta() {}

    /** Teto de caracteres do texto enviado ao resumo. */
    public static final int MAX_CARACTERES_RESUMO = 12000;

    private static final String SISTEMA_BUSCA =
            "Você é o Mix, assistente pessoal do Rosielson. "
            + "Responda em português do Brasil, em linguagem falada, direta e natural, "
            + "no máximo 3 frases. Use a busca para responder com informação atual. "
            + "Sem listas, sem markdown, sem citar fontes nem endereços de sites.";

    private static final String SISTEMA_IMAGEM =
            "Você é o Mix, assistente pessoal do Rosielson. "
            + "Olhe a imagem e responda em português do Brasil, em linguagem falada e direta, "
            + "no máximo 4 frases. Sem listas e sem markdown. "
            + "Se houver texto importante na imagem, leia o essencial dele.";

    private static final String SISTEMA_RESUMO =
            "Você é o Mix, assistente pessoal do Rosielson. "
            + "Resuma o texto para ser falado em voz alta: português do Brasil, "
            + "linguagem falada e direta, no máximo 3 frases, só o essencial. "
            + "Sem listas, sem markdown, sem dizer 'o texto fala sobre'.";

    // ---------- busca no Google ----------

    /** Pedido generateContent com a ferramenta de busca do Google ligada. */
    public static String montarPedidoBusca(String consulta) {
        return "{\"systemInstruction\":{\"parts\":[{\"text\":\""
                + JsonMini.escapar(SISTEMA_BUSCA) + "\"}]},"
                + "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\""
                + JsonMini.escapar(consulta == null ? "" : consulta) + "\"}]}],"
                + "\"tools\":[{\"google_search\":{}}],"
                + "\"generationConfig\":{\"maxOutputTokens\":400,\"temperature\":0.4}}";
    }

    /** Pergunta com busca no Google e devolve a resposta curta para falar. */
    public static String buscarComGoogle(String chave, String consulta) throws Exception {
        return executar(chave, montarPedidoBusca(consulta));
    }

    /** Atalho de rotina: clima de hoje/amanhã ou principais notícias do Brasil. */
    public static String climaNoticias(String chave, boolean noticias) throws Exception {
        String consulta = noticias
                ? "Quais são as principais notícias de hoje no Brasil?"
                : "Como está o clima hoje e a previsão para amanhã?";
        return buscarComGoogle(chave, consulta);
    }

    // ---------- leitura de imagem ----------

    /** Pedido generateContent com uma imagem JPEG embutida (inlineData). */
    public static String montarPedidoImagem(String instrucao, String base64Jpeg) {
        String texto = (instrucao == null || instrucao.trim().isEmpty())
                ? "Descreva o que há nesta imagem."
                : instrucao;
        return "{\"systemInstruction\":{\"parts\":[{\"text\":\""
                + JsonMini.escapar(SISTEMA_IMAGEM) + "\"}]},"
                + "\"contents\":[{\"role\":\"user\",\"parts\":["
                + "{\"inlineData\":{\"mimeType\":\"image/jpeg\",\"data\":\""
                + (base64Jpeg == null ? "" : base64Jpeg) + "\"}},"
                + "{\"text\":\"" + JsonMini.escapar(texto) + "\"}]}],"
                + "\"generationConfig\":{\"maxOutputTokens\":400,\"temperature\":0.4}}";
    }

    /** Envia um JPEG ao Gemini e devolve a resposta curta para falar. */
    public static String lerImagem(String chave, byte[] jpeg, String instrucao) throws Exception {
        if (jpeg == null || jpeg.length == 0) {
            throw new DialogoGemini.ErroDialogo("a imagem veio vazia", 0);
        }
        String base64 = Base64.getEncoder().encodeToString(jpeg);
        return executar(chave, montarPedidoImagem(instrucao, base64));
    }

    // ---------- resumo de texto ----------

    /**
     * Resume um texto longo para fala (no máximo ~3 frases).
     * A entrada é truncada em ~12000 caracteres para não estourar o pedido.
     * instrucao pode ser nula/vazia (usa o resumo padrão).
     */
    public static String resumirTexto(String chave, String texto, String instrucao) throws Exception {
        String entrada = texto == null ? "" : texto;
        if (entrada.length() > MAX_CARACTERES_RESUMO) {
            entrada = entrada.substring(0, MAX_CARACTERES_RESUMO);
        }
        String pedido = (instrucao == null || instrucao.trim().isEmpty())
                ? "Resuma o texto a seguir."
                : instrucao.trim();
        String corpo = "{\"systemInstruction\":{\"parts\":[{\"text\":\""
                + JsonMini.escapar(SISTEMA_RESUMO) + "\"}]},"
                + "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\""
                + JsonMini.escapar(pedido + "\n\nTexto:\n" + entrada) + "\"}]}],"
                + "\"generationConfig\":{\"maxOutputTokens\":300,\"temperature\":0.4}}";
        return executar(chave, corpo);
    }

    // ---------- chamada com fallback (mesmo padrão do DialogoGemini) ----------

    private static String executar(String chave, String corpoJson) throws Exception {
        return executar(chave, corpoJson, DiagnosticoConexao.StatusRede.INDETERMINADO);
    }

    static String executar(String chave, String corpoJson,
                           DiagnosticoConexao.StatusRede statusRede) throws Exception {
        DialogoGemini.ErroDialogo ultimo = null;
        for (String modelo : new String[]{DialogoGemini.MODELO_PRINCIPAL, DialogoGemini.MODELO_RESERVA}) {
            try {
                return pedir(chave, corpoJson, modelo, statusRede);
            } catch (DialogoGemini.ErroDialogo e) {
                ultimo = e;
                switch (e.diagnostico.tipo) {
                    case CHAVE_RECUSADA:
                    case COTA:
                        throw e; // outra chave resolve; repetir nesta não
                    case DNS:
                    case CONEXAO:
                    case TEMPO_ESGOTADO:
                    case TLS:
                    case SEM_REDE_CONFIRMADO:
                    case REDE_NAO_CONFIRMADA:
                        throw e; // trocar de modelo não conserta rede; quem chamou repete
                    default:
                        break;
                }
            }
        }
        throw ultimo != null ? ultimo : new DialogoGemini.ErroDialogo(
                DiagnosticoConexao.respostaInvalida(
                        DiagnosticoConexao.Etapa.CONSULTA, 0, "sem resposta do Google"));
    }

    private static String pedir(String chave, String corpoJson, String modelo,
                                DiagnosticoConexao.StatusRede statusRede) throws Exception {
        HttpURLConnection con = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + modelo + ":generateContent");
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("POST");
            con.setConnectTimeout(15000);
            con.setReadTimeout(60000); // busca e imagem demoram mais que conversa
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("x-goog-api-key", chave);
            byte[] corpo = corpoJson.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = con.getOutputStream()) {
                os.write(corpo);
            }
            int http = con.getResponseCode();
            String resposta = lerTudo(http >= 400 ? con.getErrorStream() : con.getInputStream());
            if (http >= 400) {
                throw new DialogoGemini.ErroDialogo(DiagnosticoConexao.classificarHttp(
                        DiagnosticoConexao.Etapa.CONSULTA, http, resposta));
            }
            String texto = DialogoGemini.extrairTexto(resposta);
            if (texto == null) {
                throw new DialogoGemini.ErroDialogo(DiagnosticoConexao.respostaInvalida(
                        DiagnosticoConexao.Etapa.CONSULTA, http, "resposta vazia (modelo " + modelo + ")"));
            }
            return texto;
        } catch (DialogoGemini.ErroDialogo e) {
            throw e;
        } catch (Exception e) {
            throw new DialogoGemini.ErroDialogo(DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.CONSULTA, e, statusRede), e);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static String mensagemErro(int http) {
        return DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.CONSULTA, http, "").mensagemUsuario;
    }

    private static String lerTudo(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try (InputStream entrada = in) {
            while ((n = entrada.read(buf)) > 0) bos.write(buf, 0, n);
        }
        return bos.toString("UTF-8");
    }
}
