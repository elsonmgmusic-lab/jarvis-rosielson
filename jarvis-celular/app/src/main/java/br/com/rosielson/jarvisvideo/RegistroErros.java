package br.com.rosielson.jarvisvideo;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Registro local de erros do app (arquivo interno, para o Rosielson copiar e enviar). */
public final class RegistroErros {

    private RegistroErros() {}

    public static File arquivo(Context ctx) {
        return new File(ctx.getFilesDir(), "erros-jarvis.txt");
    }

    public static void registrar(Context ctx, String onde, Throwable t) {
        try {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            String texto = "\n==== " + new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date())
                    + " — " + onde + " ====\n" + sw + "\n";
            try (FileOutputStream out = new FileOutputStream(arquivo(ctx), true)) {
                out.write(texto.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Linha de diagnóstico (escuta, voz, permissões): fica no mesmo arquivo
     * para o Rosielson copiar e enviar se algo não funcionar no aparelho.
     * O arquivo é cortado quando passa de ~200 KB, guardando o trecho final.
     */
    public static void evento(Context ctx, String onde, String mensagem) {
        try {
            File f = arquivo(ctx);
            if (f.exists() && f.length() > 200_000) {
                String ultimos = lerUltimos(ctx);
                try (FileOutputStream out = new FileOutputStream(f, false)) {
                    out.write(ultimos.getBytes(StandardCharsets.UTF_8));
                }
            }
            String linha = "[" + new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date())
                    + "] " + onde + ": " + mensagem + "\n";
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write(linha.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    /** Instala o registrador global: qualquer crash fica gravado antes de o app fechar. */
    public static void instalar(Context ctx) {
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler anterior = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, erro) -> {
            registrar(app, "crash na thread " + thread.getName(), erro);
            if (anterior != null) anterior.uncaughtException(thread, erro);
        });
    }

    public static String lerUltimos(Context ctx) {
        try {
            File f = arquivo(ctx);
            if (!f.exists()) return "";
            byte[] dados = new byte[(int) Math.min(f.length(), 20000)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                long pular = Math.max(0, f.length() - dados.length);
                long pulado = 0;
                while (pulado < pular) {
                    long n = in.skip(pular - pulado);
                    if (n <= 0) break;
                    pulado += n;
                }
                int lidos = 0;
                while (lidos < dados.length) {
                    int n = in.read(dados, lidos, dados.length - lidos);
                    if (n < 0) break;
                    lidos += n;
                }
                return new String(dados, 0, lidos, StandardCharsets.UTF_8);
            }
        } catch (Throwable t) {
            return "";
        }
    }
}
