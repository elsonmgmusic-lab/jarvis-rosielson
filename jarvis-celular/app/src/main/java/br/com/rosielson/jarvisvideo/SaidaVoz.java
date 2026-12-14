package br.com.rosielson.jarvisvideo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Saída de voz do Mix (2.1.4), em lógica pura:
 *
 * 1. Volume da voz: no modo de comunicação (necessário para o AEC ter a
 *    referência certa), o fluxo de voz sai baixo e pode ir para o
 *    alto-falante de ouvido. A correção combina alto-falante principal
 *    forçado (no SessaoLive) com ganho digital reforçado aqui, com
 *    limitador suave para não distorcer nem estourar a amostra.
 * 2. Fila única de fala: uma fala de cada vez, na ordem — avisos do
 *    aplicativo nunca se sobrepõem entre si nem à voz da Live.
 * 3. Saudação única: uma única saudação de abertura por ligação; a
 *    reconexão não saúda de novo.
 */
public final class SaidaVoz {

    private SaidaVoz() {}

    // ---------- volume da voz ----------

    public enum Volume {
        BAIXO("baixo", 1.0),
        NORMAL("normal", 1.7),
        ALTO("alto", 2.6);

        public final String chave;
        public final double ganho;

        Volume(String chave, double ganho) {
            this.chave = chave;
            this.ganho = ganho;
        }
    }

    /** Padrão: ALTO (ele pediu a voz bem mais alta). */
    public static final Volume VOLUME_PADRAO = Volume.ALTO;

    public static Volume volumeDe(String chave) {
        if (chave != null) {
            for (Volume v : Volume.values()) {
                if (v.chave.equals(chave.trim().toLowerCase(java.util.Locale.ROOT))) return v;
            }
        }
        return VOLUME_PADRAO;
    }

    /**
     * Teto de pico da saída (2.1.5): o mesmo na Live e na voz de
     * reserva, para nenhuma frase isolada estourar. O ganho digital é
     * aplicado num único ponto (o PCM); o volume da trilha fica em
     * 1.0 e o fluxo do sistema não recebe ganho extra.
     */
    public static final double TETO_PICO = 0.89;

    /** Duração da rampa suave de volume ao trocar de modo/fluxo. */
    public static final int RAMPA_MS = 150;

    /** Amostras de uma rampa de {@code ms} milissegundos na taxa dada. */
    public static int amostrasRampa(int ms, int taxaAmostragem) {
        return Math.max(1, (int) Math.round(ms * taxaAmostragem / 1000.0));
    }

    /**
     * Aplica ganho em PCM 16-bit little-endian com limitador suave:
     * até 0.7 da escala é linear; acima, comprime em direção ao teto
     * de pico (0.89) sem nunca passar dele. Ganho 1.0 devolve o áudio
     * idêntico; silêncio continua silêncio.
     */
    public static byte[] aplicarGanho(byte[] pcm, double ganho) {
        if (pcm == null) return new byte[0];
        if (ganho <= 1.0) return pcm;
        byte[] saida = new byte[pcm.length];
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (short) ((pcm[i] & 0xff) | ((pcm[i + 1] & 0xff) << 8));
            double x = (amostra / 32768.0) * ganho;
            double y = limitarSuave(x);
            int v = (int) Math.round(y * 32767.0);
            int teto = (int) Math.round(TETO_PICO * 32767.0);
            if (v > teto) v = teto;
            if (v < -teto) v = -teto;
            saida[i] = (byte) (v & 0xff);
            saida[i + 1] = (byte) ((v >> 8) & 0xff);
        }
        if (pcm.length % 2 == 1) saida[pcm.length - 1] = pcm[pcm.length - 1];
        return saida;
    }

    /** Limitador suave: linear até 0.7, depois comprime para o teto de pico. */
    static double limitarSuave(double x) {
        double sinal = x < 0 ? -1 : 1;
        double a = Math.abs(x);
        if (a <= 0.7) return x;
        double excesso = a - 0.7;
        double comprimido = 0.7 + (TETO_PICO - 0.7) * (1.0 - Math.exp(-excesso * 2.5));
        return sinal * Math.min(comprimido, TETO_PICO);
    }

    /**
     * Rampa suave de ganho (2.1.5): o ganho efetivo caminha do valor
     * atual ao alvo em ~150 ms, amostra a amostra, sem degrau. Trocar
     * de modo (entrar no flutuante, reconectar, reduzir por eco) muda
     * só o alvo — o volume percebido nunca salta de uma vez. Se o alvo
     * não muda, o ganho fica constante (troca de modo durante a fala
     * não muda o volume).
     */
    public static final class RampaGanho {
        private double atual;
        private double alvo;
        private double passo;
        private int restantes;

        public RampaGanho(double inicial, int amostrasRampa) {
            this.atual = inicial;
            this.alvo = inicial;
            this.passo = 0;
            this.restantes = 0;
            this.amostrasRampa = Math.max(1, amostrasRampa);
        }

        private final int amostrasRampa;

        /** Novo alvo de ganho: a rampa caminha até ele em ~150 ms. */
        public synchronized void definirAlvo(double novoAlvo) {
            alvo = novoAlvo;
            if (Math.abs(alvo - atual) < 1e-9) {
                passo = 0;
                restantes = 0;
                return;
            }
            passo = (alvo - atual) / amostrasRampa;
            restantes = amostrasRampa;
        }

        /** Recomeça a rampa de um valor (entrada de modo/sessão). */
        public synchronized void reiniciarDe(double valor, double novoAlvo) {
            atual = valor;
            definirAlvo(novoAlvo);
        }

        /** Ganho da próxima amostra (avança a rampa). */
        public synchronized double proximo() {
            if (restantes > 0) {
                atual += passo;
                restantes--;
                if (restantes == 0) atual = alvo;
            }
            return atual;
        }

        public synchronized double atual() { return atual; }
        public synchronized double alvo() { return alvo; }
        public synchronized boolean estabilizada() { return restantes == 0; }
    }

    /**
     * Ganho com rampa + limitador com teto de pico: o único ponto de
     * ganho da cadeia de saída (Live e voz de reserva usam o mesmo).
     */
    public static byte[] aplicarGanhoComRampa(byte[] pcm, RampaGanho rampa) {
        if (pcm == null) return new byte[0];
        if (rampa == null) return pcm;
        byte[] saida = new byte[pcm.length];
        int teto = (int) Math.round(TETO_PICO * 32767.0);
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (short) ((pcm[i] & 0xff) | ((pcm[i + 1] & 0xff) << 8));
            double x = (amostra / 32768.0) * rampa.proximo();
            double y = limitarSuave(x);
            int v = (int) Math.round(y * 32767.0);
            if (v > teto) v = teto;
            if (v < -teto) v = -teto;
            saida[i] = (byte) (v & 0xff);
            saida[i + 1] = (byte) ((v >> 8) & 0xff);
        }
        if (pcm.length % 2 == 1) saida[pcm.length - 1] = pcm[pcm.length - 1];
        return saida;
    }

    /** Lê uma amostra PCM16 LE (para testes e diagnóstico). */
    public static int amostra(byte[] pcm, int indiceAmostra) {
        int i = indiceAmostra * 2;
        if (pcm == null || i + 1 >= pcm.length) return 0;
        return (short) ((pcm[i] & 0xff) | ((pcm[i + 1] & 0xff) << 8));
    }

    // ---------- política de foco de áudio (2.2.1) ----------

    /**
     * Política de foco da voz do Mix (2.2.1): a voz sai como
     * assistente/mídia (nunca fluxo de ligação) e o foco é transitório
     * e educado — pedido só enquanto o Mix fala, com duck permitido.
     * Vídeo de outro aplicativo (Instagram etc.) não fica "altão como
     * ligação" nem é atropelado: com duck, o Mix abaixa a PRÓPRIA voz;
     * com perda transitória, segura a fala sem gritar; ao recuperar,
     * retoma pela rampa. Nada aqui aumenta o volume do sistema.
     */
    public static final class PoliticaFoco {
        private PoliticaFoco() {}

        /** Fator de ganho da voz do Mix enquanto outro áudio tem o foco (duck). */
        public static final double FATOR_DUCK = 0.35;

        public enum Acao {
            /** Foco recuperado: retomar a fala com rampa. */
            RETOMAR,
            /** Outro áudio entrou: abaixar a própria voz com rampa (duck). */
            DUCK,
            /** Perda transitória: segurar a fala (pausar sem gritar). */
            SEGURAR,
            /** Perda definitiva: parar a fala atual e soltar o foco. */
            PARAR,
            IGNORAR
        }

        // Códigos de mudança de foco (valores da API do Android).
        public static final int FOCO_GANHO = 1;
        public static final int FOCO_PERDA = -1;
        public static final int FOCO_PERDA_TRANSITORIA = -2;
        public static final int FOCO_PERDA_TRANSITORIA_DUCK = -3;

        /** O que fazer com a fala do Mix a cada mudança de foco. */
        public static Acao decidir(int mudancaFoco, boolean mixFalando) {
            switch (mudancaFoco) {
                case FOCO_GANHO: return Acao.RETOMAR;
                case FOCO_PERDA_TRANSITORIA_DUCK:
                    return mixFalando ? Acao.DUCK : Acao.IGNORAR;
                case FOCO_PERDA_TRANSITORIA:
                    return mixFalando ? Acao.SEGURAR : Acao.IGNORAR;
                case FOCO_PERDA: return Acao.PARAR;
                default: return Acao.IGNORAR;
            }
        }

        /** Fator de ganho efetivo da voz para cada ação de foco. */
        public static double fatorPara(Acao acao) {
            switch (acao) {
                case DUCK: return FATOR_DUCK;
                case SEGURAR:
                case PARAR: return 0.0;
                default: return 1.0;
            }
        }

        /**
         * O foco só é pedido enquanto o Mix fala (transitório com
         * duck): fora da fala, nenhum foco é segurado — o vídeo do
         * outro aplicativo toca no volume normal dele.
         */
        public static boolean devePedirFoco(boolean mixFalando, boolean focoJaPedido) {
            return mixFalando && !focoJaPedido;
        }

        /** Terminou de falar: solta o foco na hora (o outro app des-ducka). */
        public static boolean deveSoltarFoco(boolean mixFalando, boolean focoPedido) {
            return !mixFalando && focoPedido;
        }
    }

    // ---------- fila única de fala ----------

    /**
     * Fila de falas do aplicativo: uma de cada vez, na ordem de chegada.
     * Quem usa chama {@link #enfileirar(String)}; quando a fala atual
     * termina, {@link #concluirAtual()} devolve a próxima (ou null).
     * Barge-in usa {@link #cancelarTudo()}.
     */
    public static final class Fila {
        private final Deque<String> fila = new ArrayDeque<>();
        private String atual = null;

        /** Enfileira; devolve o texto a falar já, ou null se já há fala em curso. */
        public synchronized String enfileirar(String texto) {
            if (texto == null || texto.trim().isEmpty()) return null;
            if (atual == null) {
                atual = texto;
                return texto;
            }
            fila.addLast(texto);
            return null;
        }

        /** A fala atual terminou: devolve a próxima da fila, ou null. */
        public synchronized String concluirAtual() {
            atual = fila.pollFirst();
            return atual;
        }

        /** Interrupção (ele falou por cima / desligou): limpa tudo. */
        public synchronized void cancelarTudo() {
            fila.clear();
            atual = null;
        }

        public synchronized boolean falando() { return atual != null; }
        public synchronized int pendentes() { return fila.size(); }
        public synchronized String atual() { return atual; }
    }

    // ---------- saudação única de abertura ----------

    /**
     * Garante UMA saudação por ligação do Mix: a primeira conexão
     * saúda; reconexões (rede, cota, troca de modelo) não saúdam de
     * novo. Só uma nova ligação manual libera outra saudação.
     */
    public static final class Abertura {
        private boolean saudouNestaLigacao = false;

        /** Ele ligou o Mix (botão): libera a saudação desta ligação. */
        public synchronized void novaLigacao() { saudouNestaLigacao = false; }

        /** Conectou: true só na primeira vez desta ligação. */
        public synchronized boolean tentarSaudar() {
            if (saudouNestaLigacao) return false;
            saudouNestaLigacao = true;
            return true;
        }

        public synchronized boolean jaSaudou() { return saudouNestaLigacao; }
    }
}
