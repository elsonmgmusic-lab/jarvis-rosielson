package br.com.rosielson.jarvisvideo;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Voz do Mix do PC (Gemini TTS) no celular.
 *
 * A voz padrão do Mix do computador é a "Charon" (masculina, grave e calma),
 * uma das vozes predefinidas do Gemini — as mesmas 8 que o PC oferece.
 * Aqui a fala é pedida à API do Gemini com a chave gratuita do Google AI Studio
 * que o próprio Rosielson cola no app (guardada só no aparelho).
 *
 * Esta classe guarda a lógica pura (pedido, leitura da resposta, decisão de fonte)
 * para ser testável na JVM, e a chamada de rede simples (HttpURLConnection).
 */
public final class VozGemini {

    private VozGemini() {}

    /** Voz padrão do Mix do PC (config.py: voice = "Charon"). */
    public static final String VOZ_PADRAO = "Charon";

    /** As 8 vozes do Google que o Mix do PC oferece (vozes.py). */
    public static final String[] VOZES = {
            "Charon", "Puck", "Kore", "Fenrir", "Aoede", "Leda", "Orus", "Zephyr"
    };

    public static final String[] DESCRICOES_VOZES = {
            "Charon — masculina, grave e calma (a mais parecida com o Mix do filme)",
            "Puck — masculina, animada",
            "Kore — feminina, firme",
            "Fenrir — masculina, empolgada",
            "Aoede — feminina, leve",
            "Leda — feminina, jovem",
            "Orus — masculina, firme",
            "Zephyr — feminina, clara"
    };

    /** Modelo de TTS usado pelo Mix do PC (scripts/gerar_amostras_voz.py). */
    public static final String MODELO_PRINCIPAL = "gemini-3.8-flash-tts";
    /** Reserva caso o modelo principal não esteja disponível na conta. */
    public static final String MODELO_RESERVA = "gemini-2.5-flash-preview-tts";

    public static final String ESTILO_PC =
            "assistente educado, calmo e tranquilizador, falando português do Brasil "
                    + "com sotaque brasileiro, devagar e com clareza";

    public static final int TAXA_PADRAO = 24000;
    public static final int MAX_CARACTERES_FALA = 400;

    public enum Fonte { GEMINI, ANDROID }

    /** Decide quem fala: Gemini com chave e rede tentável; senão, voz do Android. */
    public static Fonte decidirFonte(boolean temChave, boolean temInternet) {
        return (temChave && temInternet) ? Fonte.GEMINI : Fonte.ANDROID;
    }

    /**
     * Com o diagnóstico de rede: só a ausência confirmada de rede impede a
     * tentativa. Rede não validada/indeterminada tenta direto no Google —
     * a resposta real decide, não a leitura do Android.
     */
    public static Fonte decidirFonte(boolean temChave, DiagnosticoConexao.StatusRede statusRede) {
        return (temChave && DiagnosticoConexao.podeTentar(statusRede)) ? Fonte.GEMINI : Fonte.ANDROID;
    }

    /** A chave colada parece uma chave do Google AI Studio? (conferência leve, só aviso) */
    public static boolean chavePareceValida(String chave) {
        if (chave == null) return false;
        String c = chave.trim();
        return c.length() >= 20 && !c.contains(" ") && !c.contains("\n");
    }

    /**
     * Rótulo explícito da voz em uso, para a tela nunca deixar dúvida:
     * qual voz está falando agora e, se não for a do PC, o motivo.
     * ultimoErro = motivo da última falha do Gemini (null/vazio se nenhuma).
     */
    public static String rotuloFonteAtual(boolean temChave, boolean temInternet,
                                          String voz, String ultimoErro) {
        DiagnosticoConexao.Resultado diagnostico = null;
        if (ultimoErro != null && !ultimoErro.trim().isEmpty()) {
            diagnostico = new DiagnosticoConexao.Resultado(
                    DiagnosticoConexao.Etapa.VOZ, DiagnosticoConexao.Tipo.DESCONHECIDO, 0, "",
                    ultimoErro.trim(), "", false, false);
        }
        return rotuloFonteAtual(temChave,
                temInternet ? DiagnosticoConexao.StatusRede.REDE_VALIDADA
                        : DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO,
                voz, diagnostico);
    }

    /**
     * Rótulo com diagnóstico: "sem internet" só aparece com rede ausente
     * confirmada; rede não validada/indeterminada mostra que o teste real
     * é feito direto no Google.
     */
    public static String rotuloFonteAtual(boolean temChave, DiagnosticoConexao.StatusRede statusRede,
                                          String voz, DiagnosticoConexao.Resultado ultimoDiagnostico) {
        String vozOk = vozSegura(voz);
        if (!temChave) {
            return "Voz atual: celular — cole a chave para a voz do Mix do PC";
        }
        if (ultimoDiagnostico != null && !ultimoDiagnostico.sucesso) {
            return "Voz atual: celular — a voz do PC falhou na etapa "
                    + DiagnosticoConexao.nomeEtapa(ultimoDiagnostico.etapa) + ": "
                    + ultimoDiagnostico.mensagemUsuario + ". Toque em Testar a voz.";
        }
        if (statusRede == DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO) {
            return "Voz atual: celular (sem rede) — o Android não encontrou Wi-Fi nem dados móveis";
        }
        if (statusRede == DiagnosticoConexao.StatusRede.REDE_VALIDADA) {
            return "Voz atual: Mix do PC (" + vozOk + ")";
        }
        return "Voz atual: Mix do PC (" + vozOk + ") — rede ainda não confirmada pelo Android; "
                + "confirmo direto no Google";
    }

    public static boolean vozValida(String voz) {
        if (voz == null) return false;
        for (String v : VOZES) if (v.equals(voz)) return true;
        return false;
    }

    public static String vozSegura(String voz) {
        return vozValida(voz) ? voz : VOZ_PADRAO;
    }

    /** Texto curto e limpo para a fala (sem emojis nem markdown, com teto de tamanho). */
    public static String limparTextoFala(String texto) {
        if (texto == null) return "";
        String t = texto.replaceAll("[\\p{So}\\p{Cn}]", " ")
                .replaceAll("[*_#`>]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (t.length() > MAX_CARACTERES_FALA) {
            int corte = t.lastIndexOf('.', MAX_CARACTERES_FALA);
            if (corte < 80) corte = MAX_CARACTERES_FALA;
            t = t.substring(0, corte).trim();
        }
        return t;
    }

    private static String escaparJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Monta o corpo JSON do pedido de TTS, no mesmo formato do Mix do PC.
     * formatoNovo=true: voz em "voice" e estilo em speechMetadata (Gemini 3.8);
     * false: prebuiltVoiceConfig + estilo no texto (modelos preview antigos).
     */
    public static String montarPedido(String texto, String voz, boolean formatoNovo) {
        String fala = escaparJson(limparTextoFala(texto));
        String vozOk = vozSegura(voz);
        if (formatoNovo) {
            return "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"" + fala + "\","
                    + "\"speechMetadata\":{\"style\":\"" + escaparJson(ESTILO_PC) + "\"}}]}],"
                    + "\"generationConfig\":{\"responseModalities\":[\"AUDIO\"],"
                    + "\"speechConfig\":{\"voiceConfig\":{\"voice\":\"" + vozOk + "\"}}}}";
        }
        return "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"Fale como um "
                + escaparJson(ESTILO_PC) + ": " + fala + "\"}]}],"
                + "\"generationConfig\":{\"responseModalities\":[\"AUDIO\"],"
                + "\"speechConfig\":{\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":\""
                + vozOk + "\"}}}}}";
    }

    /** Extrai o base64 do áudio da resposta (candidates...inlineData.data). */
    public static String extrairAudioBase64(String json) {
        if (json == null) return null;
        int idx = json.indexOf("\"inlineData\"");
        if (idx < 0) idx = json.indexOf("\"inline_data\"");
        if (idx < 0) return null;
        int d = json.indexOf("\"data\"", idx);
        if (d < 0) return null;
        int abre = json.indexOf('"', json.indexOf(':', d));
        if (abre < 0) return null;
        int fecha = json.indexOf('"', abre + 1);
        if (fecha < 0) return null;
        String b64 = json.substring(abre + 1, fecha).trim();
        return b64.isEmpty() ? null : b64;
    }

    /** Extrai o mimeType do áudio da resposta (ex.: audio/L16;rate=24000). */
    public static String extrairMime(String json) {
        if (json == null) return null;
        int idx = json.indexOf("\"inlineData\"");
        if (idx < 0) idx = json.indexOf("\"inline_data\"");
        if (idx < 0) return null;
        int m = json.indexOf("\"mimeType\"", idx);
        if (m < 0) m = json.indexOf("\"mime_type\"", idx);
        if (m < 0) return null;
        int abre = json.indexOf('"', json.indexOf(':', m));
        if (abre < 0) return null;
        int fecha = json.indexOf('"', abre + 1);
        if (fecha < 0) return null;
        return json.substring(abre + 1, fecha);
    }

    /** Taxa de amostragem a partir do mime (rate=NNNN); padrão 24000. */
    public static int taxaDoMime(String mime) {
        if (mime != null) {
            int i = mime.indexOf("rate=");
            if (i >= 0) {
                StringBuilder n = new StringBuilder();
                for (int j = i + 5; j < mime.length() && Character.isDigit(mime.charAt(j)); j++) {
                    n.append(mime.charAt(j));
                }
                if (n.length() > 0) {
                    try {
                        int taxa = Integer.parseInt(n.toString());
                        if (taxa >= 8000 && taxa <= 48000) return taxa;
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        return TAXA_PADRAO;
    }

    public static boolean ehWav(byte[] dados) {
        return dados != null && dados.length > 44
                && dados[0] == 'R' && dados[1] == 'I' && dados[2] == 'F' && dados[3] == 'F';
    }

    /** Resultado de uma síntese: PCM 16-bit mono pronto para tocar. */
    public static final class Audio {
        public final byte[] pcm;
        public final int taxa;
        public Audio(byte[] pcm, int taxa) { this.pcm = pcm; this.taxa = taxa; }
    }

    public static final class ErroVoz extends Exception {
        public final int http;
        public final DiagnosticoConexao.Resultado diagnostico;
        public ErroVoz(String msg, int http) {
            super(msg);
            this.http = http;
            this.diagnostico = DiagnosticoConexao.classificarHttp(
                    DiagnosticoConexao.Etapa.VOZ, http, msg);
        }
        public ErroVoz(DiagnosticoConexao.Resultado diagnostico) {
            super(diagnostico.mensagemUsuario);
            this.http = diagnostico.http;
            this.diagnostico = diagnostico;
        }
        public ErroVoz(DiagnosticoConexao.Resultado diagnostico, Throwable causa) {
            super(diagnostico.mensagemUsuario, causa);
            this.http = diagnostico.http;
            this.diagnostico = diagnostico;
        }
    }

    /**
     * Pede a fala ao Gemini e devolve o PCM. Tenta o formato novo, depois o
     * antigo, e por fim o modelo reserva. Falha de chave/cota sobe na hora
     * para o rodízio trocar de chave; falha de rede sobe para quem chamou
     * repetir a tentativa. A chave vai no cabeçalho, nunca na URL nem em registro.
     */
    public static Audio sintetizar(String chave, String texto, String voz) throws Exception {
        return sintetizar(chave, texto, voz, DiagnosticoConexao.StatusRede.INDETERMINADO);
    }

    public static Audio sintetizar(String chave, String texto, String voz,
                                   DiagnosticoConexao.StatusRede statusRede) throws Exception {
        String[][] tentativas = {
                {MODELO_PRINCIPAL, "novo"},
                {MODELO_PRINCIPAL, "antigo"},
                {MODELO_RESERVA, "antigo"},
        };
        ErroVoz ultimo = null;
        for (String[] t : tentativas) {
            try {
                return pedir(chave, texto, voz, t[0], "novo".equals(t[1]), statusRede);
            } catch (ErroVoz e) {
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
                        throw e; // trocar formato/modelo não conserta rede; quem chamou repete
                    default:
                        break; // pedido/modelo/servidor/resposta: tenta o próximo formato/modelo
                }
            }
        }
        throw ultimo != null ? ultimo : new ErroVoz(DiagnosticoConexao.respostaInvalida(
                DiagnosticoConexao.Etapa.VOZ, 0, "sem resposta do Google"));
    }

    private static Audio pedir(String chave, String texto, String voz, String modelo, boolean novo,
                               DiagnosticoConexao.StatusRede statusRede) throws Exception {
        HttpURLConnection con = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + modelo + ":generateContent");
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("POST");
            con.setConnectTimeout(15000);
            con.setReadTimeout(60000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("x-goog-api-key", chave);
            byte[] corpo = montarPedido(texto, voz, novo).getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = con.getOutputStream()) {
                os.write(corpo);
            }
            int http = con.getResponseCode();
            String resposta = lerTudo(http >= 400 ? con.getErrorStream() : con.getInputStream());
            if (http >= 400) {
                throw new ErroVoz(DiagnosticoConexao.classificarHttp(
                        DiagnosticoConexao.Etapa.VOZ, http, resposta));
            }
            String b64 = extrairAudioBase64(resposta);
            if (b64 == null) {
                throw new ErroVoz(DiagnosticoConexao.respostaInvalida(
                        DiagnosticoConexao.Etapa.VOZ, http, "resposta sem áudio (modelo " + modelo + ")"));
            }
            byte[] dados;
            try {
                dados = Base64.getDecoder().decode(b64);
            } catch (IllegalArgumentException e) {
                throw new ErroVoz(DiagnosticoConexao.respostaInvalida(
                        DiagnosticoConexao.Etapa.VOZ, http, "áudio em base64 inválido"), e);
            }
            String mime = extrairMime(resposta);
            if (ehWav(dados)) {
                return new Audio(extrairPcmDoWav(dados), taxaDoWav(dados));
            }
            return new Audio(dados, taxaDoMime(mime));
        } catch (ErroVoz e) {
            throw e;
        } catch (Exception e) {
            throw new ErroVoz(DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.VOZ, e, statusRede), e);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    // ---------- teste de conexão em etapas (rede -> chave -> voz) ----------

    /**
     * Etapa rede: qualquer resposta HTTP do Google prova DNS + conexão
     * segura + servidor vivos, mesmo que seja um erro de pedido sem chave.
     */
    public static DiagnosticoConexao.Resultado sondarHttpsGoogle(
            DiagnosticoConexao.StatusRede statusRede) {
        HttpURLConnection con = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models");
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("GET");
            con.setConnectTimeout(8000);
            con.setReadTimeout(12000);
            con.setRequestProperty("User-Agent", "MixVideo");
            int http = con.getResponseCode();
            return DiagnosticoConexao.sucesso(DiagnosticoConexao.Etapa.REDE, http,
                    "HTTPS do Google respondeu HTTP " + http + " (DNS e conexão segura OK)");
        } catch (Exception e) {
            return DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.REDE, e, statusRede);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /**
     * Etapa chave: lista os modelos com a chave no cabeçalho. HTTP 200 =
     * chave aceita; qualquer outro código é classificado com o corpo real.
     */
    public static DiagnosticoConexao.Resultado testarChave(String chave,
                                                           DiagnosticoConexao.StatusRede statusRede) {
        HttpURLConnection con = null;
        try {
            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models");
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("GET");
            con.setConnectTimeout(8000);
            con.setReadTimeout(15000);
            con.setRequestProperty("x-goog-api-key", chave);
            con.setRequestProperty("User-Agent", "MixVideo");
            int http = con.getResponseCode();
            String resposta = lerTudo(http >= 400 ? con.getErrorStream() : con.getInputStream());
            if (http >= 200 && http < 300) {
                return DiagnosticoConexao.sucesso(DiagnosticoConexao.Etapa.CHAVE, http,
                        "chave aceita pelo Google (lista de modelos respondeu HTTP " + http + ")");
            }
            return DiagnosticoConexao.classificarHttp(
                    DiagnosticoConexao.Etapa.CHAVE, http, resposta);
        } catch (Exception e) {
            return DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.CHAVE, e, statusRede);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static String mensagemErro(int http, String resposta) {
        return DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.VOZ, http, resposta).mensagemUsuario;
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

    // ---------- WAV mínimo (caso a resposta venha em WAV) ----------
    public static int taxaDoWav(byte[] wav) {
        if (!ehWav(wav) || wav.length < 28) return TAXA_PADRAO;
        int taxa = (wav[24] & 0xFF) | ((wav[25] & 0xFF) << 8)
                | ((wav[26] & 0xFF) << 16) | ((wav[27] & 0xFF) << 24);
        return (taxa >= 8000 && taxa <= 48000) ? taxa : TAXA_PADRAO;
    }

    public static byte[] extrairPcmDoWav(byte[] wav) {
        if (!ehWav(wav)) return wav;
        int i = 12;
        while (i + 8 <= wav.length) {
            String id = new String(wav, i, 4, StandardCharsets.US_ASCII);
            int tam = (wav[i + 4] & 0xFF) | ((wav[i + 5] & 0xFF) << 8)
                    | ((wav[i + 6] & 0xFF) << 16) | ((wav[i + 7] & 0xFF) << 24);
            if ("data".equals(id)) {
                int ini = i + 8;
                int fim = Math.min(wav.length, ini + Math.max(0, tam));
                byte[] pcm = new byte[fim - ini];
                System.arraycopy(wav, ini, pcm, 0, pcm.length);
                return pcm;
            }
            i += 8 + tam + (tam % 2);
        }
        return wav;
    }
}
