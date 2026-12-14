package br.com.rosielson.jarvisvideo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON mínimo em Java puro (sem depender do org.json do Android), para a
 * lógica da sessão Live e da conversa por texto ser testável na JVM.
 *
 * Leitura: objetos viram Map<String,Object>, listas viram List<Object>,
 * números viram Double, textos String, true/false Boolean, null vira null.
 * Escrita: escapar() e os ajudantes de montagem usados pelo protocolo.
 */
public final class JsonMini {

    private JsonMini() {}

    public static class ErroJson extends Exception {
        public ErroJson(String msg) { super(msg); }
    }

    // ---------- escrita ----------

    public static String escapar(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Valor JSON como texto: String vira "...", número/boolean/null direto. */
    public static String valor(Object v) {
        if (v == null) return "null";
        if (v instanceof String) return "\"" + escapar((String) v) + "\"";
        if (v instanceof Boolean) return v.toString();
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
            return Double.toString(d);
        }
        if (v instanceof Map) {
            StringBuilder sb = new StringBuilder("{");
            boolean primeiro = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!primeiro) sb.append(',');
                primeiro = false;
                sb.append('"').append(escapar(String.valueOf(e.getKey()))).append("\":")
                        .append(valor(e.getValue()));
            }
            return sb.append('}').toString();
        }
        if (v instanceof List) {
            StringBuilder sb = new StringBuilder("[");
            boolean primeiro = true;
            for (Object item : (List<?>) v) {
                if (!primeiro) sb.append(',');
                primeiro = false;
                sb.append(valor(item));
            }
            return sb.append(']').toString();
        }
        return "\"" + escapar(String.valueOf(v)) + "\"";
    }

    // ---------- leitura ----------

    public static Object ler(String json) throws ErroJson {
        if (json == null) throw new ErroJson("json nulo");
        Leitor leitor = new Leitor(json);
        Object v = leitor.lerValor();
        leitor.pularEspacos();
        if (!leitor.fim()) throw new ErroJson("sobrou texto depois do JSON na posição " + leitor.pos);
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> lerObjeto(String json) throws ErroJson {
        Object v = ler(json);
        if (v instanceof Map) return (Map<String, Object>) v;
        throw new ErroJson("o JSON não é um objeto");
    }

    /** Lê um JSON cuja raiz é uma lista (ex.: a resposta de /commits do GitHub). */
    @SuppressWarnings("unchecked")
    public static List<Object> lerLista(String json) throws ErroJson {
        Object v = ler(json);
        if (v instanceof List) return (List<Object>) v;
        throw new ErroJson("o JSON não é uma lista");
    }

    // Ajudantes de navegação (nunca lançam exceção: devolvem null/padrão)
    @SuppressWarnings("unchecked")
    public static Map<String, Object> mapa(Object v) {
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> lista(Object v) {
        return v instanceof List ? (List<Object>) v : null;
    }

    public static Map<String, Object> campoMapa(Map<String, Object> mapa, String campo) {
        return mapa == null ? null : mapa(mapa.get(campo));
    }

    public static List<Object> campoLista(Map<String, Object> mapa, String campo) {
        return mapa == null ? null : lista(mapa.get(campo));
    }

    public static String campoTexto(Map<String, Object> mapa, String campo) {
        if (mapa == null) return null;
        Object v = mapa.get(campo);
        return v instanceof String ? (String) v : null;
    }

    public static boolean campoBool(Map<String, Object> mapa, String campo, boolean padrao) {
        if (mapa == null) return padrao;
        Object v = mapa.get(campo);
        return v instanceof Boolean ? (Boolean) v : padrao;
    }

    public static Double campoNumero(Map<String, Object> mapa, String campo) {
        if (mapa == null) return null;
        Object v = mapa.get(campo);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            try { return Double.parseDouble(((String) v).trim().replace(',', '.')); }
            catch (NumberFormatException ignored) { return null; }
        }
        return null;
    }

    private static final class Leitor {
        private final String s;
        private int pos = 0;

        Leitor(String s) { this.s = s; }

        boolean fim() { return pos >= s.length(); }

        void pularEspacos() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
                else break;
            }
        }

        private char atual() throws ErroJson {
            if (fim()) throw new ErroJson("JSON terminou no meio");
            return s.charAt(pos);
        }

        Object lerValor() throws ErroJson {
            pularEspacos();
            char c = atual();
            switch (c) {
                case '{': return lerObjetoInterno();
                case '[': return lerListaInterna();
                case '"': return lerTexto();
                case 't': esperar("true"); return Boolean.TRUE;
                case 'f': esperar("false"); return Boolean.FALSE;
                case 'n': esperar("null"); return null;
                default: return lerNumero();
            }
        }

        private void esperar(String palavra) throws ErroJson {
            if (!s.startsWith(palavra, pos)) throw new ErroJson("esperava " + palavra + " na posição " + pos);
            pos += palavra.length();
        }

        private Map<String, Object> lerObjetoInterno() throws ErroJson {
            Map<String, Object> mapa = new LinkedHashMap<>();
            pos++; // {
            pularEspacos();
            if (!fim() && s.charAt(pos) == '}') { pos++; return mapa; }
            while (true) {
                pularEspacos();
                String chave = lerTexto();
                pularEspacos();
                if (atual() != ':') throw new ErroJson("esperava ':' na posição " + pos);
                pos++;
                mapa.put(chave, lerValor());
                pularEspacos();
                char c = atual();
                if (c == '}') { pos++; return mapa; }
                if (c != ',') throw new ErroJson("esperava ',' ou '}' na posição " + pos);
                pos++;
            }
        }

        private List<Object> lerListaInterna() throws ErroJson {
            List<Object> lista = new ArrayList<>();
            pos++; // [
            pularEspacos();
            if (!fim() && s.charAt(pos) == ']') { pos++; return lista; }
            while (true) {
                lista.add(lerValor());
                pularEspacos();
                char c = atual();
                if (c == ']') { pos++; return lista; }
                if (c != ',') throw new ErroJson("esperava ',' ou ']' na posição " + pos);
                pos++;
            }
        }

        private String lerTexto() throws ErroJson {
            if (atual() != '"') throw new ErroJson("esperava texto na posição " + pos);
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (fim()) throw new ErroJson("texto sem fechar");
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (fim()) throw new ErroJson("escape sem fechar");
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u': {
                            if (pos + 4 > s.length()) throw new ErroJson("\\u incompleto");
                            int codigo = Integer.parseInt(s.substring(pos, pos + 4), 16);
                            pos += 4;
                            // par de substituição (emoji etc.)
                            if (Character.isHighSurrogate((char) codigo)
                                    && pos + 6 <= s.length() && s.startsWith("\\u", pos)) {
                                int baixo = Integer.parseInt(s.substring(pos + 2, pos + 6), 16);
                                if (Character.isLowSurrogate((char) baixo)) {
                                    sb.append((char) codigo).append((char) baixo);
                                    pos += 6;
                                    break;
                                }
                            }
                            sb.append((char) codigo);
                            break;
                        }
                        default: throw new ErroJson("escape inválido: \\" + e);
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Double lerNumero() throws ErroJson {
            int inicio = pos;
            while (!fim()) {
                char c = s.charAt(pos);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') pos++;
                else break;
            }
            if (inicio == pos) throw new ErroJson("valor inválido na posição " + pos);
            try {
                return Double.parseDouble(s.substring(inicio, pos));
            } catch (NumberFormatException e) {
                throw new ErroJson("número inválido: " + s.substring(inicio, pos));
            }
        }
    }
}
