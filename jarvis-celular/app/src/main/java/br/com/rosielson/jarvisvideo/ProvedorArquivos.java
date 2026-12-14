package br.com.rosielson.jarvisvideo;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Provedor mínimo de arquivos para a auto-atualização: entrega ao
 * instalador do Android o APK baixado (cacheDir/atualizacoes) sem
 * expor o caminho real — equivalente simples ao FileProvider,
 * sem depender do AndroidX.
 *
 * Quem for abrir a Uri (ex.: Intent de instalação) precisa incluir
 * Intent.FLAG_GRANT_READ_URI_PERMISSION para o instalador poder ler.
 * Somente leitura e somente nome simples de arquivo (sem pastas),
 * para não haver fuga de caminho (path traversal).
 */
public class ProvedorArquivos extends ContentProvider {

    public static final String AUTORIDADE = "br.com.rosielson.jarvisvideo.arquivos";

    /** Monta a Uri content:// de um arquivo servido por este provedor. */
    public static Uri uriPara(Context ctx, File arquivo) {
        return Uri.parse("content://" + AUTORIDADE + "/arquivos/" + Uri.encode(arquivo.getName()));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || mode.contains("w")) {
            throw new FileNotFoundException("somente leitura");
        }
        File arquivo = resolver(uri);
        if (arquivo == null) throw new FileNotFoundException("arquivo não encontrado");
        return ParcelFileDescriptor.open(arquivo, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String nome = nomeSimples(uri);
        if (nome != null && nome.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
            return "application/vnd.android.package-archive";
        }
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projecao, String selecao,
                        String[] argumentosSelecao, String ordem) {
        File arquivo = resolver(uri);
        if (arquivo == null) return null;
        MatrixCursor cursor = new MatrixCursor(
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        cursor.addRow(new Object[]{arquivo.getName(), arquivo.length()});
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues valores) {
        throw new UnsupportedOperationException("somente leitura");
    }

    @Override
    public int update(Uri uri, ContentValues valores, String selecao, String[] argumentosSelecao) {
        throw new UnsupportedOperationException("somente leitura");
    }

    @Override
    public int delete(Uri uri, String selecao, String[] argumentosSelecao) {
        throw new UnsupportedOperationException("somente leitura");
    }

    // ---------- resolução segura do nome ----------

    /** Nome simples do arquivo (último segmento), sem pastas nem "..". */
    private String nomeSimples(Uri uri) {
        if (uri == null) return null;
        String nome = uri.getLastPathSegment();
        if (nome == null || nome.isEmpty()) return null;
        if (nome.contains("/") || nome.contains("\\") || nome.contains("..")) return null;
        if (!nome.equals(new File(nome).getName())) return null;
        return nome;
    }

    /** Procura o arquivo em cacheDir/atualizacoes e depois em filesDir. */
    private File resolver(Uri uri) {
        String nome = nomeSimples(uri);
        if (nome == null || getContext() == null) return null;
        File emAtualizacoes = new File(new File(getContext().getCacheDir(), "atualizacoes"), nome);
        if (emAtualizacoes.isFile()) return emAtualizacoes;
        File emArquivos = new File(getContext().getFilesDir(), nome);
        if (emArquivos.isFile()) return emArquivos;
        return null;
    }
}
