package br.com.rosielson.jarvisvideo;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Set;

/**
 * Defesa contra o Mix conversar consigo mesmo (eco da própria voz
 * pelo alto-falante voltando pelo microfone), em lógica pura.
 *
 * Sintoma (teste real 2026-12-13, 2.1.2): ele perguntava "tudo bem?",
 * respondia, e aí "respondia" a própria resposta como se fosse o
 * Rosielson — transcrições de entrada como "Tô ouvindo, sim." e "Tudo
 * ótimo." eram falas do próprio Mix voltando, com "interrupção
 * confirmada" a cada poucos segundos.
 *
 * Três camadas, além do AEC do Android (modo de comunicação):
 * 1. Referência de eco no detector de interrupção (Interrupcao): o
 *    corte local só dispara com fala acima do eco esperado. O áudio
 *    do microfone vai para a Live SEMPRE (duplex de verdade): enquanto
 *    o Mix fala e o nível é só eco, o bloco vai atenuado
 *    (fatorEnvio) — o servidor ouve o ambiente sem o eco disparar o
 *    VAD, e o começo de uma interrupção nunca é comido por uma porta
 *    fechada. (Até a 2.1.5 a porta silenciava o microfone e a janela
 *    de 300 ms comia o início das interrupções: "às vezes vai, às
 *    vezes não".)
 * 2. Filtro por conteúdo: transcrição de entrada com alta sobreposição
 *    de palavras com o que o Mix acabou de falar é eco, não é ele.
 * 3. Ecos repetidos: reduz o volume de reprodução e sugere fone.
 */
public final class FiltroEco {

    private FiltroEco() {}

    /** Guarda mínima no onset de cada frase do Mix (ms) — a referência de eco cobre o resto. */
    public static final long PROTECAO_INICIO_FALA_MS = 40;
    /** Fator de atenuação do bloco quando ele é provavelmente só eco. */
    public static final double FATOR_ECO = 0.30;
    /** Sobreposição de palavras (0..1) para considerar a entrada eco. */
    public static final double SOBREPOSICAO_ECO = 0.60;
    /** Ecos seguidos para reduzir o volume e sugerir fone. */
    public static final int ECOS_PARA_REDUZIR_VOLUME = 3;
    /** Volume de reprodução após ecos repetidos (0..1). */
    public static final float VOLUME_REDUZIDO = 0.75f;
    /** Atenuação forçada após um turno de eco detectado (ms) — curta, para não comer o próximo início de fala dele. */
    public static final long SILENCIO_POS_ECO_MS = 400;

    public enum Porta { ENVIAR, SILENCIAR }

    /**
     * Porta antiga (até a 2.1.5 silenciava o microfone durante a fala).
     * Na 2.1.6 o áudio vai sempre: quem protege do eco é a referência
     * do detector + a atenuação de {@link #fatorEnvio} + o filtro por
     * conteúdo. Mantida para compatibilidade: sempre ENVIAR.
     */
    public static Porta porta(double nivelMic, double nivelSaidaEco,
                              boolean falando, long msDesdeInicioFala) {
        return Porta.ENVIAR;
    }

    /**
     * Fator de envio do bloco do microfone (2.1.6, duplex):
     * - Mix calado ou ele falando por cima: 1.0 (áudio cheio).
     * - Mix falando e nível no patamar do eco esperado: atenua para
     *   {@link #FATOR_ECO} — o servidor continua ouvindo o ambiente
     *   (o VAD percebe a interrupção nascendo), mas o eco residual não
     *   abre turno falso nem vira auto-conversa.
     *
     * @param nivelMic    nível do microfone neste bloco (0..1), pós-ganho
     * @param ecoEsperado eco esperado neste bloco (Interrupcao.ReferenciaEco)
     * @param falando     o Mix está falando agora
     * @param usuarioFalando o detector vê fala dele acima do eco
     */
    public static double fatorEnvio(double nivelMic, double ecoEsperado,
                                    boolean falando, boolean usuarioFalando) {
        return fatorEnvio(nivelMic, ecoEsperado, falando, usuarioFalando, false);
    }

    /**
     * Idem, durante a suspeita do CorteSuave (2.2.3): enquanto a
     * interrupção não se confirma, o bloco vai ATENUADO mesmo com o
     * detector vendo nível acima do eco. Antes ia cheio — o servidor
     * ouvia o eco como fala de verdade, confirmava a interrupção e o
     * modelo respondia ao fragmento de eco em ciclo. A voz dele de
     * verdade continua audível atenuada (o corte local em ~450 ms é
     * quem para o Mix; o servidor confirma depois, já com áudio cheio
     * após o corte).
     */
    public static double fatorEnvio(double nivelMic, double ecoEsperado,
                                    boolean falando, boolean usuarioFalando,
                                    boolean suspeitando) {
        if (suspeitando) return FATOR_ECO;
        if (!falando || usuarioFalando) return 1.0;
        double limiar = Math.max(Interrupcao.LIMIAR_MINIMO,
                ecoEsperado * Interrupcao.MARGEM_ECO + Interrupcao.FOLGA_ECO);
        return nivelMic > limiar ? 1.0 : FATOR_ECO;
    }

    /** Aplica um fator de atenuação a um bloco PCM 16 bits (bloco novo). */
    public static byte[] atenuar(byte[] pcm, double fator) {
        if (pcm == null || fator >= 1.0) return pcm;
        byte[] saida = new byte[pcm.length];
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int amostra = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            int v = (int) Math.round(amostra * fator);
            saida[i] = (byte) (v & 0xFF);
            saida[i + 1] = (byte) ((v >> 8) & 0xFF);
        }
        return saida;
    }

    /** Palavras significativas de um texto (sem acento, minúsculas, sem curtas). */
    public static Set<String> palavras(String texto) {
        Set<String> conjunto = new HashSet<>();
        if (texto == null) return conjunto;
        String limpo = Normalizer.normalize(texto.toLowerCase(java.util.Locale.ROOT),
                        Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9 ]", " ");
        for (String p : limpo.split("\\s+")) {
            if (p.length() >= 3) conjunto.add(p);
        }
        return conjunto;
    }

    /**
     * Sobreposição da entrada sobre a saída recente: fração das palavras
     * da entrada que aparecem no que o Mix falou. Entrada vazia ou
     * saída vazia → 0 (sem evidência de eco). Palavra cortada pelo eco
     * conta como comum quando uma é prefixo da outra (mín. 4 letras):
     * o eco volta picotado ("ouvin..." de "ouvindo").
     */
    public static double sobreposicao(String entrada, String saidaRecente) {
        Set<String> pe = palavras(entrada);
        if (pe.isEmpty()) return 0;
        Set<String> ps = palavras(saidaRecente);
        if (ps.isEmpty()) return 0;
        int comuns = 0;
        for (String p : pe) if (contemPalavra(ps, p)) comuns++;
        return (double) comuns / pe.size();
    }

    private static boolean contemPalavra(Set<String> conjunto, String palavra) {
        if (conjunto.contains(palavra)) return true;
        if (palavra.length() < 4) return false;
        for (String outra : conjunto) {
            if (outra.length() >= 4
                    && (outra.startsWith(palavra) || palavra.startsWith(outra))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A transcrição de entrada é eco do que o Mix acabou de falar?
     * Exige sobreposição alta E proximidade no tempo (durante a fala ou
     * logo depois — o eco não volta minutos depois).
     *
     * 2.2.3: fragmento CURTO cujas palavras significativas estão TODAS
     * na fala recente do Mix também é eco, mesmo abaixo do limiar
     * geral — no teste real os fragmentos eram "[2 palavras, 8
     * caracteres]" repetidos, e a sobreposição parcial (palavra
     * picotada, palavra curta filtrada) deixava passar. Fragmento de
     * uma palavra só de 3 letras ("sim") não conta: é resposta dele.
     */
    public static boolean ehEco(String entrada, String saidaRecente,
                                boolean falando, long msDesdeFimFala) {
        if (entrada == null || entrada.trim().isEmpty()) return false;
        if (!falando && msDesdeFimFala > 4000) return false;
        // Resposta curta de uma palavra ("sim", "não", "é") é dele,
        // mesmo se a palavra apareceu na fala do Mix.
        if (palavras(entrada).size() <= 1 && entrada.trim().length() < 5) return false;
        if (sobreposicao(entrada, saidaRecente) >= SOBREPOSICAO_ECO) return true;
        Set<String> pe = palavras(entrada);
        if (pe.isEmpty() || pe.size() > 3) return false;
        Set<String> ps = palavras(saidaRecente);
        if (ps.isEmpty()) return false;
        for (String p : pe) {
            if (!contemPalavra(ps, p)) return false;
        }
        return entrada.trim().length() >= 5;
    }

    /** Contador de ecos seguidos: decide reduzir volume e sugerir fone. */
    public static final class ContadorEcos {
        private int seguidos = 0;

        public void registrarEco() { seguidos++; }
        public void registrarFalaReal() { seguidos = 0; }
        public int seguidos() { return seguidos; }

        public boolean deveReduzirVolume() {
            return seguidos >= ECOS_PARA_REDUZIR_VOLUME;
        }

        public float volumeSugerido() {
            return deveReduzirVolume() ? VOLUME_REDUZIDO : 1.0f;
        }
    }
}
