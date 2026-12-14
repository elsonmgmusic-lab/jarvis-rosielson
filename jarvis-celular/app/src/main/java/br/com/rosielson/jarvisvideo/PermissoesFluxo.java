package br.com.rosielson.jarvisvideo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fluxo "permitir tudo" (2.1.5), em lógica pura: o Android não tem
 * um botão único que conceda todas as permissões sensíveis — cada
 * uma exige o diálogo do sistema, com um toque dele. O que dá para
 * fazer é juntar tudo numa sequência guiada única: microfone →
 * notificações → bolinha sobre outros aplicativos → olhar a tela,
 * abrindo cada diálogo na frente dele, um após o outro, pulando o
 * que já está concedido e fechando com o resumo falado.
 */
public final class PermissoesFluxo {

    private PermissoesFluxo() {}

    /** As permissões do fluxo, na ordem em que são pedidas. */
    public enum Permissao { MICROFONE, NOTIFICACOES, BOLINHA, TELA }

    /** Estado atual das permissões (lido do Android pelo aplicativo). */
    public static final class Estado {
        public boolean microfone;
        public boolean notificacoes;
        public boolean bolinha;
        /** Leitura de tela liberada para a próxima captura (token guardado). */
        public boolean tela;

        public Estado(boolean microfone, boolean notificacoes, boolean bolinha, boolean tela) {
            this.microfone = microfone;
            this.notificacoes = notificacoes;
            this.bolinha = bolinha;
            this.tela = tela;
        }

        public boolean concedida(Permissao p) {
            switch (p) {
                case MICROFONE: return microfone;
                case NOTIFICACOES: return notificacoes;
                case BOLINHA: return bolinha;
                case TELA: return tela;
                default: return false;
            }
        }

        public boolean tudoLiberado() {
            return microfone && notificacoes && bolinha && tela;
        }
    }

    /** O que ainda falta, na ordem do fluxo. Vazio = tudo liberado. */
    public static List<Permissao> faltantes(Estado estado) {
        List<Permissao> falta = new ArrayList<>();
        if (estado == null) return falta;
        for (Permissao p : Permissao.values()) {
            if (!estado.concedida(p)) falta.add(p);
        }
        return falta;
    }

    /** Próxima permissão a pedir (a primeira que falta), ou null se acabou. */
    public static Permissao proxima(Estado estado) {
        List<Permissao> falta = faltantes(estado);
        return falta.isEmpty() ? null : falta.get(0);
    }

    /** Nome falado de cada permissão. */
    public static String nomeFalado(Permissao p) {
        switch (p) {
            case MICROFONE: return "o microfone";
            case NOTIFICACOES: return "as notificações";
            case BOLINHA: return "a bolinha sobre os outros aplicativos";
            case TELA: return "a leitura de tela";
            default: return "a permissão";
        }
    }

    /** Orientação falada antes de abrir o diálogo de cada permissão. */
    public static String orientacao(Permissao p) {
        switch (p) {
            case MICROFONE:
                return "Primeiro o microfone: toca em Permitir no aviso do Android.";
            case NOTIFICACOES:
                return "Agora as notificações, para os lembretes apitarem na hora: toca em Permitir.";
            case BOLINHA:
                return "Agora a bolinha: vou abrir a tela do Android; liga a chave do Mix "
                        + "e volta para cá.";
            case TELA:
                return "Por último, a leitura de tela: o Android vai mostrar um aviso; "
                        + "toca em Iniciar agora. Esse toque é exigência do Android a cada "
                        + "leitura nova, não dá para pular.";
            default:
                return "";
        }
    }

    /** Linha de estado para a seção Permissões das Configurações. */
    public static String linhaEstado(Permissao p, boolean concedida) {
        switch (p) {
            case MICROFONE:
                return "Microfone: " + (concedida ? "permitido" : "falta permitir");
            case NOTIFICACOES:
                return "Notificações: " + (concedida ? "permitidas" : "falta permitir");
            case BOLINHA:
                return "Bolinha sobre outros aplicativos: "
                        + (concedida ? "permitida" : "falta permitir");
            case TELA:
                return "Leitura de tela: " + (concedida
                        ? "liberada para a próxima leitura"
                        : "o Android pede um toque em \"Iniciar agora\" na hora de olhar");
            default:
                return "";
        }
    }

    /** Resumo falado no fim do fluxo: tudo liberado ou o que ficou faltando. */
    public static String resumoFalado(Estado estado) {
        if (estado != null && estado.tudoLiberado()) {
            return "Pronto, tudo liberado, Rosielson: microfone, notificações, bolinha "
                    + "e leitura de tela. Não precisa caçar permissão nenhuma nas configurações.";
        }
        List<Permissao> falta = faltantes(estado);
        StringBuilder sb = new StringBuilder("Quase lá, Rosielson. Ficou faltando: ");
        for (int i = 0; i < falta.size(); i++) {
            if (i > 0) sb.append(i == falta.size() - 1 ? " e " : ", ");
            sb.append(nomeFalado(falta.get(i)));
        }
        sb.append(". Quando quiser, fala \"permitir tudo\" que eu conduzo de novo "
                + "só o que falta.");
        return sb.toString();
    }

    /** Ele pediu o fluxo guiado de permissões? ("permitir tudo", "libera tudo"...) */
    public static boolean querPermitirTudo(String texto) {
        if (texto == null) return false;
        String f = normalizar(texto);
        if (f.isEmpty()) return false;
        return f.contains("permitir tudo") || f.contains("permite tudo")
                || f.contains("libera tudo") || f.contains("liberar tudo")
                || f.contains("autoriza tudo") || f.contains("autorizar tudo")
                || f.contains("todas as permissoes") || f.contains("todas permissoes")
                || f.contains("permissoes tudo") || f.contains("libera as permissoes")
                || f.contains("permitir as permissoes");
    }

    static String normalizar(String texto) {
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
