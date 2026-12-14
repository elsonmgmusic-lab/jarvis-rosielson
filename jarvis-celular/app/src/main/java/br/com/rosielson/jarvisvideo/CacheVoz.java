package br.com.rosielson.jarvisvideo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Cache de áudio da voz do PC e política de espera no limite 429, em
 * lógica pura.
 *
 * Sintoma (teste real 2026-12-13): a síntese de voz da reserva bateu
 * no limite por minuto da chave gratuita (429) e caiu para a voz do
 * celular no meio da conversa. Frases repetidas ("Tô ouvindo sim,
 * Rosielson. Pode falar.", avisos, confirmações) agora são sintetizadas
 * uma vez e guardadas no aparelho; no 429, espera 2–3 s e repete antes
 * de desistir da voz do PC.
 */
public final class CacheVoz {

    private CacheVoz() {}

    /** Teto do cache em disco (2.1.5: maior, para bater menos no 429). */
    public static final int MAX_ITENS = 200;
    public static final long MAX_BYTES = 40L * 1024 * 1024;
    /** Espera antes de repetir a síntese após um 429 (limite por minuto). */
    public static final long ESPERA_COTA_MS = 2_500;
    /** Repetições da mesma chave após 429 antes de girar/desistir. */
    public static final int REPETICOES_COTA = 2;

    /**
     * Frases de sistema pré-geradas (2.1.5): sintetizadas uma vez ao
     * salvar a chave/testar a voz e guardadas no cache, para as falas
     * mais repetidas não gastarem cota a cada uso.
     */
    public static final String[] FRASES_SISTEMA = {
            "Tô ouvindo sim, Rosielson. Pode falar.",
            "Beleza, fico quieto aqui.",
            "Voltei, pode falar.",
            "Pronto, estou no modo flutuante.",
            "Já estou no modo flutuante, Rosielson.",
            "Posso olhar sua tela, Rosielson?",
            "Posso olhar sua tela para copiar, Rosielson?",
            "Não entendi, pode repetir?",
            "Beleza, não olhei.",
            "Pronto, tudo liberado, Rosielson.",
            "Estou ouvindo, pode falar.",
            "Pois não, Rosielson?"
    };

    /**
     * Aviso de cota uma vez por episódio (2.1.5): ao bater 429, avisa
     * uma vez que a chave atingiu o limite por minuto e que as 3
     * chaves do Assistência UNI resolvem; não repete o aviso a cada
     * frase. Uma síntese com sucesso encerra o episódio.
     */
    public static final class AvisoCota {
        public static final String TEXTO =
                "Sua chave atingiu o limite por minuto, Rosielson. Com as três chaves do "
                        + "Assistência UNI isso some. Vou usar a voz do celular por enquanto.";

        private boolean jaAvisou = false;

        /** Registra uma falha de cota; true = deve falar o aviso agora. */
        public synchronized boolean registrarFalhaCota() {
            if (jaAvisou) return false;
            jaAvisou = true;
            return true;
        }

        /** Uma síntese deu certo: o episódio de cota acabou. */
        public synchronized void registrarSucesso() {
            jaAvisou = false;
        }

        public synchronized boolean jaAvisou() {
            return jaAvisou;
        }
    }

    /** Chave do cache: voz + texto limpo (mesma frase+voz = mesmo áudio). */
    public static String chave(String voz, String textoLimpo) {
        String base = VozGemini.vozSegura(voz) + "|" + (textoLimpo == null ? "" : textoLimpo.trim());
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(base.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(base.hashCode());
        }
    }

    /** Item do cache para a decisão de limpeza (LRU por último uso). */
    public static final class Item {
        public final String chave;
        public final long bytes;
        public final long ultimoUsoMs;

        public Item(String chave, long bytes, long ultimoUsoMs) {
            this.chave = chave;
            this.bytes = bytes;
            this.ultimoUsoMs = ultimoUsoMs;
        }
    }

    /**
     * Quais chaves apagar para caber nos tetos: as menos usadas
     * recentemente saem primeiro; a recém-guardada nunca sai.
     */
    public static List<String> paraApagar(List<Item> itens, String chaveProtegida) {
        List<String> apagar = new ArrayList<>();
        if (itens == null || itens.isEmpty()) return apagar;
        List<Item> ordenados = new ArrayList<>(itens);
        ordenados.sort(Comparator.comparingLong(i -> i.ultimoUsoMs));
        long totalBytes = 0;
        for (Item i : ordenados) totalBytes += i.bytes;
        int restantes = ordenados.size();
        for (Item i : ordenados) {
            if (restantes <= MAX_ITENS && totalBytes <= MAX_BYTES) break;
            if (i.chave != null && i.chave.equals(chaveProtegida)) continue;
            apagar.add(i.chave);
            totalBytes -= i.bytes;
            restantes--;
        }
        return apagar;
    }

    /** Após um 429, vale esperar e repetir a mesma chave? */
    public static boolean deveEsperarERepetir(int tentativasCotaNaChave) {
        return tentativasCotaNaChave < REPETICOES_COTA;
    }
}
