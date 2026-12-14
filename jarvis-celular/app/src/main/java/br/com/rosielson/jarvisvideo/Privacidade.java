package br.com.rosielson.jarvisvideo;

/**
 * Privacidade do registro de erros (2.2.2, lógica pura).
 *
 * O registro ("Ver / copiar registro de erros") é o que o Rosielson
 * copia e manda quando algo falha — então ele NÃO pode guardar o que
 * foi falado (dele, de quem estava perto ou da TV). Até a 2.2.1 as
 * linhas de eco, de idioma e da vigia gravavam a transcrição inteira.
 * Agora gravam só o tamanho: dá para diagnosticar (veio texto? quanto?)
 * sem expor a conversa.
 */
public final class Privacidade {

    private Privacidade() {}

    /** Resumo seguro de um texto falado: só o tamanho, nunca o conteúdo. */
    public static String resumo(String texto) {
        if (texto == null) return "[vazio]";
        String t = texto.trim();
        if (t.isEmpty()) return "[vazio]";
        int palavras = t.split("\\s+").length;
        return "[" + palavras + (palavras == 1 ? " palavra, " : " palavras, ")
                + t.length() + " caracteres]";
    }
}
