package br.com.rosielson.jarvisvideo;

import java.util.List;

/**
 * Integridade do modelo Vosk de português, em lógica pura.
 *
 * Sintoma (teste real 2026-12-13): "O modelo baixou mas não abriu" —
 * o download foi interrompido pela queda de internet dele (falha de
 * DNS às 22:05) e o zip truncado extraiu parcial, sem verificação.
 * Agora: tamanho conferido contra o Content-Length, zip validado,
 * arquivos obrigatórios conferidos, teste de abertura antes de
 * aceitar, e uma nova tentativa automática em caso de falha.
 */
public final class ModeloVosk {

    private ModeloVosk() {}

    /** Arquivos sem os quais o modelo pequeno PT não abre. */
    public static final String[] ARQUIVOS_OBRIGATORIOS = {
            "am/final.mdl",
            "conf/model.conf",
            "graph/HCLr.fst",
            "graph/Gr.fst",
            "graph/phones/word_boundary.int",
            "ivector/final.ie"
    };

    /** Tamanho esperado aproximado do zip (só referência; quem manda é o Content-Length). */
    public static final long TAMANHO_ZIP_REFERENCIA = 32_453_112L;

    /** O download chegou inteiro? Content-Length conhecido exige igualdade. */
    public static boolean tamanhoConfere(long baixado, long contentLength) {
        if (baixado <= 0) return false;
        if (contentLength > 0) return baixado == contentLength;
        // Sem Content-Length: aceita só se estiver perto do tamanho conhecido.
        return baixado >= TAMANHO_ZIP_REFERENCIA * 0.9;
    }

    /**
     * Raiz do modelo dentro do zip: as entradas vêm como
     * "vosk-model-small-pt-0.3/am/final.mdl". Devolve o prefixo da raiz
     * ("" se os arquivos estiverem na raiz do zip) ou null se o zip não
     * parece um modelo Vosk.
     */
    public static String raizNoZip(List<String> entradas) {
        if (entradas == null) return null;
        for (String e : entradas) {
            if (e == null) continue;
            String nome = e.replace('\\', '/');
            if (nome.endsWith("am/final.mdl")) {
                return nome.substring(0, nome.length() - "am/final.mdl".length());
            }
        }
        return null;
    }

    /** Todos os arquivos obrigatórios estão na lista (relativos à raiz)? */
    public static boolean arquivosCompletos(List<String> relativos) {
        if (relativos == null) return false;
        for (String obrigatorio : ARQUIVOS_OBRIGATORIOS) {
            boolean achou = false;
            for (String r : relativos) {
                if (r != null && r.replace('\\', '/').equals(obrigatorio)) {
                    achou = true;
                    break;
                }
            }
            if (!achou) return false;
        }
        return true;
    }

    /** Primeiro arquivo obrigatório faltando (para a mensagem de erro real). */
    public static String primeiroFaltante(List<String> relativos) {
        if (relativos == null) return ARQUIVOS_OBRIGATORIOS[0];
        for (String obrigatorio : ARQUIVOS_OBRIGATORIOS) {
            boolean achou = false;
            for (String r : relativos) {
                if (r != null && r.replace('\\', '/').equals(obrigatorio)) {
                    achou = true;
                    break;
                }
            }
            if (!achou) return obrigatorio;
        }
        return null;
    }

    /** Vale tentar baixar de novo automaticamente? Uma vez, só em falha de integridade/rede. */
    public static boolean deveRetentar(int tentativasFeitas) {
        return tentativasFeitas < 2;
    }

    /** Mensagem simples com o motivo real da falha. */
    public static String mensagemFalha(String etapa, String detalhe) {
        String d = detalhe == null ? "" : detalhe.trim();
        switch (etapa == null ? "" : etapa) {
            case "tamanho":
                return "o download veio incompleto (" + d + ") — provavelmente a internet caiu no meio";
            case "zip":
                return "o arquivo baixado não é um modelo válido (" + d + ")";
            case "arquivos":
                return "o modelo veio sem o arquivo " + d;
            case "abrir":
                return "o modelo não abriu no aparelho (" + d + ")";
            default:
                return d.isEmpty() ? "falha desconhecida" : d;
        }
    }
}
