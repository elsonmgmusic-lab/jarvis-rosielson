package br.com.rosielson.jarvisvideo;

/**
 * Áudio de entrada do microfone em lógica pura: fontes de captura, ganho
 * adaptativo, reamostragem e a decisão de trocar de fonte quando a voz
 * chega mas nenhuma palavra é transcrita.
 *
 * Sintoma que motivou isto (teste real 2026-12-13): o Mix detectava a
 * voz ("escutei sua voz") mas não pegava as palavras. Causas prováveis no
 * caminho antigo: fonte VOICE_COMMUNICATION com cancelamento de eco
 * casado com reprodução em STREAM_MUSIC (o eco cancela a própria fala
 * dele) e ganho baixo sem normalização — o VAD ouve energia, mas o
 * transcritor recebe áudio abafado/baixo demais.
 *
 * Correção: fonte VOICE_RECOGNITION primeiro (feita para reconhecimento
 * de fala, ganho saudável), ganho adaptativo mirando um nível alvo com
 * limitador suave, e troca automática de fonte quando turnos seguidos
 * têm nível de voz presente mas transcrição vazia.
 */
public final class AudioEntrada {

    private AudioEntrada() {}

    // Valores de android.media.MediaRecorder.AudioSource (duplicados aqui
    // para a lógica continuar testável na JVM, sem android.*).
    public static final int FONTE_MIC = 1;
    public static final int FONTE_VOICE_RECOGNITION = 6;
    public static final int FONTE_VOICE_COMMUNICATION = 7;

    /** Ordem de tentativa das fontes de captura. */
    public static final int[] ORDEM_FONTES = {
            FONTE_VOICE_RECOGNITION, FONTE_MIC, FONTE_VOICE_COMMUNICATION
    };

    public static String nomeFonte(int fonte) {
        switch (fonte) {
            case FONTE_VOICE_RECOGNITION: return "VOICE_RECOGNITION";
            case FONTE_VOICE_COMMUNICATION: return "VOICE_COMMUNICATION";
            case FONTE_MIC: return "MIC";
            default: return "FONTE_" + fonte;
        }
    }

    /** Próxima fonte da ordem (volta ao início depois da última). */
    public static int proximaFonte(int fonteAtual) {
        for (int i = 0; i < ORDEM_FONTES.length; i++) {
            if (ORDEM_FONTES[i] == fonteAtual) return ORDEM_FONTES[(i + 1) % ORDEM_FONTES.length];
        }
        return ORDEM_FONTES[0];
    }

    // ---------- formato dos blocos da Live ----------

    /** Bytes de um bloco de 100 ms em PCM 16 kHz, 16 bits, mono. */
    public static final int BYTES_BLOCO_100MS = 3200;

    /** Bloco válido para enviar: PCM 16 bits (par) e não vazio. */
    public static boolean blocoValido(byte[] pcm) {
        return pcm != null && pcm.length >= 2 && pcm.length % 2 == 0;
    }

    /** Nível RMS 0..1 de um bloco PCM 16 bits little-endian. */
    public static double nivelRms(byte[] pcm) {
        if (!blocoValido(pcm)) return 0;
        double soma = 0;
        int amostras = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            double v = amostra / 32768.0;
            soma += v * v;
        }
        return Math.sqrt(soma / amostras);
    }

    /** Pico 0..1 de um bloco PCM 16 bits little-endian. */
    public static double nivelPico(byte[] pcm) {
        if (!blocoValido(pcm)) return 0;
        int pico = 0;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = Math.abs((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            if (amostra > pico) pico = amostra;
        }
        return pico / 32768.0;
    }

    /**
     * Reamostra PCM 48 kHz -> 16 kHz (média de cada grupo de 3 amostras),
     * para aparelhos que recusam capturar direto a 16 kHz.
     */
    public static byte[] reamostrar48para16(byte[] pcm48) {
        if (!blocoValido(pcm48)) return new byte[0];
        int amostras48 = pcm48.length / 2;
        int amostras16 = amostras48 / 3;
        byte[] saida = new byte[amostras16 * 2];
        for (int i = 0; i < amostras16; i++) {
            int soma = 0;
            for (int j = 0; j < 3; j++) {
                int idx = (i * 3 + j) * 2;
                soma += (pcm48[idx] & 0xFF) | (pcm48[idx + 1] << 8);
            }
            int media = soma / 3;
            saida[i * 2] = (byte) (media & 0xFF);
            saida[i * 2 + 1] = (byte) ((media >> 8) & 0xFF);
        }
        return saida;
    }

    // ---------- ganho adaptativo ----------

    /**
     * Ganho automático bloco a bloco: mira um RMS alvo de fala, sobe
     * devagar quando a voz está baixa, segura em silêncio (não amplifica
     * ruído de fundo) e limita o pico com joelho suave para não clipar.
     */
    public static final class Ganho {
        public static final double RMS_ALVO = 0.30;
        public static final double GANHO_MIN = 0.5;
        // 2.1.3: o POCO entregava nivelMedio 0.002–0.004 com o ganho
        // batendo no teto de 8x e as transcrições saíam falhadas
        // ("Baro was yelled"). Teto maior + subida mais rápida; o pico
        // do bloco limita o ganho efetivo para não distorcer.
        // 2.1.6: o piso de silêncio (0.004) era MAIOR que a voz dele
        // no POCO (RMS 0.002–0.004): o ganho nem acordava, o VAD e o
        // detector de interrupção recebiam quase silêncio — "às vezes
        // vai, às vezes não". Agora quem acorda o ganho é o PICO do
        // bloco (voz tem pico mesmo com RMS baixo) e o primeiro bloco
        // de voz após silêncio já salta para perto do alvo.
        // 2.2.3: teto 40 → 24. Com a crista da voz (pico/4) o alvo de
        // RMS 0,30 se alcança com ~24x no POCO; os 40x só serviam para
        // amplificar o eco da própria voz até o volume de uma pessoa
        // (ganho 39,93 no log do teste que se interrompeu em ciclo).
        public static final double GANHO_MAX = 24.0;
        /**
         * Teto do ganho efetivo enquanto o Mix fala (2.2.3): o ganho
         * congelado continua valendo, mas limitado — eco amplificado
         * demais vira "fala" para o detector e para o servidor. A voz
         * dele interrompendo (pico ~0,05) segue audível: 0,05 × 20
         * encosta no teto de pico.
         */
        public static final double GANHO_MAX_FALANDO = 20.0;
        /** Abaixo disto (RMS e pico) é silêncio/ruído: o ganho fica onde está. */
        public static final double PISO_SILENCIO = 0.0012;
        /** Pico mínimo para o bloco contar como voz (acorda o ganho mesmo com RMS baixo). */
        public static final double PICO_VOZ_GANHO = 0.02;
        /** Teto do pico depois do ganho (limitador suave). */
        public static final double TETO_PICO = 0.92;

        private double ganhoAtual = 1.0;
        private double ultimoNivelBruto = 0;
        private int blocosSilencioSeguidos = 99; // começa "após silêncio"

        public double ganhoAtual() { return ganhoAtual; }
        public double ultimoNivelBruto() { return ultimoNivelBruto; }

        /** Troca de fonte do microfone: reaprende o ganho do zero. */
        public void reiniciar() {
            ganhoAtual = 1.0;
            ultimoNivelBruto = 0;
            blocosSilencioSeguidos = 99;
        }

        /** O bloco tem voz? Pico de voz presente ou RMS acima do piso. */
        public static boolean blocoTemVoz(double rms, double pico) {
            return pico >= PICO_VOZ_GANHO || rms >= PISO_SILENCIO;
        }

        /** Aplica o ganho a um bloco e devolve um bloco novo (o original fica intacto). */
        public byte[] aplicar(byte[] pcm) {
            return aplicar(pcm, true);
        }

        /**
         * Idem, escolhendo se o ganho pode se ADAPTAR neste bloco.
         *
         * 2.2.2: enquanto o Mix fala (e logo depois, enquanto o eco
         * morre), o ganho fica CONGELADO no valor aprendido com a voz
         * dele. Antes ele se adaptava ao eco residual e o levava ao
         * mesmo volume de uma pessoa falando (alvo RMS 0,30, até 40x):
         * o detector de interrupção via "fala" onde só havia eco e
         * cortava o Mix no meio da frase. Congelado, o limitador de
         * pico continua valendo.
         */
        public byte[] aplicar(byte[] pcm, boolean adaptar) {
            if (!blocoValido(pcm)) return pcm == null ? new byte[0] : pcm;
            double rms = nivelRms(pcm);
            double pico = nivelPico(pcm);
            ultimoNivelBruto = rms;
            if (!adaptar) {
                // Congelado: não aprende nada deste bloco (nem a contagem
                // de silêncio, para o salto pós-silêncio não disparar no eco).
            } else if (blocoTemVoz(rms, pico)) {
                // RMS de referência: com RMS baixíssimo mas pico de voz,
                // estima o RMS pela crista típica da voz (pico/4) para
                // não pedir ganho infinito nem ficar surdo.
                double rmsRef = Math.max(rms, pico / 4.0);
                double desejado = RMS_ALVO / Math.max(rmsRef, 0.001);
                if (desejado < GANHO_MIN) desejado = GANHO_MIN;
                if (desejado > GANHO_MAX) desejado = GANHO_MAX;
                if (blocosSilencioSeguidos >= 8 && desejado > ganhoAtual) {
                    // Primeiro bloco de voz após silêncio: salta direto
                    // para perto do alvo — o início da frase (e da
                    // interrupção) já nasce audível, sem rampa longa.
                    ganhoAtual = Math.max(ganhoAtual, desejado * 0.75);
                } else {
                    // Sobe rápido (55% por bloco de 32 ms), desce devagar
                    // (12%) para não "bombear".
                    double passo = desejado > ganhoAtual ? 0.55 : 0.12;
                    ganhoAtual += (desejado - ganhoAtual) * passo;
                }
                blocosSilencioSeguidos = 0;
            } else {
                blocosSilencioSeguidos++;
            }
            // Limitador por bloco: o ganho efetivo nunca empurra o pico
            // do bloco além do teto — sobe a voz baixa sem distorcer
            // os picos (normalização leve a cada 100 ms).
            double ganhoEfetivo = ganhoAtual;
            // 2.2.3: com o Mix falando (adaptar=false), teto menor —
            // o eco não pode sair amplificado como voz de pessoa.
            if (!adaptar && ganhoEfetivo > GANHO_MAX_FALANDO) {
                ganhoEfetivo = GANHO_MAX_FALANDO;
            }
            if (pico > 0.01 && pico * ganhoEfetivo > TETO_PICO) {
                ganhoEfetivo = TETO_PICO / pico;
                if (ganhoEfetivo < GANHO_MIN) ganhoEfetivo = GANHO_MIN;
            }
            byte[] saida = new byte[pcm.length];
            for (int i = 0; i + 1 < pcm.length; i += 2) {
                int amostra = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
                double v = (amostra / 32768.0) * ganhoEfetivo;
                v = limitarSuave(v);
                int inteiro = (int) Math.round(v * 32767.0);
                if (inteiro > 32767) inteiro = 32767;
                if (inteiro < -32768) inteiro = -32768;
                saida[i] = (byte) (inteiro & 0xFF);
                saida[i + 1] = (byte) ((inteiro >> 8) & 0xFF);
            }
            return saida;
        }

        /** Joelho suave: acima do teto, comprime em vez de cortar seco. */
        static double limitarSuave(double v) {
            double abs = Math.abs(v);
            if (abs <= TETO_PICO) return v;
            double excesso = abs - TETO_PICO;
            double comprimido = TETO_PICO + excesso / (1.0 + excesso * 4.0);
            return v < 0 ? -comprimido : comprimido;
        }
    }

    // ---------- troca de fonte por transcrição vazia ----------

    /** Nível de pico mínimo para considerar que houve voz no turno. */
    public static final double PICO_VOZ_PRESENTE = 0.12;
    /** Turnos vazios seguidos (com voz presente) para trocar de fonte. */
    public static final int TURNOS_VAZIOS_PARA_TROCAR = 2;

    /**
     * Houve voz no turno (pico presente) mas nenhuma palavra foi
     * transcrita, repetidamente: a fonte atual está entregando áudio
     * degradado e vale tentar a próxima.
     */
    public static boolean deveTrocarFonte(int turnosVaziosSeguidos, double picoDoTurno) {
        return turnosVaziosSeguidos >= TURNOS_VAZIOS_PARA_TROCAR
                && picoDoTurno >= PICO_VOZ_PRESENTE;
    }

    /** Estatísticas de nível de um turno de fala, para o diagnóstico. */
    public static final class EstatisticasTurno {
        /** Pico mínimo para um bloco contar como bloco de voz (áudio bruto). */
        public static final double PICO_BLOCO_VOZ = 0.04;
        /** Pico mínimo para bloco de voz no áudio JÁ com ganho (2.2.3). */
        public static final double PICO_BLOCO_VOZ_POS_GANHO = 0.10;

        private double somaRms = 0;
        private int blocos = 0;
        private double pico = 0;
        private double somaRmsVoz = 0;
        private int blocosVoz = 0;
        // 2.2.3: o nível de voz exibido vem do áudio PÓS-ganho. Antes
        // tudo era medido no áudio bruto com limiar absoluto de pico
        // 0,04 — a voz dele no POCO tem pico bruto de 0,016–0,030, ou
        // seja, nenhum bloco contava como voz e o log marcava
        // nivelVoz=0.000 em turnos com transcrição presente. O bruto
        // continua guardado para o comparador de fontes e o aviso de
        // voz baixa (nível real do microfone do aparelho).
        private double somaRmsVozPos = 0;
        private int blocosVozPos = 0;

        public void registrar(byte[] pcm) {
            if (!blocoValido(pcm)) return;
            double rms = nivelRms(pcm);
            double p = nivelPico(pcm);
            somaRms += rms;
            blocos++;
            if (p > pico) pico = p;
            if (p >= PICO_BLOCO_VOZ) {
                somaRmsVoz += rms;
                blocosVoz++;
            }
        }

        /** Registra o mesmo bloco depois do ganho adaptativo (2.2.3). */
        public void registrarPosGanho(byte[] pcm) {
            if (!blocoValido(pcm)) return;
            double p = nivelPico(pcm);
            if (p >= PICO_BLOCO_VOZ_POS_GANHO) {
                somaRmsVozPos += nivelRms(pcm);
                blocosVozPos++;
            }
        }

        public double nivelMedio() { return blocos == 0 ? 0 : somaRms / blocos; }
        /**
         * RMS médio dos blocos com voz no áudio que o servidor ouve
         * (pós-ganho); sem bloco pós-ganho, cai para o bruto.
         */
        public double nivelVoz() {
            if (blocosVozPos > 0) return somaRmsVozPos / blocosVozPos;
            return blocosVoz == 0 ? 0 : somaRmsVoz / blocosVoz;
        }
        /** RMS médio de voz no áudio bruto (comparador de fontes). */
        public double nivelVozBruto() { return blocosVoz == 0 ? 0 : somaRmsVoz / blocosVoz; }
        public double pico() { return pico; }
        public int blocos() { return blocos; }
        public int blocosVoz() { return blocosVoz; }
        public int blocosVozPos() { return blocosVozPos; }

        /**
         * A voz chegou baixa demais neste turno? (nível de voz baixo com
         * picos fracos — no POCO dele: nivelMedio 0.002–0.004, pico
         * 0.05–0.14, transcrições falhadas.) Mede no áudio BRUTO: é o
         * nível real do microfone, sem o ganho maquiar.
         */
        public boolean vozBaixa() {
            return blocosVoz >= 3 && nivelVozBruto() < 0.015 && pico < 0.20;
        }

        public void reiniciar() {
            somaRms = 0;
            blocos = 0;
            pico = 0;
            somaRmsVoz = 0;
            blocosVoz = 0;
            somaRmsVozPos = 0;
            blocosVozPos = 0;
        }

        public String resumo() {
            return "nivelMedio=" + String.format(java.util.Locale.ROOT, "%.3f", nivelMedio())
                    + " nivelVoz=" + String.format(java.util.Locale.ROOT, "%.3f", nivelVoz())
                    + " pico=" + String.format(java.util.Locale.ROOT, "%.3f", pico)
                    + " blocos=" + blocos;
        }
    }

    /**
     * Comparador de fontes de captura: guarda o melhor nível útil de
     * voz de cada fonte e decide trocar quando a atual entrega voz
     * baixa demais repetidamente (a fonte "certa" varia por aparelho;
     * no POCO dele a VOICE_RECOGNITION entregava nível muito baixo).
     */
    public static final class ComparadorFontes {
        /** Turnos baixos seguidos na fonte atual para tentar a próxima. */
        public static final int TURNOS_BAIXOS_PARA_TROCAR = 2;

        private final java.util.Map<Integer, Double> melhorNivelVoz = new java.util.HashMap<>();
        private int baixosSeguidos = 0;

        /**
         * Registra o turno e diz se vale trocar de fonte agora.
         *
         * @return a fonte recomendada (a atual, se não for para trocar)
         */
        public int registrarTurno(int fonteAtual, double nivelVoz, boolean vozBaixa) {
            Double anterior = melhorNivelVoz.get(fonteAtual);
            if (anterior == null || nivelVoz > anterior) {
                melhorNivelVoz.put(fonteAtual, nivelVoz);
            }
            if (vozBaixa) {
                baixosSeguidos++;
            } else {
                baixosSeguidos = 0;
            }
            if (baixosSeguidos < TURNOS_BAIXOS_PARA_TROCAR) return fonteAtual;
            baixosSeguidos = 0;
            // Prefere a fonte conhecida com maior nível útil; se todas
            // forem fracas ou desconhecidas, gira para a próxima da ordem.
            int melhor = fonteAtual;
            double melhorNivel = melhorNivelVoz.getOrDefault(fonteAtual, 0.0);
            for (int f : ORDEM_FONTES) {
                double n = melhorNivelVoz.getOrDefault(f, -1.0);
                if (n > melhorNivel * 1.5 && n >= 0.015) {
                    melhor = f;
                    melhorNivel = n;
                }
            }
            return melhor != fonteAtual ? melhor : proximaFonte(fonteAtual);
        }

        public double melhorNivel(int fonte) {
            return melhorNivelVoz.getOrDefault(fonte, 0.0);
        }

        public int baixosSeguidos() { return baixosSeguidos; }
    }
}
