package br.com.rosielson.jarvisvideo;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Enviador dedicado dos quadros do WebSocket da sessão Live.
 *
 * Causa raiz do ciclo "conectando" (registro real 13/12 22:01): a sessão
 * abria, mas a saudação era enviada a partir da thread principal
 * (runOnUiThread → enviarTextoSistema), o Android lançava
 * NetworkOnMainThreadException, o socket fechava e o app tratava como
 * queda de conexão, reconectando no mesmo modelo para sempre.
 *
 * Correção estrutural: NENHUM envio escreve no socket na thread de quem
 * chamou. Tudo entra numa fila e uma única thread de fundo ("live-envio")
 * escreve os quadros em ordem. Se a escrita falhar, o erro vira
 * ENVIO_LOCAL (nunca "queda de rede") e a escada/teto decidem o resto.
 *
 * Lógica pura (sem android.*) para ser testável na JVM: o teste prova que
 * a escrita roda fora da thread chamadora e que a falha é classificada
 * como envio local.
 */
public final class EnviadorQuadros {

    /** Escreve um quadro já montado no socket (roda na thread de envio). */
    public interface Escritor {
        void escrever(int opcode, byte[] dados) throws Exception;
    }

    /** Avisado uma única vez quando a escrita falha. */
    public interface OuvinteFalha {
        void aoFalharEnvio(DiagnosticoConexao.Resultado resultado);
    }

    private static final class Pacote {
        final int opcode;
        final byte[] dados;
        Pacote(int opcode, byte[] dados) {
            this.opcode = opcode;
            this.dados = dados == null ? new byte[0] : dados;
        }
    }

    private static final int CAPACIDADE_FILA = 300;

    private final Escritor escritor;
    private final OuvinteFalha ouvinteFalha;
    private final LinkedBlockingQueue<Pacote> fila = new LinkedBlockingQueue<>(CAPACIDADE_FILA);

    private volatile boolean ativo = false;
    private volatile int geracao = 0;
    private volatile String nomeThreadEnvio = "";
    private Thread thread;

    public EnviadorQuadros(Escritor escritor, OuvinteFalha ouvinteFalha) {
        this.escritor = escritor;
        this.ouvinteFalha = ouvinteFalha;
    }

    public synchronized void iniciar() {
        pararInterno();
        ativo = true;
        geracao++;
        final int minhaGeracao = geracao;
        fila.clear();
        thread = new Thread(() -> laco(minhaGeracao), "live-envio");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void parar() {
        pararInterno();
    }

    private void pararInterno() {
        ativo = false;
        geracao++;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
        fila.clear();
    }

    public boolean ativo() { return ativo; }

    /** Nome da thread que escreve no socket (diagnóstico/teste). */
    public String nomeThreadEnvio() { return nomeThreadEnvio; }

    /**
     * Enfileira um quadro para envio. Nunca escreve no socket na thread
     * chamadora. Com a fila cheia, descarta o quadro mais antigo (áudio
     * velho não vale mais que o tempo real).
     */
    public boolean enviar(int opcode, byte[] dados) {
        if (!ativo) return false;
        Pacote pacote = new Pacote(opcode, dados);
        if (!fila.offer(pacote)) {
            fila.poll();
            return fila.offer(pacote);
        }
        return true;
    }

    private void laco(int minhaGeracao) {
        nomeThreadEnvio = Thread.currentThread().getName();
        while (ativo && geracao == minhaGeracao) {
            Pacote pacote;
            try {
                pacote = fila.poll(200, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                break;
            }
            if (pacote == null) continue;
            try {
                escritor.escrever(pacote.opcode, pacote.dados);
            } catch (Exception e) {
                if (ativo && geracao == minhaGeracao && ouvinteFalha != null) {
                    String detalhe = e.getClass().getSimpleName()
                            + (e.getMessage() == null ? "" : ": " + e.getMessage())
                            + " (thread=" + nomeThreadEnvio + ")";
                    ouvinteFalha.aoFalharEnvio(DiagnosticoConexao.falhaEnvioLocal(detalhe));
                }
                break;
            }
        }
    }
}
