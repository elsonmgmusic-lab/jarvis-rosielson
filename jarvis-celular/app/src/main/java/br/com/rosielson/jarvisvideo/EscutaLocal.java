package br.com.rosielson.jarvisvideo;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;

/**
 * Escuta da conversa reserva com transcrição local (Vosk PT), sem depender
 * do serviço de reconhecimento do aparelho.
 *
 * Motivo (teste real 2026-12-13): no POCO dele o SpeechRecognizer do
 * Android detectava a voz (começo de fala + nível) mas devolvia resultado
 * vazio repetidamente — "escutei sua voz, mas não peguei as palavras".
 * Com o Vosk rodando no próprio aparelho, a captura é nossa: fonte
 * VOICE_RECOGNITION, ganho adaptativo, parciais ao vivo e troca
 * automática de fonte quando há voz presente mas nenhuma palavra sai.
 * O modelo é o mesmo da legenda (32 MB, baixado uma vez).
 */
public final class EscutaLocal {

    public interface Ouvinte {
        void aoPronto();
        void aoParcial(String texto);
        /** Fim de uma fala: texto pode vir vazio; houveVoz/pico dizem se havia voz. */
        void aoFinal(String texto, boolean houveVoz, double pico, String fonte);
        void aoNivel(double nivel);
        void aoErro(String motivo);
        void aoEvento(String descricao);
    }

    private static final int BYTES_LEITURA = AudioEntrada.BYTES_BLOCO_100MS;
    private static final long SILENCIO_FIM_FALA_MS = 1000;

    private final Ouvinte ouvinte;
    private final File pastaModelo;
    private final AudioEntrada.Ganho ganho = new AudioEntrada.Ganho();
    private final AudioEntrada.EstatisticasTurno stats = new AudioEntrada.EstatisticasTurno();
    private final AudioEntrada.ComparadorFontes comparadorFontes = new AudioEntrada.ComparadorFontes();
    private long ultimoAvisoVozBaixaMs = 0;

    private volatile boolean ativa = false;
    /** Apertar-para-falar: entrega uma fala (ou o prazo) e para sozinha. */
    private volatile boolean modoUmaFala = false;
    private volatile long prazoUmaFala = 0;
    private volatile int fonteAtual = AudioEntrada.ORDEM_FONTES[0];
    private volatile int taxaAtual = 16000;
    private volatile int geracao = 0;
    private Thread thread;
    private AudioRecord gravador;
    private Model modelo;
    private AcousticEchoCanceler canceladorEco;
    private NoiseSuppressor supressorRuido;
    private AutomaticGainControl controleGanho;

    public EscutaLocal(Ouvinte ouvinte, File pastaModelo) {
        this.ouvinte = ouvinte;
        this.pastaModelo = pastaModelo;
    }

    public boolean ativa() { return ativa; }
    public String fonteAtualNome() { return AudioEntrada.nomeFonte(fonteAtual); }

    public synchronized void iniciar() {
        modoUmaFala = false;
        iniciarInterno();
    }

    /** Uma fala só (apertar-para-falar): entrega o final e para; prazo sem fala também entrega. */
    public synchronized void iniciarUmaVez(long limiteMs) {
        modoUmaFala = true;
        prazoUmaFala = System.currentTimeMillis() + Math.max(3000, limiteMs);
        iniciarInterno();
    }

    private void iniciarInterno() {
        if (ativa) return;
        ativa = true;
        geracao++;
        int minhaGeracao = geracao;
        thread = new Thread(() -> laco(minhaGeracao), "escuta-local-vosk");
        thread.start();
    }

    public synchronized void parar() {
        ativa = false;
        modoUmaFala = false;
        geracao++;
        AudioRecord rec = gravador;
        if (rec != null) {
            try { rec.stop(); } catch (Exception ignored) {}
        }
    }

    /** Libera o modelo (chamado quando a tela é destruída). */
    public synchronized void liberar() {
        parar();
        if (modelo != null) {
            try { modelo.close(); } catch (Exception ignored) {}
            modelo = null;
        }
    }

    private void laco(int minhaGeracao) {
        Recognizer rec = null;
        try {
            if (modelo == null) {
                ouvinte.aoEvento("escuta local: carregando o modelo de português");
                modelo = new Model(pastaModelo.getAbsolutePath());
            }
            rec = new Recognizer(modelo, 16000f);
            AudioRecord grav = criarGravador();
            if (grav == null) {
                ouvinte.aoErro("microfone indisponível para a escuta local");
                return;
            }
            gravador = grav;
            ligarEfeitos(grav.getAudioSessionId());
            grav.startRecording();
            ouvinte.aoEvento("escuta local ligada: fonte=" + AudioEntrada.nomeFonte(fonteAtual)
                    + " taxa=" + taxaAtual + " Hz");
            ouvinte.aoPronto();

            int bytesLeitura = taxaAtual == 48000 ? BYTES_LEITURA * 3 : BYTES_LEITURA;
            byte[] leitura = new byte[bytesLeitura];
            String parcialAtual = "";
            long ultimaVozEm = System.currentTimeMillis();
            int vaziosSeguidos = 0;

            while (ativa && geracao == minhaGeracao) {
                int n = grav.read(leitura, 0, leitura.length);
                if (n <= 0) {
                    dormir(20);
                    continue;
                }
                byte[] bruto = n == leitura.length ? leitura
                        : java.util.Arrays.copyOf(leitura, n);
                byte[] pcm16 = taxaAtual == 48000
                        ? AudioEntrada.reamostrar48para16(bruto) : bruto;
                if (!AudioEntrada.blocoValido(pcm16)) continue;
                stats.registrar(pcm16);
                byte[] comGanho = ganho.aplicar(pcm16);
                stats.registrarPosGanho(comGanho);
                double nivel = LiveProtocolo.nivelPcm(comGanho);
                ouvinte.aoNivel(nivel);
                if (AudioEntrada.nivelPico(pcm16) >= AudioEntrada.PICO_VOZ_PRESENTE) {
                    ultimaVozEm = System.currentTimeMillis();
                }

                if (modoUmaFala && System.currentTimeMillis() > prazoUmaFala) {
                    String textoFinal = textoDoJson(rec.getFinalResult(), "text");
                    if (textoFinal.isEmpty()) textoFinal = parcialAtual;
                    double pico = stats.pico();
                    boolean houveVoz = pico >= AudioEntrada.PICO_VOZ_PRESENTE;
                    ouvinte.aoEvento("escuta local (uma fala): prazo esgotado, texto=\""
                            + textoFinal + "\" houveVoz=" + houveVoz);
                    ativa = false;
                    ouvinte.aoFinal(textoFinal, houveVoz, pico,
                            AudioEntrada.nomeFonte(fonteAtual));
                    break;
                }

                boolean fim = rec.acceptWaveForm(comGanho, comGanho.length);
                String parcial = textoDoJson(rec.getPartialResult(), "partial");
                if (!parcial.isEmpty() && !parcial.equals(parcialAtual)) {
                    parcialAtual = parcial;
                    ouvinte.aoParcial(parcial);
                }
                boolean silencioLongo = !parcialAtual.isEmpty()
                        && System.currentTimeMillis() - ultimaVozEm > SILENCIO_FIM_FALA_MS;
                if (fim || silencioLongo) {
                    String textoFinal = textoDoJson(rec.getFinalResult(), "text");
                    double pico = stats.pico();
                    boolean houveVoz = pico >= AudioEntrada.PICO_VOZ_PRESENTE;
                    ouvinte.aoEvento("escuta local: fim de fala fonte="
                            + AudioEntrada.nomeFonte(fonteAtual) + " " + stats.resumo()
                            + " texto=" + Privacidade.resumo(textoFinal));
                    // Voz baixa repetida: avisa na tela e o comparador
                    // pode trocar para a fonte de maior nível útil.
                    boolean baixa = stats.vozBaixa();
                    int recomendada = comparadorFontes.registrarTurno(
                            fonteAtual, stats.nivelVozBruto(), baixa);
                    if (baixa && System.currentTimeMillis() - ultimoAvisoVozBaixaMs > 20_000) {
                        ultimoAvisoVozBaixaMs = System.currentTimeMillis();
                        ouvinte.aoEvento("aviso-voz-baixa: Sua voz está chegando baixinha aqui. "
                                + "Chega mais perto do celular para eu pegar as palavras certinhas.");
                    }
                    if (recomendada != fonteAtual) {
                        int anterior = fonteAtual;
                        fonteAtual = recomendada;
                        ouvinte.aoEvento("escuta local: fonte trocada pelo comparador "
                                + AudioEntrada.nomeFonte(anterior) + " -> "
                                + AudioEntrada.nomeFonte(recomendada)
                                + " (nível útil maior neste aparelho)");
                        try { rec.close(); } catch (Exception ignored) {}
                        rec = new Recognizer(modelo, 16000f);
                        reiniciarGravador(minhaGeracao);
                        if (gravador == null) return;
                        grav = gravador;
                        parcialAtual = "";
                        stats.reiniciar();
                        ultimaVozEm = System.currentTimeMillis();
                        if (!textoFinal.isEmpty()) {
                            ouvinte.aoFinal(textoFinal, houveVoz, pico,
                                    AudioEntrada.nomeFonte(anterior));
                            if (modoUmaFala) ativa = false;
                        }
                        continue;
                    }
                    if (textoFinal.isEmpty() && houveVoz) {
                        vaziosSeguidos++;
                        if (AudioEntrada.deveTrocarFonte(vaziosSeguidos, pico)) {
                            int anterior = fonteAtual;
                            fonteAtual = AudioEntrada.proximaFonte(fonteAtual);
                            vaziosSeguidos = 0;
                            ouvinte.aoEvento("escuta local: voz presente mas nenhuma palavra; "
                                    + "trocando a fonte " + AudioEntrada.nomeFonte(anterior)
                                    + " -> " + AudioEntrada.nomeFonte(fonteAtual));
                            // No apertar-para-falar, trocar a fonte continua a
                            // mesma escuta (não encerra com final vazio).
                            if (!modoUmaFala) {
                                ouvinte.aoFinal("", true, pico, AudioEntrada.nomeFonte(fonteAtual));
                            } else {
                                prazoUmaFala = System.currentTimeMillis() + 8000;
                            }
                            // Religa a captura com a fonte nova (mesma sessão).
                            try { rec.close(); } catch (Exception ignored) {}
                            rec = new Recognizer(modelo, 16000f);
                            reiniciarGravador(minhaGeracao);
                            if (gravador == null) return;
                            grav = gravador;
                            parcialAtual = "";
                            stats.reiniciar();
                            ultimaVozEm = System.currentTimeMillis();
                            continue;
                        }
                    } else if (!textoFinal.isEmpty()) {
                        vaziosSeguidos = 0;
                    }
                    parcialAtual = "";
                    stats.reiniciar();
                    ultimaVozEm = System.currentTimeMillis();
                    if (!textoFinal.isEmpty() || houveVoz) {
                        ouvinte.aoFinal(textoFinal, houveVoz, pico,
                                AudioEntrada.nomeFonte(fonteAtual));
                        if (modoUmaFala && !textoFinal.isEmpty()) {
                            ativa = false; // uma fala entregue: encerra
                        }
                    }
                }
            }
        } catch (Exception e) {
            if (ativa && geracao == minhaGeracao) {
                String detalhe = e.getMessage();
                ouvinte.aoErro("a escuta local falhou (" + e.getClass().getSimpleName()
                        + (detalhe != null && !detalhe.trim().isEmpty() ? ": " + detalhe.trim() : "")
                        + ")");
            }
        } finally {
            liberarEfeitos();
            if (rec != null) {
                try { rec.close(); } catch (Exception ignored) {}
            }
            AudioRecord grav = gravador;
            if (grav != null) {
                try { grav.stop(); } catch (Exception ignored) {}
                try { grav.release(); } catch (Exception ignored) {}
                if (gravador == grav) gravador = null;
            }
        }
    }

    /** Para o gravador atual e cria outro já com a fonte nova. */
    private void reiniciarGravador(int minhaGeracao) {
        AudioRecord antigo = gravador;
        liberarEfeitos();
        if (antigo != null) {
            try { antigo.stop(); } catch (Exception ignored) {}
            try { antigo.release(); } catch (Exception ignored) {}
        }
        AudioRecord novo = criarGravador();
        gravador = novo;
        if (novo == null) {
            ouvinte.aoErro("microfone indisponível ao trocar a fonte");
            return;
        }
        ligarEfeitos(novo.getAudioSessionId());
        novo.startRecording();
        ouvinte.aoEvento("escuta local religada: fonte=" + AudioEntrada.nomeFonte(fonteAtual)
                + " taxa=" + taxaAtual + " Hz");
        ouvinte.aoPronto();
    }

    private AudioRecord criarGravador() {
        int[] taxas = {16000, 48000};
        for (int taxa : taxas) {
            int minimo = AudioRecord.getMinBufferSize(taxa,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimo <= 0) continue;
            int buffer = Math.max(minimo, BYTES_LEITURA * (taxa == 48000 ? 12 : 4));
            try {
                AudioRecord rec = new AudioRecord(fonteAtual, taxa,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buffer);
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                    taxaAtual = taxa;
                    return rec;
                }
                rec.release();
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void ligarEfeitos(int sessaoAudio) {
        liberarEfeitos();
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                canceladorEco = AcousticEchoCanceler.create(sessaoAudio);
                if (canceladorEco != null) canceladorEco.setEnabled(true);
            }
        } catch (Exception ignored) {}
        try {
            if (NoiseSuppressor.isAvailable()) {
                supressorRuido = NoiseSuppressor.create(sessaoAudio);
                if (supressorRuido != null) supressorRuido.setEnabled(true);
            }
        } catch (Exception ignored) {}
        try {
            if (AutomaticGainControl.isAvailable()) {
                controleGanho = AutomaticGainControl.create(sessaoAudio);
                if (controleGanho != null) controleGanho.setEnabled(true);
            }
        } catch (Exception ignored) {}
    }

    private void liberarEfeitos() {
        if (canceladorEco != null) {
            try { canceladorEco.release(); } catch (Exception ignored) {}
            canceladorEco = null;
        }
        if (supressorRuido != null) {
            try { supressorRuido.release(); } catch (Exception ignored) {}
            supressorRuido = null;
        }
        if (controleGanho != null) {
            try { controleGanho.release(); } catch (Exception ignored) {}
            controleGanho = null;
        }
    }

    private static String textoDoJson(String json, String campo) {
        try {
            return new JSONObject(json).optString(campo, "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private void dormir(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
