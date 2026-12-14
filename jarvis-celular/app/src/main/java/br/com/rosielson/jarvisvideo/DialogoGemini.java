package br.com.rosielson.jarvisvideo;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Conversa geral por texto do Gemini (modo reserva, quando a sessão Live
 * não está ativa mas há chave e internet). Usa o mesmo modelo rápido de
 * texto do Mix do PC e a persona de reserva, com a memória curta da
 * conversa para respostas com contexto.
 */
public final class DialogoGemini {

    private DialogoGemini() {}

    /** Modelo de texto do Mix do PC (config.py: text_model). */
    public static final String MODELO_PRINCIPAL = "gemini-3.5-flash-lite";
    /** Reserva do PC (config.py: text_fallback_model). */
    public static final String MODELO_RESERVA = "gemini-flash-lite-latest";

    public static final int MAX_TOKENS_RESPOSTA = 220;

    public static String montarPedido(Dialogo.Historico historico, String pergunta) {
        return "{\"systemInstruction\":{\"parts\":[{\"text\":\""
                + JsonMini.escapar(PersonaJarvis.textoReserva()) + "\"}]},"
                + "\"contents\":" + historico.montarContents(pergunta) + ","
                + "\"generationConfig\":{\"maxOutputTokens\":" + MAX_TOKENS_RESPOSTA
                + ",\"temperature\":0.7}}";
    }

    /** Extrai o texto da resposta (candidates[0].content.parts[].text). */
    public static String extrairTexto(String json) {
        try {
            Map<String, Object> raiz = JsonMini.lerObjeto(json);
            List<Object> candidatos = JsonMini.campoLista(raiz, "candidates");
            if (candidatos == null || candidatos.isEmpty()) return null;
            Map<String, Object> conteudo = JsonMini.campoMapa(JsonMini.mapa(candidatos.get(0)), "content");
            List<Object> partes = JsonMini.campoLista(conteudo, "parts");
            if (partes == null) return null;
            StringBuilder sb = new StringBuilder();
            for (Object parte : partes) {
                Map<String, Object> p = JsonMini.mapa(parte);
                if (p == null) continue;
                if (JsonMini.campoBool(p, "thought", false)) continue;
                String texto = JsonMini.campoTexto(p, "text");
                if (texto != null) sb.append(texto);
            }
            String resultado = VozGemini.limparTextoFala(sb.toString());
            return resultado.isEmpty() ? null : resultado;
        } catch (Exception e) {
            return null;
        }
    }

    public static final class ErroDialogo extends Exception {
        public final int http;
        public final DiagnosticoConexao.Resultado diagnostico;
        public ErroDialogo(String msg, int http) {
            super(msg);
            this.http = http;
            this.diagnostico = DiagnosticoConexao.classificarHttp(
                    DiagnosticoConexao.Etapa.CONVERSA, http, msg);
        }
        public ErroDialogo(DiagnosticoConexao.Resultado diagnostico) {
            super(diagnostico.mensagemUsuario);
            this.http = diagnostico.http;
            this.diagnostico = diagnostico;
        }
        public ErroDialogo(DiagnosticoConexao.Resultado diagnostico, Throwable causa) {
            super(diagnostico.mensagemUsuario, causa);
            this.http = diagnostico.http;
            this.diagnostico = diagnostico;
        }
    }

    /** Pergunta ao Gemini e devolve a resposta curta pronta para falar. */
    public static String perguntar(String chave, Dialogo.Historico historico, String pergunta)
            throws Exception {
        return perguntar(chave, historico, pergunta, DiagnosticoConexao.StatusRede.INDETERMINADO);
    }

    public static String perguntar(String chave, Dialogo.Historico historico, String pergunta,
                                   DiagnosticoConexao.StatusRede statusRede) throws Exception {
        ErroDialogo ultimo = null;
        for (String modelo : new String[]{MODELO_PRINCIPAL, MODELO_RESERVA}) {
            try {
                return pedir(chave, historico, pergunta, modelo, statusRede);
            } catch (ErroDialogo e) {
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
        throw ultimo != null ? ultimo : new ErroDialogo(DiagnosticoConexao.respostaInvalida(
                DiagnosticoConexao.Etapa.CONVERSA, 0, "sem resposta do Google"));
    }

    private static String pedir(String chave, Dialogo.Historico historico, String pergunta, String modelo,
                                DiagnosticoConexao.StatusRede statusRede) throws Exception {
        HttpURLConnection con = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + modelo + ":generateContent");
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("POST");
            con.setConnectTimeout(15000);
            con.setReadTimeout(45000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("x-goog-api-key", chave);
            byte[] corpo = montarPedido(historico, pergunta).getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = con.getOutputStream()) {
                os.write(corpo);
            }
            int http = con.getResponseCode();
            String resposta = lerTudo(http >= 400 ? con.getErrorStream() : con.getInputStream());
            if (http >= 400) {
                throw new ErroDialogo(DiagnosticoConexao.classificarHttp(
                        DiagnosticoConexao.Etapa.CONVERSA, http, resposta));
            }
            String texto = extrairTexto(resposta);
            if (texto == null) {
                throw new ErroDialogo(DiagnosticoConexao.respostaInvalida(
                        DiagnosticoConexao.Etapa.CONVERSA, http, "resposta vazia (modelo " + modelo + ")"));
            }
            return texto;
        } catch (ErroDialogo e) {
            throw e;
        } catch (Exception e) {
            throw new ErroDialogo(DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.CONVERSA, e, statusRede), e);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static String mensagemErro(int http) {
        return DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.CONVERSA, http, "").mensagemUsuario;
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
