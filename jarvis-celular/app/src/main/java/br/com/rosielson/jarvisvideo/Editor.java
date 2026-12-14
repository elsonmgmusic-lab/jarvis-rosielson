package br.com.rosielson.jarvisvideo;

import android.content.Context;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.StreamInformation;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Operações de edição com ffmpeg (local, no aparelho). */
public class Editor {

    public interface Retorno {
        void progresso(int porcentagem, String etapa);
        void pronto(File arquivo, String mensagem);
        void erro(String mensagem);
    }

    private static final String COD_VIDEO = "-c:v libx264 -preset veryfast -crf 20 -pix_fmt yuv420p";
    private static final String COD_AUDIO = "-c:a aac -b:a 128k -ar 48000";

    private final Context ctx;
    private double duracaoAtual = 0;
    private Retorno retornoAtual;
    private boolean ffmpegPronto = false;
    private String erroFfmpeg = null;

    public Editor(Context ctx) {
        // Nada de FFmpegKit aqui: o motor de vídeo só carrega no primeiro uso,
        // para a abertura do app nunca depender das bibliotecas nativas.
        this.ctx = ctx.getApplicationContext();
    }

    /** Carrega o FFmpegKit na primeira utilização. Retorna null se ok, ou a mensagem do erro. */
    private String garantirFfmpeg() {
        if (ffmpegPronto) return null;
        if (erroFfmpeg != null) return erroFfmpeg;
        try {
            FFmpegKitConfig.enableStatisticsCallback(statistics -> {
                Retorno r = retornoAtual;
                if (r != null && duracaoAtual > 0) {
                    int pct = (int) Math.min(99, statistics.getTime() * 100.0 / (duracaoAtual * 1000.0));
                    r.progresso(Math.max(0, pct), null);
                }
            });
            ffmpegPronto = true;
            return null;
        } catch (Throwable t) {
            erroFfmpeg = "O motor de vídeo não conseguiu iniciar neste aparelho. "
                    + "Detalhe técnico: " + t;
            return erroFfmpeg;
        }
    }

    public static class Info {
        public double duracao;
        public int largura;
        public int altura;
        public boolean temAudio;
    }

    public Info info(File arquivo) {
        Info info = new Info();
        if (garantirFfmpeg() != null) return info;
        MediaInformation mi;
        try {
            mi = FFprobeKit.getMediaInformation(arquivo.getAbsolutePath()).getMediaInformation();
        } catch (Throwable t) {
            return info;
        }
        if (mi != null) {
            try { info.duracao = Double.parseDouble(mi.getDuration()); } catch (Exception ignored) {}
            for (StreamInformation s : mi.getStreams()) {
                if ("video".equals(s.getType())) {
                    if (s.getWidth() != null) info.largura = s.getWidth().intValue();
                    if (s.getHeight() != null) info.altura = s.getHeight().intValue();
                } else if ("audio".equals(s.getType())) {
                    info.temAudio = true;
                }
            }
        }
        return info;
    }

    private File saida(String nome) {
        File dir = new File(ctx.getCacheDir(), "trabalho");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, nome);
    }

    private void executar(String comando, double duracaoRef, Retorno retorno, File destino, String msgPronto) {
        String erro = garantirFfmpeg();
        if (erro != null) { retorno.erro(erro); return; }
        duracaoAtual = duracaoRef;
        retornoAtual = retorno;
        FFmpegKit.executeAsync(comando, session -> {
            retornoAtual = null;
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                retorno.progresso(100, null);
                retorno.pronto(destino, msgPronto);
            } else {
                retorno.erro("O ffmpeg não conseguiu terminar essa etapa. Tente de novo ou use outro vídeo.");
            }
        });
    }

    /** Etapa 1 da detecção: roda o silencedetect e devolve o log (síncrono, rápido). */
    public String detectarSilencios(File entrada) {
        if (garantirFfmpeg() != null) return "";
        try {
            FFmpegSession s = FFmpegKit.execute(String.format(Locale.US,
                    "-y -i \"%s\" -af silencedetect=noise=-35dB:d=0.35 -f null -", entrada.getAbsolutePath()));
            return s.getAllLogsAsString();
        } catch (Throwable t) {
            return "";
        }
    }

    public void tirarPausas(File entrada, Retorno retorno) {
        Info info = info(entrada);
        if (!info.temAudio) { retorno.erro("Esse vídeo não tem áudio, não dá para detectar pausas."); return; }
        retorno.progresso(2, "Procurando as pausas no áudio...");
        new Thread(() -> {
            String log = detectarSilencios(entrada);
            List<Silencio.Trecho> silencios = Silencio.lerSilencios(log, info.duracao);
            List<Silencio.Trecho> manter = Silencio.trechosParaManter(silencios, info.duracao, 0.15, 0.35);
            double removido = Silencio.totalRemovido(manter, info.duracao);
            if (manter.isEmpty() || removido < 0.2) {
                retorno.erro("Não achei pausas para tirar nesse vídeo (o áudio parece contínuo).");
                return;
            }
            File destino = saida("sem-pausas-" + System.currentTimeMillis() + ".mp4");
            String cmd = String.format(Locale.US,
                    "-y -i \"%s\" -filter_complex \"%s\" -map \"[vout]\" -map \"[aout]\" %s %s -movflags +faststart \"%s\"",
                    entrada.getAbsolutePath(), Silencio.filtroConcat(manter), COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
            retorno.progresso(5, "Tirando as pausas...");
            executar(cmd, info.duracao, retorno, destino,
                    String.format(Locale.US, "Pausas tiradas: saíram %.1f segundos de silêncio.", removido));
        }).start();
    }

    public void editarSemLegenda(File entrada, Retorno retorno) {
        // Pausas + áudio melhorado numa passada só
        Info info = info(entrada);
        if (!info.temAudio) { retorno.erro("Esse vídeo não tem áudio."); return; }
        retorno.progresso(2, "Procurando as pausas no áudio...");
        new Thread(() -> {
            String log = detectarSilencios(entrada);
            List<Silencio.Trecho> silencios = Silencio.lerSilencios(log, info.duracao);
            List<Silencio.Trecho> manter = Silencio.trechosParaManter(silencios, info.duracao, 0.15, 0.35);
            double removido = Silencio.totalRemovido(manter, info.duracao);
            File destino = saida("editado-" + System.currentTimeMillis() + ".mp4");
            String cmd;
            if (manter.isEmpty() || removido < 0.2) {
                cmd = String.format(Locale.US,
                        "-y -i \"%s\" -af loudnorm=I=-16:TP=-1.5:LRA=11 %s %s -movflags +faststart \"%s\"",
                        entrada.getAbsolutePath(), COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
            } else {
                cmd = String.format(Locale.US,
                        "-y -i \"%s\" -filter_complex \"%s;[aout]loudnorm=I=-16:TP=-1.5:LRA=11[afinal]\" -map \"[vout]\" -map \"[afinal]\" %s %s -movflags +faststart \"%s\"",
                        entrada.getAbsolutePath(), Silencio.filtroConcat(manter), COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
            }
            retorno.progresso(5, "Editando (pausas + áudio)...");
            executar(cmd, info.duracao, retorno, destino,
                    "Edição pronta, sem legenda. Assista e, se aprovar, toque em Colocar legenda.");
        }).start();
    }

    public void melhorarAudio(File entrada, Retorno retorno) {
        Info info = info(entrada);
        if (!info.temAudio) { retorno.erro("Esse vídeo não tem áudio."); return; }
        File destino = saida("audio-" + System.currentTimeMillis() + ".mp4");
        String cmd = String.format(Locale.US,
                "-y -i \"%s\" -c:v copy -af loudnorm=I=-16:TP=-1.5:LRA=11 %s -movflags +faststart \"%s\"",
                entrada.getAbsolutePath(), COD_AUDIO, destino.getAbsolutePath());
        executar(cmd, info.duracao, retorno, destino, "Áudio normalizado (volume equilibrado).");
    }

    public void cortar(File entrada, double inicio, double fim, boolean manterSoTrecho, Retorno retorno) {
        Info info = info(entrada);
        if (inicio < 0 || fim <= inicio || fim > info.duracao + 0.5) {
            retorno.erro("Tempos inválidos. Confira o início e o fim (ex.: 0:10 e 0:25).");
            return;
        }
        fim = Math.min(fim, info.duracao);
        File destino = saida("corte-" + System.currentTimeMillis() + ".mp4");
        String cmd;
        if (manterSoTrecho) {
            cmd = String.format(Locale.US,
                    "-y -i \"%s\" -ss %.3f -to %.3f %s %s -movflags +faststart \"%s\"",
                    entrada.getAbsolutePath(), inicio, fim, COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
        } else {
            java.util.List<Silencio.Trecho> manter = new java.util.ArrayList<>();
            if (inicio > 0.05) manter.add(new Silencio.Trecho(0, inicio));
            if (fim < info.duracao - 0.05) manter.add(new Silencio.Trecho(fim, info.duracao));
            if (manter.isEmpty()) { retorno.erro("Esse corte tiraria o vídeo inteiro."); return; }
            cmd = String.format(Locale.US,
                    "-y -i \"%s\" -filter_complex \"%s\" -map \"[vout]\" -map \"[aout]\" %s %s -movflags +faststart \"%s\"",
                    entrada.getAbsolutePath(), Silencio.filtroConcat(manter), COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
        }
        executar(cmd, info.duracao, retorno, destino, manterSoTrecho ? "Trecho mantido." : "Trecho removido.");
    }

    public void previaLeve(File entrada, Retorno retorno) {
        Info info = info(entrada);
        File destino = saida("previa-" + System.currentTimeMillis() + ".mp4");
        String cmd = String.format(Locale.US,
                "-y -i \"%s\" -vf \"scale='if(gt(ih,720),-2,iw)':'if(gt(ih,720),720,ih)'\" -c:v libx264 -preset veryfast -crf 28 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart \"%s\"",
                entrada.getAbsolutePath(), destino.getAbsolutePath());
        executar(cmd, info.duracao, retorno, destino, "Prévia leve pronta (720p).");
    }

    /** Extrai o áudio cru 16 kHz mono para a transcrição (síncrono). */
    public File extrairAudioCru(File entrada) {
        if (garantirFfmpeg() != null) return null;
        File destino = saida("audio-cru.raw");
        try {
            FFmpegSession s = FFmpegKit.execute(String.format(Locale.US,
                    "-y -i \"%s\" -vn -ac 1 -ar 16000 -f s16le \"%s\"", entrada.getAbsolutePath(), destino.getAbsolutePath()));
            return ReturnCode.isSuccess(s.getReturnCode()) ? destino : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public void queimarLegenda(File entrada, File arquivoAss, File pastaFontes, Retorno retorno) {
        Info info = info(entrada);
        File destino = saida("legendado-" + System.currentTimeMillis() + ".mp4");
        String ass = arquivoAss.getAbsolutePath().replace("'", "\\'");
        String fontes = pastaFontes.getAbsolutePath().replace("'", "\\'");
        String cmd = String.format(Locale.US,
                "-y -i \"%s\" -vf \"subtitles='%s':fontsdir='%s'\" %s %s -movflags +faststart \"%s\"",
                entrada.getAbsolutePath(), ass, fontes, COD_VIDEO, COD_AUDIO, destino.getAbsolutePath());
        executar(cmd, info.duracao, retorno, destino, "Legenda colocada (branca, ficando amarela na fala).");
    }

    public File arquivoTrabalho(String nome) { return saida(nome); }
}
