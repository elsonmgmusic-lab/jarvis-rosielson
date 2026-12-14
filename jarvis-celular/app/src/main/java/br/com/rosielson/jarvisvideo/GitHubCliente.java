package br.com.rosielson.jarvisvideo;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GitHub em Java puro (HttpURLConnection, sem Android): lê os commits
 * recentes dos projetos do Rosielson e a última release (para a
 * auto-atualização), e resume em linguagem falada simples.
 */
public final class GitHubCliente {

    private GitHubCliente() {}

    public static final String DONO = "elsonmgmusic-lab";
    public static final String[] REPOSITORIOS = {
            "Assistencia-UNI", "jarvis-rosielson", "lvmotos-site", "lanmix-tv"
    };

    public static class Commit {
        public String mensagem = "";
        public String autor = "";
        public String dataIso = "";
    }

    public static class Release {
        public String tag = "";
        public String nomeAsset = "";
        public String urlApk = "";
        /** URL da API do asset (download autenticado; necessário se o repositório ficar privado). */
        public String urlAssetApi = "";
    }

    /** Erro do GitHub com o código HTTP e uma mensagem amigável para falar. */
    public static class ErroGithub extends Exception {
        public final int http;

        public ErroGithub(int http) {
            super(mensagemAmigavel(http));
            this.http = http;
        }

        public ErroGithub(int http, String mensagem) {
            super(mensagem);
            this.http = http;
        }
    }

    public static String mensagemAmigavel(int http) {
        switch (http) {
            case 401:
                return "O GitHub recusou o token. Confira se o token de leitura foi colado certo na tela.";
            case 403:
                return "O GitHub limitou as consultas por agora. Tente de novo daqui a pouco.";
            case 404:
                return "Não encontrei isso no GitHub: o repositório ou a versão não existe.";
            case 0:
                return "Sem conexão com o GitHub agora. Confira a internet e tente de novo.";
            default:
                return "O GitHub respondeu com erro " + http + ". Tente de novo daqui a pouco.";
        }
    }

    // ---------- leitura dos JSONs da API ----------

    /** Lê a lista de commits do JSON de /repos/{dono}/{repo}/commits (array na raiz). */
    public static List<Commit> lerCommits(String json) {
        List<Commit> commits = new ArrayList<>();
        if (json == null) return commits;
        try {
            for (Object item : JsonMini.lerLista(json)) {
                Map<String, Object> obj = JsonMini.mapa(item);
                if (obj == null) continue;
                Map<String, Object> commit = JsonMini.campoMapa(obj, "commit");
                if (commit == null) continue;
                Commit c = new Commit();
                String msg = JsonMini.campoTexto(commit, "message");
                c.mensagem = msg == null ? "" : primeiraLinha(msg);
                Map<String, Object> autor = JsonMini.campoMapa(commit, "author");
                if (autor != null) {
                    String nome = JsonMini.campoTexto(autor, "name");
                    c.autor = nome == null ? "" : nome;
                    String data = JsonMini.campoTexto(autor, "date");
                    c.dataIso = data == null ? "" : data;
                }
                if (c.autor.isEmpty()) {
                    Map<String, Object> autorTopo = JsonMini.campoMapa(obj, "author");
                    String login = autorTopo == null ? null : JsonMini.campoTexto(autorTopo, "login");
                    if (login != null) c.autor = login;
                }
                commits.add(c);
            }
        } catch (JsonMini.ErroJson e) {
            return commits;
        }
        return commits;
    }

    /** Resumo falado curto dos commits recentes de um repositório. */
    public static String resumirCommits(String repositorio, List<Commit> commits) {
        String repo = repositorio == null || repositorio.isEmpty() ? "projeto" : repositorio;
        if (commits == null || commits.isEmpty()) {
            return "No " + repo + ", não achei commits recentes, Rosielson.";
        }
        Commit ultimo = commits.get(0);
        StringBuilder sb = new StringBuilder("No ").append(repo)
                .append(", o último commit foi \"").append(semPontoFinal(ultimo.mensagem)).append('"');
        if (!ultimo.autor.isEmpty()) sb.append(" de ").append(ultimo.autor);
        sb.append('.');
        int antes = Math.min(commits.size() - 1, 2);
        if (antes > 0) {
            sb.append(" Antes: ");
            for (int i = 1; i <= antes; i++) {
                if (i > 1) sb.append("; ");
                Commit c = commits.get(i);
                sb.append('"').append(semPontoFinal(c.mensagem)).append('"');
                if (!c.autor.isEmpty()) sb.append(" de ").append(c.autor);
            }
            sb.append('.');
        }
        return sb.toString();
    }

    /** Lê a última release do JSON de /releases/latest (tag + asset .apk). */
    public static Release lerRelease(String json) {
        Release r = new Release();
        if (json == null) return r;
        try {
            Map<String, Object> obj = JsonMini.lerObjeto(json);
            String tag = JsonMini.campoTexto(obj, "tag_name");
            r.tag = tag == null ? "" : tag;
            List<Object> assets = JsonMini.campoLista(obj, "assets");
            if (assets != null) {
                for (Object item : assets) {
                    Map<String, Object> asset = JsonMini.mapa(item);
                    if (asset == null) continue;
                    String nome = JsonMini.campoTexto(asset, "name");
                    if (nome != null && nome.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
                        r.nomeAsset = nome;
                        String url = JsonMini.campoTexto(asset, "browser_download_url");
                        r.urlApk = url == null ? "" : url;
                        String api = JsonMini.campoTexto(asset, "url");
                        r.urlAssetApi = api == null ? "" : api;
                        break;
                    }
                }
            }
        } catch (JsonMini.ErroJson e) {
            return r;
        }
        return r;
    }

    /** Compara versões ("v2.0.0" x "1.5.0"): positivo se a é maior, negativo se menor. */
    public static int compararVersoes(String a, String b) {
        int[] va = partesVersao(a);
        int[] vb = partesVersao(b);
        int n = Math.max(va.length, vb.length);
        for (int i = 0; i < n; i++) {
            int x = i < va.length ? va[i] : 0;
            int y = i < vb.length ? vb[i] : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    private static int[] partesVersao(String v) {
        if (v == null) return new int[0];
        String t = v.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        String[] partes = t.split("\\.");
        int[] numeros = new int[partes.length];
        for (int i = 0; i < partes.length; i++) {
            String digitos = partes[i].replaceAll("^(\\d+).*", "$1");
            try {
                numeros[i] = digitos.isEmpty() ? 0 : Integer.parseInt(digitos);
            } catch (NumberFormatException e) {
                numeros[i] = 0;
            }
        }
        return numeros;
    }

    // ---------- chamadas à API ----------

    /** Busca os commits recentes de um repositório do Rosielson. */
    public static List<Commit> buscarCommits(String token, String repositorio, int limite)
            throws Exception {
        int perPage = Math.max(1, Math.min(100, limite));
        String url = "https://api.github.com/repos/" + DONO + "/" + repositorio
                + "/commits?per_page=" + perPage;
        return lerCommits(getJson(token, url));
    }

    /**
     * URL de download do APK da release: com token salvo, usa a URL da
     * API (download autenticado — funciona com o repositório público
     * ou privado); sem token, a URL pública do navegador.
     */
    public static String urlDownloadApk(Release release, String token) {
        if (release == null) return "";
        boolean temToken = token != null && !token.trim().isEmpty();
        if (temToken && release.urlAssetApi != null && !release.urlAssetApi.isEmpty()) {
            return release.urlAssetApi;
        }
        return release.urlApk == null ? "" : release.urlApk;
    }

    /** Busca a última release de um repositório do Rosielson. */
    public static Release buscarUltimaRelease(String token, String repositorio) throws Exception {
        String url = "https://api.github.com/repos/" + DONO + "/" + repositorio
                + "/releases/latest";
        return lerRelease(getJson(token, url));
    }

    private static String getJson(String token, String url) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "Mix");
            if (token != null && !token.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token.trim());
            }
            int http = conn.getResponseCode();
            if (http != 200) throw new ErroGithub(http);
            try (InputStream in = conn.getInputStream();
                 BufferedReader br = new BufferedReader(
                         new InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String linha;
                while ((linha = br.readLine()) != null) sb.append(linha).append('\n');
                return sb.toString();
            }
        } catch (ErroGithub e) {
            throw e;
        } catch (Exception e) {
            throw new ErroGithub(0);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String primeiraLinha(String msg) {
        String t = msg.trim();
        int quebra = t.indexOf('\n');
        if (quebra >= 0) t = t.substring(0, quebra).trim();
        return t;
    }

    private static String semPontoFinal(String msg) {
        String t = msg == null ? "" : msg.trim();
        while (t.endsWith(".")) t = t.substring(0, t.length() - 1).trim();
        return t;
    }
}
