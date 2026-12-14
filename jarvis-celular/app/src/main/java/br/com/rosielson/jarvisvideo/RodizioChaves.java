package br.com.rosielson.jarvisvideo;

import java.util.Locale;

/**
 * Rodízio das chaves do Google (até 3, de contas diferentes, igual ao
 * Assistência UNI): quando uma chave atinge o limite de cota ou é recusada,
 * a próxima assume automaticamente. Lógica pura — quem chama as APIs
 * (voz, texto, Live) usa este ajudante para decidir a troca e avisar.
 */
public final class RodizioChaves {

    private RodizioChaves() {}

    public static final int MAX_CHAVES = 3;

    public enum MotivoTroca { COTA, CHAVE_RECUSADA, MODELO_INDISPONIVEL, NENHUM }

    /**
     * A falha é de cota/limite? HTTP 429, ou mensagem falando de limite,
     * cota, quota, resource_exhausted ou rate (sem diferenciar maiúsculas).
     * 401/403 não é cota: é chave recusada (troca também, com outro motivo).
     */
    public static boolean ehFalhaDeCota(int http, String mensagem) {
        if (http == 429) return true;
        if (mensagem == null) return false;
        String m = mensagem.toLowerCase(Locale.ROOT);
        return m.contains("limite") || m.contains("cota") || m.contains("quota")
                || m.contains("resource_exhausted") || m.contains("rate");
    }

    /** Motivo para trocar de chave: cota (429/limite), chave recusada (401/403), modelo fora da conta (404) ou nenhum. */
    public static MotivoTroca motivoTroca(int http, String mensagem) {
        if (ehFalhaDeCota(http, mensagem)) return MotivoTroca.COTA;
        if (http == 401 || http == 403) return MotivoTroca.CHAVE_RECUSADA;
        if (http == 404) return MotivoTroca.MODELO_INDISPONIVEL;
        return MotivoTroca.NENHUM;
    }

    /** Próxima chave do rodízio (circular), ou -1 quando não há para onde trocar. */
    public static int proximoIndice(int atual, int total) {
        if (total <= 1) return -1;
        if (atual < 0) return 0;
        return (atual + 1) % total;
    }

    /** Rótulo curto para a tela: "chave 2 de 3" (índice começando em 0). */
    public static String rotulo(int indice, int total) {
        return "chave " + (indice + 1) + " de " + total;
    }

    /** Aviso discreto falado quando uma chave passa o bastão para a próxima. */
    public static String avisoTroca(int deIndice, int paraIndice, int total, MotivoTroca motivo) {
        String de = "A chave " + (deIndice + 1);
        String para = "usando a chave " + (paraIndice + 1) + ".";
        if (motivo == MotivoTroca.CHAVE_RECUSADA) {
            return de + " foi recusada pelo Google; " + para;
        }
        if (motivo == MotivoTroca.MODELO_INDISPONIVEL) {
            return de + " não tem este modelo liberado no Google; " + para;
        }
        return de + " atingiu o limite do Google; " + para;
    }

    /** Aviso quando todas as chaves falharam: cai para a voz do celular. */
    public static String avisoTodasFalharam(int total) {
        if (total <= 1) {
            return "A chave do Google está no limite agora, Rosielson. Tente daqui a pouco; "
                    + "enquanto isso uso a voz do celular.";
        }
        return "As " + total + " chaves do Google estão no limite agora, Rosielson. "
                + "Tente daqui a pouco; enquanto isso uso a voz do celular.";
    }
}
