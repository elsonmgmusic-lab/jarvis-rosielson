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
            /**
             * 2.2.2 — perda definitiva DURANTE a fala (outro app pediu
             * foco de mídia, ex.: vídeo dos Stories): a fala NÃO é
             * jogada fora (era o "mute" no meio da frase do teste da
             * 2.2.1). Continua abafada (duck) e o foco é pedido de novo.
             */
            REPEDIR,
            IGNORAR
        }

        /** Fala segurada por perda transitória: prazo máximo antes de descartar. */
        public static final long PRAZO_SEGURAR_MS = 6000;
        /** Intervalo mínimo entre dois pedidos de foco seguidos (não brigar com o outro app). */
        public static final long INTERVALO_REPEDIR_MS = 2000;
        /** Turno completo e fila vazia: solta o foco depois deste respiro. */
        public static final long SOLTAR_APOS_TURNO_MS = 300;
        /** Sem turno completo: só solta o foco depois deste silêncio do modelo. */
        public static final long SOLTAR_SEM_TURNO_MS = 1500;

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
                case FOCO_PERDA: return mixFalando ? Acao.REPEDIR : Acao.PARAR;
                default: return Acao.IGNORAR;
            }
        }

        /** Fator de ganho efetivo da voz para cada ação de foco. */
        public static double fatorPara(Acao acao) {
            switch (acao) {
                case DUCK:
                case REPEDIR: return FATOR_DUCK;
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

        /**
         * 2.2.2 — o foco vale para o TURNO inteiro do modelo, não para
         * cada pedaço de áudio. Até a 2.2.1 ele era solto a cada respiro
         * de ~250 ms entre dois pedaços que chegavam da rede: o outro
         * app voltava ao volume cheio e abaixava de novo, e a voz do Mix
         * "travava" no meio da frase. Agora só solta com a fila vazia e
         * o áudio já tocado, e: turno completo + 300 ms, ou 1,5 s sem
         * nenhum áudio novo (rede parada ou servidor que não fechou).
         */
        public static boolean deveSoltarFocoTurno(boolean filaVazia, boolean turnoCompleto,
                                                  long msDesdeUltimoAudio) {
            if (!filaVazia || msDesdeUltimoAudio < 0) return false;
            if (turnoCompleto && msDesdeUltimoAudio >= SOLTAR_APOS_TURNO_MS) return true;
            return msDesdeUltimoAudio >= SOLTAR_SEM_TURNO_MS;
        }

        /** Pode pedir o foco de novo agora? (no máximo uma vez a cada 2 s) */
        public static boolean pedirFocoDeNovo(long agoraMs, long ultimoPedidoMs) {
            return ultimoPedidoMs <= 0 || agoraMs - ultimoPedidoMs >= INTERVALO_REPEDIR_MS;
        }

        /** A fala está segurada há tempo demais? Então descarta (e registra). */
        public static boolean segurarEsgotado(long seguradoDesdeMs, long agoraMs) {
            return seguradoDesdeMs > 0 && agoraMs - seguradoDesdeMs >= PRAZO_SEGURAR_MS;
        }
    }

    // ---------- colchão de áudio e nível sincronizado (2.2.2) ----------

    /**
     * Colchão (pré-buffer) da voz do Live.
     *
     * Na 2.2.1 o primeiro pedaço que chegava da rede já ia para o
     * alto-falante com um buffer de ~100 ms: qualquer atraso de rede
     * entre dois pedaços esvaziava o alto-falante — o "breve mute /
     * travamento" no meio da frase. Agora o começo do turno espera
     * juntar ~300 ms de áudio (e, depois de uma seca no meio do turno,
     * ~200 ms) antes de voltar a tocar. Se o servidor já fechou o turno
     * ou o áudio parou de chegar, toca o que tem, sem esperar mais.
     */
    public static final class Colchao {
        /** 24 kHz, 16 bits, mono: 48 bytes por milissegundo. */
        public static final int BYTES_POR_MS = 48;
        public static final long INICIO_MS = 300;
        public static final long APOS_SECA_MS = 200;
        /** Alto-falante sem áudio por mais que isto = houve seca. */
        public static final long SECA_MS = 120;
        /** Nunca espera mais que isto por um colchão (o áudio pode ter acabado). */
        public static final long ESPERA_MAX_MS = 450;

        private boolean primeiroDoTurno = true;
        private boolean houveSeca = false;
        private long esperandoDesdeMs = -1;

        /** Turno novo do modelo (ou interrupção): o próximo começo pede colchão cheio. */
        public synchronized void novoTurno() {
            primeiroDoTurno = true;
            houveSeca = false;
            esperandoDesdeMs = -1;
        }

        /** O alto-falante ficou sem áudio: a próxima retomada pede colchão. */
        public synchronized void secou() {
            if (!primeiroDoTurno) houveSeca = true;
        }

        /** Está esperando colchão? (só no início do turno ou após uma seca) */
        public synchronized boolean esperando() {
            return primeiroDoTurno || houveSeca;
        }

        /**
         * Pode começar a tocar? {@code bytesNaFila} é o que já chegou
         * e ainda não foi tocado. {@code turnoCompleto}: o servidor já
         * mandou tudo — não adianta esperar mais.
         */
        public synchronized boolean podeTocar(int bytesNaFila, boolean turnoCompleto, long agoraMs) {
            if (!esperando()) return true;
            if (bytesNaFila <= 0) return false;
            if (esperandoDesdeMs < 0) esperandoDesdeMs = agoraMs;
            long alvo = (primeiroDoTurno ? INICIO_MS : APOS_SECA_MS) * BYTES_POR_MS;
            boolean pode = bytesNaFila >= alvo || turnoCompleto
                    || agoraMs - esperandoDesdeMs >= ESPERA_MAX_MS;
            if (pode) {
                primeiroDoTurno = false;
                houveSeca = false;
                esperandoDesdeMs = -1;
            }
            return pode;
        }
    }

    /**
     * Nível da voz que está TOCANDO agora (2.2.2).
     *
     * O alto-falante tem um buffer: o pedaço escrito agora só sai pela
     * caixa uns 200 ms depois. Na 2.2.1 a boca e a referência do eco
     * usavam o nível do pedaço ESCRITO — adiantado em relação ao som:
     * a boca mexia antes da voz e o detector de interrupção comparava
     * o eco com o nível errado. Aqui cada pedaço escrito é guardado com
     * o quadro em que termina; a posição da cabeça de reprodução diz
     * qual pedaço está soando agora.
     */
    public static final class NivelTocando {
        private final java.util.ArrayDeque<long[]> trechos = new java.util.ArrayDeque<>();
        private long quadrosEscritos = 0;

        /**
         * Escreveu {@code quadros} quadros: {@code nivelBoca} (antes do
         * ganho, para a boca) e {@code nivelEco} (depois do ganho, o que
         * sai pela caixa: referência do detector de interrupção).
         */
        public synchronized void escreveu(int quadros, double nivelBoca, double nivelEco) {
            if (quadros <= 0) return;
            quadrosEscritos += quadros;
            trechos.addLast(new long[]{quadrosEscritos,
                    Math.round(nivelBoca * 1000.0), Math.round(nivelEco * 1000.0)});
            while (trechos.size() > 400) trechos.pollFirst();
        }

        private long[] atual(long cabeca) {
            while (!trechos.isEmpty() && trechos.peekFirst()[0] <= cabeca) trechos.pollFirst();
            return trechos.peekFirst();
        }

        /** Nível (para a boca) do pedaço soando nesta posição; 0 se já tocou tudo. */
        public synchronized double nivelEm(long cabeca) {
            long[] t = atual(cabeca);
            return t == null ? 0 : t[1] / 1000.0;
        }

        /** Nível (pós-ganho, referência do eco) do pedaço soando nesta posição. */
        public synchronized double nivelEcoEm(long cabeca) {
            long[] t = atual(cabeca);
            return t == null ? 0 : t[2] / 1000.0;
        }

        /** Tudo o que foi escrito já tocou? */
        public synchronized boolean tocouTudo(long cabeca) {
            return cabeca >= quadrosEscritos;
        }

        /** Quantos quadros ainda faltam tocar. */
        public synchronized long faltaTocar(long cabeca) {
            return Math.max(0, quadrosEscritos - cabeca);
        }

        /** flush/stop do alto-falante zeram a posição: zera junto. */
        public synchronized void reiniciar() {
            trechos.clear();
            quadrosEscritos = 0;
        }
    }

    /** Nível da voz ANTES do ganho (para a boca: não muda com o volume). RMS x 3,2. */
    public static double nivelBoca(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return 0;
        double soma = 0;
        int n = 0;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            double v = amostra / 32768.0;
            soma += v * v;
            n++;
        }
        double rms = n == 0 ? 0 : Math.sqrt(soma / n);
        return Math.min(1.0, rms * 3.2);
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
