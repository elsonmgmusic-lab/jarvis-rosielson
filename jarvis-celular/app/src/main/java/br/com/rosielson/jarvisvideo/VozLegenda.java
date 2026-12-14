package br.com.rosielson.jarvisvideo;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Transcrição local com Vosk (modelo pequeno de português, baixado na
 * primeira utilização) gerando palavras com tempo para a legenda karaokê.
 */
public class VozLegenda {

    private static final String URL_MODELO = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip";
    private static final String NOME_MODELO = "vosk-model-small-pt-0.3";

    public interface Retorno {
        void progresso(int porcentagem, String etapa);
        void pronto(List<Legenda.Palavra> palavras);
        void erro(String mensagem);
    }

    private final Context ctx;

    public VozLegenda(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    public File pastaModelo() {
        return new File(ctx.getFilesDir(), NOME_MODELO);
    }

    public boolean modeloPronto() {
        File m = pastaModelo();
        if (!m.isDirectory()) return false;
        for (String obrigatorio : ModeloVosk.ARQUIVOS_OBRIGATORIOS) {
            File f = new File(m, obrigatorio);
            if (!f.isFile() || f.length() <= 0) return false;
        }
        return true;
    }

    /** Apaga um modelo quebrado/incompleto para baixar de novo do zero. */
    public void apagarModeloQuebrado() {
        apagarRecursivo(pastaModelo());
        apagarRecursivo(new File(ctx.getFilesDir(), NOME_MODELO + "-temp"));
        new File(ctx.getCacheDir(), "modelo-pt.zip").delete();
        new File(ctx.getCacheDir(), "modelo-pt.zip.part").delete();
    }

    private static void apagarRecursivo(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] filhos = f.listFiles();
            if (filhos != null) for (File filho : filhos) apagarRecursivo(filho);
        }
        f.delete();
    }

    /** Garante o modelo (baixa ~32 MB na primeira vez). Roda em thread própria. */
    public void garantirModelo(Retorno retorno, Runnable aoPronto) {
        if (modeloPronto()) { aoPronto.run(); return; }
        new Thread(() -> {
            String ultimoMotivo = "falha desconhecida";
            for (int tentativa = 1; ModeloVosk.deveRetentar(tentativa); tentativa++) {
                try {
                    retorno.progresso(0, "Baixando o modelo de português (32 MB, só na primeira vez)"
                            + (tentativa > 1 ? " — tentativa " + tentativa : "") + "...");
                    File zip = new File(ctx.getCacheDir(), "modelo-pt.zip");
                    long contentLength = baixar(URL_MODELO, zip, retorno);
                    long baixado = zip.length();
                    if (!ModeloVosk.tamanhoConfere(baixado, contentLength)) {
                        ultimoMotivo = ModeloVosk.mensagemFalha("tamanho",
                                baixado + " de " + (contentLength > 0 ? contentLength : ModeloVosk.TAMANHO_ZIP_REFERENCIA) + " bytes");
                        zip.delete();
                        continue;
                    }
                    retorno.progresso(60, "Conferindo e descompactando o modelo...");
                    String motivo = instalarDoZip(zip);
                    zip.delete();
                    if (motivo != null) {
                        ultimoMotivo = motivo;
                        continue;
                    }
                    aoPronto.run();
                    return;
                } catch (Exception e) {
                    ultimoMotivo = ModeloVosk.mensagemFalha("rede",
                            e.getClass().getSimpleName()
                                    + (e.getMessage() != null ? ": " + e.getMessage() : ""));
                }
            }
            retorno.erro("Não consegui baixar o modelo de português: " + ultimoMotivo
                    + ". Confira a internet e tente de novo.");
        }).start();
    }

    /**
     * Valida o zip, extrai para uma pasta temporária, confere os
     * arquivos obrigatórios e testa abrir o modelo. Só então move para
     * o lugar final. Devolve null se instalou, ou o motivo real.
     */
    private String instalarDoZip(File zip) {
        File temp = new File(ctx.getFilesDir(), NOME_MODELO + "-temp");
        try {
            java.util.List<String> entradas = new java.util.ArrayList<>();
            try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip)) {
                java.util.Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) entradas.add(en.nextElement().getName());
            } catch (Exception e) {
                return ModeloVosk.mensagemFalha("zip", e.getClass().getSimpleName());
            }
            String raiz = ModeloVosk.raizNoZip(entradas);
            if (raiz == null) {
                return ModeloVosk.mensagemFalha("zip", "sem am/final.mdl");
            }
            apagarRecursivo(temp);
            temp.mkdirs();
            descompactar(zip, temp, raiz);
            java.util.List<String> relativos = new java.util.ArrayList<>();
            listarRelativos(temp, temp, relativos);
            String faltante = ModeloVosk.primeiroFaltante(relativos);
            if (faltante != null) {
                apagarRecursivo(temp);
                return ModeloVosk.mensagemFalha("arquivos", faltante);
            }
            // Teste de abertura de verdade antes de aceitar.
            try {
                Model teste = new Model(temp.getAbsolutePath());
                teste.close();
            } catch (Throwable t) {
                apagarRecursivo(temp);
                return ModeloVosk.mensagemFalha("abrir",
                        t.getClass().getSimpleName()
                                + (t.getMessage() != null ? ": " + t.getMessage() : ""));
            }
            apagarRecursivo(pastaModelo());
            if (!temp.renameTo(pastaModelo())) {
                // rename entre pastas pode falhar em alguns aparelhos: copia.
                copiarRecursivo(temp, pastaModelo());
                apagarRecursivo(temp);
            }
            return modeloPronto() ? null
                    : ModeloVosk.mensagemFalha("arquivos", ModeloVosk.primeiroFaltante(relativos));
        } catch (Exception e) {
            apagarRecursivo(temp);
            return ModeloVosk.mensagemFalha("zip", e.getClass().getSimpleName());
        }
    }

    private static void listarRelativos(File base, File atual, java.util.List<String> saida) {
        File[] filhos = atual.listFiles();
        if (filhos == null) return;
        for (File f : filhos) {
            if (f.isDirectory()) {
                listarRelativos(base, f, saida);
            } else {
                saida.add(base.toURI().relativize(f.toURI()).getPath());
            }
        }
    }

    private static void copiarRecursivo(File origem, File destino) throws Exception {
        if (origem.isDirectory()) {
            destino.mkdirs();
            File[] filhos = origem.listFiles();
            if (filhos != null) {
                for (File f : filhos) copiarRecursivo(f, new File(destino, f.getName()));
            }
        } else {
            try (InputStream in = new BufferedInputStream(new FileInputStream(origem));
                 FileOutputStream out = new FileOutputStream(destino)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
    }

    /** Baixa para .part e só renomeia no fim; devolve o Content-Length (-1 se desconhecido). */
    private long baixar(String url, File destino, Retorno retorno) throws Exception {
        File parcial = new File(destino.getAbsolutePath() + ".part");
        java.net.HttpURLConnection conexao =
                (java.net.HttpURLConnection) new URL(url).openConnection();
        conexao.setConnectTimeout(15_000);
        conexao.setReadTimeout(30_000);
        long total = conexao.getContentLengthLong();
        long referencia = total > 0 ? total : ModeloVosk.TAMANHO_ZIP_REFERENCIA;
        try (InputStream in = new BufferedInputStream(conexao.getInputStream());
             FileOutputStream out = new FileOutputStream(parcial)) {
            byte[] buf = new byte[65536];
            long lido = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                lido += n;
                retorno.progresso((int) Math.min(59, lido * 60 / referencia), null);
            }
        } finally {
            conexao.disconnect();
        }
        if (!parcial.renameTo(destino)) {
            copiarRecursivo(parcial, destino);
            parcial.delete();
        }
        return total;
    }

    /** Extrai só o conteúdo sob a raiz do modelo, sem o prefixo. */
    private void descompactar(File zip, File destinoDir, String raiz) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry entrada;
            byte[] buf = new byte[65536];
            while ((entrada = zis.getNextEntry()) != null) {
                String nome = entrada.getName().replace('\\', '/');
                if (!nome.startsWith(raiz)) continue;
                String relativo = nome.substring(raiz.length());
                if (relativo.isEmpty() || relativo.contains("..")) continue;
                File alvo = new File(destinoDir, relativo);
                if (entrada.isDirectory()) { alvo.mkdirs(); continue; }
                File pai = alvo.getParentFile();
                if (pai != null) pai.mkdirs();
                try (FileOutputStream out = new FileOutputStream(alvo)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
        }
    }

    /** Transcreve o áudio cru (s16le 16 kHz mono) e devolve as palavras com tempo. */
    public void transcrever(File audioCru, double duracaoSegundos, Retorno retorno) {
        new Thread(() -> {
            try {
                retorno.progresso(0, "Ouvindo o vídeo e escrevendo a legenda...");
                List<Legenda.Palavra> palavras = new ArrayList<>();
                Model modelo = new Model(pastaModelo().getAbsolutePath());
                Recognizer rec = new Recognizer(modelo, 16000f);
                rec.setWords(true);
                long totalBytes = audioCru.length();
                long lidos = 0;
                try (InputStream in = new BufferedInputStream(new FileInputStream(audioCru))) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (rec.acceptWaveForm(buf, n)) {
                            coletar(rec.getResult(), palavras);
                        }
                        lidos += n;
                        if (totalBytes > 0) retorno.progresso((int) Math.min(99, lidos * 100 / totalBytes), null);
                    }
                }
                coletar(rec.getFinalResult(), palavras);
                rec.close();
                modelo.close();
                if (palavras.isEmpty()) {
                    retorno.erro("Não entendi fala nesse vídeo. Confira se o áudio está audível.");
                    return;
                }
                retorno.progresso(100, null);
                retorno.pronto(palavras);
            } catch (Exception e) {
                retorno.erro("A transcrição falhou. Tente de novo; se continuar, me avise.");
            }
        }).start();
    }

    private void coletar(String json, List<Legenda.Palavra> palavras) {
        try {
            JSONObject obj = new JSONObject(json);
            JSONArray arr = obj.optJSONArray("result");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject w = arr.getJSONObject(i);
                String texto = w.optString("word", "").trim();
                if (texto.isEmpty()) continue;
                palavras.add(new Legenda.Palavra(texto, w.optDouble("start", 0), w.optDouble("end", 0)));
            }
        } catch (Exception ignored) {}
    }
}
