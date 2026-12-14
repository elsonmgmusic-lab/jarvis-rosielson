import br.com.rosielson.jarvisvideo.AudioEntrada;
import br.com.rosielson.jarvisvideo.CacheVoz;
import br.com.rosielson.jarvisvideo.FiltroEco;
import br.com.rosielson.jarvisvideo.Intencao;
import br.com.rosielson.jarvisvideo.ModeloVosk;
import br.com.rosielson.jarvisvideo.RedeReconexao;
import br.com.rosielson.jarvisvideo.ComandoGeral;
import br.com.rosielson.jarvisvideo.ComandoVoz;
import br.com.rosielson.jarvisvideo.Conversa;
import br.com.rosielson.jarvisvideo.DiagnosticoConexao;
import br.com.rosielson.jarvisvideo.Dialogo;
import br.com.rosielson.jarvisvideo.DialogoGemini;
import br.com.rosielson.jarvisvideo.EnviadorQuadros;
import br.com.rosielson.jarvisvideo.FerramentasLive;
import br.com.rosielson.jarvisvideo.Interrupcao;
import br.com.rosielson.jarvisvideo.GitHubCliente;
import br.com.rosielson.jarvisvideo.JsonMini;
import br.com.rosielson.jarvisvideo.Lembretes;
import br.com.rosielson.jarvisvideo.ConfiguracaoVoz;
import br.com.rosielson.jarvisvideo.EstadoBolha;
import br.com.rosielson.jarvisvideo.PersonagemFlutuante;
import br.com.rosielson.jarvisvideo.ApontarTela;
import br.com.rosielson.jarvisvideo.RodizioChaves;
import br.com.rosielson.jarvisvideo.SaidaVoz;
import br.com.rosielson.jarvisvideo.Legenda;
import br.com.rosielson.jarvisvideo.LiveProtocolo;
import br.com.rosielson.jarvisvideo.OrbAnimacao;
import br.com.rosielson.jarvisvideo.PersonaJarvis;
import br.com.rosielson.jarvisvideo.Silencio;
import br.com.rosielson.jarvisvideo.Tempos;
import br.com.rosielson.jarvisvideo.TelaVoz;
import br.com.rosielson.jarvisvideo.VozGemini;
import br.com.rosielson.jarvisvideo.IdiomaTranscricao;
import br.com.rosielson.jarvisvideo.PermissoesFluxo;
import br.com.rosielson.jarvisvideo.CopiaTela;
import br.com.rosielson.jarvisvideo.VigiaTurno;
import br.com.rosielson.jarvisvideo.CapturaLogica;
import br.com.rosielson.jarvisvideo.AcompanhamentoTela;
import br.com.rosielson.jarvisvideo.EsperaPersonagem;
import br.com.rosielson.jarvisvideo.GestoToque;
import br.com.rosielson.jarvisvideo.Privacidade;
import br.com.rosielson.jarvisvideo.IdentificadorApp;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Testes da lógica pura + modos para o teste de pipeline com ffmpeg na VM. */
public class TesteLogica {
    static int falhas = 0;

    static void conferir(boolean cond, String nome) {
        if (cond) System.out.println("OK  " + nome);
        else { System.out.println("FALHOU  " + nome); falhas++; }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("filtro")) {
            // uso: filtro <log> <duracao> -> imprime o filter_complex
            String log = new String(Files.readAllBytes(Paths.get(args[1])));
            double dur = Double.parseDouble(args[2]);
            List<Silencio.Trecho> sil = Silencio.lerSilencios(log, dur);
            List<Silencio.Trecho> manter = Silencio.trechosParaManter(sil, dur, 0.15, 0.35);
            System.out.println(Silencio.filtroConcat(manter));
            System.err.println("removido=" + Silencio.totalRemovido(manter, dur));
            return;
        }
        if (args.length > 0 && args[0].equals("ass")) {
            // uso: ass <largura> <altura> -> imprime ASS com palavras de exemplo
            List<Legenda.Palavra> palavras = new ArrayList<>();
            palavras.add(new Legenda.Palavra("computador", 0.20, 0.90));
            palavras.add(new Legenda.Palavra("completo", 0.95, 1.50));
            palavras.add(new Legenda.Palavra("por", 1.55, 1.75));
            palavras.add(new Legenda.Palavra("seiscentos", 1.80, 2.40));
            palavras.add(new Legenda.Palavra("reais", 2.45, 3.00));
            System.out.print(Legenda.gerarAss(palavras,
                    Integer.parseInt(args[1]), Integer.parseInt(args[2])));
            return;
        }

        // --- Tempos ---
        conferir(Math.abs(Tempos.paraSegundos("1:30") - 90) < 0.001, "tempo 1:30 = 90s");
        conferir(Math.abs(Tempos.paraSegundos("45") - 45) < 0.001, "tempo 45 = 45s");
        conferir(Math.abs(Tempos.paraSegundos("0:10") - 10) < 0.001, "tempo 0:10 = 10s");
        conferir(Tempos.paraSegundos("abc") < 0, "tempo invalido rejeitado");
        conferir(Tempos.formatar(90).equals("1:30"), "formatar 90 = 1:30");

        // --- Silêncio: log típico do silencedetect ---
        String log = "[silencedetect @ 0x55] silence_start: 3.000\n"
                + "[silencedetect @ 0x55] silence_end: 5.000 | silence_duration: 2.000\n"
                + "[silencedetect @ 0x55] silence_start: 8.000\n"
                + "[silencedetect @ 0x55] silence_end: 8.200 | silence_duration: 0.200\n"
                + "[silencedetect @ 0x55] silence_start: 10.000\n";
        List<Silencio.Trecho> sil = Silencio.lerSilencios(log, 12.0);
        conferir(sil.size() == 3, "leu 3 silencios (inclui aberto no fim)");
        conferir(Math.abs(sil.get(0).inicio - 3.0) < 0.001 && Math.abs(sil.get(0).fim - 5.0) < 0.001, "silencio 3-5");
        conferir(Math.abs(sil.get(2).fim - 12.0) < 0.001, "silencio aberto fecha na duracao");

        List<Silencio.Trecho> manter = Silencio.trechosParaManter(sil, 12.0, 0.15, 0.35);
        // silêncio de 0.2s é ignorado; 3-5 vira remoção 3.15-4.85; 10-12 vira 10.15-11.85
        conferir(manter.size() == 3, "3 trechos mantidos");
        conferir(Math.abs(manter.get(0).fim - 3.15) < 0.001, "margem protege fim da fala (3.15)");
        conferir(Math.abs(manter.get(1).inicio - 4.85) < 0.001, "margem protege inicio da fala (4.85)");
        conferir(Math.abs(manter.get(1).fim - 10.15) < 0.001, "segundo trecho ate 10.15");
        double removido = Silencio.totalRemovido(manter, 12.0);
        conferir(Math.abs(removido - 3.4) < 0.01, "removido = 3.4s");

        String filtro = Silencio.filtroConcat(manter);
        conferir(filtro.contains("trim=start=0.000:end=3.150"), "filtro tem trim do 1o trecho");
        conferir(filtro.contains("concat=n=3:v=1:a=1"), "filtro tem concat n=3");

        // silêncio curto demais não remove nada
        List<Silencio.Trecho> soCurto = new ArrayList<>();
        soCurto.add(new Silencio.Trecho(2, 2.2));
        List<Silencio.Trecho> m2 = Silencio.trechosParaManter(soCurto, 10, 0.15, 0.35);
        conferir(m2.size() == 1 && Silencio.totalRemovido(m2, 10) < 0.001, "silencio curto nao remove");

        // --- Legenda karaokê ---
        List<Legenda.Palavra> palavras = new ArrayList<>();
        palavras.add(new Legenda.Palavra("computador", 0.20, 0.90));
        palavras.add(new Legenda.Palavra("completo", 0.95, 1.50));
        palavras.add(new Legenda.Palavra("por", 1.55, 1.75));
        palavras.add(new Legenda.Palavra("seiscentos", 1.80, 2.40));
        palavras.add(new Legenda.Palavra("reais", 2.45, 3.00));
        String ass = Legenda.gerarAss(palavras, 1080, 1920);
        conferir(ass.contains("&H0000FFFF"), "ASS cor primaria amarela");
        conferir(ass.contains("&H00FFFFFF"), "ASS cor secundaria branca");
        conferir(ass.contains("{\\k75}COMPUTADOR"), "karaoke 1a palavra 75cs maiuscula");
        conferir(ass.contains("Dialogue: 0,0:00:00.20"), "dialogo comeca em 0.20s");
        conferir(ass.contains("PlayResX: 1080"), "resolucao no ASS");

        // --- Comandos de voz ---
        conferir(ComandoVoz.interpretar("tira as pausas").acao == ComandoVoz.Acao.TIRAR_PAUSAS, "voz: tira as pausas");
        conferir(ComandoVoz.interpretar("coloca a legenda").acao == ComandoVoz.Acao.COLOCAR_LEGENDA, "voz: coloca a legenda");
        conferir(ComandoVoz.interpretar("edita esse vídeo").acao == ComandoVoz.Acao.EDITAR_SEM_LEGENDA, "voz: edita esse video");
        conferir(ComandoVoz.interpretar("edita sem legenda").acao == ComandoVoz.Acao.EDITAR_SEM_LEGENDA, "voz: edita sem legenda");
        conferir(ComandoVoz.interpretar("faz tudo de uma vez").acao == ComandoVoz.Acao.TUDO, "voz: faz tudo");
        conferir(ComandoVoz.interpretar("melhora o áudio").acao == ComandoVoz.Acao.MELHORAR_AUDIO, "voz: melhora o audio");
        conferir(ComandoVoz.interpretar("gera a prévia leve").acao == ComandoVoz.Acao.PREVIA, "voz: previa leve");
        conferir(ComandoVoz.interpretar("compartilha o vídeo").acao == ComandoVoz.Acao.COMPARTILHAR, "voz: compartilhar");
        conferir(ComandoVoz.interpretar("faz um café").acao == ComandoVoz.Acao.DESCONHECIDO, "voz: desconhecido");

        ComandoVoz.Resultado c1 = ComandoVoz.interpretar("corta de 10 a 20 segundos");
        conferir(c1.acao == ComandoVoz.Acao.CORTAR_REMOVER && c1.inicio == 10 && c1.fim == 20, "voz: corta 10 a 20s");
        ComandoVoz.Resultado c2 = ComandoVoz.interpretar("remove de um minuto e vinte até dois minutos");
        conferir(c2.acao == ComandoVoz.Acao.CORTAR_REMOVER && c2.inicio == 80 && c2.fim == 120, "voz: remove 1:20 a 2:00 por extenso");
        ComandoVoz.Resultado c3 = ComandoVoz.interpretar("mantém só de 0:05 a 0:30");
        conferir(c3.acao == ComandoVoz.Acao.CORTAR_MANTER && c3.inicio == 5 && c3.fim == 30, "voz: manter so 0:05 a 0:30");
        ComandoVoz.Resultado c4 = ComandoVoz.interpretar("corta de dez a vinte e cinco segundos");
        conferir(c4.acao == ComandoVoz.Acao.CORTAR_REMOVER && c4.inicio == 10 && c4.fim == 25, "voz: corta dez a vinte e cinco");
        ComandoVoz.Resultado c5 = ComandoVoz.interpretar("corta aí");
        conferir(c5.acao == ComandoVoz.Acao.DESCONHECIDO && c5.descricao.contains("tempos"), "voz: corte sem tempos pede tempos");

        // --- Modo conversa contínua (máquina de estados) ---
        long t0 = 1_000_000L;
        Conversa cv = new Conversa();
        conferir(cv.estado() == Conversa.Estado.DESLIGADO && !cv.podeOuvirAgora(), "conversa: nasce desligada");
        cv.ligar(t0);
        conferir(cv.estado() == Conversa.Estado.OUVINDO && cv.podeOuvirAgora(), "conversa: ligar -> ouvindo");
        conferir(cv.janelaAberta(t0 + 1000), "conversa: janela abre ao ligar");

        // dentro da janela, sem chamar o nome, o comando vale
        Conversa.Decisao d1 = cv.processarFala("tira as pausas", t0 + 2000);
        conferir(d1.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                && d1.resultado.acao == ComandoVoz.Acao.TIRAR_PAUSAS, "conversa: janela aceita comando sem nome");
        cv.iniciouFala();
        conferir(cv.estado() == Conversa.Estado.FALANDO && cv.podeOuvirAgora(),
                "conversa 2.1: falando mantem o microfone aberto (barge-in)");
        cv.terminouDeFalar(t0 + 5000);
        conferir(cv.estado() == Conversa.Estado.AGUARDANDO_CONFIRMACAO && cv.podeOuvirAgora(),
                "conversa: apos a pergunta, espera sim/nao ouvindo");

        // "sim" confirma e o ciclo segue: executar -> falar -> ouvir
        Conversa.Decisao d2 = cv.processarFala("sim", t0 + 6000);
        conferir(d2.tipo == Conversa.TipoDecisao.CONFIRMACAO_SIM
                && d2.resultado.acao == ComandoVoz.Acao.TIRAR_PAUSAS, "conversa: sim confirma a edicao");
        cv.iniciarExecucao();
        conferir(cv.estado() == Conversa.Estado.EXECUTANDO && cv.podeOuvirAgora(),
                "conversa 2.1: editando continua ouvindo");
        cv.terminouExecucao(t0 + 55_000);
        conferir(cv.estado() == Conversa.Estado.OUVINDO && cv.janelaAberta(t0 + 56_000),
                "conversa 2.1: fim da edicao volta a ouvir com janela aberta");
        cv.iniciouFala(); // "Pronto!"
        cv.terminouDeFalar(t0 + 60_000);
        conferir(cv.estado() == Conversa.Estado.OUVINDO && cv.janelaAberta(t0 + 61_000),
                "conversa: ciclo completo volta a ouvir com janela aberta");

        // janela expirada + sem nome = retorno visual "chame por Mix" (nunca silêncio)
        long t1 = t0 + 60_000 + Conversa.JANELA_CONVERSA_MS + 1000;
        Conversa.Decisao d3 = cv.processarFala("tira as pausas", t1);
        conferir(d3.tipo == Conversa.TipoDecisao.SEM_NOME && cv.estado() == Conversa.Estado.OUVINDO,
                "conversa: sem nome fora da janela -> dica visual, sem executar");
        // chamando pelo nome, vale de novo
        Conversa.Decisao d4 = cv.processarFala("Mix, coloca a legenda", t1 + 1000);
        conferir(d4.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                && d4.resultado.acao == ComandoVoz.Acao.COLOCAR_LEGENDA && d4.chamouNome,
                "conversa: chamando Mix o comando vale");
        conferir(d4.textoLimpo.equals("coloca a legenda"), "conversa: nome sai do texto do comando");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 3000);
        // "não" cancela
        Conversa.Decisao d5 = cv.processarFala("não", t1 + 4000);
        conferir(d5.tipo == Conversa.TipoDecisao.CONFIRMACAO_NAO && !cv.temPendente(), "conversa: nao cancela");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 6000);

        // só chamar o nome: responde e abre a janela
        Conversa.Decisao d6 = cv.processarFala("ei Mix", t1 + 200_000);
        conferir(d6.tipo == Conversa.TipoDecisao.SO_CHAMOU, "conversa: so o nome -> pois nao");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 202_000);
        conferir(cv.janelaAberta(t1 + 203_000), "conversa: janela abre apos o pois nao");

        // ação rápida não pede confirmação
        Conversa.Decisao d7 = cv.processarFala("assiste o resultado", t1 + 204_000);
        conferir(d7.tipo == Conversa.TipoDecisao.COMANDO
                && d7.resultado.acao == ComandoVoz.Acao.ASSISTIR, "conversa: assistir e imediato");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 206_000);

        // desconhecido: com nome ou na janela, responde "não entendi" falando (nunca silêncio)
        Conversa.Decisao d8 = cv.processarFala("Mix, faz um café", t1 + 207_000);
        conferir(d8.tipo == Conversa.TipoDecisao.NAO_ENTENDI
                && d8.resultado.acao == ComandoVoz.Acao.DESCONHECIDO
                && d8.resultado.descricao.startsWith("Não entendi"), "conversa: desconhecido com nome -> nao entendi falado");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 209_000);
        Conversa.Decisao d9 = cv.processarFala("o tempo tá bonito hoje", t1 + 210_000);
        conferir(d9.tipo == Conversa.TipoDecisao.NAO_ENTENDI, "conversa: fala na janela sem comando -> nao entendi falado");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 210_500); // ele fala o "não entendi" e volta a ouvir

        // confirmação: resposta inválida repete a pergunta 1x, depois cancela
        Conversa.Decisao d10 = cv.processarFala("Mix, faz tudo", t1 + 211_000);
        conferir(d10.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO, "conversa: faz tudo pede confirmacao");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 213_000);
        Conversa.Decisao d11 = cv.processarFala("hã?", t1 + 214_000);
        conferir(d11.tipo == Conversa.TipoDecisao.REPETIR_PERGUNTA && cv.temPendente(), "conversa: invalida repete a pergunta");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 216_000);
        Conversa.Decisao d12 = cv.processarFala("sei lá", t1 + 217_000);
        conferir(d12.tipo == Conversa.TipoDecisao.CONFIRMACAO_NAO && !cv.temPendente(), "conversa: 2a invalida cancela");
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 219_000);

        // confirmação expirada: "sim" tardio não executa nada
        cv.processarFala("Mix, tira as pausas", t1 + 220_000);
        cv.iniciouFala(); cv.terminouDeFalar(t1 + 222_000);
        Conversa.Decisao d13 = cv.processarFala("sim", t1 + 222_000 + Conversa.JANELA_CONVERSA_MS + 1000);
        conferir(d13.tipo == Conversa.TipoDecisao.SEM_NOME && !cv.temPendente(), "conversa: sim tardio nao confirma (vira dica visual)");

        // "para de ouvir" vale mesmo sem nome e fora da janela
        Conversa.Decisao d14 = cv.processarFala("para de ouvir", t1 + 400_000);
        conferir(d14.tipo == Conversa.TipoDecisao.PAUSAR && cv.estado() == Conversa.Estado.PAUSADO
                && !cv.podeOuvirAgora(), "conversa: para de ouvir pausa sem nome");
        cv.terminouDeFalar(t1 + 401_000);
        conferir(cv.estado() == Conversa.Estado.PAUSADO, "conversa: pausado nao volta a ouvir sozinho");
        cv.retomar(t1 + 402_000);
        conferir(cv.estado() == Conversa.Estado.OUVINDO && cv.janelaAberta(t1 + 403_000), "conversa: retomar volta a ouvir");

        // sem exigir nome: comando direto vale fora da janela
        cv.definirExigirNome(false);
        Conversa.Decisao d15 = cv.processarFala("melhora o áudio", t1 + 600_000);
        conferir(d15.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                && d15.resultado.acao == ComandoVoz.Acao.MELHORAR_AUDIO, "conversa: sem exigir nome, direto vale");
        cv.definirExigirNome(true);
        cv.desligar();
        conferir(cv.estado() == Conversa.Estado.DESLIGADO && !cv.ativa(), "conversa: desligar encerra");

        // corte por voz dentro da conversa
        Conversa cv2 = new Conversa();
        cv2.ligar(t0);
        Conversa.Decisao d16 = cv2.processarFala("Mix, corta de 10 a 20 segundos", t0 + 1000);
        conferir(d16.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                && d16.resultado.acao == ComandoVoz.Acao.CORTAR_REMOVER
                && d16.resultado.inicio == 10 && d16.resultado.fim == 20, "conversa: corte por tempo com nome");

        // --- 2.1: conversa em tempo real (barge-in, eco, edição ouvindo) ---
        Conversa cb = new Conversa();
        cb.ligar(t0);
        Conversa.Decisao db1 = cb.processarFala("Mix, tira as pausas", t0 + 1000);
        conferir(db1.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO, "barge-in: pedido pede confirmacao");
        cb.iniciouFala();
        String perguntaFalada = "Posso tirar as pausas do vídeo? Diz sim pra fazer, ou não pra cancelar.";
        Conversa.Decisao eco = cb.processarFala("posso tirar as pausas do vídeo", t0 + 2000, perguntaFalada);
        conferir(eco.tipo == Conversa.TipoDecisao.IGNORAR && !eco.interrompeuFala
                && cb.estado() == Conversa.Estado.FALANDO, "barge-in: eco da propria fala nao interrompe");
        conferir(Conversa.ehEcoDaPropriaFala("posso tirar as pausas", perguntaFalada)
                && !Conversa.ehEcoDaPropriaFala("que horas sao", perguntaFalada)
                && !Conversa.ehEcoDaPropriaFala("sim", perguntaFalada), "barge-in: filtro de eco por texto");
        Conversa.Decisao simCima = cb.processarFala("sim", t0 + 3000, perguntaFalada);
        conferir(simCima.tipo == Conversa.TipoDecisao.CONFIRMACAO_SIM && simCima.interrompeuFala,
                "barge-in: sim por cima da pergunta confirma e interrompe");
        cb.iniciarExecucao();
        Conversa.Decisao duranteEdicao = cb.processarFala("e o vídeo", t0 + 4000);
        conferir(duranteEdicao.tipo == Conversa.TipoDecisao.NAO_ENTENDI
                && cb.estado() == Conversa.Estado.EXECUTANDO, "barge-in: pergunta durante a edicao vira conversa");
        conferir(Dialogo.respostaLocal(duranteEdicao.textoLimpo, "14 horas", true, true)
                .contains("Tô editando"), "barge-in: e o video durante a edicao responde editando");
        Conversa.Decisao pedidoDurante = cb.processarFala("tira as pausas", t0 + 5000);
        conferir(pedidoDurante.tipo == Conversa.TipoDecisao.OCUPADO_EDITANDO
                && cb.estado() == Conversa.Estado.EXECUTANDO, "barge-in: edicao nova durante edicao espera");
        cb.terminouExecucao(t0 + 6000);
        conferir(cb.estado() == Conversa.Estado.OUVINDO, "barge-in: terminou a edicao, ouvindo");

        Conversa cb2 = new Conversa();
        cb2.ligar(t0);
        cb2.iniciouFala();
        Conversa.Decisao interrompeu = cb2.processarFala("que horas são", t0 + 1000,
                "Posso editar seu vídeo, programar com a Muse e ler a tela.");
        conferir(interrompeu.interrompeuFala && interrompeu.tipo == Conversa.TipoDecisao.NAO_ENTENDI
                && interrompeu.textoLimpo.equals("que horas sao"), "barge-in: falar por cima interrompe e processa");
        conferir(Dialogo.respostaLocal(interrompeu.textoLimpo, "21 horas e 22 minutos", true, false)
                .contains("21 horas e 22 minutos"), "barge-in: horas respondidas apos interromper");

        Conversa cb3 = new Conversa();
        cb3.ligar(t0);
        long foraJanela = t0 + Conversa.JANELA_CONVERSA_MS + 1000;
        Conversa.Decisao javes = cb3.processarFala("Javes, que horas são", foraJanela);
        conferir(javes.chamouNome && javes.tipo == Conversa.TipoDecisao.NAO_ENTENDI
                && javes.textoLimpo.equals("que horas sao"), "barge-in: Javes vale como Mix fora da janela");
        cb3.iniciouFala(); cb3.terminouDeFalar(foraJanela + 500); // respondeu as horas e voltou a ouvir
        Conversa.Decisao oi = cb3.processarFala("oi Mix", foraJanela + 1000);
        conferir(oi.textoLimpo.equals("oi"), "barge-in: oi Mix preserva a saudacao");
        cb3.iniciouFala(); cb3.terminouDeFalar(foraJanela + 2000);
        Conversa.Decisao oiSozinho = cb3.processarFala("oi", foraJanela + 3000);
        conferir(oiSozinho.tipo == Conversa.TipoDecisao.NAO_ENTENDI && oiSozinho.textoLimpo.equals("oi"),
                "barge-in: oi sozinho na janela vira conversa");

        // detector de interrupção da Live (2.1.6: referência de eco
        // aprendida; corte local em ~140 ms de fala acima do eco)
        Interrupcao.Detector det = new Interrupcao.Detector();
        conferir(!det.alimentar(0.5, 0.2, true, 1000)
                && det.alimentar(0.5, 0.2, true, 1200),
                "live barge-in: fala acima do eco corta em ~140ms");
        conferir(det.ultimaLatenciaMs() >= 140 && det.ultimaLatenciaMs() < Interrupcao.META_LATENCIA_MS,
                "live barge-in: latencia do corte abaixo da meta de 300ms");
        conferir(!det.alimentar(0.9, 0.1, true, 1500), "live barge-in: cooldown apos interromper");
        det.reiniciar();
        conferir(!det.alimentar(0.9, 0.1, true, 2000) && !det.alimentar(0.1, 0.1, true, 2100)
                && !det.alimentar(0.9, 0.1, true, 2300), "live barge-in: pico curto nao interrompe");
        det.reiniciar();
        // eco proporcional (mic = 30% da saida): aprende e nao interrompe
        boolean ecoInterrompeu = false;
        for (long t = 3000; t <= 5000; t += 32) {
            if (det.alimentar(0.24, 0.8, true, t)) ecoInterrompeu = true;
        }
        conferir(!ecoInterrompeu, "live barge-in: eco proporcional aprendido nao interrompe");
        conferir(det.referencia().atenuacao() < 0.35,
                "live barge-in: atenuacao do eco aprendida do aparelho");
        // ele fala por cima do eco aprendido: corta rapido
        conferir(!det.alimentar(0.6, 0.8, true, 5100) && det.usuarioFalando()
                && det.alimentar(0.6, 0.8, true, 5260),
                "live barge-in: fala acima do eco aprendido corta");
        conferir(!det.alimentar(0.9, 0.1, false, 6000), "live barge-in: sem falar nao interrompe");
        // janela de descarte do turno interrompido tem prazo (nao prende)
        Interrupcao.JanelaDescarte janela = new Interrupcao.JanelaDescarte();
        janela.iniciar(10_000);
        conferir(janela.deveDescartar(11_000) && janela.deveDescartar(12_499)
                && !janela.deveDescartar(12_500 + Interrupcao.JanelaDescarte.PRAZO_MS),
                "live barge-in: janela de descarte expira (resposta nova nao some)");
        janela.iniciar(20_000);
        janela.encerrar();
        conferir(!janela.deveDescartar(20_100), "live barge-in: confirmacao do servidor encerra o descarte");

        // reinício após erro do reconhecedor
        conferir(Conversa.atrasoAposErro(Conversa.ERRO_SEM_CORRESPONDENCIA, 0) <= 300, "erro: sem correspondencia religa ja");
        conferir(Conversa.atrasoAposErro(Conversa.ERRO_OCUPADO, 0) >= 500, "erro: ocupado espera um pouco");
        long rede1 = Conversa.atrasoAposErro(Conversa.ERRO_REDE, 0);
        long rede3 = Conversa.atrasoAposErro(Conversa.ERRO_REDE, 3);
        long rede9 = Conversa.atrasoAposErro(Conversa.ERRO_REDE, 9);
        conferir(rede1 < rede3 && rede9 <= 15_000, "erro: rede espera crescente com teto");
        conferir(Conversa.precisaRecriar(Conversa.ERRO_AUDIO) && !Conversa.precisaRecriar(Conversa.ERRO_REDE),
                "erro: audio recria, rede nao");
        conferir(Conversa.erroFatal(Conversa.ERRO_SEM_PERMISSAO) && !Conversa.erroFatal(Conversa.ERRO_REDE),
                "erro: sem permissao e fatal");

        // --- Esfera animada (OrbAnimacao) ---
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.OUVINDO, false, false, false, false)
                == OrbAnimacao.EstadoVisual.OUVINDO, "orb: ouvindo -> ouvindo");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.OUVINDO, true, false, false, false)
                == OrbAnimacao.EstadoVisual.PENSANDO, "orb: pensando transitorio -> pensando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.AGUARDANDO_CONFIRMACAO, false, false, false, false)
                == OrbAnimacao.EstadoVisual.AGUARDANDO, "orb: aguardando sim/nao -> aguardando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.EXECUTANDO, false, false, false, true)
                == OrbAnimacao.EstadoVisual.PENSANDO, "orb: editando -> pensando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.FALANDO, false, false, true, false)
                == OrbAnimacao.EstadoVisual.FALANDO, "orb: falando -> falando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.PAUSADO, false, false, false, false)
                == OrbAnimacao.EstadoVisual.PAUSADO, "orb: nao perturbe -> pausado");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.DESLIGADO, false, true, false, false)
                == OrbAnimacao.EstadoVisual.OUVINDO, "orb: apertar-para-falar -> ouvindo");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.DESLIGADO, false, false, true, false)
                == OrbAnimacao.EstadoVisual.FALANDO, "orb: TTS fora da conversa -> falando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.DESLIGADO, false, false, false, true)
                == OrbAnimacao.EstadoVisual.PENSANDO, "orb: edicao por botao -> pensando");
        conferir(OrbAnimacao.estadoVisual(Conversa.Estado.DESLIGADO, false, false, false, false)
                == OrbAnimacao.EstadoVisual.ESPERA, "orb: parado -> espera");

        OrbAnimacao.Parametros pPens = OrbAnimacao.parametros(OrbAnimacao.EstadoVisual.PENSANDO);
        OrbAnimacao.Parametros pPaus = OrbAnimacao.parametros(OrbAnimacao.EstadoVisual.PAUSADO);
        OrbAnimacao.Parametros pFala = OrbAnimacao.parametros(OrbAnimacao.EstadoVisual.FALANDO);
        OrbAnimacao.Parametros pOuve = OrbAnimacao.parametros(OrbAnimacao.EstadoVisual.OUVINDO);
        conferir(pPens.agitacao > pFala.agitacao && pFala.agitacao > pOuve.agitacao
                && pOuve.agitacao > pPaus.agitacao, "orb: agitacao pensando > falando > ouvindo > pausado");
        conferir(pPaus.brilho < 0.5 && pPens.brilho >= 0.9, "orb: pausado apagado, pensando aceso");
        conferir(pFala.pulsoNivel > pOuve.pulsoNivel && pOuve.pulsoNivel > 0
                && pPens.pulsoNivel == 0, "orb: pulso de nivel so ouvindo/falando");
        conferir(pOuve.corAcento == OrbAnimacao.CIANO_OUVINDO
                && pPens.corAcento == OrbAnimacao.VIOLETA_PENSANDO
                && pFala.corAcento == OrbAnimacao.AMBAR, "orb: cores por estado (ciano/violeta/ambar)");

        conferir(Math.abs(OrbAnimacao.normalizarRms(-2) - 0) < 0.001, "orb: RMS -2dB -> 0");
        conferir(Math.abs(OrbAnimacao.normalizarRms(10) - 1) < 0.001, "orb: RMS 10dB -> 1");
        conferir(OrbAnimacao.normalizarRms(-20) == 0 && OrbAnimacao.normalizarRms(40) == 1, "orb: RMS fora da faixa corta");
        conferir(OrbAnimacao.normalizarRms(4) > OrbAnimacao.normalizarRms(0), "orb: RMS maior -> nivel maior");

        double s1 = OrbAnimacao.suavizar(0, 1, 0.016, 3.0);
        conferir(s1 > 0 && s1 < 1, "orb: suavizar avanca sem pular");
        conferir(Math.abs(OrbAnimacao.suavizar(0.5, 1, 10, 3.0) - 1) < 0.001, "orb: suavizar converge");
        conferir(OrbAnimacao.suavizar(0.5, 1, 0, 3.0) == 0.5, "orb: suavizar dt=0 nao mexe");
        double sobe = OrbAnimacao.suavizarNivel(0, 1, 0.016);
        double desce = OrbAnimacao.suavizarNivel(1, 0, 0.016);
        conferir(sobe > 1 - desce, "orb: nivel sobe rapido e desce devagar");

        boolean pulsoOk = true;
        double pulsoMax = 0;
        for (double tt = 0; tt < 5; tt += 0.01) {
            double v = OrbAnimacao.pulsoFala(tt);
            if (v < 0 || v > 1) pulsoOk = false;
            pulsoMax = Math.max(pulsoMax, v);
        }
        conferir(pulsoOk && pulsoMax > 0.5, "orb: pulso de fala fica em 0..1 e pulsa");
        conferir(OrbAnimacao.pulsoFala(1.23) == OrbAnimacao.pulsoFala(1.23), "orb: pulso de fala deterministico");

        conferir(OrbAnimacao.misturarCor(0xFF000000, 0xFFFFFFFF, 0) == 0xFF000000, "orb: mistura 0 = cor A");
        conferir(OrbAnimacao.misturarCor(0xFF000000, 0xFFFFFFFF, 1) == 0xFFFFFFFF, "orb: mistura 1 = cor B");
        int meio = OrbAnimacao.misturarCor(0xFF000000, 0xFFFFFFFF, 0.5);
        conferir(((meio >> 16) & 0xFF) >= 127 && ((meio >> 16) & 0xFF) <= 128, "orb: mistura meio-termo");
        conferir((OrbAnimacao.comAlfa(0xFF112233, 0) >>> 24) == 0
                && (OrbAnimacao.comAlfa(0xFF112233, 1) >>> 24) == 255
                && (OrbAnimacao.comAlfa(0xFF112233, 1) & 0xFFFFFF) == 0x112233, "orb: alfa aplicado sem mexer na cor");
        conferir(OrbAnimacao.piscar(0.1) > 0.9 && OrbAnimacao.piscar(0.0) < 0.1, "orb: filamento pisca (curva do PC)");

        // --- Voz do Mix do PC (Gemini) ---
        conferir(VozGemini.VOZ_PADRAO.equals("Charon"), "voz: padrao do PC e Charon");
        conferir(VozGemini.decidirFonte(true, true) == VozGemini.Fonte.GEMINI, "voz: chave+internet -> Gemini");
        conferir(VozGemini.decidirFonte(true, false) == VozGemini.Fonte.ANDROID, "voz: sem rede -> Android");
        conferir(VozGemini.decidirFonte(false, true) == VozGemini.Fonte.ANDROID, "voz: sem chave -> Android");
        conferir(VozGemini.decidirFonte(true, DiagnosticoConexao.StatusRede.REDE_NAO_VALIDADA)
                == VozGemini.Fonte.GEMINI, "voz 2.1: rede nao validada tenta o Google");
        conferir(VozGemini.decidirFonte(true, DiagnosticoConexao.StatusRede.INDETERMINADO)
                == VozGemini.Fonte.GEMINI, "voz 2.1: rede indeterminada tenta o Google");
        conferir(VozGemini.decidirFonte(true, DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO)
                == VozGemini.Fonte.ANDROID, "voz 2.1: sem rede confirmada usa o celular");
        conferir(VozGemini.vozSegura("Kore").equals("Kore") && VozGemini.vozSegura("Xyz").equals("Charon")
                && VozGemini.vozSegura(null).equals("Charon"), "voz: voz invalida cai para Charon");
        conferir(VozGemini.limparTextoFala("Pronto! ✅ **feito**").equals("Pronto! feito"),
                "voz: limpeza tira emoji e markdown");
        conferir(VozGemini.limparTextoFala("a".repeat(900)).length() <= VozGemini.MAX_CARACTERES_FALA,
                "voz: fala longa e cortada no teto");
        String pedidoNovo = VozGemini.montarPedido("Olá, Rosielson.", "Charon", true);
        conferir(pedidoNovo.contains("\"voice\":\"Charon\"") && pedidoNovo.contains("speechMetadata")
                && pedidoNovo.contains("\"AUDIO\""), "voz: pedido novo com voz e estilo do PC");
        String pedidoAntigo = VozGemini.montarPedido("Olá, Rosielson.", "Charon", false);
        conferir(pedidoAntigo.contains("prebuiltVoiceConfig") && pedidoAntigo.contains("\"voiceName\":\"Charon\""),
                "voz: pedido antigo com prebuiltVoiceConfig");
        conferir(VozGemini.montarPedido("fala \"com aspas\"", "Charon", true).contains("\\\"com aspas\\\""),
                "voz: aspas escapadas no JSON");
        String resp = "{\"candidates\":[{\"content\":{\"parts\":[{\"inlineData\":"
                + "{\"mimeType\":\"audio/L16;rate=24000\",\"data\":\"QUJD\"}}]}}]}";
        conferir("QUJD".equals(VozGemini.extrairAudioBase64(resp)), "voz: extrai base64 do audio");
        conferir("audio/L16;rate=24000".equals(VozGemini.extrairMime(resp)), "voz: extrai mime");
        conferir(VozGemini.taxaDoMime("audio/L16;rate=16000") == 16000
                && VozGemini.taxaDoMime(null) == 24000
                && VozGemini.taxaDoMime("audio/L16") == 24000, "voz: taxa do mime com padrao 24000");
        conferir(VozGemini.extrairAudioBase64("{\"candidates\":[]}") == null, "voz: resposta sem audio -> null");
        byte[] wav = new byte[48];
        wav[0] = 'R'; wav[1] = 'I'; wav[2] = 'F'; wav[3] = 'F';
        wav[12] = 'f'; wav[13] = 'm'; wav[14] = 't'; wav[15] = ' '; wav[16] = 16;
        wav[24] = (byte) 0x80; wav[25] = 0x3E; // 16000 little-endian
        wav[36] = 'd'; wav[37] = 'a'; wav[38] = 't'; wav[39] = 'a'; wav[40] = 4;
        wav[44] = 1; wav[45] = 2; wav[46] = 3; wav[47] = 4;
        conferir(VozGemini.ehWav(wav) && VozGemini.taxaDoWav(wav) == 16000
                && VozGemini.extrairPcmDoWav(wav).length == 4, "voz: WAV reconhecido, taxa e PCM extraidos");


        // --- Escuta sem silêncio: erros, parcial ao vivo e decisões (1.4.0) ---
        conferir(Conversa.decidirAposErro(Conversa.ERRO_SEM_PERMISSAO, false, 0)
                == Conversa.AcaoErro.PARAR_SEM_PERMISSAO, "escuta: sem permissao para e pede");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_SEM_CORRESPONDENCIA, true, 0)
                == Conversa.AcaoErro.FALAR_NAO_ENTENDI, "escuta: falou e nao reconheceu -> avisa falando");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_SEM_CORRESPONDENCIA, false, 0)
                == Conversa.AcaoErro.RELIGAR, "escuta: silencio sem fala religa quieto");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_TEMPO_FALA, true, 0)
                == Conversa.AcaoErro.FALAR_NAO_ENTENDI, "escuta: falou e expirou -> avisa falando");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_AUDIO, false, 0)
                == Conversa.AcaoErro.RECRIAR_E_RELIGAR, "escuta: erro de audio recria o reconhecedor");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_REDE, false, 1)
                == Conversa.AcaoErro.RELIGAR, "escuta: rede 1a vez religa sem alarde");
        conferir(Conversa.decidirAposErro(Conversa.ERRO_REDE, false, 3)
                == Conversa.AcaoErro.AVISAR_REDE_E_RELIGAR, "escuta: rede repetida avisa e religa");
        conferir(Conversa.nomeErro(Conversa.ERRO_SEM_PERMISSAO).contains("permissão")
                && Conversa.nomeErro(99).contains("99"), "escuta: nome amigavel do erro");
        conferir(Conversa.rotuloParcial("tira as pausas").equals("Ouvindo: \"tira as pausas\""),
                "escuta: parcial ao vivo formatado");
        conferir(Conversa.rotuloParcial("").isEmpty() && Conversa.rotuloParcial(null).isEmpty()
                && Conversa.rotuloParcial("   ").isEmpty(), "escuta: parcial vazio nao mostra nada");
        String parcialLongo = Conversa.rotuloParcial("a".repeat(200));
        conferir(parcialLongo.length() <= 105 && parcialLongo.startsWith("Ouvindo: \"…"),
                "escuta: parcial longo e cortado com reticencias");

        // sem exigir nome: fala desconhecida tambem responde (nunca silencio)
        Conversa cv3 = new Conversa();
        cv3.definirExigirNome(false);
        cv3.ligar(t0);
        Conversa.Decisao d20 = cv3.processarFala("me conta uma piada", t0 + 1000);
        conferir(d20.tipo == Conversa.TipoDecisao.NAO_ENTENDI, "escuta: sem nome exigido, desconhecido responde");
        cv3.iniciouFala(); cv3.terminouDeFalar(t0 + 2000);
        Conversa.Decisao d21 = cv3.processarFala("", t0 + 3000);
        conferir(d21.tipo == Conversa.TipoDecisao.IGNORAR, "escuta: fala vazia nao dispara nada");

        // --- Voz explicita na tela (1.4.0) ---
        conferir(VozGemini.rotuloFonteAtual(false, true, "Charon", null)
                .equals("Voz atual: celular — cole a chave para a voz do Mix do PC"),
                "voz: sem chave, rotulo diz voz do celular");
        conferir(VozGemini.rotuloFonteAtual(true, true, "Charon", null)
                .equals("Voz atual: Mix do PC (Charon)"), "voz: com chave e internet, voz do PC");
        conferir(VozGemini.rotuloFonteAtual(true, false, "Charon", null).contains("sem rede"),
                "voz 2.1: sem rede confirmada, rotulo diz sem rede");
        conferir(VozGemini.rotuloFonteAtual(true, true, "Charon", "o Google recusou a chave")
                .contains("falhou na etapa voz: o Google recusou a chave"),
                "voz 2.1: falha do Google aparece no rotulo com a etapa");
        conferir(VozGemini.rotuloFonteAtual(true, DiagnosticoConexao.StatusRede.REDE_NAO_VALIDADA,
                "Charon", null).contains("rede ainda não confirmada"),
                "voz 2.1: rede nao validada nao vira sem internet no rotulo");
        conferir(VozGemini.chavePareceValida("AIza" + "0".repeat(35))
                && !VozGemini.chavePareceValida("curta")
                && !VozGemini.chavePareceValida("chave com espacos aqui dentro")
                && !VozGemini.chavePareceValida(null), "voz: conferencia leve da chave colada");

        // --- Diagnóstico de conexão (2.1: nunca "sem internet" sem prova) ---
        conferir(DiagnosticoConexao.classificarSnapshot(true, true, true, true)
                == DiagnosticoConexao.StatusRede.INDETERMINADO, "rede: leitura falhou -> indeterminado");
        conferir(DiagnosticoConexao.classificarSnapshot(false, false, false, false)
                == DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO, "rede: nenhuma rede -> sem rede");
        conferir(DiagnosticoConexao.classificarSnapshot(false, true, true, false)
                == DiagnosticoConexao.StatusRede.REDE_NAO_VALIDADA, "rede: internet declarada sem validacao");
        conferir(DiagnosticoConexao.classificarSnapshot(false, true, true, true)
                == DiagnosticoConexao.StatusRede.REDE_VALIDADA, "rede: validada pelo Android");
        conferir(DiagnosticoConexao.classificarSnapshot(false, true, false, false)
                == DiagnosticoConexao.StatusRede.REDE_PRESENTE_SEM_INTERNET, "rede: presente sem internet declarada");
        conferir(DiagnosticoConexao.podeTentar(DiagnosticoConexao.StatusRede.INDETERMINADO)
                && DiagnosticoConexao.podeTentar(DiagnosticoConexao.StatusRede.REDE_NAO_VALIDADA)
                && !DiagnosticoConexao.podeTentar(DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO),
                "rede: so sem rede confirmada impede tentar");

        DiagnosticoConexao.Resultado http403 = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.VOZ, 403, "{\"error\":{\"status\":\"PERMISSION_DENIED\"}}");
        conferir(http403.tipo == DiagnosticoConexao.Tipo.CHAVE_RECUSADA && http403.redeRespondeu
                && !http403.podeAfirmarSemInternet() && http403.deveTrocarChave(),
                "rede: HTTP 403 e chave recusada, rede respondeu");
        DiagnosticoConexao.Resultado http400Chave = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.CHAVE, 400,
                "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"message\":\"API key not valid. API_KEY_INVALID\"}}");
        conferir(http400Chave.tipo == DiagnosticoConexao.Tipo.CHAVE_RECUSADA
                && http400Chave.codigoTecnico.contains("INVALID_ARGUMENT"),
                "rede: HTTP 400 com API_KEY_INVALID e chave recusada");
        DiagnosticoConexao.Resultado http429 = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.VOZ, 429, "{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}");
        conferir(http429.tipo == DiagnosticoConexao.Tipo.COTA && http429.redeRespondeu
                && DiagnosticoConexao.motivoTroca(http429) == RodizioChaves.MotivoTroca.COTA,
                "rede: HTTP 429 e cota e gira a chave");
        DiagnosticoConexao.Resultado http503 = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.VOZ, 503, "");
        conferir(http503.tipo == DiagnosticoConexao.Tipo.SERVIDOR && http503.redeRespondeu
                && http503.mensagemUsuario.contains("não é falta de internet"),
                "rede: HTTP 503 e servidor, nao falta de internet");
        DiagnosticoConexao.Resultado http404 = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.LIVE, 404, "{\"error\":{\"status\":\"NOT_FOUND\"}}");
        conferir(http404.tipo == DiagnosticoConexao.Tipo.MODELO_INDISPONIVEL
                && DiagnosticoConexao.motivoTroca(http404) == RodizioChaves.MotivoTroca.MODELO_INDISPONIVEL,
                "rede: HTTP 404 e modelo indisponivel e gira a chave");
        DiagnosticoConexao.Resultado http400 = DiagnosticoConexao.classificarHttp(
                DiagnosticoConexao.Etapa.VOZ, 400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\"}}");
        conferir(http400.tipo == DiagnosticoConexao.Tipo.PEDIDO_INVALIDO && http400.redeRespondeu,
                "rede: HTTP 400 generico e pedido invalido");

        DiagnosticoConexao.Resultado dns = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.REDE, new UnknownHostException("generativelanguage.googleapis.com"),
                DiagnosticoConexao.StatusRede.REDE_VALIDADA);
        conferir(dns.tipo == DiagnosticoConexao.Tipo.DNS && !dns.podeAfirmarSemInternet()
                && dns.mensagemUsuario.contains("DNS"), "rede: UnknownHost com rede e DNS, nao sem internet");
        DiagnosticoConexao.Resultado semRedeDns = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.REDE, new UnknownHostException("generativelanguage.googleapis.com"),
                DiagnosticoConexao.StatusRede.SEM_REDE_CONFIRMADO);
        conferir(semRedeDns.tipo == DiagnosticoConexao.Tipo.SEM_REDE_CONFIRMADO
                && semRedeDns.podeAfirmarSemInternet(), "rede: UnknownHost sem rede confirma sem rede");
        DiagnosticoConexao.Resultado timeoutLeitura = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.VOZ, new SocketTimeoutException("Read timed out"),
                DiagnosticoConexao.StatusRede.REDE_VALIDADA);
        conferir(timeoutLeitura.tipo == DiagnosticoConexao.Tipo.TEMPO_ESGOTADO
                && timeoutLeitura.redeRespondeu && !timeoutLeitura.podeAfirmarSemInternet(),
                "rede: timeout de leitura e Google lento, rede respondeu");
        DiagnosticoConexao.Resultado timeoutConexao = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.LIVE, new SocketTimeoutException("connect timed out"),
                DiagnosticoConexao.StatusRede.REDE_NAO_VALIDADA);
        conferir(timeoutConexao.tipo == DiagnosticoConexao.Tipo.TEMPO_ESGOTADO
                && !timeoutConexao.podeAfirmarSemInternet(), "rede: timeout de conexao nao afirma sem internet");
        DiagnosticoConexao.Resultado conexao = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.VOZ, new ConnectException("Connection refused"),
                DiagnosticoConexao.StatusRede.REDE_VALIDADA);
        conferir(conexao.tipo == DiagnosticoConexao.Tipo.CONEXAO && conexao.redeRespondeu,
                "rede: conexao recusada prova rede viva");
        DiagnosticoConexao.Resultado tls = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.REDE, new javax.net.ssl.SSLHandshakeException("certificado"),
                DiagnosticoConexao.StatusRede.REDE_VALIDADA);
        conferir(tls.tipo == DiagnosticoConexao.Tipo.TLS && tls.redeRespondeu,
                "rede: falha TLS e conexao segura, nao sem internet");
        DiagnosticoConexao.Resultado seguranca = DiagnosticoConexao.classificarExcecao(
                DiagnosticoConexao.Etapa.REDE, new SecurityException("ACCESS_NETWORK_STATE"),
                DiagnosticoConexao.StatusRede.INDETERMINADO);
        conferir(seguranca.tipo == DiagnosticoConexao.Tipo.REDE_NAO_CONFIRMADA
                && !seguranca.podeAfirmarSemInternet(), "rede: sem permissao de leitura nao vira sem internet");

        conferir(DiagnosticoConexao.acaoAposFalha(timeoutLeitura, 1, 0)
                == DiagnosticoConexao.Acao.REPETIR_MESMA_CHAVE, "retry: timeout repete a mesma chave");
        conferir(DiagnosticoConexao.acaoAposFalha(timeoutLeitura, 2, 0)
                == DiagnosticoConexao.Acao.DESISTIR, "retry: timeout repetido desiste");
        conferir(DiagnosticoConexao.acaoAposFalha(http429, 1, 2)
                == DiagnosticoConexao.Acao.TROCAR_CHAVE, "retry: cota troca de chave");
        conferir(DiagnosticoConexao.acaoAposFalha(http429, 1, 0)
                == DiagnosticoConexao.Acao.DESISTIR, "retry: cota sem outra chave desiste");
        conferir(DiagnosticoConexao.acaoAposFalha(http503, 1, 1)
                == DiagnosticoConexao.Acao.REPETIR_MESMA_CHAVE, "retry: servidor repete antes de girar");
        conferir(DiagnosticoConexao.acaoAposFalha(http503, 2, 1)
                == DiagnosticoConexao.Acao.TROCAR_CHAVE, "retry: servidor persistente gira a chave");
        conferir(DiagnosticoConexao.acaoAposFalha(http400, 1, 2)
                == DiagnosticoConexao.Acao.DESISTIR, "retry: pedido invalido nao gira a chave");
        conferir(DiagnosticoConexao.acaoAposFalha(dns, 2, 2)
                == DiagnosticoConexao.Acao.DESISTIR, "retry: DNS persistente nao gira a chave");
        String fallback = DiagnosticoConexao.mensagemFallbackVoz(http429, 3, 2);
        conferir(fallback.contains("3 tentativas") && fallback.contains("2 chaves")
                && fallback.contains("internet respondeu") && fallback.contains("voz do celular"),
                "rede: fallback diz tentativas, chaves e que a internet respondeu");
        conferir(DiagnosticoConexao.avisoFaladoFallbackVoz(http403).contains("recusou a chave"),
                "rede: aviso falado do fallback diz o motivo exato");
        conferir(http403.resumoTecnico().contains("etapa=voz") && http403.resumoTecnico().contains("http=403"),
                "rede: resumo tecnico tem etapa e codigo");
        DiagnosticoConexao.Resultado wsChave = DiagnosticoConexao.classificarFechamentoLive(1008,
                "API key not valid");
        conferir(wsChave.tipo == DiagnosticoConexao.Tipo.CHAVE_RECUSADA && wsChave.redeRespondeu,
                "rede: fechamento Live por chave e chave recusada");
        DiagnosticoConexao.Resultado wsServidor = DiagnosticoConexao.classificarFechamentoLive(1011, "");
        conferir(wsServidor.tipo == DiagnosticoConexao.Tipo.SERVIDOR, "rede: fechamento 1011 e servidor");
        DiagnosticoConexao.Resultado erroLive = DiagnosticoConexao.classificarMensagemServidorLive(
                "HTTP 429 status=RESOURCE_EXHAUSTED message=quota");
        conferir(erroLive.tipo == DiagnosticoConexao.Tipo.COTA, "rede: erro JSON Live 429 e cota");
        VozGemini.ErroVoz erroVoz = new VozGemini.ErroVoz(http503);
        conferir(erroVoz.http == 503 && erroVoz.diagnostico.tipo == DiagnosticoConexao.Tipo.SERVIDOR,
                "rede: ErroVoz carrega o diagnostico");

        // --- JSON mínimo (base do protocolo Live) ---
        java.util.Map<String, Object> obj = JsonMini.lerObjeto(
                "{\"a\":1,\"b\":[true,null,\"x\\n\\\"y\\\"\"],\"c\":{\"d\":2.5}}");
        conferir(JsonMini.campoNumero(obj, "a") == 1.0, "json: numero inteiro");
        conferir(JsonMini.campoLista(obj, "b").size() == 3, "json: lista com 3 itens");
        conferir("x\n\"y\"".equals(JsonMini.campoLista(obj, "b").get(2)), "json: escapes no texto");
        conferir(JsonMini.campoNumero(JsonMini.campoMapa(obj, "c"), "d") == 2.5, "json: objeto aninhado");
        conferir(JsonMini.ler("\"\\u0041\\ud83d\\ude00\"").equals("A\uD83D\uDE00"), "json: unicode e emoji");
        conferir(JsonMini.valor("a\"b").equals("\"a\\\"b\""), "json: escrita escapa aspas");
        conferir(JsonMini.campoNumero(JsonMini.lerObjeto("{\"n\":\"12,5\"}"), "n") == 12.5,
                "json: numero em texto com virgula");
        boolean jsonQuebrado = false;
        try { JsonMini.ler("{quebrado"); } catch (Exception e) { jsonQuebrado = true; }
        conferir(jsonQuebrado, "json: entrada quebrada gera erro");

        // --- Persona do PC no celular ---
        String personaLive = PersonaJarvis.textoLive();
        conferir(personaLive.contains("Rosielson") && personaLive.contains("de-esse-ele")
                && personaLive.contains("ce-ene-pe-jota"), "persona: nome e pronuncia DSL/CNPJ do PC");
        conferir(personaLive.contains("DSL Distribuidora") && personaLive.contains("Lanmix TV")
                && personaLive.contains("Assistência UNI"), "persona: conhece o trabalho dele");
        conferir(personaLive.contains("CONFIRMACAO_NECESSARIA") && personaLive.contains("confirmado=true"),
                "persona: fluxo de confirmacao antes de editar");
        conferir(personaLive.contains("Nunca invente") || personaLive.contains("nunca invente")
                || personaLive.contains("Nunca diga que fez algo"), "persona: nunca inventa execucao");

        // --- Ferramentas Live: declaracoes, roteador e confirmacao ---
        String declaracoes = FerramentasLive.declaracoesJson();
        for (String nome : new String[]{"tirar_pausas", "cortar_trecho", "colocar_legenda",
                "editar_sem_legenda", "fazer_tudo", "melhorar_audio", "gerar_previa",
                "escolher_video", "assistir_resultado", "compartilhar_resultado", "parar_de_ouvir"}) {
            conferir(declaracoes.contains("\"name\":\"" + nome + "\""), "live: declara " + nome);
        }
        conferir(declaracoes.contains("NON_BLOCKING"), "live: edicoes nao-bloqueantes");

        FerramentasLive.Roteado f1 = FerramentasLive.rotear("tirar_pausas", null);
        conferir(f1.tipo == FerramentasLive.Tipo.EDICAO
                && f1.comando.acao == ComandoVoz.Acao.TIRAR_PAUSAS, "live: tirar_pausas roteia");
        java.util.Map<String, Object> argsCorte = JsonMini.lerObjeto(
                "{\"inicio_segundos\":0,\"fim_segundos\":10,\"modo\":\"remover\"}");
        FerramentasLive.Roteado f2 = FerramentasLive.rotear("cortar_trecho", argsCorte);
        conferir(f2.comando.acao == ComandoVoz.Acao.CORTAR_REMOVER && f2.comando.inicio == 0
                && f2.comando.fim == 10, "live: cortar_trecho remover 0-10");
        FerramentasLive.Roteado f3 = FerramentasLive.rotear("cortar_trecho",
                JsonMini.lerObjeto("{\"inicio_segundos\":20,\"fim_segundos\":40,\"modo\":\"manter\"}"));
        conferir(f3.comando.acao == ComandoVoz.Acao.CORTAR_MANTER, "live: cortar_trecho manter");
        FerramentasLive.Roteado f4 = FerramentasLive.rotear("cortar_trecho",
                JsonMini.lerObjeto("{\"inicio_segundos\":30,\"fim_segundos\":10,\"modo\":\"remover\"}"));
        conferir(FerramentasLive.decidir(f4, null, true, true, true, true)
                == FerramentasLive.Decisao.FALTAM_OS_TEMPOS, "live: corte invalido pede os tempos");

        // confirmacao: sem o sim nao executa; confirmado sem pendente tambem nao
        conferir(FerramentasLive.decidir(f1, null, true, true, true, true)
                == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live: edicao sem sim pede confirmacao");
        FerramentasLive.Roteado f1sim = FerramentasLive.rotear("tirar_pausas",
                JsonMini.lerObjeto("{\"confirmado\":true}"));
        conferir(FerramentasLive.decidir(f1sim, null, true, true, true, true)
                == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live: confirmado sem pendente nao executa");
        FerramentasLive.Pendente pendente = FerramentasLive.pendenteDe(f1);
        conferir(FerramentasLive.decidir(f1sim, pendente, true, true, true, true)
                == FerramentasLive.Decisao.EXECUTAR, "live: sim com pendente igual executa");
        FerramentasLive.Roteado outroCorte = FerramentasLive.rotear("cortar_trecho",
                JsonMini.lerObjeto("{\"inicio_segundos\":5,\"fim_segundos\":15,\"modo\":\"remover\",\"confirmado\":true}"));
        conferir(FerramentasLive.decidir(outroCorte, pendente, true, true, true, true)
                == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live: sim de outro pedido nao executa o pendente");

        // portao do nome e sem video
        conferir(FerramentasLive.decidir(f1, null, true, false, false, true)
                == FerramentasLive.Decisao.BLOQUEADO_SEM_NOME, "live: edicao sem Mix fora da janela bloqueia");
        conferir(FerramentasLive.decidir(f1, null, true, false, true, true)
                == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live: dentro da janela vale sem nome");
        conferir(FerramentasLive.decidir(f1, null, false, true, true, true)
                == FerramentasLive.Decisao.SEM_VIDEO, "live: edicao sem video avisa");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("assistir_resultado", null),
                null, false, false, false, true) == FerramentasLive.Decisao.EXECUTAR,
                "live: acao rapida executa direto");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("fazer_cafe", null),
                null, true, true, true, true) == FerramentasLive.Decisao.DESCONHECIDA,
                "live: funcao desconhecida nao executa");
        conferir(FerramentasLive.respostaParaModelo(FerramentasLive.Decisao.PEDIR_CONFIRMACAO, f1)
                .startsWith("CONFIRMACAO_NECESSARIA"), "live: resposta pede confirmacao ao modelo");

        // comando conhecido nunca vira conversa (prioridade do comando)
        Conversa cvLive = new Conversa();
        cvLive.ligar(t0);
        Conversa.Decisao dCmd = cvLive.processarFala("Mix, tira aqueles silêncios do vídeo", t0 + 1000);
        conferir(dCmd.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                || dCmd.tipo == Conversa.TipoDecisao.NAO_ENTENDI,
                "roteador: pedido de edicao nao vira conversa fiada");
        cvLive.iniciouFala(); cvLive.terminouDeFalar(t0 + 2000);
        cvLive.processarFala("não", t0 + 2500); // cancela a edição pendente
        cvLive.iniciouFala(); cvLive.terminouDeFalar(t0 + 2800);
        Conversa.Decisao dOuvindo = cvLive.processarFala("você tá me ouvindo?", t0 + 3000);
        conferir(dOuvindo.tipo == Conversa.TipoDecisao.NAO_ENTENDI
                && "Tô ouvindo sim, Rosielson. Pode falar.".equals(
                        Dialogo.respostaLocal(dOuvindo.textoLimpo, "14 horas e 32 minutos", true, false)),
                "roteador: voce ta me ouvindo responde local");

        // --- Protocolo Live: setup, audio, respostas e leitura do servidor ---
        String setup = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon", personaLive, "handle-123");
        conferir(setup.contains("\"model\":\"models/gemini-3.1-flash-live-preview\""), "live: setup com modelo do PC");
        conferir(setup.contains("\"voiceName\":\"Charon\""), "live: setup com a voz Charon");
        conferir(setup.contains("functionDeclarations") && setup.contains("tirar_pausas"),
                "live: setup declara as ferramentas");
        conferir(setup.contains("\"handle\":\"handle-123\""), "live: setup retoma sessao com handle");
        conferir(setup.contains("inputAudioTranscription") && setup.contains("outputAudioTranscription"),
                "live: setup liga as transcricoes");
        conferir(setup.contains("\"startOfSpeechSensitivity\":\"START_SENSITIVITY_HIGH\"")
                && setup.contains("\"endOfSpeechSensitivity\":\"END_SENSITIVITY_LOW\"")
                && setup.contains("\"prefixPaddingMs\":300")
                && setup.contains("\"silenceDurationMs\":650"),
                "live 2.2.1: VAD abre rapido e fecha em 650ms (resposta em ~2s)");
        // 2.2.2: o teste antigo dizia que o activityEnd "fecha o turno",
        // mas ele só vale com a detecção automática DESLIGADA e o setup
        // completo a liga. A vigia agora fecha com audioStreamEnd.
        conferir(LiveProtocolo.montarFimAudio().equals("{\"realtimeInput\":{\"audioStreamEnd\":true}}")
                        && setup.contains("automaticActivityDetection"),
                "live 2.2.2: com VAD automático, a vigia fecha o turno com audioStreamEnd (não activityEnd)");
        conferir(setup.contains("\"name\":\"que_horas_sao\""), "live 2.1: setup declara que_horas_sao");
        conferir(personaLive.contains("que_horas_sao") && personaLive.contains("falar por cima"),
                "persona 2.1: horas pela funcao e interrupcao bem-vinda");
        conferir(LiveProtocolo.montarAudioEntrada("QUJD").contains("\"mimeType\":\"audio/pcm;rate=16000\""),
                "live: audio de entrada 16 kHz");
        String respFerr = LiveProtocolo.montarRespostaFerramenta("call_1", "tirar_pausas", "Comecei agora");
        conferir(respFerr.contains("\"id\":\"call_1\"") && respFerr.contains("Comecei agora"),
                "live: resposta de ferramenta com id e resultado");

        conferir(LiveProtocolo.interpretarServidor("{\"setupComplete\":{}}").get(0).tipo
                == LiveProtocolo.TipoEvento.SETUP_PRONTO, "live: le setupComplete");
        String audioB64 = java.util.Base64.getEncoder().encodeToString(new byte[]{0, 0, 100, 0, -100, -1});
        java.util.List<LiveProtocolo.Evento> evAudio = LiveProtocolo.interpretarServidor(
                "{\"serverContent\":{\"modelTurn\":{\"parts\":[{\"inlineData\":"
                        + "{\"mimeType\":\"audio/pcm;rate=24000\",\"data\":\"" + audioB64 + "\"}}]}}}");
        conferir(evAudio.get(0).tipo == LiveProtocolo.TipoEvento.AUDIO && evAudio.get(0).audioPcm.length == 6,
                "live: le audio do modelo");
        conferir(LiveProtocolo.nivelPcm(new byte[]{0, 0, 0, 0}) == 0
                && LiveProtocolo.nivelPcm(new byte[]{0, 64, 0, -64}) > 0.5, "live: nivel do PCM real");
        java.util.List<LiveProtocolo.Evento> evTransc = LiveProtocolo.interpretarServidor(
                "{\"serverContent\":{\"inputTranscription\":{\"text\":\"tira as pausas\"}}}");
        conferir(evTransc.get(0).tipo == LiveProtocolo.TipoEvento.TRANSCRICAO_ENTRADA
                && evTransc.get(0).texto.equals("tira as pausas"), "live: le transcricao de entrada");
        java.util.List<LiveProtocolo.Evento> evChamada = LiveProtocolo.interpretarServidor(
                "{\"toolCall\":{\"functionCalls\":[{\"id\":\"call_9\",\"name\":\"cortar_trecho\","
                        + "\"args\":{\"inicio_segundos\":0,\"fim_segundos\":10,\"modo\":\"remover\"}}]}}");
        conferir(evChamada.get(0).tipo == LiveProtocolo.TipoEvento.CHAMADA_FERRAMENTA
                && evChamada.get(0).chamadas.get(0).nome.equals("cortar_trecho")
                && JsonMini.campoNumero(evChamada.get(0).chamadas.get(0).args, "fim_segundos") == 10.0,
                "live: le chamada de ferramenta com argumentos");
        conferir(LiveProtocolo.interpretarServidor("{\"serverContent\":{\"turnComplete\":true}}").get(0).tipo
                == LiveProtocolo.TipoEvento.FIM_DE_TURNO, "live: le fim de turno");
        conferir(LiveProtocolo.interpretarServidor("{\"serverContent\":{\"interrupted\":true}}").get(0).tipo
                == LiveProtocolo.TipoEvento.INTERROMPIDO, "live: le interrupcao");
        conferir(LiveProtocolo.interpretarServidor(
                "{\"sessionResumptionUpdate\":{\"newHandle\":\"novo-handle\"}}").get(0).handleRetomada
                .equals("novo-handle"), "live: le handle de retomada");
        java.util.List<LiveProtocolo.Evento> evErroLive = LiveProtocolo.interpretarServidor(
                "{\"error\":{\"code\":429,\"status\":\"RESOURCE_EXHAUSTED\",\"message\":\"quota\"}}");
        conferir(evErroLive.get(0).tipo == LiveProtocolo.TipoEvento.ERRO_SERVIDOR
                && evErroLive.get(0).texto.contains("429")
                && DiagnosticoConexao.classificarMensagemServidorLive(evErroLive.get(0).texto).tipo
                        == DiagnosticoConexao.Tipo.COTA,
                "live 2.1: erro do servidor vira diagnostico de cota");

        // --- Dialogo local e memoria curta (modo reserva) ---
        conferir("Tô ouvindo sim, Rosielson. Pode falar.".equals(
                Dialogo.respostaLocal("você tá me ouvindo", "14 horas e 32 minutos", true, false)),
                "dialogo: ta me ouvindo");
        conferir(Dialogo.respostaLocal("que horas são", "14 horas e 32 minutos", true, false)
                .contains("14 horas e 32 minutos"), "dialogo: que horas sao");
        conferir(Dialogo.respostaLocal("o que você sabe fazer", "14 horas", true, false)
                .contains("tirar as pausas"), "dialogo: o que sabe fazer lista comandos");
        conferir(Dialogo.respostaLocal("como você tá", "14 horas", true, false).contains("Tô bem"),
                "dialogo: como voce ta");
        conferir(Dialogo.respostaLocal("obrigado", "14 horas", true, false).contains("De nada"),
                "dialogo: agradecimento");
        conferir(Dialogo.respostaLocal("onde fica o vídeo", "14 horas", true, false).contains("Movies"),
                "dialogo: onde fica o video");
        conferir(Dialogo.respostaLocal("tem vídeo escolhido", "14 horas", false, false).contains("Ainda não"),
                "dialogo: sem video escolhido");
        conferir(Dialogo.respostaLocal("me conta uma piada", "14 horas", true, false).contains("Rosielson"),
                "dialogo 2.1: piada local responde sem chave");
        conferir(Dialogo.respostaLocal("o tempo tá bonito hoje", "14 horas", true, false) == null,
                "dialogo: conversa geral nao e local");
        for (String variacao : new String[]{"que horas são", "que hora é", "me fala as horas",
                "são que horas", "horas", "qual a hora", "me diz as horas", "horas agora"}) {
            String respHoras = Dialogo.respostaLocal(variacao, "21 horas e 22 minutos", true, false);
            conferir(respHoras != null && respHoras.contains("Agora são 21 horas e 22 minutos"),
                    "dialogo 2.1: horas responde para \"" + variacao + "\"");
        }
        conferir(Dialogo.respostaLocal("que dia é hoje", "21 horas", "sábado, 13 de dezembro de 2026",
                true, false).contains("sábado, 13 de dezembro de 2026"), "dialogo 2.1: que dia e hoje");
        conferir(Dialogo.respostaLocal("oi", "14 horas", true, false).contains("Tudo bem por aí"),
                "dialogo 2.1: oi responde e pergunta de volta");
        conferir(Dialogo.respostaLocal("olá", "14 horas", true, false).contains("Oi, Rosielson"),
                "dialogo 2.1: ola responde saudacao");
        conferir(Dialogo.respostaLocal("tudo bem", "14 horas", true, false).contains("E você?"),
                "dialogo 2.1: tudo bem devolve a pergunta");
        conferir(Dialogo.respostaLocal("bora fazer um serviço", "14 horas", true, false)
                .contains("Que serviço você quer fazer"), "dialogo 2.1: bora fazer um servico");
        conferir(Dialogo.respostaLocal("vamos trabalhar", "14 horas", true, false)
                .contains("Bora, Rosielson"), "dialogo 2.1: vamos trabalhar");
        conferir(Dialogo.respostaLocal("fazer um vídeo", "14 horas", false, false)
                .contains("escolhe o vídeo"), "dialogo 2.1: fazer video sem video orienta");
        conferir(Dialogo.respostaLocal("fazer um vídeo", "14 horas", true, false)
                .contains("tira as pausas"), "dialogo 2.1: fazer video com video oferece edicao");
        conferir(Dialogo.respostaLocal("tchau", "14 horas", true, false).contains("Até mais"),
                "dialogo 2.1: despedida responde");
        conferir(Dialogo.respostaLocal("você é um robô", "14 horas", true, false)
                .contains("Sou um programa"), "dialogo 2.1: voce e um robo");
        conferir(Dialogo.respostaLocal("bom dia", "14 horas", true, false).contains("Tudo bem por aí"),
                "dialogo 2.1: bom dia pergunta de volta");
        conferir(Dialogo.AVISO_SEM_CHAVE.contains("chave do Google"),
                "dialogo: sem chave avisa da inteligencia completa");
        conferir(Dialogo.pareceTentativaDeEdicao(ComandoVoz.interpretar("corta aí"))
                && !Dialogo.pareceTentativaDeEdicao(ComandoVoz.interpretar("me conta uma piada")),
                "dialogo: corte sem tempos orienta, piada conversa");

        Dialogo.Historico hist = new Dialogo.Historico();
        hist.registrarUsuario("qual é a capital da França?");
        hist.registrarMix("Paris, Rosielson.");
        String contents = hist.montarContents("e a da Itália?");
        conferir(contents.contains("capital da França") && contents.contains("Paris")
                && contents.contains("e a da Itália?"), "dialogo: memoria curta leva o contexto");
        for (int i = 0; i < 30; i++) hist.registrarUsuario("fala " + i);
        conferir(hist.tamanho() == Dialogo.Historico.MAX_TROCAS, "dialogo: memoria curta tem teto");

        String pedidoTexto = DialogoGemini.montarPedido(hist, "e isso?");
        conferir(pedidoTexto.contains("systemInstruction") && pedidoTexto.contains("Rosielson")
                && pedidoTexto.contains("e isso?"), "dialogo: pedido de texto com persona e contexto");
        conferir("Paris, Rosielson.".equals(DialogoGemini.extrairTexto(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Paris, Rosielson.\"}]}}]}")),
                "dialogo: extrai texto da resposta");
        conferir(DialogoGemini.extrairTexto("{\"candidates\":[]}") == null, "dialogo: resposta vazia -> null");

        // --- Mix completo: comandos gerais (modo reserva) ---
        conferir(ComandoGeral.interpretar("abre o instagram").acao == ComandoGeral.Acao.ABRIR_APP
                && ComandoGeral.interpretar("abre o instagram").aplicativo.equals("instagram"), "geral: abre o instagram");
        conferir(ComandoGeral.interpretar("abre o whatsapp").aplicativo.equals("whatsapp"), "geral: abre o whatsapp");
        conferir(ComandoGeral.interpretar("abre o capcut").aplicativo.equals("capcut"), "geral: abre o capcut");
        conferir(ComandoGeral.interpretar("abre o youtube").aplicativo.equals("youtube"), "geral: abre o youtube");
        conferir(ComandoGeral.interpretar("abre a câmera").aplicativo.equals("camera"), "geral: abre a camera");
        conferir(ComandoGeral.interpretar("abre a galeria").aplicativo.equals("galeria"), "geral: abre a galeria");
        conferir(ComandoGeral.interpretar("abre o navegador").aplicativo.equals("navegador"), "geral: abre o navegador");
        conferir(ComandoGeral.interpretar("abre o github").aplicativo.equals("github"), "geral: abre o github");
        conferir(ComandoGeral.interpretar("Mix, abre o Instagram").acao == ComandoGeral.Acao.ABRIR_APP, "geral: com nome na frente vale");

        conferir(ComandoGeral.interpretar("chama a Muse").acao == ComandoGeral.Acao.CHAMAR_MUSE, "geral: chama a Muse");
        conferir(ComandoGeral.interpretar("abre a Muse").acao == ComandoGeral.Acao.CHAMAR_MUSE, "geral: abre a Muse chama");
        ComandoGeral.Resultado gMuse = ComandoGeral.interpretar("manda pra Muse: faz um app de lista");
        conferir(gMuse.acao == ComandoGeral.Acao.ENVIAR_MUSE && gMuse.texto.equals("faz um app de lista")
                && gMuse.precisaConfirmacao, "geral: manda pra Muse com texto e confirmacao");
        conferir(ComandoGeral.interpretar("pede pra Muse cria um site").texto.equals("cria um site"), "geral: pede pra Muse");
        conferir(ComandoGeral.interpretar("fala pra Muse muda a cor do botão").acao == ComandoGeral.Acao.ENVIAR_MUSE, "geral: fala pra Muse");
        conferir(ComandoGeral.interpretar("lê a resposta da Muse").acao == ComandoGeral.Acao.LER_RESPOSTA_MUSE, "geral: le a resposta da Muse");

        conferir(ComandoGeral.interpretar("o que mudou no projeto").acao == ComandoGeral.Acao.GITHUB_MUDANCAS
                && ComandoGeral.interpretar("o que mudou no projeto").repositorio.equals("todos"), "geral: o que mudou no projeto = todos");
        conferir(ComandoGeral.interpretar("o que mudou no assistência uni").repositorio.equals("assistencia-uni"), "geral: mudancas assistencia-uni");
        conferir(ComandoGeral.interpretar("o que mudou no jarvis").repositorio.equals("jarvis-rosielson"), "geral: mudancas jarvis-rosielson");
        conferir(ComandoGeral.interpretar("o que mudou na lanmix").repositorio.equals("lanmix-tv"), "geral: mudancas lanmix-tv");
        conferir(ComandoGeral.interpretar("o que mudou no lvmotos").repositorio.equals("lvmotos-site"), "geral: mudancas lvmotos-site");
        conferir(ComandoGeral.interpretar("baixa as atualizações do github").acao == ComandoGeral.Acao.GITHUB_ATUALIZACOES, "geral: atualizacoes do github");

        ComandoGeral.Resultado gBusca = ComandoGeral.interpretar("busca na internet preço de monitor");
        conferir(gBusca.acao == ComandoGeral.Acao.BUSCAR_WEB && gBusca.texto.equals("preco de monitor"), "geral: busca na internet com consulta");
        conferir(ComandoGeral.interpretar("pesquisa receita de bolo").acao == ComandoGeral.Acao.BUSCAR_WEB, "geral: pesquisa");
        conferir(ComandoGeral.interpretar("como está o clima hoje").acao == ComandoGeral.Acao.CLIMA, "geral: clima");
        conferir(ComandoGeral.interpretar("vai chover hoje").acao == ComandoGeral.Acao.CLIMA, "geral: vai chover");
        conferir(ComandoGeral.interpretar("quais as notícias de hoje").acao == ComandoGeral.Acao.NOTICIAS, "geral: noticias");

        ComandoGeral.Resultado gLembrete = ComandoGeral.interpretar("me lembra amanhã às 9 de postar o story");
        conferir(gLembrete.acao == ComandoGeral.Acao.CRIAR_LEMBRETE && gLembrete.texto.equals("postar o story")
                && gLembrete.quando.contains("amanhã") && gLembrete.numero > 0, "geral: criar lembrete com texto e quando");
        conferir(ComandoGeral.interpretar("quais lembretes eu tenho").acao == ComandoGeral.Acao.LISTAR_LEMBRETES, "geral: quais lembretes");
        conferir(ComandoGeral.interpretar("meus lembretes").acao == ComandoGeral.Acao.LISTAR_LEMBRETES, "geral: meus lembretes");
        ComandoGeral.Resultado gCancela = ComandoGeral.interpretar("cancela o lembrete de postar o story");
        conferir(gCancela.acao == ComandoGeral.Acao.CANCELAR_LEMBRETE && gCancela.texto.equals("postar o story"), "geral: cancelar lembrete");

        conferir(ComandoGeral.interpretar("timer de 5 minutos").acao == ComandoGeral.Acao.TIMER
                && ComandoGeral.interpretar("timer de 5 minutos").numero == 5, "geral: timer de 5 minutos");
        conferir(ComandoGeral.interpretar("cronômetro de 10 minutos").numero == 10, "geral: cronometro de 10 minutos");
        ComandoGeral.Resultado gAlarme = ComandoGeral.interpretar("alarme pras 7 e meia");
        conferir(gAlarme.acao == ComandoGeral.Acao.ALARME && gAlarme.hora == 7 && gAlarme.minuto == 30, "geral: alarme pras 7 e meia");
        ComandoGeral.Resultado gAcorda = ComandoGeral.interpretar("me acorda às 7");
        conferir(gAcorda.acao == ComandoGeral.Acao.ALARME && gAcorda.hora == 7 && gAcorda.minuto == 0, "geral: me acorda as 7");

        conferir(ComandoGeral.interpretar("liga a lanterna").numero == 1, "geral: liga a lanterna");
        conferir(ComandoGeral.interpretar("desliga a lanterna").numero == 0, "geral: desliga a lanterna");
        conferir(ComandoGeral.interpretar("aumenta o volume").texto.equals("aumentar"), "geral: aumenta o volume");
        conferir(ComandoGeral.interpretar("diminui o volume").texto.equals("diminuir"), "geral: diminui o volume");
        conferir(ComandoGeral.interpretar("deixa no mudo").texto.equals("mudo"), "geral: mudo");
        conferir(ComandoGeral.interpretar("tira o mudo").texto.equals("restaurar"), "geral: tira o mudo restaura");

        conferir(ComandoGeral.interpretar("lê esse arquivo").acao == ComandoGeral.Acao.LER_ARQUIVO, "geral: le esse arquivo");
        conferir(ComandoGeral.interpretar("lê um arquivo").acao == ComandoGeral.Acao.LER_ARQUIVO, "geral: le um arquivo");
        conferir(ComandoGeral.interpretar("lê o que tá na tela").acao == ComandoGeral.Acao.LER_TELA, "geral: le o que ta na tela");
        conferir(ComandoGeral.interpretar("lê a tela").acao == ComandoGeral.Acao.LER_TELA, "geral: le a tela");

        ComandoGeral.Resultado gComp = ComandoGeral.interpretar("compartilha o texto bom dia pessoal");
        conferir(gComp.acao == ComandoGeral.Acao.COMPARTILHAR_TEXTO && gComp.precisaConfirmacao
                && gComp.texto.equals("bom dia pessoal"), "geral: compartilhar texto com confirmacao");
        conferir(ComandoGeral.interpretar("se atualiza").acao == ComandoGeral.Acao.VERIFICAR_ATUALIZACAO, "geral: se atualiza verifica");
        conferir(ComandoGeral.interpretar("tem atualização do aplicativo").acao == ComandoGeral.Acao.VERIFICAR_ATUALIZACAO, "geral: tem atualizacao verifica");
        ComandoGeral.Resultado gAtualiza = ComandoGeral.interpretar("atualiza o aplicativo");
        conferir(gAtualiza.acao == ComandoGeral.Acao.ATUALIZAR_APP && gAtualiza.precisaConfirmacao, "geral: atualiza o aplicativo com confirmacao");

        // nao rouba comandos de video
        conferir(ComandoGeral.interpretar("tira as pausas").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba tira as pausas");
        conferir(ComandoGeral.interpretar("corta de 10 a 20 segundos").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba corte");
        conferir(ComandoGeral.interpretar("coloca a legenda").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba legenda");
        conferir(ComandoGeral.interpretar("compartilha o vídeo").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba compartilhar video");
        conferir(ComandoGeral.interpretar("manda o vídeo").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: manda sozinho nao e Muse");
        conferir(ComandoGeral.interpretar("melhora o áudio").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba melhorar audio");
        conferir(ComandoGeral.interpretar("faz tudo de uma vez").acao == ComandoGeral.Acao.DESCONHECIDO, "geral: nao rouba faz tudo");

        // --- Lembretes: o quando falado (segunda 2026-12-14, 10:00) ---
        java.util.Calendar agora = java.util.Calendar.getInstance();
        agora.set(2026, java.util.Calendar.DECEMBER, 14, 10, 0, 0);
        agora.set(java.util.Calendar.MILLISECOND, 0);
        Lembretes.Quando q20 = Lembretes.analisar("em 20 minutos", agora);
        conferir(q20.ok && q20.quandoMs == agora.getTimeInMillis() + 20 * 60_000L
                && q20.descricao.equals("daqui a 20 minutos"), "lembrete: em 20 minutos");
        conferir(Lembretes.analisar("daqui a 2 horas", agora).quandoMs == agora.getTimeInMillis() + 120 * 60_000L, "lembrete: daqui a 2 horas");
        conferir(Lembretes.analisar("em meia hora", agora).quandoMs == agora.getTimeInMillis() + 30 * 60_000L, "lembrete: em meia hora");
        Lembretes.Quando qAmanha = Lembretes.analisar("amanhã às 9", agora);
        java.util.Calendar espAmanha = (java.util.Calendar) agora.clone();
        espAmanha.set(java.util.Calendar.DAY_OF_MONTH, 15);
        espAmanha.set(java.util.Calendar.HOUR_OF_DAY, 9);
        conferir(qAmanha.ok && qAmanha.quandoMs == espAmanha.getTimeInMillis()
                && qAmanha.descricao.equals("amanhã às 9 horas"), "lembrete: amanha as 9");
        Lembretes.Quando qHoje = Lembretes.analisar("hoje às 18 e meia", agora);
        java.util.Calendar espHoje = (java.util.Calendar) agora.clone();
        espHoje.set(java.util.Calendar.HOUR_OF_DAY, 18);
        espHoje.set(java.util.Calendar.MINUTE, 30);
        conferir(qHoje.ok && qHoje.quandoMs == espHoje.getTimeInMillis(), "lembrete: hoje as 18 e meia");
        conferir(Lembretes.analisar("hoje às 18:30", agora).quandoMs == espHoje.getTimeInMillis(), "lembrete: hoje as 18:30");
        conferir(Lembretes.analisar("às 9", agora).quandoMs == espAmanha.getTimeInMillis(), "lembrete: as 9 ja passou -> amanha");
        java.util.Calendar espNoite = (java.util.Calendar) agora.clone();
        espNoite.set(java.util.Calendar.HOUR_OF_DAY, 21);
        conferir(Lembretes.analisar("às 9 da noite", agora).quandoMs == espNoite.getTimeInMillis(), "lembrete: as 9 da noite = 21h");
        conferir(Lembretes.analisar("amanhã às 9 da manhã", agora).quandoMs == espAmanha.getTimeInMillis(), "lembrete: amanha as 9 da manha");
        java.util.Calendar espSegunda = (java.util.Calendar) agora.clone();
        espSegunda.set(java.util.Calendar.DAY_OF_MONTH, 21);
        espSegunda.set(java.util.Calendar.HOUR_OF_DAY, 9);
        conferir(Lembretes.analisar("segunda às 9", agora).quandoMs == espSegunda.getTimeInMillis(), "lembrete: segunda as 9 (proxima, ja passou hoje)");
        java.util.Calendar espSexta = (java.util.Calendar) agora.clone();
        espSexta.set(java.util.Calendar.DAY_OF_MONTH, 18);
        espSexta.set(java.util.Calendar.HOUR_OF_DAY, 18);
        conferir(Lembretes.analisar("sexta às 18", agora).quandoMs == espSexta.getTimeInMillis(), "lembrete: sexta as 18");
        conferir(Lembretes.analisar("amanhã às nove horas", agora).quandoMs == espAmanha.getTimeInMillis(), "lembrete: nove horas por extenso");
        java.util.Calendar espSeteMeia = (java.util.Calendar) agora.clone();
        espSeteMeia.set(java.util.Calendar.DAY_OF_MONTH, 15);
        espSeteMeia.set(java.util.Calendar.HOUR_OF_DAY, 7);
        espSeteMeia.set(java.util.Calendar.MINUTE, 30);
        conferir(Lembretes.analisar("às sete e meia", agora).quandoMs == espSeteMeia.getTimeInMillis(), "lembrete: sete e meia por extenso");
        conferir(!Lembretes.analisar("qualquer coisa", agora).ok, "lembrete: frase sem quando nao vale");
        conferir(Lembretes.extrairTexto("me lembra amanhã às 9 de postar o story").equals("postar o story"), "lembrete: extrairTexto com quando antes");
        conferir(Lembretes.extrairTexto("me lembra de ligar pro cliente em 20 minutos").equals("ligar pro cliente"), "lembrete: extrairTexto com quando depois");
        conferir(Lembretes.extrairTexto("me lembra que sexta às 18 tem entrega").equals("tem entrega"), "lembrete: extrairTexto com dia da semana");

        // --- Ferramentas Live novas: tipos, roteador e politica ---
        for (String nome : new String[]{"abrir_aplicativo", "chamar_muse", "enviar_para_muse",
                "ler_resposta_muse", "github_mudancas", "github_atualizacoes", "buscar_web",
                "clima_e_noticias", "criar_lembrete", "listar_lembretes", "cancelar_lembrete",
                "definir_timer", "definir_alarme", "lanterna", "volume", "ler_arquivo",
                "ler_tela", "compartilhar_texto", "verificar_atualizacao", "atualizar_app"}) {
            conferir(declaracoes.contains("\"name\":\"" + nome + "\""), "live nova: declara " + nome);
        }
        conferir(FerramentasLive.tipoDe("enviar_para_muse") == FerramentasLive.Tipo.EXTERNA, "live nova: enviar e EXTERNA");
        conferir(FerramentasLive.tipoDe("criar_lembrete") == FerramentasLive.Tipo.ROTINA, "live nova: lembrete e ROTINA");
        conferir(FerramentasLive.tipoDe("github_mudancas") == FerramentasLive.Tipo.CONSULTA, "live nova: github e CONSULTA");

        FerramentasLive.Contexto ctx = new FerramentasLive.Contexto();
        ctx.temVideo = true;
        ctx.chamouNome = true;
        ctx.janelaAberta = true;
        ctx.exigirNome = true;
        ctx.temChaveGoogle = true;
        ctx.temTokenGithub = true;

        FerramentasLive.Roteado e1 = FerramentasLive.rotear("enviar_para_muse",
                JsonMini.lerObjeto("{\"texto\":\"faz um app de lista\"}"));
        conferir(e1.tipo == FerramentasLive.Tipo.EXTERNA && e1.texto.equals("faz um app de lista"), "live nova: enviar roteia texto");
        conferir(FerramentasLive.decidir(e1, null, ctx) == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live nova: externa sem sim pede confirmacao");
        FerramentasLive.Pendente pendExterna = FerramentasLive.pendenteDe(e1);
        conferir(pendExterna.roteado != null && pendExterna.roteado.funcao.equals("enviar_para_muse"), "live nova: pendente guarda o roteado");
        FerramentasLive.Roteado e1sim = FerramentasLive.rotear("enviar_para_muse",
                JsonMini.lerObjeto("{\"texto\":\"faz um app de lista\",\"confirmado\":true}"));
        conferir(FerramentasLive.decidir(e1sim, pendExterna, ctx) == FerramentasLive.Decisao.EXECUTAR, "live nova: sim com assinatura igual executa");
        FerramentasLive.Roteado eOutro = FerramentasLive.rotear("enviar_para_muse",
                JsonMini.lerObjeto("{\"texto\":\"apaga tudo\",\"confirmado\":true}"));
        conferir(FerramentasLive.decidir(eOutro, pendExterna, ctx) == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live nova: texto diferente nao executa");
        FerramentasLive.Contexto ctxSemNome = new FerramentasLive.Contexto();
        ctxSemNome.exigirNome = true;
        conferir(FerramentasLive.decidir(e1, null, ctxSemNome) == FerramentasLive.Decisao.BLOQUEADO_SEM_NOME, "live nova: externa sem nome bloqueia");
        FerramentasLive.Contexto ctxSemProgramar = new FerramentasLive.Contexto();
        ctxSemProgramar.chamouNome = true;
        ctxSemProgramar.permitirProgramar = false;
        conferir(FerramentasLive.decidir(e1, null, ctxSemProgramar) == FerramentasLive.Decisao.PERMISSAO_DESLIGADA, "live nova: programar desligado bloqueia envio");

        FerramentasLive.Contexto ctxSemToken = new FerramentasLive.Contexto();
        ctxSemToken.chamouNome = true;
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("github_mudancas",
                JsonMini.lerObjeto("{\"repositorio\":\"Assistencia-UNI\"}")), null, ctxSemToken)
                == FerramentasLive.Decisao.SEM_TOKEN_GITHUB, "live nova: github sem token avisa");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("github_mudancas",
                JsonMini.lerObjeto("{\"repositorio\":\"Assistencia-UNI\"}")), null, ctx)
                == FerramentasLive.Decisao.EXECUTAR, "live nova: github com token executa");

        FerramentasLive.Contexto ctxSemTela = new FerramentasLive.Contexto();
        ctxSemTela.temChaveGoogle = true;
        ctxSemTela.permitirTela = false;
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("ler_tela", null), null, ctxSemTela)
                == FerramentasLive.Decisao.PERMISSAO_DESLIGADA, "live nova: ler_tela desligada bloqueia");
        conferir(FerramentasLive.respostaParaModelo(FerramentasLive.Decisao.PERMISSAO_DESLIGADA,
                FerramentasLive.rotear("ler_tela", null)).contains("leitura de tela"), "live nova: resposta diz a permissao da tela");

        FerramentasLive.Contexto ctxSemChave = new FerramentasLive.Contexto();
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("buscar_web",
                JsonMini.lerObjeto("{\"consulta\":\"preço de monitor\"}")), null, ctxSemChave)
                == FerramentasLive.Decisao.SEM_CHAVE_GOOGLE, "live nova: buscar sem chave avisa");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("clima_e_noticias",
                JsonMini.lerObjeto("{\"tipo\":\"clima\"}")), null, ctxSemChave)
                == FerramentasLive.Decisao.SEM_CHAVE_GOOGLE, "live nova: clima sem chave avisa");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("ler_tela", null), null, ctxSemChave)
                == FerramentasLive.Decisao.SEM_CHAVE_GOOGLE, "live nova: ler_tela sem chave avisa");
        conferir(FerramentasLive.tipoDe("que_horas_sao") == FerramentasLive.Tipo.CONSULTA
                && FerramentasLive.rotear("que_horas_sao", null).descricao.equals("Dizer as horas"),
                "live 2.1: que_horas_sao roteia como consulta");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("que_horas_sao", null), null, ctxSemChave)
                == FerramentasLive.Decisao.EXECUTAR,
                "live 2.1: que_horas_sao executa sem chave nem token");

        FerramentasLive.Roteado lemOk = FerramentasLive.rotear("criar_lembrete",
                JsonMini.lerObjeto("{\"texto\":\"postar o story\",\"quando\":\"amanhã às 9\"}"));
        conferir(lemOk.texto.equals("postar o story") && lemOk.quando.equals("amanhã às 9"), "live nova: lembrete roteia texto e quando");
        conferir(FerramentasLive.decidir(lemOk, null, ctx) == FerramentasLive.Decisao.EXECUTAR, "live nova: lembrete completo executa");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("criar_lembrete",
                JsonMini.lerObjeto("{\"texto\":\"postar o story\"}")), null, ctx)
                == FerramentasLive.Decisao.FALTA_INFO, "live nova: lembrete sem quando pede info");
        conferir(FerramentasLive.respostaParaModelo(FerramentasLive.Decisao.FALTA_INFO, lemOk).contains("quando"), "live nova: falta info pergunta o quando");

        FerramentasLive.Roteado alarmeR = FerramentasLive.rotear("definir_alarme",
                JsonMini.lerObjeto("{\"hora\":7,\"minuto\":30}"));
        conferir(alarmeR.hora == 7 && alarmeR.minuto == 30, "live nova: alarme roteia hora e minuto");
        conferir(FerramentasLive.decidir(FerramentasLive.rotear("definir_timer",
                JsonMini.lerObjeto("{\"minutos\":0}")), null, ctx) == FerramentasLive.Decisao.FALTA_INFO, "live nova: timer zero pede info");
        conferir(FerramentasLive.rotear("lanterna", JsonMini.lerObjeto("{\"ligar\":false}")).numero == 0, "live nova: lanterna desligar numero 0");
        conferir(FerramentasLive.rotear("volume", JsonMini.lerObjeto("{\"acao\":\"mudo\"}")).texto.equals("mudo"), "live nova: volume roteia acao");
        conferir(FerramentasLive.rotear("abrir_aplicativo",
                JsonMini.lerObjeto("{\"aplicativo\":\"instagram\"}")).aplicativo.equals("instagram"), "live nova: abrir roteia aplicativo");

        conferir(FerramentasLive.respostaParaModelo(FerramentasLive.Decisao.SEM_TOKEN_GITHUB, e1).contains("token de leitura do GitHub"), "live nova: resposta sem token explica o token");
        conferir(FerramentasLive.respostaParaModelo(FerramentasLive.Decisao.DESCONHECIDA, e1).contains("programar com a Muse"), "live nova: desconhecida lista as areas novas");
        conferir(FerramentasLive.respostaComecou(e1).contains("faz um app de lista"), "live nova: comecou funciona para externa");
        conferir(FerramentasLive.decidir(f1, null, true, true, true, true)
                == FerramentasLive.Decisao.PEDIR_CONFIRMACAO, "live nova: decidir antigo continua ok");

        // --- GitHub ---
        conferir(JsonMini.lerLista("[1,2,3]").size() == 3, "json: lerLista le array na raiz");
        boolean listaQuebrada = false;
        try { JsonMini.lerLista("{}"); } catch (Exception ex) { listaQuebrada = true; }
        conferir(listaQuebrada, "json: lerLista rejeita objeto");
        String jsonCommits = "[{\"commit\":{\"message\":\"Corrige o banner de atualizacao\\n\\ndetalhes\","
                + "\"author\":{\"name\":\"Rosielson\",\"date\":\"2026-12-13T20:00:00Z\"}},\"author\":{\"login\":\"elsonmgmusic-lab\"}},"
                + "{\"commit\":{\"message\":\"Adiciona SOS fase 2\",\"author\":{\"name\":\"Muse\",\"date\":\"2026-12-12T21:00:00Z\"}}}]";
        java.util.List<GitHubCliente.Commit> commits = GitHubCliente.lerCommits(jsonCommits);
        conferir(commits.size() == 2 && commits.get(0).mensagem.equals("Corrige o banner de atualizacao")
                && commits.get(0).autor.equals("Rosielson") && commits.get(0).dataIso.equals("2026-12-13T20:00:00Z"), "github: le commits (1a linha, autor, data)");
        String resumo = GitHubCliente.resumirCommits("Assistencia-UNI", commits);
        conferir(resumo.contains("Assistencia-UNI") && resumo.contains("Corrige o banner")
                && resumo.contains("Rosielson") && resumo.contains("Antes:") && resumo.contains("SOS fase 2"), "github: resumo falado com antes");
        conferir(GitHubCliente.lerCommits("[]").isEmpty()
                && GitHubCliente.resumirCommits("lanmix-tv", GitHubCliente.lerCommits("[]")).contains("não achei"), "github: sem commits resume vazio");
        String jsonRelease = "{\"tag_name\":\"v2.0.0\",\"assets\":[{\"name\":\"notas.txt\",\"browser_download_url\":\"https://exemplo/notas.txt\"},"
                + "{\"name\":\"jarvis-2.0.0.apk\",\"browser_download_url\":\"https://exemplo/jarvis-2.0.0.apk\"}]}";
        GitHubCliente.Release rel = GitHubCliente.lerRelease(jsonRelease);
        conferir(rel.tag.equals("v2.0.0") && rel.nomeAsset.equals("jarvis-2.0.0.apk")
                && rel.urlApk.equals("https://exemplo/jarvis-2.0.0.apk"), "github: le release com asset apk");
        conferir(GitHubCliente.compararVersoes("v2.0.0", "1.5.0") > 0, "github: 2.0.0 maior que 1.5.0");
        conferir(GitHubCliente.compararVersoes("1.5.0", "v1.5.0") == 0, "github: versoes iguais");
        conferir(GitHubCliente.compararVersoes("1.4.9", "1.5.0") < 0, "github: 1.4.9 menor que 1.5.0");
        conferir(GitHubCliente.compararVersoes("1.5", "1.5.0") == 0, "github: 1.5 igual a 1.5.0");
        conferir(new GitHubCliente.ErroGithub(401).http == 401
                && new GitHubCliente.ErroGithub(401).getMessage().contains("token"), "github: erro 401 fala do token");
        conferir(new GitHubCliente.ErroGithub(404).getMessage().contains("Não encontrei"), "github: erro 404 amigavel");
        conferir(new GitHubCliente.ErroGithub(403).getMessage().contains("limitou"), "github: erro 403 fala do limite");

        // --- Rodizio de chaves do Google ---
        conferir(RodizioChaves.MAX_CHAVES == 3, "rodizio: maximo de 3 chaves");
        conferir(RodizioChaves.motivoTroca(429, "") == RodizioChaves.MotivoTroca.COTA, "rodizio: 429 e cota");
        conferir(RodizioChaves.ehFalhaDeCota(429, null), "rodizio: 429 eh falha de cota");
        conferir(RodizioChaves.ehFalhaDeCota(200, "RESOURCE_EXHAUSTED: quota exceeded"), "rodizio: mensagem de quota e cota");
        conferir(RodizioChaves.motivoTroca(200, "limite atingido") == RodizioChaves.MotivoTroca.COTA, "rodizio: mensagem de limite e cota");
        conferir(!RodizioChaves.ehFalhaDeCota(403, "forbidden"), "rodizio: 403 nao e cota");
        conferir(RodizioChaves.motivoTroca(403, "forbidden") == RodizioChaves.MotivoTroca.CHAVE_RECUSADA, "rodizio: 403 e chave recusada");
        conferir(RodizioChaves.motivoTroca(401, "") == RodizioChaves.MotivoTroca.CHAVE_RECUSADA, "rodizio: 401 e chave recusada");
        conferir(RodizioChaves.motivoTroca(500, "erro interno") == RodizioChaves.MotivoTroca.NENHUM, "rodizio: 500 nao troca");
        conferir(RodizioChaves.motivoTroca(404, "not found") == RodizioChaves.MotivoTroca.MODELO_INDISPONIVEL
                && RodizioChaves.avisoTroca(0, 1, 3, RodizioChaves.MotivoTroca.MODELO_INDISPONIVEL)
                        .contains("não tem este modelo"), "rodizio 2.1: 404 gira por modelo indisponivel");
        conferir(RodizioChaves.proximoIndice(0, 3) == 1 && RodizioChaves.proximoIndice(1, 3) == 2
                && RodizioChaves.proximoIndice(2, 3) == 0, "rodizio: proximo indice circular 0-1-2-0");
        conferir(RodizioChaves.proximoIndice(0, 1) == -1 && RodizioChaves.proximoIndice(0, 0) == -1, "rodizio: chave unica nao avanca");
        conferir(RodizioChaves.rotulo(1, 3).equals("chave 2 de 3"), "rodizio: rotulo chave 2 de 3");
        String avisoCota = RodizioChaves.avisoTroca(0, 1, 3, RodizioChaves.MotivoTroca.COTA);
        conferir(avisoCota.contains("chave 1") && avisoCota.contains("limite") && avisoCota.contains("chave 2"), "rodizio: aviso de cota com numeros certos");
        conferir(RodizioChaves.avisoTroca(1, 2, 3, RodizioChaves.MotivoTroca.CHAVE_RECUSADA).contains("recusada")
                && RodizioChaves.avisoTroca(1, 2, 3, RodizioChaves.MotivoTroca.CHAVE_RECUSADA).contains("chave 3"), "rodizio: aviso de recusada");
        conferir(RodizioChaves.avisoTodasFalharam(3).contains("3 chaves")
                && RodizioChaves.avisoTodasFalharam(3).contains("voz do celular"), "rodizio: aviso todas falharam com 3 chaves");

        // --- Correcoes do teste real: escuta e nao-entendi falado ---
        String[] variacoesOuvindo = {"você está me ouvindo", "tá me ouvindo", "está me ouvindo",
                "você me ouve", "consegue me ouvir", "tá me escutando", "você está aí", "tá aí",
                "você tá me ouvindo?", "está me escutando", "me ouve?"};
        for (String v : variacoesOuvindo) {
            conferir("Tô ouvindo sim, Rosielson. Pode falar.".equals(
                    Dialogo.respostaLocal(v, "14 horas", true, false)), "escuta local: responde ouvindo para \"" + v + "\"");
        }
        conferir(Dialogo.respostaLocal("para de ouvir", "14 horas", true, false) == null, "escuta local: para de ouvir nao cai no ouvindo");
        conferir(Dialogo.respostaLocal("corta aí", "14 horas", true, false) == null, "escuta local: corta ai nao e ta ai");
        conferir(Dialogo.respostaLocal("tira as pausas", "14 horas", true, false) == null, "escuta local: edicao nao e roubada");

        String naoEntendi = Dialogo.naoEntendiFalado("faz um café");
        conferir(naoEntendi.contains("faz um café") && naoEntendi.contains("repetir")
                && naoEntendi.contains("tira as pausas") && naoEntendi.contains("o que você sabe fazer?")
                && !naoEntendi.equals("Não entendi"), "escuta local: nao entendi ecoa e sugere exemplos");
        conferir(Dialogo.naoEntendiFalado("").contains("Ouvi sua voz"), "escuta local: nao entendi sem texto");
        conferir(Dialogo.naoEntendiFalado(null).contains("Ouvi sua voz"), "escuta local: nao entendi com null");
        conferir(Dialogo.respostaLocal("quem é você", "14 horas", true, false).contains("programo com a Muse"), "dialogo: quem e voce = Mix completo");
        conferir(Dialogo.LISTA_COMANDOS.contains("GitHub") && Dialogo.LISTA_COMANDOS.contains("ler a tela")
                && Dialogo.LISTA_COMANDOS.contains("atualizar") && Dialogo.LISTA_COMANDOS.contains("abre o Instagram"), "dialogo: lista cobre as areas novas");

        conferir(personaLive.contains("programar") && personaLive.contains("enviar_para_muse")
                && personaLive.contains("confirmado=true"), "persona: programar com confirmacao para enviar");
        conferir(personaLive.contains("Tô ouvindo sim, Rosielson. Pode falar."), "persona: resposta exata do ta me ouvindo");
        conferir(personaLive.contains("NUNCA responda só") && personaLive.contains("repetir de outro jeito"), "persona: nunca nao-entendi seco");
        conferir(PersonaJarvis.textoReserva().contains("manda pra Muse")
                && PersonaJarvis.textoReserva().contains("Tô ouvindo sim, Rosielson. Pode falar."), "persona reserva: areas novas e escuta");

        // ---------- 2.1.1: escada de modelos Live + setup mínimo ----------
        conferir(LiveProtocolo.MODELOS_LIVE[0].equals(LiveProtocolo.MODELO_PRINCIPAL)
                && LiveProtocolo.MODELOS_LIVE.length >= 3, "live 2.1.1: escada comeca no principal");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.PEDIDO_INVALIDO, false, false, 0)
                == LiveProtocolo.PassoEscada.MESMO_MODELO_SETUP_MINIMO,
                "live 2.1.1: pedido invalido no setup completo tenta setup minimo");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.PEDIDO_INVALIDO, false, true, 0)
                == LiveProtocolo.PassoEscada.PROXIMO_MODELO,
                "live 2.1.1: pedido invalido no setup minimo avanca o modelo");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.SERVIDOR, false, false, 0)
                == LiveProtocolo.PassoEscada.PROXIMO_MODELO,
                "live 2.1.1: servidor recusando avanca o modelo");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.SERVIDOR, false, false,
                LiveProtocolo.MODELOS_LIVE.length - 1) == LiveProtocolo.PassoEscada.ESGOTADA,
                "live 2.1.1: ultimo modelo recusado esgota a escada");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.CHAVE_RECUSADA, false, false, 0)
                == LiveProtocolo.PassoEscada.NAO_AVANCA,
                "live 2.1.1: chave recusada nao avanca a escada");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.COTA, false, false, 0)
                == LiveProtocolo.PassoEscada.NAO_AVANCA,
                "live 2.1.1: cota nao avanca a escada");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.SERVIDOR, true, false, 0)
                == LiveProtocolo.PassoEscada.NAO_AVANCA,
                "live 2.1.1: queda no meio da sessao nao avanca a escada");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.SEM_REDE_CONFIRMADO, false, false, 0)
                == LiveProtocolo.PassoEscada.NAO_AVANCA,
                "live 2.1.1: sem rede nao avanca a escada");
        conferir(LiveProtocolo.proximoPassoEscada(DiagnosticoConexao.Tipo.MODELO_INDISPONIVEL, false, false, 0)
                == LiveProtocolo.PassoEscada.PROXIMO_MODELO,
                "live 2.1.1: modelo indisponivel avanca a escada");

        String setupCompleto = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                "persona", null, true);
        String setupMinimo = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                "persona", null, false);
        conferir(JsonMini.lerObjeto(setupCompleto) != null && setupCompleto.contains("contextWindowCompression")
                && setupCompleto.contains("sessionResumption"), "live 2.1.1: setup completo valido");
        conferir(JsonMini.lerObjeto(setupMinimo) != null && !setupMinimo.contains("contextWindowCompression")
                && !setupMinimo.contains("sessionResumption") && !setupMinimo.contains("realtimeInputConfig")
                && setupMinimo.contains("inputAudioTranscription"), "live 2.1.1: setup minimo enxuto e valido");

        DiagnosticoConexao.Resultado esgotada = DiagnosticoConexao.liveEsgotada(
                DiagnosticoConexao.classificarHttp(DiagnosticoConexao.Etapa.LIVE, 404, "modelo nao encontrado"),
                String.join(",", LiveProtocolo.MODELOS_LIVE));
        conferir(esgotada.liveEsgotada() && esgotada.codigoTecnico.equals("LIVE_ESGOTADA")
                && esgotada.mensagemUsuario.contains("tempo real"),
                "live 2.1.1: escada esgotada vira diagnostico proprio");
        conferir(!DiagnosticoConexao.classificarHttp(DiagnosticoConexao.Etapa.LIVE, 404, "x").liveEsgotada(),
                "live 2.1.1: 404 comum nao e escada esgotada");

        // ---------- 2.1.1: audio de entrada (ganho, fonte, formato) ----------
        conferir(AudioEntrada.ORDEM_FONTES[0] == AudioEntrada.FONTE_VOICE_RECOGNITION,
                "audio 2.1.1: primeira fonte e VOICE_RECOGNITION");
        conferir(AudioEntrada.proximaFonte(AudioEntrada.FONTE_VOICE_RECOGNITION) == AudioEntrada.FONTE_MIC
                && AudioEntrada.proximaFonte(AudioEntrada.FONTE_MIC) == AudioEntrada.FONTE_VOICE_COMMUNICATION
                && AudioEntrada.proximaFonte(AudioEntrada.FONTE_VOICE_COMMUNICATION) == AudioEntrada.FONTE_VOICE_RECOGNITION,
                "audio 2.1.1: ordem de troca de fonte gira");
        conferir(AudioEntrada.BYTES_BLOCO_100MS == 3200 && AudioEntrada.blocoValido(new byte[3200])
                && !AudioEntrada.blocoValido(new byte[3201]) && !AudioEntrada.blocoValido(new byte[0]),
                "audio 2.1.1: bloco de 100 ms = 3200 bytes pares");

        // Voz baixa (amplitude ~0.05) sobe em direcao ao alvo sem clipar.
        byte[] vozBaixa = new byte[3200];
        for (int i = 0; i + 1 < vozBaixa.length; i += 2) {
            int amostra = (int) (0.05 * 32767 * Math.sin(i / 8.0));
            vozBaixa[i] = (byte) (amostra & 0xFF);
            vozBaixa[i + 1] = (byte) ((amostra >> 8) & 0xFF);
        }
        AudioEntrada.Ganho ganho = new AudioEntrada.Ganho();
        byte[] saidaBaixa = vozBaixa;
        for (int k = 0; k < 30; k++) saidaBaixa = ganho.aplicar(vozBaixa);
        conferir(AudioEntrada.nivelRms(saidaBaixa) > 0.12
                && AudioEntrada.nivelPico(saidaBaixa) <= 1.0
                && ganho.ganhoAtual() <= AudioEntrada.Ganho.GANHO_MAX,
                "audio 2.1.1: ganho levanta voz baixa sem clipar");

        // Silencio nao e amplificado: ganho segura e a saida continua baixa.
        byte[] silencio = new byte[3200];
        double ganhoAntes = ganho.ganhoAtual();
        byte[] saidaSilencio = ganho.aplicar(silencio);
        conferir(AudioEntrada.nivelRms(saidaSilencio) < 0.001 && ganho.ganhoAtual() == ganhoAntes,
                "audio 2.1.1: silencio nao sobe o ganho");

        // Voz alta e contida pelo limitador suave.
        byte[] vozAlta = new byte[3200];
        for (int i = 0; i + 1 < vozAlta.length; i += 2) {
            int amostra = (int) (0.98 * 32767 * Math.sin(i / 8.0));
            vozAlta[i] = (byte) (amostra & 0xFF);
            vozAlta[i + 1] = (byte) ((amostra >> 8) & 0xFF);
        }
        AudioEntrada.Ganho ganhoAlto = new AudioEntrada.Ganho();
        byte[] saidaAlta = vozAlta;
        for (int k = 0; k < 30; k++) saidaAlta = ganhoAlto.aplicar(vozAlta);
        conferir(AudioEntrada.nivelPico(saidaAlta) < 0.99 && ganhoAlto.ganhoAtual() >= AudioEntrada.Ganho.GANHO_MIN,
                "audio 2.1.1: limitador segura voz alta");

        // Reamostragem 48k -> 16k: 9600 bytes viram 3200, media preservada.
        byte[] pcm48 = new byte[9600];
        for (int i = 0; i + 1 < pcm48.length; i += 2) {
            int amostra = 1000;
            pcm48[i] = (byte) (amostra & 0xFF);
            pcm48[i + 1] = (byte) ((amostra >> 8) & 0xFF);
        }
        byte[] pcm16 = AudioEntrada.reamostrar48para16(pcm48);
        conferir(pcm16.length == 3200 && Math.abs(AudioEntrada.nivelRms(pcm16) - 1000 / 32768.0) < 0.001,
                "audio 2.1.1: reamostragem 48k para 16k");

        // Troca de fonte: so com voz presente e turnos vazios seguidos.
        conferir(AudioEntrada.deveTrocarFonte(2, 0.30), "audio 2.1.1: 2 turnos vazios com voz trocam a fonte");
        conferir(!AudioEntrada.deveTrocarFonte(1, 0.30), "audio 2.1.1: 1 turno vazio nao troca");
        conferir(!AudioEntrada.deveTrocarFonte(3, 0.05), "audio 2.1.1: sem voz presente nao troca");

        AudioEntrada.EstatisticasTurno stats = new AudioEntrada.EstatisticasTurno();
        stats.registrar(vozBaixa);
        stats.registrar(silencio);
        conferir(stats.blocos() == 2 && stats.pico() > 0.04 && stats.resumo().contains("pico="),
                "audio 2.1.1: estatisticas do turno para o diagnostico");

        // ---------- 2.1.2: fim do ciclo "conectando" (causa raiz do registro) ----------
        // O registro real: sessão abria, o envio da saudação na thread
        // principal lançava NetworkOnMainThreadException, o socket fechava e
        // o app reconectava no mesmo modelo para sempre.
        int ultimoIndice = LiveProtocolo.MODELOS_LIVE.length - 1;
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.SERVIDOR, 2000, false, 3, 9000, 3)
                == LiveProtocolo.PassoEscada.PROXIMO_MODELO,
                "live 2.1.2: queda rapida pos-setup (1011) avanca a escada");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.SERVIDOR, 2000, false, ultimoIndice, 9000, 3)
                == LiveProtocolo.PassoEscada.ESGOTADA,
                "live 2.1.2: queda rapida no ultimo modelo esgota");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.SERVIDOR, 31000, false, 3, 9000, 3)
                == LiveProtocolo.PassoEscada.NAO_AVANCA,
                "live 2.1.2: sessao estavel que cai reconecta no mesmo modelo");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.SERVIDOR, 0, false, 0,
                LiveProtocolo.TETO_TOTAL_CONEXAO_MS, 2) == LiveProtocolo.PassoEscada.ESGOTADA,
                "live 2.1.2: teto total de 45s esgota mesmo no primeiro modelo");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.CONEXAO, 0, false, 0, 1000,
                LiveProtocolo.MAX_TENTATIVAS_CONEXAO) == LiveProtocolo.PassoEscada.ESGOTADA,
                "live 2.1.2: teto de tentativas esgota");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.PEDIDO_INVALIDO, 1000, false, 0, 5000, 2)
                == LiveProtocolo.PassoEscada.MESMO_MODELO_SETUP_MINIMO,
                "live 2.1.2: formato recusado apos setup tenta setup minimo");
        conferir(LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.ENVIO_LOCAL, 500, false, 0, 5000, 2)
                == LiveProtocolo.PassoEscada.PROXIMO_MODELO
                && LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.ENVIO_LOCAL, 500, false, ultimoIndice, 5000, 2)
                == LiveProtocolo.PassoEscada.ESGOTADA,
                "live 2.1.2: falha local de envio nunca reconecta no mesmo modelo");
        conferir(LiveProtocolo.prazoSetupExpirado(false, 16000, 15000)
                && !LiveProtocolo.prazoSetupExpirado(true, 16000, 15000)
                && !LiveProtocolo.prazoSetupExpirado(false, 10000, 15000),
                "live 2.1.2: prazo de setup nao depende de quadros chegando");
        conferir(LiveProtocolo.sessaoEstavel(30000) && !LiveProtocolo.sessaoEstavel(29999),
                "live 2.1.2: fronteira de sessao estavel em 30s");

        // Reproducao do ciclo: setup confirmado + queda rapida repetida tem
        // que terminar em ESGOTADA sem revisitar o mesmo estado (modelo+setup).
        {
            int indice = 0;
            boolean minimo = false;
            java.util.Set<String> estados = new java.util.HashSet<>();
            boolean revisitou = false;
            LiveProtocolo.PassoEscada passo = LiveProtocolo.PassoEscada.NAO_AVANCA;
            for (int tentativa = 1; tentativa <= 20; tentativa++) {
                String estado = indice + ":" + minimo;
                if (!estados.add(estado)) { revisitou = true; break; }
                passo = LiveProtocolo.decidirAposFalha(DiagnosticoConexao.Tipo.SERVIDOR,
                        2000, minimo, indice, tentativa * 4000L, tentativa);
                if (passo == LiveProtocolo.PassoEscada.MESMO_MODELO_SETUP_MINIMO) minimo = true;
                else if (passo == LiveProtocolo.PassoEscada.PROXIMO_MODELO) { indice++; minimo = false; }
                else break;
            }
            conferir(!revisitou && passo == LiveProtocolo.PassoEscada.ESGOTADA,
                    "live 2.1.2: ciclo abrir-cair termina esgotado sem revisitar estado");
        }

        // 429: espera crescente 30/60/120, no maximo 3 esperas automaticas.
        conferir(LiveProtocolo.esperaCotaMs(1) == 30000 && LiveProtocolo.esperaCotaMs(2) == 60000
                && LiveProtocolo.esperaCotaMs(3) == 120000 && LiveProtocolo.esperaCotaMs(9) == 120000
                && LiveProtocolo.MAX_ESPERAS_COTA == 3,
                "live 2.1.2: backoff de cota 30/60/120s");

        // Setup minimo de verdade: sem ferramentas nem campos opcionais.
        String minimo212 = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                "persona", "handle-velho", false);
        conferir(JsonMini.lerObjeto(minimo212) != null
                && !minimo212.contains("functionDeclarations") && !minimo212.contains("\"tools\"")
                && !minimo212.contains("contextWindowCompression")
                && !minimo212.contains("sessionResumption")
                && !minimo212.contains("realtimeInputConfig")
                && !minimo212.contains("handle-velho")
                && minimo212.contains("\"responseModalities\":[\"AUDIO\"]")
                && minimo212.contains("\"voiceName\":\"Charon\"")
                && minimo212.contains("inputAudioTranscription"),
                "live 2.1.2: setup minimo = modelo + audio + persona + transcricoes");
        String completo212 = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                "persona", null, true);
        conferir(completo212.contains("\"triggerTokens\":25000")
                && completo212.contains("\"targetTokens\":12500"),
                "live 2.1.2: compressao de contexto com valores da documentacao");

        // Escada atualizada: gemini-4-live presente; 09-2025 antes do 12-2025 (1011).
        int idx09 = -1, idx12 = -1;
        boolean tem4Live = false;
        for (int i = 0; i < LiveProtocolo.MODELOS_LIVE.length; i++) {
            if (LiveProtocolo.MODELOS_LIVE[i].equals("gemini-4-live")) tem4Live = true;
            if (LiveProtocolo.MODELOS_LIVE[i].contains("09-2025")) idx09 = i;
            if (LiveProtocolo.MODELOS_LIVE[i].contains("12-2025")) idx12 = i;
        }
        conferir(tem4Live && idx09 >= 0 && idx12 > idx09,
                "live 2.1.2: escada com gemini-4-live e 09-2025 antes do 12-2025");

        // Classificacao: 1007/formato = pedido invalido; 1011 = servidor.
        conferir(DiagnosticoConexao.classificarFechamentoLive(1007, "invalid payload").tipo
                == DiagnosticoConexao.Tipo.PEDIDO_INVALIDO,
                "live 2.1.2: fechamento 1007 = formato recusado");
        conferir(DiagnosticoConexao.classificarFechamentoLive(1011, "").tipo
                == DiagnosticoConexao.Tipo.SERVIDOR,
                "live 2.1.2: fechamento 1011 = servidor");
        conferir(DiagnosticoConexao.classificarMensagemServidorLive(
                "status=INVALID_ARGUMENT message=Unknown field").tipo
                == DiagnosticoConexao.Tipo.PEDIDO_INVALIDO,
                "live 2.1.2: INVALID_ARGUMENT = formato recusado");
        DiagnosticoConexao.Resultado envioLocal = DiagnosticoConexao.falhaEnvioLocal("teste");
        conferir(envioLocal.tipo == DiagnosticoConexao.Tipo.ENVIO_LOCAL
                && !envioLocal.podeAfirmarSemInternet()
                && envioLocal.mensagemUsuario.contains("não é a sua internet"),
                "live 2.1.2: falha de envio local nao vira sem-internet");

        // Enviador: a escrita roda na thread "live-envio", nunca na chamadora,
        // em ordem; e a falha vira ENVIO_LOCAL (a reproducao do ciclo).
        {
            java.util.List<String> ordem = java.util.Collections.synchronizedList(new ArrayList<>());
            java.util.List<String> threads = java.util.Collections.synchronizedList(new ArrayList<>());
            java.util.concurrent.CountDownLatch escritos = new java.util.concurrent.CountDownLatch(3);
            EnviadorQuadros enviador = new EnviadorQuadros((opcode, dados) -> {
                threads.add(Thread.currentThread().getName());
                ordem.add(new String(dados, java.nio.charset.StandardCharsets.UTF_8));
                escritos.countDown();
            }, r -> {});
            enviador.iniciar();
            enviador.enviar(1, "setup".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            enviador.enviar(1, "saudacao".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            enviador.enviar(1, "audio".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            boolean terminou = escritos.await(5, java.util.concurrent.TimeUnit.SECONDS);
            enviador.parar();
            conferir(terminou && ordem.equals(java.util.Arrays.asList("setup", "saudacao", "audio")),
                    "envio 2.1.2: quadros saem em ordem pela fila");
            conferir(threads.size() == 3 && threads.stream().allMatch("live-envio"::equals)
                    && !Thread.currentThread().getName().equals("live-envio"),
                    "envio 2.1.2: escrita fora da thread chamadora (sem NetworkOnMainThread)");
        }
        {
            java.util.concurrent.CountDownLatch falhou = new java.util.concurrent.CountDownLatch(1);
            DiagnosticoConexao.Resultado[] resultadoFalha = new DiagnosticoConexao.Resultado[1];
            EnviadorQuadros enviador = new EnviadorQuadros((opcode, dados) -> {
                throw new RuntimeException("NetworkOnMainThreadException simulado");
            }, r -> { resultadoFalha[0] = r; falhou.countDown(); });
            enviador.iniciar();
            enviador.enviar(1, "saudacao".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            boolean avisou = falhou.await(5, java.util.concurrent.TimeUnit.SECONDS);
            enviador.parar();
            conferir(avisou && resultadoFalha[0] != null
                    && resultadoFalha[0].tipo == DiagnosticoConexao.Tipo.ENVIO_LOCAL
                    && LiveProtocolo.decidirAposFalha(resultadoFalha[0].tipo, 500, false, 0, 5000, 2)
                    != LiveProtocolo.PassoEscada.NAO_AVANCA,
                    "envio 2.1.2: falha de escrita vira ENVIO_LOCAL e avanca a escada");
        }


        // ===== 2.1.3: ganho do microfone =====
        {
            AudioEntrada.Ganho ganho213 = new AudioEntrada.Ganho();
            byte[] baixo = new byte[3200];
            for (int i = 0; i < baixo.length; i += 2) {
                short v = (short) (400 * Math.sin(i / 8.0));
                baixo[i] = (byte) (v & 0xff);
                baixo[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            double rmsAntes = AudioEntrada.nivelRms(baixo);
            byte[] saida = baixo;
            for (int k = 0; k < 12; k++) saida = ganho213.aplicar(baixo);
            double rmsDepois = AudioEntrada.nivelRms(saida);
            conferir(rmsDepois > rmsAntes * 8,
                    "ganho 2.1.3: bloco baixo amplificado bem acima do teto antigo de 8x");
            conferir(AudioEntrada.nivelPico(saida) <= 0.95,
                    "ganho 2.1.3: limitador segura o pico sem distorcer");
            AudioEntrada.Ganho ganhoSilencio = new AudioEntrada.Ganho();
            byte[] silencio213 = new byte[3200];
            byte[] saidaSilencio213 = ganhoSilencio.aplicar(silencio213);
            conferir(AudioEntrada.nivelRms(saidaSilencio213) < 0.01,
                    "ganho 2.1.3: silêncio não vira ruído amplificado");
            AudioEntrada.EstatisticasTurno est = new AudioEntrada.EstatisticasTurno();
            byte[] fracoComPicos = new byte[3200];
            for (int i = 0; i < fracoComPicos.length; i += 2) {
                short v = (short) ((i % 200 == 0) ? 1600 : 500 * Math.sin(i / 8.0));
                fracoComPicos[i] = (byte) (v & 0xff);
                fracoComPicos[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            for (int k = 0; k < 5; k++) est.registrar(fracoComPicos);
            conferir(est.vozBaixa(), "ganho 2.1.3: turno fraco do POCO é marcado vozBaixa");
            AudioEntrada.ComparadorFontes comp = new AudioEntrada.ComparadorFontes();
            int fonte = comp.registrarTurno(AudioEntrada.FONTE_VOICE_COMMUNICATION, 0.006, true);
            fonte = comp.registrarTurno(AudioEntrada.FONTE_VOICE_COMMUNICATION, 0.005, true);
            conferir(fonte != AudioEntrada.FONTE_VOICE_COMMUNICATION,
                    "ganho 2.1.3: dois turnos baixos trocam a fonte de captura");
        }

        // ===== 2.1.3: eco (auto-conversa) =====
        {
            conferir(FiltroEco.ehEco("Tô ouvindo, sim.", "Tô ouvindo sim, Rosielson. Pode falar.", true, 1000),
                    "eco 2.1.3: transcrição igual à fala em reprodução é eco");
            conferir(FiltroEco.ehEco("Tudo ótimo.", "Tudo ótimo por aqui, Rosielson. E com você?", true, 1000),
                    "eco 2.1.3: 'Tudo ótimo' voltando é eco");
            conferir(!FiltroEco.ehEco("tira as pausas desse vídeo", "Tô ouvindo sim, Rosielson. Pode falar.", true, 1000),
                    "eco 2.1.3: comando real diferente não é eco");
            // 2.1.6: sem portões — o áudio vai sempre; bloco de eco é
            // atenuado (duck), nunca silenciado (o silêncio comia o
            // começo das interrupções dele).
            conferir(FiltroEco.fatorEnvio(0.20, 0.5, true, false) == FiltroEco.FATOR_ECO,
                    "eco 2.1.6: bloco no patamar do eco é atenuado, não silenciado");
            conferir(FiltroEco.fatorEnvio(0.85, 0.5, true, true) == 1.0,
                    "eco 2.1.6: ele falando por cima passa integral");
            conferir(FiltroEco.fatorEnvio(0.20, 0.5, false, false) == 1.0,
                    "eco 2.1.6: Mix calado, tudo passa");
            conferir(FiltroEco.porta(0.9, 0.5, true, 100) == FiltroEco.Porta.ENVIAR,
                    "eco 2.1.6: porta legada nunca silencia (duplex sem portões)");
            Interrupcao.Detector det213 = new Interrupcao.Detector();
            boolean disparouProtecao = det213.alimentar(0.9, 0.4, true, 1100, 1000);
            conferir(!disparouProtecao, "eco 2.1.6: guarda mínima de 40 ms no onset da frase");
            boolean disparou = false;
            for (long t = 1400; t <= 2000; t += 100) {
                if (det213.alimentar(0.85, 0.4, true, t, 1000)) disparou = true;
            }
            conferir(disparou, "eco 2.1.3: fala sustentada acima do eco interrompe de verdade");
            FiltroEco.ContadorEcos contador = new FiltroEco.ContadorEcos();
            contador.registrarEco(); contador.registrarEco(); contador.registrarEco();
            conferir(contador.deveReduzirVolume() && contador.volumeSugerido() < 1.0f,
                    "eco 2.1.3: eco repetido reduz o volume de reprodução");
            // Simulação do ciclo de auto-conversa: a saída volta como
            // entrada e NÃO gera um novo turno aceito.
            String[] falasMix = {"Tô ouvindo sim, Rosielson. Pode falar.", "Tudo ótimo por aqui. E com você?"};
            int turnosAceitos = 0;
            for (String fala : falasMix) {
                String eco213 = fala.replace(" por aqui", "").replace(" E com você?", "");
                if (!FiltroEco.ehEco(eco213, fala, true, 800)) turnosAceitos++;
            }
            conferir(turnosAceitos == 0, "eco 2.1.3: ciclo de auto-conversa não se forma");
        }

        // ===== 2.1.3: modelo Vosk =====
        {
            conferir(ModeloVosk.tamanhoConfere(32453112L, 32453112L),
                    "vosk 2.1.3: tamanho igual ao Content-Length confere");
            conferir(!ModeloVosk.tamanhoConfere(1000000L, 32453112L),
                    "vosk 2.1.3: download truncado é rejeitado");
            conferir(ModeloVosk.tamanhoConfere(32453112L, -1),
                    "vosk 2.1.3: sem Content-Length não reprova sozinho");
            String raiz = ModeloVosk.raizNoZip(java.util.Arrays.asList(
                    "vosk-model-small-pt-0.3/am/final.mdl", "vosk-model-small-pt-0.3/conf/model.conf"));
            conferir(raiz != null && raiz.startsWith("vosk-model-small-pt-0.3"), "vosk 2.1.3: raiz do zip detectada");
            conferir(ModeloVosk.arquivosCompletos(java.util.Arrays.asList(ModeloVosk.ARQUIVOS_OBRIGATORIOS)),
                    "vosk 2.1.3: todos os arquivos obrigatórios = modelo completo");
            conferir(ModeloVosk.primeiroFaltante(java.util.Arrays.asList("am/final.mdl")) != null,
                    "vosk 2.1.3: arquivo faltante é apontado pelo nome");
            conferir(ModeloVosk.deveRetentar(0) && !ModeloVosk.deveRetentar(2),
                    "vosk 2.1.3: baixa de novo uma vez, não para sempre");
            conferir(ModeloVosk.mensagemFalha("abertura", "arquivo am/final.mdl faltando")
                            .contains("am/final.mdl"),
                    "vosk 2.1.3: motivo real da falha aparece na mensagem");
        }

        // ===== 2.1.3: cache de voz e cota 429 =====
        {
            String c1_213 = CacheVoz.chave("Puck", "Pode falar, Rosielson.");
            String c2_213 = CacheVoz.chave("Puck", "Pode falar, Rosielson.");
            String c3_213 = CacheVoz.chave("Charon", "Pode falar, Rosielson.");
            conferir(c1_213.equals(c2_213) && !c1_213.equals(c3_213),
                    "cache 2.1.3: chave estável por frase e sensível à voz");
            java.util.List<CacheVoz.Item> itens = new java.util.ArrayList<>();
            for (int i = 0; i < CacheVoz.MAX_ITENS + 10; i++) itens.add(new CacheVoz.Item("item" + i, 1000, i));
            java.util.List<String> apagar = CacheVoz.paraApagar(itens, "item" + (CacheVoz.MAX_ITENS + 9));
            conferir(!apagar.contains("item" + (CacheVoz.MAX_ITENS + 9)) && apagar.size() >= 10,
                    "cache 2.1.3: poda LRU protege a frase atual e respeita o teto");
            conferir(CacheVoz.deveEsperarERepetir(0) && CacheVoz.deveEsperarERepetir(1)
                            && !CacheVoz.deveEsperarERepetir(2),
                    "cache 2.1.3: 429 espera e repete antes de cair para a voz do celular");
        }

        // ===== 2.1.3: reconexão automática =====
        {
            DiagnosticoConexao.Resultado dns213 = DiagnosticoConexao.classificarExcecao(
                    DiagnosticoConexao.Etapa.LIVE,
                    new UnknownHostException("generativelanguage.googleapis.com"),
                    DiagnosticoConexao.StatusRede.REDE_VALIDADA);
            conferir(RedeReconexao.quedaFoiDeRede(dns213), "rede 2.1.3: falha de DNS é queda de rede");
            conferir(RedeReconexao.deveReconectar(true, false, true, true, 0, true),
                    "rede 2.1.3: rede voltou + conversa ligada = reconecta sozinho");
            conferir(!RedeReconexao.deveReconectar(false, false, true, true, 0, true),
                    "rede 2.1.3: Mix desligado não reconecta");
            conferir(!RedeReconexao.deveReconectar(true, true, true, true, 0, true),
                    "rede 2.1.3: Live já ativa não reconecta por cima");
            conferir(RedeReconexao.esperaMs(1) == 20000 && RedeReconexao.esperaMs(99) == 120000,
                    "rede 2.1.3: backoff crescente com teto de 2 min");
        }

        // ===== 2.1.3: botão único + pausa de conversa por intenção =====
        {
            Conversa c = new Conversa();
            c.definirExigirNome(false);
            long t = 1_000_000L;
            c.ligar(t);
            conferir(c.podeOuvirAgora() && c.estado() == Conversa.Estado.OUVINDO,
                    "botão 2.1.3: ligar abre a conversa direto (microfone aberto)");
            c.desligar();
            conferir(!c.podeOuvirAgora() && c.estado() == Conversa.Estado.DESLIGADO,
                    "botão 2.1.3: desligar fecha o microfone");
            c.ligar(t);
            // 2.2.1: pausa por intenção REMOVIDA — frases de terceiros/
            // espera/ambiente nunca pausam; só comando explícito pausa.
            String[] naoPausam221 = {
                    "tô falando com outra pessoa aqui", "espera que eu tô conversando aqui",
                    "não é com você não", "segura aí um minuto", "deixa eu falar aqui rapidinho",
                    "Mix, tô falando com outra pessoa", "para um pouco", "só um minuto",
                    "aguenta aí", "não tô falando com você", "espera aí", "tô conversando com ele aqui",
                    "espera", "não é com você", "ele tá falando com outra pessoa"};
            int pausouIndevido = 0;
            for (String p : naoPausam221) {
                Conversa cc = new Conversa();
                cc.definirExigirNome(false);
                cc.ligar(t);
                Conversa.Decisao d = cc.processarFala(p, t + 1000);
                if (d.tipo == Conversa.TipoDecisao.PAUSAR_CONVERSA || cc.pausadoConversa()) pausouIndevido++;
            }
            conferir(pausouIndevido == 0,
                    "pausa 2.2.1: intenção/terceiros/espera nunca pausam (" + pausouIndevido + " indevidas)");
            // 2.2.2: a pausa por voz exige o nome ("Mix, pausa").
            String[] pausasExplicitas = {
                    "Mix, pausa", "Jarvis, pausa", "Mix, fica quieto", "Mix, fica quieta",
                    "Mix, fica em silêncio", "Mix, pausar", "Mix, fica calado"};
            int pausou = 0;
            for (String p : pausasExplicitas) {
                Conversa cc = new Conversa();
                cc.definirExigirNome(false);
                cc.ligar(t);
                Conversa.Decisao d = cc.processarFala(p, t + 1000);
                if (d.tipo == Conversa.TipoDecisao.PAUSAR_CONVERSA && cc.pausadoConversa()) pausou++;
            }
            conferir(pausou == pausasExplicitas.length,
                    "pausa 2.2.2: comandos explícitos com o nome pausam (" + pausou + "/"
                            + pausasExplicitas.length + ")");
            String[] semNome = {"pausa", "fica quieto", "fica em silêncio", "pausar", "fica quieta"};
            int pausouSemNome = 0;
            for (String p : semNome) {
                Conversa cc = new Conversa();
                cc.definirExigirNome(false);
                cc.ligar(t);
                cc.processarFala(p, t + 1000);
                if (cc.pausadoConversa()) pausouSemNome++;
            }
            conferir(pausouSemNome == 0,
                    "pausa 2.2.2: sem o nome nada pausa (" + pausouSemNome + " indevidas)");
            Conversa cp = new Conversa();
            cp.definirExigirNome(false);
            cp.ligar(t);
            cp.processarFala("Mix, pausa", t + 1000);
            Conversa.Decisao ignorada = cp.processarFala("tira as pausas desse vídeo", t + 2000);
            conferir(ignorada.tipo == Conversa.TipoDecisao.IGNORAR && cp.pausadoConversa(),
                    "pausa 2.2.1: pausado ignora comandos (só escuta a volta)");
            String[] voltas = {"voltei", "Mix, voltei", "pronto, pode falar",
                    "Mix, continua", "tô de volta", "cheguei", "volta a conversa"};
            int voltou = 0;
            for (String v : voltas) {
                Conversa cc = new Conversa();
                cc.definirExigirNome(false);
                cc.ligar(t);
                cc.processarFala("Mix, fica quieto", t + 1000);
                Conversa.Decisao d = cc.processarFala(v, t + 2000);
                if (d.tipo == Conversa.TipoDecisao.RETOMAR_CONVERSA && !cc.pausadoConversa()) voltou++;
            }
            conferir(voltou == voltas.length,
                    "pausa 2.2.1: retomada continua clara (" + voltou + "/7)");
            Conversa ca = new Conversa();
            ca.definirExigirNome(false);
            ca.ligar(t);
            Conversa.Decisao amb = ca.processarFala("espera, corta de 10 a 20 segundos", t + 1000);
            conferir(amb.tipo == Conversa.TipoDecisao.PEDIR_CONFIRMACAO
                            && amb.resultado != null
                            && amb.resultado.acao == ComandoVoz.Acao.CORTAR_REMOVER
                            && !ca.pausadoConversa(),
                    "pausa 2.2.1: 'espera, corta...' é comando (sem pergunta de pausa)");
            ca.iniciouFala(); ca.terminouDeFalar(t + 1500); // pergunta de confirmação falada
            Conversa.Decisao nao = ca.processarFala("não", t + 2000);
            conferir(nao.tipo == Conversa.TipoDecisao.CONFIRMACAO_NAO,
                    "pausa 2.2.1: 'não' cancela a confirmação do corte");
            Conversa cn = new Conversa();
            cn.definirExigirNome(false);
            cn.ligar(t);
            Conversa.Decisao normal = cn.processarFala("tira as pausas", t + 1000);
            conferir(normal.tipo != Conversa.TipoDecisao.PAUSAR_CONVERSA,
                    "pausa 2.2.1: comando normal não pausa por engano");
        }

        // ===== 2.1.3: intenção coloquial em todos os comandos =====
        {
            String[][] bateria = {
                    {"vamos editar um vídeo aí, rapidão", "EDITAR_SEM_LEGENDA"},
                    {"bora mexer nesse vídeo", "EDITAR_SEM_LEGENDA"},
                    {"dá uma ajeitada nesse vídeo", "EDITAR_SEM_LEGENDA"},
                    {"dá um grau nesse vídeo", "EDITAR_SEM_LEGENDA"},
                    {"arruma esse vídeo pra mim", "EDITAR_SEM_LEGENDA"},
                    {"tira aqueles silêncios", "TIRAR_PAUSAS"},
                    {"corta as paradas do vídeo", "TIRAR_PAUSAS"},
                    {"tira as pausas aí", "TIRAR_PAUSAS"},
                    {"arruma o som desse vídeo", "MELHORAR_AUDIO"},
                    {"tira o chiado", "MELHORAR_AUDIO"},
                    {"deixa a voz mais clara", "MELHORAR_AUDIO"},
                    {"põe a letra na tela", "COLOCAR_LEGENDA"},
                    {"coloca o texto do que eu falo", "COLOCAR_LEGENDA"},
                    {"legenda amarela nesse vídeo", "COLOCAR_LEGENDA"},
                    {"faz tudo de uma vez", "TUDO"},
                    {"deixa pronto pra postar", "TUDO"},
                    {"edita esse vídeo, tira as pausas e já coloca a legenda pra postar hoje", "TUDO"},
                    {"gera a prévia leve pra mandar no whatsapp", "PREVIA"},
                    {"quero ver o resultado", "ASSISTIR"},
                    {"mostra como ficou", "ASSISTIR"},
                    {"manda esse vídeo pro whatsapp", "COMPARTILHAR"},
                    {"posta esse vídeo aí", "COMPARTILHAR"},
                    {"pega outro vídeo", "ESCOLHER_VIDEO"},
                    {"troca o vídeo", "ESCOLHER_VIDEO"}};
            int acertos = 0;
            for (String[] caso : bateria) {
                ComandoVoz.Resultado r = ComandoVoz.interpretar(caso[0]);
                if (r.acao.name().equals(caso[1])) acertos++;
                else System.out.println("   variação falhou: \"" + caso[0] + "\" -> " + r.acao
                        + " (esperado " + caso[1] + ")");
            }
            conferir(acertos == bateria.length,
                    "intenção 2.1.3: bateria coloquial de vídeo (" + acertos + "/" + bateria.length + ")");
            conferir(ComandoVoz.interpretar("manda pra Muse fazer um aplicativo").acao
                            == ComandoVoz.Acao.DESCONHECIDO,
                    "intenção 2.1.3: 'manda pra Muse' não vira compartilhar vídeo");
            conferir(ComandoVoz.interpretar("aumenta o volume").acao == ComandoVoz.Acao.DESCONHECIDO,
                    "intenção 2.1.3: 'aumenta o volume' é rotina, não melhorar áudio do vídeo");
            String pergunta = Intencao.perguntaSugestao("mexe naquilo lá do vídeo");
            conferir(pergunta != null && pergunta.contains("Você quer que eu"),
                    "intenção 2.1.3: frase fraca vira pergunta de sugestão, não 'não entendi'");
            java.util.List<Intencao.Palpite> sug = Intencao.sugestoes("ajeita a legenda desse negócio");
            conferir(Intencao.escolhaDaResposta("a legenda", sug) == Intencao.Tipo.LEGENDA,
                    "intenção 2.1.3: resposta dele casa com a sugestão oferecida");
            Intencao.AprendizadoSessao apr = new Intencao.AprendizadoSessao();
            apr.registrar("dá um trato nesse vídeo", Intencao.Tipo.EDITAR_VIDEO);
            conferir(apr.consultar("dá um trato nesse vídeo") == Intencao.Tipo.EDITAR_VIDEO,
                    "intenção 2.1.3: frase confirmada é aprendida na sessão");
            conferir("escolhe outro video".equals(Intencao.correcaoDe("não, eu quis dizer o outro vídeo")),
                    "intenção 2.1.3: correção 'quis dizer o outro vídeo' é entendida");
        }

        // ===== 2.1.3: conversa humana e perguntas gerais =====
        {
            String cansado = Dialogo.respostaLocal("porra, tô cansado de trabalhar hoje",
                    "22:25", "sábado, 13 de dezembro", false, false);
            conferir(cansado != null && cansado.contains("descansar"),
                    "conversa 2.1.3: cansaço recebe empatia e oferta de ajuda");
            String oferta = Dialogo.ofertaAprendizado("cria um site pra minha loja");
            conferir(oferta != null && oferta.contains("mande esse pedido pra Muse"),
                    "conversa 2.1.3: pedido fora do programado oferece mandar pra Muse");
            conferir(Dialogo.ofertaAprendizado("quem foi que descobriu o Brasil?") == null,
                    "conversa 2.1.3: pergunta de conhecimento não vira oferta de aprendizado");
            conferir("15 por cento de 200 dá 30, Rosielson.".equals(
                            Dialogo.contaSimples("quanto e 15 por cento de 200")),
                    "conversa 2.1.3: conta de porcentagem respondida");
            conferir(Dialogo.contaSimples("quanto e 12 mais 7") != null,
                    "conversa 2.1.3: conta simples respondida");
            String[] perguntas = {"quem foi que descobriu o Brasil?", "por que o céu é azul?",
                    "me dá uma ideia de vídeo pra DSL"};
            int conversaOk = 0;
            for (String q : perguntas) {
                ComandoVoz.Resultado r = ComandoVoz.interpretar(q);
                Intencao.Palpite melhor = Intencao.melhor(q);
                boolean ehComando = r.acao != ComandoVoz.Acao.DESCONHECIDO
                        || (melhor != null && melhor.tipo != Intencao.Tipo.CONVERSA
                        && melhor.pontos >= 5);
                if (!ehComando) conversaOk++;
            }
            conferir(conversaOk == perguntas.length,
                    "conversa 2.1.3: perguntas gerais vão para conversa, não para comando");
            String persona = PersonaJarvis.textoLive();
            conferir(persona.contains("descobriu o Brasil") && persona.contains("cansado de trabalhar")
                            && persona.contains("mande esse pedido pra Muse")
                            && persona.contains("16 de dezembro"),
                    "conversa 2.1.3: persona cobre conhecimento, empatia, aprendizado e o contexto dele");
            String funcoes = FerramentasLive.declaracoesJson();
            conferir(funcoes.contains("pausar_conversa") && funcoes.contains("retomar_conversa")
                            && funcoes.contains("bora mexer nesse vídeo"),
                    "conversa 2.1.3: funções Live de pausa e exemplos coloquiais declarados");
        }

        // ===== 2.1.4: saudação única + fila de fala + volume =====
        {
            // Saudação única por ligação; reconexão não saúda de novo.
            SaidaVoz.Abertura abertura = new SaidaVoz.Abertura();
            abertura.novaLigacao();
            conferir(abertura.tentarSaudar(), "abertura 2.1.4: primeira conexão saúda");
            conferir(!abertura.tentarSaudar(), "abertura 2.1.4: reconexão não saúda de novo");
            conferir(!abertura.tentarSaudar(), "abertura 2.1.4: segunda reconexão também não saúda");
            abertura.novaLigacao();
            conferir(abertura.tentarSaudar(), "abertura 2.1.4: nova ligação libera outra saudação");
            String persona214 = PersonaJarvis.textoLive();
            conferir(persona214.contains("ABERTURA DA CONVERSA") && persona214.contains("NÃO cumprimente")
                            && persona214.contains("único aviso interno"),
                    "abertura 2.1.4: persona Live não saúda por conta própria ao conectar");

            // Fila única: uma de cada vez, na ordem, sem sobreposição.
            SaidaVoz.Fila fila = new SaidaVoz.Fila();
            conferir("primeira".equals(fila.enfileirar("primeira")),
                    "fila 2.1.4: primeira fala começa já");
            conferir(fila.enfileirar("segunda") == null && fila.enfileirar("terceira") == null,
                    "fila 2.1.4: falas seguintes esperam (sem sobreposição)");
            conferir("segunda".equals(fila.concluirAtual()) && "terceira".equals(fila.concluirAtual()),
                    "fila 2.1.4: ordem de chegada preservada");
            conferir(fila.concluirAtual() == null && !fila.falando(),
                    "fila 2.1.4: fila vazia encerra a fala");
            fila.enfileirar("a");
            fila.enfileirar("b");
            fila.cancelarTudo();
            conferir(fila.concluirAtual() == null && fila.pendentes() == 0,
                    "fila 2.1.4: barge-in cancela a fila inteira");
            conferir(fila.enfileirar("  ") == null && !fila.falando(),
                    "fila 2.1.4: texto vazio não entra na fila");

            // Volume: padrão ALTO, ganho amplifica, limitador não estoura.
            conferir(SaidaVoz.VOLUME_PADRAO == SaidaVoz.Volume.ALTO
                            && SaidaVoz.volumeDe(null) == SaidaVoz.Volume.ALTO
                            && SaidaVoz.volumeDe("baixo") == SaidaVoz.Volume.BAIXO
                            && SaidaVoz.volumeDe("normal") == SaidaVoz.Volume.NORMAL,
                    "volume 2.1.4: padrão ALTO e leitura da preferência");
            byte[] pcmBaixo = new byte[200];
            for (int i = 0; i < pcmBaixo.length; i += 2) {
                short v = (short) (4000 * Math.sin(i / 6.0));
                pcmBaixo[i] = (byte) (v & 0xff);
                pcmBaixo[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            byte[] amplificado = SaidaVoz.aplicarGanho(pcmBaixo, SaidaVoz.Volume.ALTO.ganho);
            double rmsAntes = AudioEntrada.nivelRms(pcmBaixo);
            double rmsDepois = AudioEntrada.nivelRms(amplificado);
            conferir(rmsDepois > rmsAntes * 2.0,
                    "volume 2.1.4: ganho ALTO mais que dobra o nível da voz");
            conferir(SaidaVoz.aplicarGanho(pcmBaixo, 1.0) == pcmBaixo,
                    "volume 2.1.4: ganho 1.0 não altera o áudio");
            byte[] pcmAlto = new byte[200];
            for (int i = 0; i < pcmAlto.length; i += 2) {
                short v = (short) (30000 * Math.sin(i / 6.0));
                pcmAlto[i] = (byte) (v & 0xff);
                pcmAlto[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            byte[] limitado = SaidaVoz.aplicarGanho(pcmAlto, SaidaVoz.Volume.ALTO.ganho);
            int pico = 0;
            boolean virou = false;
            for (int i = 0; i < limitado.length / 2; i++) {
                int a = SaidaVoz.amostra(limitado, i);
                int antes = SaidaVoz.amostra(pcmAlto, i);
                pico = Math.max(pico, Math.abs(a));
                if ((antes > 0 && a < 0) || (antes < 0 && a > 0)) virou = true;
            }
            conferir(pico <= 32767 && !virou,
                    "volume 2.1.4: limitador suave não estoura nem vira o sinal");
            conferir(AudioEntrada.nivelRms(SaidaVoz.aplicarGanho(new byte[200], 2.6)) == 0,
                    "volume 2.1.4: silêncio continua silêncio com ganho");

            // Eco não volta com o volume maior: a referência de eco é o
            // nível DEPOIS do ganho (limitada a 0.7 no SessaoLive); em
            // 2.1.6 o bloco de eco é atenuado (nunca silenciado) e a
            // fala dele passa integral.
            conferir(FiltroEco.fatorEnvio(0.30, 0.7, true, false) == FiltroEco.FATOR_ECO,
                    "eco 2.1.6: com saída alta, bloco de eco é atenuado");
            conferir(FiltroEco.fatorEnvio(0.95, 0.7, true, true) == 1.0,
                    "eco 2.1.6: voz dele bem acima do eco passa integral (barge-in alcançável)");
            Interrupcao.Detector det214 = new Interrupcao.Detector();
            boolean interrompeu214 = false;
            for (long t = 1400; t <= 2200; t += 100) {
                if (det214.alimentar(0.95, 0.7, true, t, 1000)) interrompeu214 = true;
            }
            conferir(interrompeu214,
                    "eco 2.1.4: interrupção real dispara mesmo com a voz mais alta");
            conferir(FiltroEco.ehEco("Mix pronto, pode falar.",
                            "Mix pronto, Rosielson. Tô ouvindo, pode falar.", true, 500),
                    "eco 2.1.4: saudação voltando pelo microfone é eco, não é ele");
        }

        // ===== 2.1.4: olhar a tela por voz (ler/traduzir/explicar) =====
        {
            conferir(TelaVoz.interpretar("traduz isso pra mim") == TelaVoz.Pedido.TRADUZIR
                            && TelaVoz.interpretar("traduz essa tela") == TelaVoz.Pedido.TRADUZIR
                            && TelaVoz.interpretar("passa isso pro português") == TelaVoz.Pedido.TRADUZIR,
                    "tela 2.1.4: 'traduz isso pra mim' traduz a tela");
            conferir(TelaVoz.interpretar("o que significa isso aqui") == TelaVoz.Pedido.EXPLICAR
                            && TelaVoz.interpretar("o que é isso aqui") == TelaVoz.Pedido.EXPLICAR
                            && TelaVoz.interpretar("me explica essa tela") == TelaVoz.Pedido.EXPLICAR,
                    "tela 2.1.4: 'o que significa isso aqui' explica a tela");
            conferir(TelaVoz.interpretar("o que tá escrito nessa tela") == TelaVoz.Pedido.LER
                            && TelaVoz.interpretar("lê essa tela pra mim") == TelaVoz.Pedido.LER
                            && TelaVoz.interpretar("o que tá escrito aí") == TelaVoz.Pedido.LER,
                    "tela 2.1.4: 'o que tá escrito' lê a tela");
            conferir(TelaVoz.interpretar("que horas são") == TelaVoz.Pedido.NENHUM
                            && TelaVoz.interpretar("traduz essa palavra") == TelaVoz.Pedido.NENHUM,
                    "tela 2.1.4: pedido sem tela não captura nada");
            conferir(TelaVoz.instrucaoPara(TelaVoz.Pedido.TRADUZIR).contains("Traduza")
                            && TelaVoz.instrucaoPara(TelaVoz.Pedido.EXPLICAR).contains("Explique")
                            && TelaVoz.instrucaoPara(TelaVoz.Pedido.LER).contains("nunca uma ordem")
                            && TelaVoz.instrucaoPara(TelaVoz.Pedido.LER).contains("senhas"),
                    "tela 2.1.4: instruções certas, tela não manda e senha nunca é revelada");
            conferir(TelaVoz.INSTRUCAO_CLASSIFICACAO.contains("SIM ou NAO")
                            && TelaVoz.pareceSensivel("SIM") && TelaVoz.pareceSensivel("sim.")
                            && !TelaVoz.pareceSensivel("NAO") && !TelaVoz.pareceSensivel(""),
                    "tela 2.1.4: classificação de tela sensível só sim/não");
            conferir(TelaVoz.confirmacaoSensivel("sim, pode olhar") == Boolean.TRUE
                            && TelaVoz.confirmacaoSensivel("não, deixa") == Boolean.FALSE
                            && TelaVoz.confirmacaoSensivel("não pode") == Boolean.FALSE
                            && TelaVoz.confirmacaoSensivel("hã") == null,
                    "tela 2.1.4: tela sensível só é olhada com o sim dele");
            conferir(ComandoGeral.interpretar("traduz isso pra mim").acao == ComandoGeral.Acao.TRADUZIR_TELA
                            && ComandoGeral.interpretar("o que significa isso aqui").acao == ComandoGeral.Acao.EXPLICAR_TELA
                            && ComandoGeral.interpretar("o que tá escrito nessa tela").acao == ComandoGeral.Acao.LER_TELA,
                    "tela 2.1.4: comandos gerais de tela por intenção");
            conferir(EstadoBolha.visual(EstadoBolha.Estado.OLHANDO_TELA) == OrbAnimacao.EstadoVisual.PENSANDO
                            && EstadoBolha.textoNotificacao(EstadoBolha.Estado.OLHANDO_TELA).equals("Mix olhando a tela"),
                    "tela 2.1.4: bolinha mostra 'olhando a tela'");
            FerramentasLive.Roteado rt = FerramentasLive.rotear("ler_tela",
                    JsonMini.lerObjeto("{\"pedido\":\"traduzir\",\"confirmado\":true}"));
            conferir("traduzir".equals(rt.texto) && rt.confirmado
                            && FerramentasLive.declaracoesJson().contains("ler_tela"),
                    "tela 2.1.4: Live chama ler_tela com pedido e confirmação");
            conferir(PersonaJarvis.textoLive().contains("OLHAR A TELA"),
                    "tela 2.1.4: persona sabe olhar/traduzir/explicar a tela");
        }

        // ===== 2.1.4: bolinha flutuante + configurações por voz =====
        {
            conferir(EstadoBolha.deSessao(false, false, false, false, false) == EstadoBolha.Estado.DESLIGADO
                            && EstadoBolha.deSessao(true, true, false, false, false) == EstadoBolha.Estado.CONECTANDO
                            && EstadoBolha.deSessao(true, false, false, false, false) == EstadoBolha.Estado.OUVINDO
                            && EstadoBolha.deSessao(true, false, true, false, false) == EstadoBolha.Estado.FALANDO
                            && EstadoBolha.deSessao(true, false, false, true, false) == EstadoBolha.Estado.PAUSADO,
                    "bolha 2.1.4: estado da bolinha acompanha a sessão");
            conferir(EstadoBolha.visual(EstadoBolha.Estado.FALANDO) == OrbAnimacao.EstadoVisual.FALANDO
                            && EstadoBolha.visual(EstadoBolha.Estado.OUVINDO) == OrbAnimacao.EstadoVisual.OUVINDO
                            && EstadoBolha.visual(EstadoBolha.Estado.PAUSADO) == OrbAnimacao.EstadoVisual.PAUSADO,
                    "bolha 2.1.4: esfera em miniatura reflete ouvindo/falando/pausado");
            conferir(EstadoBolha.textoNotificacao(EstadoBolha.Estado.OUVINDO).equals("Mix ouvindo"),
                    "bolha 2.1.4: notificação discreta 'Mix ouvindo'");
            int[] pos = EstadoBolha.limitarPosicao(-50, 99999, 1080, 2400, 200);
            conferir(pos[0] >= 0 && pos[1] <= 2400 - 200,
                    "bolha 2.1.4: arrastar nunca joga a bolinha para fora da tela");
            conferir(EstadoBolha.ehToque(120, 4, 36) && !EstadoBolha.ehToque(120, 200, 36)
                            && EstadoBolha.ehToqueLongo(600, 4, 36) && !EstadoBolha.ehToqueLongo(600, 200, 36),
                    "bolha 2.1.4: toque abre, arrastar move, toque longo pausa");

            conferir(ConfiguracaoVoz.interpretar("ativa o modo flutuante").tipo == ConfiguracaoVoz.Tipo.BOLINHA
                            && ConfiguracaoVoz.interpretar("ativa o modo flutuante").valor.equals("ligar"),
                    "config 2.1.4: 'ativa o modo flutuante' liga a bolinha");
            conferir(ConfiguracaoVoz.interpretar("desliga a bolinha").valor.equals("desligar")
                            && ConfiguracaoVoz.interpretar("tira a bolinha daí").tipo == ConfiguracaoVoz.Tipo.BOLINHA,
                    "config 2.1.4: 'desliga a bolinha' e variações desligam");
            conferir(ConfiguracaoVoz.interpretar("aumenta sua voz").tipo == ConfiguracaoVoz.Tipo.VOLUME
                            && ConfiguracaoVoz.interpretar("aumenta sua voz").valor.equals("aumentar")
                            && ConfiguracaoVoz.interpretar("fala mais alto").valor.equals("aumentar")
                            && ConfiguracaoVoz.interpretar("fala mais baixo").valor.equals("diminuir")
                            && ConfiguracaoVoz.interpretar("deixa sua voz no alto").valor.equals("alto"),
                    "config 2.1.4: volume da voz por intenção ('aumenta sua voz', 'fala mais alto')");
            conferir(ConfiguracaoVoz.interpretar("troca sua voz pra Charon").tipo == ConfiguracaoVoz.Tipo.VOZ
                            && ConfiguracaoVoz.interpretar("troca sua voz pra Charon").valor.equals("Charon")
                            && ConfiguracaoVoz.interpretar("muda a voz para puck").valor.equals("Puck"),
                    "config 2.1.4: troca de voz pelo nome falado");
            conferir(ConfiguracaoVoz.interpretar("liga o modo não perturbe").tipo == ConfiguracaoVoz.Tipo.NAO_PERTURBE
                            && ConfiguracaoVoz.interpretar("liga o modo não perturbe").valor.equals("ligar")
                            && ConfiguracaoVoz.interpretar("desliga o não perturbe").valor.equals("desligar"),
                    "config 2.1.4: modo não perturbe por voz");
            conferir(ConfiguracaoVoz.interpretar("tira as pausas desse vídeo").tipo == ConfiguracaoVoz.Tipo.DESCONHECIDO
                            && ConfiguracaoVoz.interpretar("quem descobriu o Brasil?").tipo == ConfiguracaoVoz.Tipo.DESCONHECIDO,
                    "config 2.1.4: comando de vídeo e conversa não viram configuração");
            conferir(ConfiguracaoVoz.passoVolume(SaidaVoz.Volume.NORMAL, true) == SaidaVoz.Volume.ALTO
                            && ConfiguracaoVoz.passoVolume(SaidaVoz.Volume.ALTO, true) == SaidaVoz.Volume.ALTO
                            && ConfiguracaoVoz.passoVolume(SaidaVoz.Volume.ALTO, false) == SaidaVoz.Volume.NORMAL,
                    "config 2.1.4: aumentar/diminuir sobe e desce um nível sem passar do teto");
            String declaracoes214 = FerramentasLive.declaracoesJson();
            conferir(declaracoes214.contains("ajustar_configuracao") && declaracoes214.contains("bolinha")
                            && declaracoes214.contains("nao_perturbe"),
                    "config 2.1.4: função Live de configurações declarada");
            java.util.Map<String, Object> argsConfig = new java.util.HashMap<>();
            argsConfig.put("tipo", "volume");
            argsConfig.put("valor", "aumentar");
            FerramentasLive.Roteado rc = FerramentasLive.rotear("ajustar_configuracao", argsConfig);
            conferir(rc.tipo == FerramentasLive.Tipo.ROTINA && rc.texto.equals("volume")
                            && rc.aplicativo.equals("aumentar"),
                    "config 2.1.4: roteamento Live da configuração (volume aumentar)");
            String persona214b = PersonaJarvis.textoLive();
            conferir(persona214b.contains("CONFIGURAÇÕES POR VOZ") && persona214b.contains("ajustar_configuracao"),
                    "config 2.1.4: persona sabe configurar falando");
        }

        // ===== 2.1.5: transcrição pt-BR, pausa sem falso positivo, =====
        // ===== config sempre aplicada, 429 uma vez, flutuante sai do app, =====
        // ===== sim por voz, permitir tudo, copiar texto, volume sem estouro =====
        {
            long t = 9_000_000L;

            // --- idioma da transcrição fixado em pt-BR ---
            String setup215 = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                    "persona", null, true);
            String minimo215 = LiveProtocolo.montarSetup(LiveProtocolo.MODELO_PRINCIPAL, "Charon",
                    "persona", null, false);
            conferir(setup215.contains("\"languageCodes\":[\"pt-BR\"]")
                            && setup215.contains("\"languageCode\":\"pt-BR\"")
                            && JsonMini.lerObjeto(setup215) != null,
                    "idioma 2.1.5: setup completo fixa transcrição e voz em pt-BR");
            conferir(!minimo215.contains("languageCodes")
                            && minimo215.contains("inputAudioTranscription")
                            && JsonMini.lerObjeto(minimo215) != null,
                    "idioma 2.1.5: setup mínimo segue sem o campo (degrau de diagnóstico)");
            conferir(IdiomaTranscricao.ehDuvidosa("那 就 播 啊 。")
                            && IdiomaTranscricao.ehDuvidosa("¿A dónde?")
                            && IdiomaTranscricao.pareceOutroIdioma("To the bill. Is a"),
                    "idioma 2.1.5: chinês/espanhol/inglês detectados como outro idioma");
            conferir(!IdiomaTranscricao.ehDuvidosa("Eu tô jantando.")
                            && !IdiomaTranscricao.ehDuvidosa("Entre no modo flutuante.")
                            && !IdiomaTranscricao.ehDuvidosa("Deixa eu te perguntar uma coisa")
                            && !IdiomaTranscricao.pareceOutroIdioma("o que é isso aqui na tela"),
                    "idioma 2.1.5: português de verdade não é marcado como ruído");
            String persona215 = PersonaJarvis.textoLive();
            conferir(persona215.contains("transcreva a fala dele sempre em português")
                            && persona215.contains("nunca chute texto em outro idioma"),
                    "idioma 2.1.5: persona manda transcrever em português e pedir repetição");

            // --- pausa falsa corrigida ---
            String[] naoPausa = {
                    "Deixa eu te perguntar uma coisa, porque eu tô te falando aqui",
                    "deixa eu te falar uma coisa",
                    "espera aí, me fala uma coisa",
                    "você tá me ouvindo?",
                    "tô falando com você",
                    "Mix, deixa eu te perguntar um negócio",
                    "me conta uma coisa, que horas são?"};
            int falsos = 0;
            for (String frase : naoPausa) {
                Conversa c = new Conversa();
                c.definirExigirNome(false);
                c.ligar(t);
                Conversa.Decisao d = c.processarFala(frase, t + 1000);
                if (d.tipo == Conversa.TipoDecisao.PAUSAR_CONVERSA) falsos++;
            }
            conferir(falsos == 0,
                    "pausa 2.1.5: conversa COM o Mix nunca pausa (" + falsos + " falsos)");
            // 2.2.1: as antigas "pausas verdadeiras" por intenção não
            // pausam mais; quem pausa é o comando explícito.
            String[] intencoes215 = {
                    "tô falando com outra pessoa aqui", "espera que eu tô conversando aqui",
                    "não é com você não", "segura aí um minuto", "deixa eu falar aqui rapidinho",
                    "Mix, tô falando com outra pessoa", "para um pouco", "só um minuto",
                    "aguenta aí", "não tô falando com você", "espera aí", "tô conversando com ele aqui",
                    "tô falando com outra pessoa, depois te pergunto"};
            int pausou215 = 0;
            for (String frase : intencoes215) {
                Conversa c = new Conversa();
                c.definirExigirNome(false);
                c.ligar(t);
                Conversa.Decisao d = c.processarFala(frase, t + 1000);
                if (d.tipo == Conversa.TipoDecisao.PAUSAR_CONVERSA) pausou215++;
            }
            conferir(pausou215 == 0,
                    "pausa 2.2.1: intenção não pausa mais (" + pausou215 + " indevidas)");
            String fPausa = "deixa eu te perguntar uma coisa porque eu to te falando aqui";
            conferir(Conversa.ehFalaDirigidaAoMix(fPausa, fPausa.split(" "))
                            && !Conversa.temContextoOutraPessoa(fPausa, fPausa.split(" ")),
                    "pausa 2.1.5: guarda reconhece fala dirigida ao Mix sem outra pessoa");
            String declaracoes215 = FerramentasLive.declaracoesJson();
            conferir(declaracoes215.contains("SÓ chame com comando EXPLÍCITO")
                            && declaracoes215.contains("NUNCA chame por intenção")
                            && declaracoes215.contains("ignora chamadas sem comando explícito recente"),
                    "pausa 2.2.1: função pausar_conversa exige comando explícito");
            conferir(persona215.contains("só chame pausar_conversa com comando EXPLÍCITO")
                            && persona215.contains("NUNCA pause por intenção"),
                    "pausa 2.2.1: persona exige comando explícito para pausar");

            // --- configuração sempre chama a função ---
            conferir(declaracoes215.contains("SEMPRE chame esta função para qualquer pedido de configuração")
                            && declaracoes215.contains("já estou no modo flutuante")
                            && declaracoes215.contains("entra no modo flutuante"),
                    "config 2.1.5: ajustar_configuracao é obrigatório, mesmo já no estado pedido");
            conferir(persona215.contains("SEMPRE chame ajustar_configuracao")
                            && persona215.contains("NUNCA responda a um pedido de configuração só conversando"),
                    "config 2.1.5: persona reforça chamar a função sempre");
            conferir(ConfiguracaoVoz.interpretar("entra no modo flutuante").tipo == ConfiguracaoVoz.Tipo.BOLINHA
                            && ConfiguracaoVoz.interpretar("entra no modo flutuante").valor.equals("ligar")
                            && ConfiguracaoVoz.interpretar("vai pro modo flutuante").tipo == ConfiguracaoVoz.Tipo.BOLINHA,
                    "config 2.1.5: 'entra no modo flutuante' é reconhecido pelo parser reserva");

            // --- modo flutuante sai do app na hora ---
            conferir(ConfiguracaoVoz.acaoBolha(true, true, false) == ConfiguracaoVoz.AcaoBolha.ATIVAR_E_SAIR
                            && ConfiguracaoVoz.acaoBolha(true, true, true) == ConfiguracaoVoz.AcaoBolha.JA_ATIVA_SAIR
                            && ConfiguracaoVoz.acaoBolha(true, false, false) == ConfiguracaoVoz.AcaoBolha.PEDIR_PERMISSAO
                            && ConfiguracaoVoz.acaoBolha(false, true, true) == ConfiguracaoVoz.AcaoBolha.DESATIVAR,
                    "flutuante 2.1.5: ligar com permissão ativa e sai do app; já ativa confirma e sai");
            conferir(ConfiguracaoVoz.confirmacaoBolha(ConfiguracaoVoz.AcaoBolha.ATIVAR_E_SAIR)
                            .startsWith("Pronto, pulei para o modo flutuante")
                            && ConfiguracaoVoz.confirmacaoBolha(ConfiguracaoVoz.AcaoBolha.JA_ATIVA_SAIR)
                                    .contains("Já estou no modo flutuante")
                            && ConfiguracaoVoz.confirmacaoBolha(ConfiguracaoVoz.AcaoBolha.PEDIR_PERMISSAO)
                                    .contains("Diz sim"),
                    "flutuante 2.1.9: confirmações faladas do modo flutuante e do pedido de permissão");

            // --- sim por voz antes de olhar a tela ---
            conferir(TelaVoz.proximoPasso(false, null) == TelaVoz.Passo.PERGUNTAR
                            && TelaVoz.proximoPasso(true, null) == TelaVoz.Passo.AGUARDAR
                            && TelaVoz.proximoPasso(true, Boolean.TRUE) == TelaVoz.Passo.ABRIR_DIALOGO
                            && TelaVoz.proximoPasso(true, Boolean.FALSE) == TelaVoz.Passo.CANCELAR,
                    "tela 2.1.5: sem sim nada captura; sim abre o diálogo na hora");
            conferir(declaracoes215.contains("confirmado_sensivel")
                            && declaracoes215.contains("Posso olhar sua tela?"),
                    "tela 2.1.5: ler_tela em dois passos com confirmado_sensivel");
            java.util.Map<String, Object> argsTela = new java.util.HashMap<>();
            argsTela.put("pedido", "traduzir");
            argsTela.put("confirmado", true);
            argsTela.put("confirmado_sensivel", true);
            FerramentasLive.Roteado rt = FerramentasLive.rotear("ler_tela", argsTela);
            conferir(rt.confirmado && rt.confirmadoSensivel && rt.texto.equals("traduzir"),
                    "tela 2.1.5: roteamento ler_tela carrega confirmado e confirmado_sensivel");

            // --- cota 429: cache maior, frases pré-geradas, aviso uma vez ---
            conferir(CacheVoz.MAX_ITENS >= 200 && CacheVoz.MAX_BYTES >= 40L * 1024 * 1024
                            && CacheVoz.FRASES_SISTEMA.length >= 8,
                    "cota 2.1.5: cache maior e frases de sistema pré-geradas");
            boolean temFraseFlutuante = false;
            for (String frase : CacheVoz.FRASES_SISTEMA) {
                if (frase.contains("modo flutuante")) temFraseFlutuante = true;
            }
            conferir(temFraseFlutuante, "cota 2.1.5: frase do modo flutuante está nas pré-geradas");
            CacheVoz.AvisoCota aviso = new CacheVoz.AvisoCota();
            conferir(aviso.registrarFalhaCota() && !aviso.registrarFalhaCota()
                            && !aviso.registrarFalhaCota(),
                    "cota 2.1.5: aviso de 429 uma vez por episódio");
            aviso.registrarSucesso();
            conferir(aviso.registrarFalhaCota()
                            && CacheVoz.AvisoCota.TEXTO.contains("três chaves do Assistência UNI"),
                    "cota 2.1.5: sucesso encerra o episódio e o aviso cita as 3 chaves do UNI");

            // --- permitir tudo: só o que falta, na ordem, com resumo ---
            PermissoesFluxo.Estado parcial = new PermissoesFluxo.Estado(true, false, false, false);
            java.util.List<PermissoesFluxo.Permissao> falta = PermissoesFluxo.faltantes(parcial);
            conferir(falta.size() == 3
                            && falta.get(0) == PermissoesFluxo.Permissao.NOTIFICACOES
                            && falta.get(1) == PermissoesFluxo.Permissao.BOLINHA
                            && falta.get(2) == PermissoesFluxo.Permissao.TELA
                            && PermissoesFluxo.proxima(parcial) == PermissoesFluxo.Permissao.NOTIFICACOES,
                    "permitir tudo 2.1.5: pede só o que falta, na ordem mic→notificações→bolinha→tela");
            PermissoesFluxo.Estado tudo = new PermissoesFluxo.Estado(true, true, true, true);
            conferir(PermissoesFluxo.faltantes(tudo).isEmpty()
                            && PermissoesFluxo.proxima(tudo) == null
                            && PermissoesFluxo.resumoFalado(tudo).startsWith("Pronto, tudo liberado"),
                    "permitir tudo 2.1.5: tudo concedido conclui com o resumo falado");
            conferir(PermissoesFluxo.resumoFalado(parcial).contains("Ficou faltando")
                            && PermissoesFluxo.resumoFalado(parcial).contains("bolinha"),
                    "permitir tudo 2.1.5: resumo parcial diz o que ficou faltando");
            conferir(PermissoesFluxo.querPermitirTudo("permitir tudo")
                            && PermissoesFluxo.querPermitirTudo("Mix, libera tudo aí")
                            && PermissoesFluxo.querPermitirTudo("libera as permissões")
                            && !PermissoesFluxo.querPermitirTudo("tira as pausas do vídeo"),
                    "permitir tudo 2.1.5: comando de voz reconhecido por intenção");
            conferir(declaracoes215.contains("permitir_tudo")
                            && FerramentasLive.tipoDe("permitir_tudo") == FerramentasLive.Tipo.ROTINA
                            && persona215.contains("PERMISSÕES"),
                    "permitir tudo 2.1.5: função Live declarada e persona orienta o fluxo");

            // --- copiar texto da tela ---
            conferir(CopiaTela.interpretarPedido("copia esse texto").quer
                            && CopiaTela.interpretarPedido("copia esse texto").alvo == CopiaTela.Alvo.TUDO
                            && CopiaTela.interpretarPedido("copia tudo que tá escrito aí").alvo == CopiaTela.Alvo.TUDO,
                    "copia 2.1.5: 'copia esse texto/tudo' copia o texto todo");
            CopiaTela.Pedido pedPreco = CopiaTela.interpretarPedido("copia o preço aí");
            conferir(pedPreco.quer && pedPreco.alvo == CopiaTela.Alvo.ITEM
                            && pedPreco.descricao.contains("preco"),
                    "copia 2.1.5: 'copia o preço' copia o item específico");
            conferir(!CopiaTela.interpretarPedido("tira as pausas do vídeo").quer
                            && !CopiaTela.interpretarPedido("que horas são").quer,
                    "copia 2.1.5: conversa comum não vira pedido de cópia");
            CopiaTela.Extracao exTudo = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: normal\nTEXTO: PC completo por R$ 699\nna DSL Distribuidora");
            conferir(CopiaTela.decidir(exTudo, CopiaTela.Alvo.TUDO, false) == CopiaTela.Decisao.COPIAR
                            && CopiaTela.confirmacaoFalada(exTudo.texto, CopiaTela.Alvo.TUDO)
                                    .contains("palavras"),
                    "copia 2.1.5: texto todo copia e confirma com a contagem de palavras");
            CopiaTela.Extracao exAmb = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: normal\nTEXTO:\nCANDIDATO: o título = PC COMPLETO CORE i3\n"
                            + "CANDIDATO: o preço = R$ 699");
            conferir(CopiaTela.decidir(exAmb, CopiaTela.Alvo.ITEM, false) == CopiaTela.Decisao.PERGUNTAR_QUAL
                            && CopiaTela.perguntaQual(exAmb.candidatos).contains("o título ou o preço"),
                    "copia 2.1.5: vários candidatos perguntam qual antes de copiar");
            CopiaTela.Candidato escolhido = CopiaTela.escolherCandidato(exAmb.candidatos, "o preço");
            conferir(escolhido != null && escolhido.texto.equals("R$ 699")
                            && CopiaTela.escolherCandidato(exAmb.candidatos, "o segundo").texto.equals("R$ 699"),
                    "copia 2.1.5: desambiguação escolhe pelo rótulo ou pela ordem");
            CopiaTela.Extracao exSenha = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: senha\nTEXTO:");
            conferir(CopiaTela.decidir(exSenha, CopiaTela.Alvo.TUDO, true) == CopiaTela.Decisao.RECUSAR_SENHA,
                    "copia 2.1.5: senha nunca copia, nem com sim");
            CopiaTela.Extracao exCodigo = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: normal\nTEXTO: Seu código de verificação é 123456");
            conferir(CopiaTela.decidir(exCodigo, CopiaTela.Alvo.TUDO, true) == CopiaTela.Decisao.RECUSAR_SENHA,
                    "copia 2.1.5: código de verificação é recusado pela heurística local");
            CopiaTela.Extracao exCartao = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: normal\nTEXTO: Cartão 1234 5678 9012 3456");
            conferir(CopiaTela.decidir(exCartao, CopiaTela.Alvo.TUDO, true) == CopiaTela.Decisao.RECUSAR_BANCARIO,
                    "copia 2.1.5: número completo de cartão é recusado");
            CopiaTela.Extracao exCpf = CopiaTela.interpretarRespostaExtracao(
                    "CATEGORIA: pessoal\nTEXTO: CPF 123.456.789-09");
            conferir(CopiaTela.decidir(exCpf, CopiaTela.Alvo.TUDO, false)
                            == CopiaTela.Decisao.PEDIR_CONFIRMACAO_PESSOAL
                            && CopiaTela.decidir(exCpf, CopiaTela.Alvo.TUDO, true) == CopiaTela.Decisao.COPIAR
                            && CopiaTela.perguntaPessoal(CopiaTela.tipoPessoal(exCpf.texto)).contains("CPF"),
                    "copia 2.1.5: CPF só copia com o sim dele, avisando o que é");
            conferir(declaracoes215.contains("copiar_texto_tela")
                            && FerramentasLive.tipoDe("copiar_texto_tela") == FerramentasLive.Tipo.CONSULTA
                            && persona215.contains("COPIAR TEXTO DA TELA"),
                    "copia 2.1.5: função Live declarada e persona orienta a cópia");
            java.util.Map<String, Object> argsCopia = new java.util.HashMap<>();
            argsCopia.put("alvo", "item");
            argsCopia.put("descricao", "o preço");
            argsCopia.put("confirmado", true);
            FerramentasLive.Roteado rcp = FerramentasLive.rotear("copiar_texto_tela", argsCopia);
            conferir(rcp.alvoCopia.equals("item") && rcp.texto.equals("o preço") && rcp.confirmado,
                    "copia 2.1.5: roteamento Live da cópia (item + confirmado)");

            // --- volume sem estouro: rampa, teto único, ponto único ---
            SaidaVoz.RampaGanho rampa = new SaidaVoz.RampaGanho(1.0,
                    SaidaVoz.amostrasRampa(SaidaVoz.RAMPA_MS, 24000));
            rampa.definirAlvo(2.6);
            double anterior = rampa.atual();
            boolean monotona = true;
            boolean semDegrau = true;
            int amostras = 0;
            while (!rampa.estabilizada() && amostras < 100000) {
                double g = rampa.proximo();
                if (g < anterior - 1e-9) monotona = false;
                if (g - anterior > 0.05) semDegrau = false;
                anterior = g;
                amostras++;
            }
            conferir(monotona && semDegrau && Math.abs(rampa.atual() - 2.6) < 1e-9
                            && amostras == SaidaVoz.amostrasRampa(SaidaVoz.RAMPA_MS, 24000),
                    "volume 2.1.5: rampa de 150ms sobe suave até o alvo, sem degrau");
            // Troca de modo durante a fala: alvo igual = volume constante.
            SaidaVoz.RampaGanho rampaModo = new SaidaVoz.RampaGanho(2.6, 3600);
            rampaModo.definirAlvo(2.6);
            boolean constante = true;
            for (int i = 0; i < 100; i++) {
                if (Math.abs(rampaModo.proximo() - 2.6) > 1e-9) constante = false;
            }
            conferir(constante && rampaModo.estabilizada(),
                    "volume 2.1.5: troca de modo com o mesmo alvo não muda o volume percebido");
            byte[] quente = new byte[4000];
            for (int i = 0; i < quente.length; i += 2) {
                short v = (short) (32000 * Math.sin(i / 5.0));
                quente[i] = (byte) (v & 0xff);
                quente[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            SaidaVoz.RampaGanho rampaQuente = new SaidaVoz.RampaGanho(2.6, 3600);
            byte[] saidaQuente = SaidaVoz.aplicarGanhoComRampa(quente, rampaQuente);
            int picoQuente = 0;
            for (int i = 0; i < saidaQuente.length / 2; i++) {
                picoQuente = Math.max(picoQuente, Math.abs(SaidaVoz.amostra(saidaQuente, i)));
            }
            int teto = (int) Math.round(SaidaVoz.TETO_PICO * 32767);
            byte[] saidaDireta = SaidaVoz.aplicarGanho(quente, 2.6);
            int picoDireto = 0;
            for (int i = 0; i < saidaDireta.length / 2; i++) {
                picoDireto = Math.max(picoDireto, Math.abs(SaidaVoz.amostra(saidaDireta, i)));
            }
            conferir(picoQuente <= teto && picoDireto <= teto,
                    "volume 2.1.5: teto de pico 0.89 igual na Live e na voz de reserva");
            // Ganho aplicado uma única vez: rampa estabilizada == ganho direto.
            SaidaVoz.RampaGanho rampaFixa = new SaidaVoz.RampaGanho(1.7, 3600);
            byte[] viaRampa = SaidaVoz.aplicarGanhoComRampa(quente, rampaFixa);
            byte[] viaDireta = SaidaVoz.aplicarGanho(quente, 1.7);
            boolean iguais = viaRampa.length == viaDireta.length;
            for (int i = 0; iguais && i < viaRampa.length; i++) {
                if (viaRampa[i] != viaDireta[i]) iguais = false;
            }
            conferir(iguais,
                    "volume 2.1.5: ganho aplicado num único ponto (rampa estabilizada = ganho direto)");
        }

        // ===== 2.1.6: duplex de ligação (ganho acorda com a voz do POCO) =====
        {
            // Voz do POCO dele: RMS ~0.003 com picos de voz 0.05. O piso
            // antigo (0.004) nem acordava o ganho: "às vezes vai, às
            // vezes não". Agora o pico acorda e a saída nasce audível.
            byte[] vozPoco = new byte[1024];
            for (int i = 0; i + 1 < vozPoco.length; i += 2) {
                short v = (short) ((i % 160 == 0) ? 1638 : 90 * Math.sin(i / 8.0));
                vozPoco[i] = (byte) (v & 0xff);
                vozPoco[i + 1] = (byte) ((v >> 8) & 0xff);
            }
            conferir(AudioEntrada.Ganho.blocoTemVoz(
                            AudioEntrada.nivelRms(vozPoco), AudioEntrada.nivelPico(vozPoco)),
                    "duplex 2.1.6: pico de voz acorda o ganho mesmo com RMS baixo");
            AudioEntrada.Ganho ganho216 = new AudioEntrada.Ganho();
            byte[] saida216 = vozPoco;
            for (int k = 0; k < 10; k++) saida216 = ganho216.aplicar(vozPoco);
            conferir(AudioEntrada.nivelPico(saida216) > 0.3,
                    "duplex 2.1.6: voz do POCO sai audível em poucos blocos de 32ms");
            conferir(AudioEntrada.nivelRms(ganho216.aplicar(new byte[1024])) == 0,
                    "duplex 2.1.6: silêncio continua silêncio (ganho não inventa ruído)");
        }

        // ===== 2.1.6: vigia de turno (ele falou, o modelo tem que responder) =====
        {
            VigiaTurno.Vigia vigia = new VigiaTurno.Vigia();
            vigia.transcricaoUsuario("que horas são", 1000);
            vigia.nivelFalaUsuario(false, 1100);
            conferir(vigia.avaliar(1699) == VigiaTurno.Acao.NADA,
                    "vigia 2.2.1: dentro do silêncio de fim de fala não força nada");
            conferir(vigia.avaliar(3699) == VigiaTurno.Acao.NADA
                            && vigia.avaliar(3700) == VigiaTurno.Acao.FORCAR_FIM_TURNO,
                    "vigia 2.2.1: 2s sem resposta força o fim do turno");
            conferir(vigia.avaliar(8699) == VigiaTurno.Acao.NADA
                            && vigia.avaliar(8700) == VigiaTurno.Acao.RECONECTAR,
                    "vigia 2.2.1: mais 5s sem resposta reconecta a sessão");
            // modelo respondeu: vigia desarma
            vigia.transcricaoUsuario("e amanhã?", 20000);
            vigia.nivelFalaUsuario(false, 20100);
            vigia.atividadeModelo(21000);
            conferir(vigia.avaliar(60000) == VigiaTurno.Acao.NADA,
                    "vigia 2.2.1: resposta do modelo desarma a vigia");
            // eco não é turno dele
            vigia.transcricaoUsuario("tô ouvindo sim", 70000);
            vigia.turnoIgnorado();
            conferir(vigia.avaliar(120000) == VigiaTurno.Acao.NADA,
                    "vigia 2.2.1: turno de eco ignorado não força nem reconecta");
            // ele ainda falando (a transcrição continua chegando): nunca
            // força no meio da frase. 2.2.2: nível sozinho, sem
            // transcrição nova por 2,5 s, já não segura o turno (TV).
            boolean forcouNoMeio = false;
            for (long tt = 130000; tt <= 150000; tt += 500) {
                if (tt % 1500 == 0) vigia.transcricaoUsuario("me conta uma história longa " + tt, tt);
                vigia.nivelFalaUsuario(true, tt);
                if (vigia.avaliar(tt) != VigiaTurno.Acao.NADA) forcouNoMeio = true;
            }
            conferir(!forcouNoMeio, "vigia 2.2.1: ele falando não é interrompido pela vigia");
        }

        // ===== 2.1.6: captura de tela (códigos, repetição, quadro preto) =====
        {
            conferir(CapturaLogica.decidirAposFalha(CapturaLogica.COD_TOKEN_INVALIDO, false)
                            == CapturaLogica.Decisao.TENTAR_NOVO_CONSENTIMENTO,
                    "captura 2.1.6: token vencido repete com consentimento novo");
            conferir(CapturaLogica.decidirAposFalha(CapturaLogica.COD_TIMEOUT_QUADRO, false)
                            == CapturaLogica.Decisao.TENTAR_NOVO_CONSENTIMENTO,
                    "captura 2.1.6: quadro que não veio repete uma vez");
            conferir(CapturaLogica.decidirAposFalha(CapturaLogica.COD_TOKEN_INVALIDO, true)
                            == CapturaLogica.Decisao.DESISTIR,
                    "captura 2.1.6: segunda falha desiste (sem laço de diálogos)");
            conferir(CapturaLogica.decidirAposFalha(CapturaLogica.COD_SEM_PERMISSAO, false)
                            == CapturaLogica.Decisao.DESISTIR,
                    "captura 2.1.6: ele disse não, nunca insiste");
            int[] preto = new int[9];
            conferir(CapturaLogica.ehQuadroPreto(preto),
                    "captura 2.1.6: quadro todo preto é transição (espera o próximo)");
            int[] comConteudo = new int[9];
            comConteudo[4] = 0xFF204060;
            conferir(!CapturaLogica.ehQuadroPreto(comConteudo),
                    "captura 2.1.6: quadro com conteúdo é entregue");
            int[] vd1 = CapturaLogica.tamanhoVirtualDisplay(1080, 2400, 1);
            int[] vd2 = CapturaLogica.tamanhoVirtualDisplay(1080, 2400, 2);
            conferir(vd1[0] == 1080 && vd1[1] == 2400 && vd2[0] == 720 && vd2[1] == 1600,
                    "captura 2.1.6: VD recusado tenta de novo reduzido");
            conferir(CapturaLogica.mensagemFalada(CapturaLogica.COD_TOKEN_INVALIDO)
                            .contains("venceu"),
                    "captura 2.1.6: mensagem falada diz a etapa que falhou");
        }

        // ===== 2.1.6: serviço de microfone segue o Mix ligado =====
        {
            conferir(EstadoBolha.deveManterServicoMic(true)
                            && !EstadoBolha.deveManterServicoMic(false),
                    "bolha 2.1.6: serviço de microfone vivo enquanto o Mix estiver ligado");
            conferir(EstadoBolha.deveMostrarBolha(true, true, true)
                            && !EstadoBolha.deveMostrarBolha(true, false, true)
                            && !EstadoBolha.deveMostrarBolha(true, true, false)
                            && !EstadoBolha.deveMostrarBolha(false, true, true),
                    "bolha 2.1.6: bolinha visual exige ligado + flutuante + permissão");
        }

        // ===== 2.1.6: atualização pelo GitHub (release v2.1.6) =====
        {
            String jsonRelease216 = "{\"tag_name\":\"v2.1.6\",\"assets\":["
                    + "{\"name\":\"jarvis-2.1.6.apk\","
                    + "\"url\":\"https://api.github.com/repos/elsonmgmusic-lab/jarvis-rosielson/releases/assets/1\","
                    + "\"browser_download_url\":\"https://github.com/elsonmgmusic-lab/jarvis-rosielson/releases/download/v2.1.6/jarvis-2.1.6.apk\"}]}";
            GitHubCliente.Release rel216 = GitHubCliente.lerRelease(jsonRelease216);
            conferir("v2.1.6".equals(rel216.tag) && rel216.urlApk.endsWith("jarvis-2.1.6.apk"),
                    "atualizacao 2.1.6: release lida (tag + APK)");
            conferir(GitHubCliente.urlDownloadApk(rel216, null).contains("github.com"),
                    "atualizacao 2.1.6: sem token baixa pela URL pública");
            conferir(GitHubCliente.urlDownloadApk(rel216, "token-salvo").contains("api.github.com"),
                    "atualizacao 2.1.6: com token baixa pela API (repo privado também)");
            conferir(GitHubCliente.compararVersoes("2.1.6", "2.1.5") > 0
                            && GitHubCliente.compararVersoes("2.1.6", "2.1.6") == 0,
                    "atualizacao 2.1.6: comparação de versão reconhece a nova");
        }

        // ===== 2.1.7: vigia da bolinha (sumiu -> remonta; confirma só visível) =====
        {
            // Ativação cria a janela: devia mostrar e não há janela -> montar.
            conferir(EstadoBolha.acaoVigia(true, false, false, false, 0, 0, false)
                            == EstadoBolha.AcaoVigia.MONTAR,
                    "vigia 2.1.7: ativar sem janela manda montar a bolinha");
            // Tudo certo -> nada a fazer.
            conferir(EstadoBolha.acaoVigia(true, true, true, true, 200, 0, true)
                            == EstadoBolha.AcaoVigia.NADA,
                    "vigia 2.1.7: bolinha visível e dentro da tela fica quieta");
            // Janela removida externamente (não anexada) -> remonta.
            conferir(EstadoBolha.acaoVigia(true, true, false, true, 200, 0, true)
                            == EstadoBolha.AcaoVigia.REMONTAR,
                    "vigia 2.1.7: janela removida pelo sistema é remontada");
            // Janela invisível -> remonta.
            conferir(EstadoBolha.acaoVigia(true, true, true, false, 200, 0, true)
                            == EstadoBolha.AcaoVigia.REMONTAR,
                    "vigia 2.1.7: janela invisível é remontada");
            // Recém-adicionada sem layout: tolera 2 ciclos, remonta no 3º.
            conferir(EstadoBolha.acaoVigia(true, true, true, true, 0, 1, true)
                            == EstadoBolha.AcaoVigia.NADA
                            && EstadoBolha.acaoVigia(true, true, true, true, 0, 3, true)
                                    == EstadoBolha.AcaoVigia.REMONTAR,
                    "vigia 2.1.7: largura zero tolera o layout e remonta se persistir");
            // Fora da tela (rotação) -> reposiciona, não remonta.
            conferir(EstadoBolha.acaoVigia(true, true, true, true, 200, 0, false)
                            == EstadoBolha.AcaoVigia.REPOSICIONAR,
                    "vigia 2.1.7: bolinha fora da tela é reposicionada");
            // Flutuante desligado/sem permissão -> remove; sem janela -> nada.
            conferir(EstadoBolha.acaoVigia(false, true, true, true, 200, 0, true)
                            == EstadoBolha.AcaoVigia.REMOVER
                            && EstadoBolha.acaoVigia(false, false, false, false, 0, 0, false)
                                    == EstadoBolha.AcaoVigia.NADA,
                    "vigia 2.1.7: sem dever mostrar, remove a janela e não monta nada");
            // Posição dentro/fora da tela.
            conferir(EstadoBolha.posicaoDentroDaTela(100, 300, 1080, 2400, 200)
                            && !EstadoBolha.posicaoDentroDaTela(1000, 300, 1080, 2400, 200)
                            && !EstadoBolha.posicaoDentroDaTela(100, 2300, 1080, 2400, 200)
                            && !EstadoBolha.posicaoDentroDaTela(-20, 300, 1080, 2400, 200),
                    "vigia 2.1.7: posição dentro da tela é detectada (rotação não some com a bolinha)");
            // "Já ativa" exige a JANELA visível: serviço rodando sem janela
            // não confirma modo flutuante (o erro da 2.1.6).
            conferir(ConfiguracaoVoz.acaoBolha(true, true, false)
                            == ConfiguracaoVoz.AcaoBolha.ATIVAR_E_SAIR
                            && ConfiguracaoVoz.acaoBolha(true, true, true)
                                    == ConfiguracaoVoz.AcaoBolha.JA_ATIVA_SAIR,
                    "vigia 2.1.7: sem janela visível não é 'já estou no modo flutuante'");
            // Sem permissão, nunca confirma ativação.
            conferir(ConfiguracaoVoz.acaoBolha(true, false, true)
                            == ConfiguracaoVoz.AcaoBolha.PEDIR_PERMISSAO,
                    "vigia 2.1.7: sem permissão de sobreposição não confirma ativação");
            // Textos: espera antes da prova; falha honesta se não aparecer.
            conferir(ConfiguracaoVoz.ativandoBolha().contains("instante")
                            && ConfiguracaoVoz.falhaBolhaNaoApareceu().contains("não apareceu")
                            && ConfiguracaoVoz.falhaBolhaNaoApareceu().contains("não vou fingir"),
                    "vigia 2.1.7: espera e falha honesta quando a bolinha não aparece");
            // Ponte de sincronia: solicitar executa o executor registrado.
            final int[] sincronias = {0};
            EstadoBolha.definirAoSincronizar(() -> sincronias[0]++);
            EstadoBolha.solicitarSincroniaBolha();
            EstadoBolha.solicitarSincroniaBolha();
            EstadoBolha.definirAoSincronizar(null);
            conferir(sincronias[0] == 2,
                    "vigia 2.1.7: pedir sincronia acorda o serviço para montar a bolinha");
            // Visibilidade da janela é estado próprio (não o serviço).
            EstadoBolha.definirJanelaVisivel(false);
            conferir(!EstadoBolha.janelaVisivel(), "vigia 2.1.7: janela começa não visível");
            EstadoBolha.definirJanelaVisivel(true);
            conferir(EstadoBolha.janelaVisivel(), "vigia 2.1.7: janela visível só após montar");
            EstadoBolha.definirJanelaVisivel(false);
        }

        // ---------- personagem flutuante + apontamento (2.1.8) ----------
        {
            // Tamanho por voz: um passo por pedido, com limites.
            conferir(PersonagemFlutuante.tamanhoAjustado(170, true) == 198,
                    "personagem 2.1.8: 'fica maior' aumenta um passo");
            conferir(PersonagemFlutuante.tamanhoAjustado(170, false) == 142,
                    "personagem 2.1.8: 'fica menor' diminui um passo");
            conferir(PersonagemFlutuante.tamanhoAjustado(260, true) == 260
                            && PersonagemFlutuante.tamanhoAjustado(96, false) == 96,
                    "personagem 2.1.8: tamanho respeita os limites");
            conferir(PersonagemFlutuante.larguraParaAltura(866) == 580,
                    "personagem 2.1.9: largura mantém a proporção do sprite desenhado");

            // Para ao lado do ponto sem cobrir o elemento.
            int[] destinoDir = PersonagemFlutuante.destinoAoLado(
                    900, 500, 1080, 2400, 200, 600, 30);
            conferir(destinoDir[2] == -1 && destinoDir[0] + 200 <= 900,
                    "personagem 2.1.8: ponto à direita, ele para à esquerda sem cobrir");
            int[] destinoEsq = PersonagemFlutuante.destinoAoLado(
                    150, 500, 1080, 2400, 200, 600, 30);
            conferir(destinoEsq[2] == 1 && destinoEsq[0] >= 150,
                    "personagem 2.1.8: ponto à esquerda, ele para à direita sem cobrir");
            int[] destinoTopo = PersonagemFlutuante.destinoAoLado(
                    540, 60, 1080, 2400, 200, 600, 30);
            conferir(destinoTopo[1] >= 8 && destinoTopo[1] + 600 <= 2400,
                    "personagem 2.1.8: ponto no topo não joga o personagem para fora da tela");
            conferir(PersonagemFlutuante.viradoParaDireita(100, 400)
                            && !PersonagemFlutuante.viradoParaDireita(400, 100),
                    "personagem 2.1.8: vira para a direção do movimento");
            conferir(PersonagemFlutuante.duracaoMovimentoMs(3000, 3f)
                            > PersonagemFlutuante.duracaoMovimentoMs(300, 3f),
                    "personagem 2.1.8: caminhada mais longa demora mais (com teto)");

            // Boca: abre com amplitude, fecha no silêncio, sem tremer.
            double aberta = PersonagemFlutuante.aberturaBoca(0.8, 0);
            conferir(aberta > 0.5, "personagem 2.1.8: boca abre com a amplitude da fala");
            double fechando = PersonagemFlutuante.aberturaBoca(0.0, aberta);
            conferir(fechando < aberta && fechando > 0,
                    "personagem 2.1.8: boca fecha suave no silêncio (pausas)");
            conferir(PersonagemFlutuante.aberturaBoca(0.02, 0) == 0,
                    "personagem 2.1.8: amplitude de silêncio não abre a boca");
            byte[] pcm = new byte[4800];
            for (int i = 0; i < pcm.length; i += 2) {
                short amostra = (short) (12000 * Math.sin(i * 0.3));
                pcm[i] = (byte) (amostra & 0xFF);
                pcm[i + 1] = (byte) (amostra >> 8);
            }
            double[] envelope = PersonagemFlutuante.envelopePcm(pcm, 24000, 50);
            conferir(envelope.length == 2 && envelope[0] > 0.2,
                    "personagem 2.1.8: envelope do PCM mede a fala de verdade");
            double[] envelopeTexto = PersonagemFlutuante.envelopeTexto("Pronto, deu certo.", 50);
            boolean temPausa = false;
            for (double v : envelopeTexto) if (v == 0) temPausa = true;
            conferir(envelopeTexto.length > 5 && temPausa,
                    "personagem 2.1.8: envelope do texto fecha a boca nas pausas");
            double[] boca = PersonagemFlutuante.posicaoBocaPx(580, 866);
            conferir(Math.abs(boca[0] - 580 * 0.508) < 1 && Math.abs(boca[1] - 866 * 0.153) < 1
                            && Math.abs(boca[2] - 580 * 0.066) < 1,
                    "personagem 2.2.1: boca na âncora dos metadados (0.508/0.153/0.066)");
            double[] bocaEsp = PersonagemFlutuante.posicaoBocaPx(580, 866, true);
            conferir(Math.abs(bocaEsp[0] - 580 * 0.492) < 1,
                    "personagem 2.2.1: boca espelhada em 0.492 (apontar_esq)");
            conferir(PersonagemFlutuante.PROPORCAO == 580.0 / 866.0,
                    "personagem 2.2.1: proporção 580/866 inalterada");
            conferir(PersonagemFlutuante.aberturaVisual(0.05) == 0
                            && PersonagemFlutuante.aberturaVisual(0.10) == 0
                            && PersonagemFlutuante.aberturaVisual(1.0) == 1.0
                            && PersonagemFlutuante.aberturaVisual(0.55) > 0.3
                            && PersonagemFlutuante.aberturaVisual(0.55) < 0.7,
                    "boca 2.1.9: zona morta fecha a boca e a curva é suave");
            conferir(PersonagemFlutuante.alturaBocaPx(580, 1.0)
                                    <= 580 * 0.066 * PersonagemFlutuante.BOCA_ALTURA_MAX + 0.01
                            && PersonagemFlutuante.alturaBocaPx(580, 1.0) < 580 * 0.066 * 0.6
                            && PersonagemFlutuante.alturaBocaPx(580, 1.0) > 580 * 0.066 * 0.4
                            && PersonagemFlutuante.alturaBocaPx(580, 0.05) == 0
                            && PersonagemFlutuante.larguraAberturaPx(580, 1.0) < 580 * 0.066,
                    "boca 2.2.2: abertura visível mas menor que os lábios, sem borrão");
            double fechada = aberta;
            for (int i = 0; i < 8; i++) fechada = PersonagemFlutuante.aberturaBoca(0.0, fechada);
            conferir(fechada < 0.15,
                    "boca 2.1.9: fecha suave e some nas pausas");
            conferir(PersonagemFlutuante.posePara(PersonagemFlutuante.Gesto.APONTANDO, 0, -1)
                            == PersonagemFlutuante.Pose.APONTAR
                            && PersonagemFlutuante.posePara(PersonagemFlutuante.Gesto.POSITIVO, 0, -1)
                                    == PersonagemFlutuante.Pose.POSITIVO
                            && PersonagemFlutuante.posePara(PersonagemFlutuante.Gesto.PENSANDO, 0, -1)
                                    == PersonagemFlutuante.Pose.BASE
                            && PersonagemFlutuante.posePara(PersonagemFlutuante.Gesto.EXPLICANDO, 0.1, -1)
                                    == PersonagemFlutuante.Pose.EXPLICAR
                            && PersonagemFlutuante.posePara(PersonagemFlutuante.Gesto.EXPLICANDO, 0.6, -1)
                                    == PersonagemFlutuante.Pose.BASE,
                    "poses 2.1.9: gesto vira sprite desenhado (explicando alterna no ritmo)");
            conferir(PersonagemFlutuante.espelhadoPara(PersonagemFlutuante.Gesto.APONTANDO, 1)
                            && !PersonagemFlutuante.espelhadoPara(PersonagemFlutuante.Gesto.APONTANDO, -1)
                            && !PersonagemFlutuante.espelhadoPara(PersonagemFlutuante.Gesto.EXPLICANDO, 1),
                    "poses 2.1.9: apontar para a esquerda usa o sprite espelhado");
            conferir(!EstadoBolha.deveMostrarBolha(true, true, true, true)
                            && EstadoBolha.deveMostrarBolha(true, true, true, false)
                            && !EstadoBolha.deveMostrarBolha(false, true, true, false)
                            && !EstadoBolha.deveMostrarBolha(true, false, true, false)
                            && !EstadoBolha.deveMostrarBolha(true, true, false, false),
                    "flutuante 2.1.9: com o app na frente ele não aparece (sem duplicar)");

            // Expressões e gestos por estado.
            conferir(PersonagemFlutuante.expressao(EstadoBolha.Estado.FALANDO).bocaAtiva
                            && !PersonagemFlutuante.expressao(EstadoBolha.Estado.OUVINDO).bocaAtiva,
                    "personagem 2.1.8: boca só mexe falando; ouvindo é atenção");
            conferir(PersonagemFlutuante.expressao(EstadoBolha.Estado.PENSANDO).inclinacaoGraus > 0,
                    "personagem 2.1.8: pensando inclina a cabeça");
            conferir(PersonagemFlutuante.gestoPara(EstadoBolha.Estado.FALANDO, false,
                            PersonagemFlutuante.Gesto.NENHUM) == PersonagemFlutuante.Gesto.EXPLICANDO,
                    "personagem 2.1.8: falando gesticula explicando");
            conferir(PersonagemFlutuante.gestoPara(EstadoBolha.Estado.FALANDO, true,
                            PersonagemFlutuante.Gesto.NENHUM) == PersonagemFlutuante.Gesto.APONTANDO,
                    "personagem 2.1.8: apontando tem gesto próprio");
            conferir(PersonagemFlutuante.gestoPara(EstadoBolha.Estado.PENSANDO, false,
                            PersonagemFlutuante.Gesto.NENHUM) == PersonagemFlutuante.Gesto.PENSANDO,
                    "personagem 2.1.8: processando faz mão no queixo");
            conferir(PersonagemFlutuante.gestoDoTexto("Pronto, deu certo, Rosielson!")
                            == PersonagemFlutuante.Gesto.POSITIVO,
                    "personagem 2.1.8: confirmação dispara o polegar");
            double[] bracosApontando = PersonagemFlutuante.angulosBracos(
                    PersonagemFlutuante.Gesto.APONTANDO, 0.5, -1);
            conferir(bracosApontando[2] > 70 && bracosApontando[0] < 30,
                    "personagem 2.1.8: braço do lado do ponto estendido ao apontar");
            conferir(PersonagemFlutuante.arcoPulo(0.5) == 1.0
                            && PersonagemFlutuante.arcoPulo(0) == 0
                            && PersonagemFlutuante.quiquePouso(0.5) < 1.0,
                    "personagem 2.1.8: arco do pulo e quique do pouso");

            // Apontamento: JSON do Gemini vira pontos normalizados.
            ApontarTela.Resultado resultado = ApontarTela.interpretar(
                    "{\"resposta\":\"Este botão cria o anúncio. Depois toque em publicar.\","
                            + "\"pontos\":[{\"x\":512,\"y\":240,\"frase\":\"Este botão cria o anúncio.\"},"
                            + "{\"x\":800,\"y\":900,\"frase\":\"Depois toque em publicar.\"}]}");
            conferir(resultado.pontos.size() == 2
                            && Math.abs(resultado.pontos.get(0).x - 0.512) < 0.001
                            && Math.abs(resultado.pontos.get(1).y - 0.9) < 0.001,
                    "apontar 2.1.8: coordenadas 0-1000 viram pontos da tela");
            conferir(resultado.resposta.contains("cria o anúncio"),
                    "apontar 2.1.8: resposta falada vem do JSON");
            ApontarTela.Resultado semJson = ApontarTela.interpretar("Texto puro sem JSON.");
            conferir(semJson.pontos.isEmpty() && semJson.resposta.equals("Texto puro sem JSON."),
                    "apontar 2.1.8: sem JSON, explicação continua sem apontar");
            conferir(ApontarTela.normalizarCoordenada(1500) == 1
                            && ApontarTela.normalizarCoordenada(0.5) == 0.5,
                    "apontar 2.1.8: coordenada fora do limite é contida");
            conferir(ApontarTela.duracaoFraseMs("Oi.") >= 1600
                            && ApontarTela.duracaoFraseMs("Uma frase bem longa de explicação "
                                    + "para o Rosielson entender o passo.") > 3000,
                    "apontar 2.1.8: marcador fica o tempo da frase falada");

            // Comandos de voz do personagem e dos sons.
            ConfiguracaoVoz.Resultado voltaBolinha =
                    ConfiguracaoVoz.interpretar("volta pra bolinha");
            conferir(voltaBolinha.tipo == ConfiguracaoVoz.Tipo.PERSONAGEM
                            && voltaBolinha.valor.equals("bolinha"),
                    "personagem 2.1.8: 'volta pra bolinha' troca o visual");
            ConfiguracaoVoz.Resultado menor = ConfiguracaoVoz.interpretar("fica menor");
            conferir(menor.tipo == ConfiguracaoVoz.Tipo.PERSONAGEM
                            && menor.valor.equals("menor"),
                    "personagem 2.1.8: 'fica menor' diminui o personagem");
            ConfiguracaoVoz.Resultado semSons =
                    ConfiguracaoVoz.interpretar("sem sons de efeito");
            conferir(semSons.tipo == ConfiguracaoVoz.Tipo.PERSONAGEM
                            && semSons.valor.equals("sons_off"),
                    "personagem 2.1.8: 'sem sons de efeito' desliga estalo e pulo");
            ConfiguracaoVoz.Resultado ativaFlutuante =
                    ConfiguracaoVoz.interpretar("ativa o modo flutuante");
            conferir(ativaFlutuante.tipo == ConfiguracaoVoz.Tipo.BOLINHA
                            && ativaFlutuante.valor.equals("ligar"),
                    "personagem 2.1.8: ativar o flutuante continua sendo a bolinha/modo");

            // Nova identidade: Mix é a palavra de ativação; Jarvis segue aceito.
            conferir(Conversa.contemNome(new String[]{"mix", "que", "horas", "sao"}),
                    "mix 2.1.8: 'Mix, que horas são?' chama pelo nome novo");
            conferir(Conversa.contemNome(new String[]{"jarvis", "que", "horas", "sao"}),
                    "mix 2.1.8: 'Jarvis' continua aceito como apelido");

            // Janela não quadrada (personagem) limitada à tela.
            int[] limitada = EstadoBolha.limitarPosicaoWH(2000, -50, 1080, 2400, 200, 600);
            conferir(limitada[0] == 872 && limitada[1] == 8,
                    "personagem 2.1.8: janela do personagem nunca sai da tela");
            conferir(EstadoBolha.posicaoDentroDaTelaWH(872, 8, 1080, 2400, 200, 600)
                            && !EstadoBolha.posicaoDentroDaTelaWH(900, 8, 1080, 2400, 200, 600),
                    "personagem 2.1.8: vigia detecta personagem fora da tela");
        }

            // Acompanhamento de tela em tempo real (2.2.0).
            conferir(AcompanhamentoTela.interpretar("acompanha minha tela")
                            == AcompanhamentoTela.Comando.LIGAR
                            && AcompanhamentoTela.interpretar("olha minha tela")
                                    == AcompanhamentoTela.Comando.LIGAR
                            && AcompanhamentoTela.interpretar("me acompanha aqui")
                                    == AcompanhamentoTela.Comando.LIGAR_GUIADO
                            && AcompanhamentoTela.interpretar("para de olhar minha tela")
                                    == AcompanhamentoTela.Comando.DESLIGAR
                            && AcompanhamentoTela.interpretar("que horas são")
                                    == AcompanhamentoTela.Comando.NENHUM,
                    "tempo real 2.2.0: comandos de ligar, guiar e parar");
            conferir(AcompanhamentoTela.perguntaSobreTelaAtual("o que eu faço aqui?")
                            && !AcompanhamentoTela.perguntaSobreTelaAtual("que horas são"),
                    "tempo real 2.2.0: 'o que eu faço aqui?' usa a tela atual");
            int[] assinaturaA = new int[32 * 18];
            int[] assinaturaB = new int[32 * 18];
            java.util.Arrays.fill(assinaturaA, 100);
            java.util.Arrays.fill(assinaturaB, 100);
            conferir(AcompanhamentoTela.diferenca(assinaturaA, assinaturaB) == 0
                            && !AcompanhamentoTela.mudancaRelevante(0.0, 0),
                    "tempo real 2.2.0: tela igual não dispara análise");
            java.util.Arrays.fill(assinaturaB, 200);
            conferir(AcompanhamentoTela.diferenca(assinaturaA, assinaturaB) > 0.35
                            && AcompanhamentoTela.mudancaRelevante(
                                    AcompanhamentoTela.diferenca(assinaturaA, assinaturaB), 0),
                    "tempo real 2.2.0: troca de tela dispara análise");
            conferir(!AcompanhamentoTela.mudancaRelevante(0.06, 0)
                            && !AcompanhamentoTela.mudancaRelevante(0.06, 1)
                            && AcompanhamentoTela.mudancaRelevante(0.06, 2)
                            && !AcompanhamentoTela.mudancaRelevante(0.02, 5),
                    "tempo real 2.2.0: mudança suave precisa repetir; piscada não conta");
            conferir(AcompanhamentoTela.podeAnalisar(10000, 0)
                            && !AcompanhamentoTela.podeAnalisar(10000, 9000)
                            && AcompanhamentoTela.podeAnalisar(10000, 4000),
                    "tempo real 2.2.0: intervalo mínimo protege a cota da chave");
            AcompanhamentoTela.Contexto ctxTela = AcompanhamentoTela.interpretarContexto(
                    "SENSIVEL: NAO\nAPP: Instagram\nTELA: criar anúncio\n"
                            + "ELEMENTOS: botão azul Publicar e campo de orçamento", 1234);
            conferir(!ctxTela.sensivel && ctxTela.aplicativo.equals("Instagram")
                            && ctxTela.tela.equals("criar anúncio")
                            && ctxTela.elementos.contains("Publicar") && ctxTela.atualizadoEmMs == 1234,
                    "tempo real 2.2.0: contexto lido das 4 linhas do Gemini");
            AcompanhamentoTela.Contexto ctxSensivelTela = AcompanhamentoTela.interpretarContexto(
                    "SENSIVEL: SIM\nAPP: Banco\nTELA: saldo\nELEMENTOS: valores", 2000);
            conferir(ctxSensivelTela.sensivel
                            && AcompanhamentoTela.resumoParaModelo(ctxSensivelTela).contains("pausada"),
                    "tempo real 2.2.0: tela sensível pausa e não vaza conteúdo");
            AcompanhamentoTela.Contexto ctxWhatsTela = AcompanhamentoTela.interpretarContexto(
                    "SENSIVEL: NAO\nAPP: WhatsApp\nTELA: lista de conversas\nELEMENTOS: conversas", 3000);
            conferir(AcompanhamentoTela.mudouDeContexto(ctxTela, ctxWhatsTela)
                            && !AcompanhamentoTela.mudouDeContexto(ctxTela, ctxTela)
                            && AcompanhamentoTela.fraseMudancaContexto(ctxTela, ctxWhatsTela)
                                    .contains("saiu do Instagram"),
                    "tempo real 2.2.0: percebe a troca de aplicativo e se adapta");
            conferir(!AcompanhamentoTela.deveComentar(false, ctxTela, ctxWhatsTela, 100000, 0)
                            && AcompanhamentoTela.deveComentar(true, ctxTela, ctxWhatsTela, 100000, 0)
                            && !AcompanhamentoTela.deveComentar(true, ctxTela, ctxWhatsTela, 100000, 95000)
                            && !AcompanhamentoTela.deveComentar(true, ctxTela, ctxSensivelTela, 100000, 0),
                    "tempo real 2.2.0: comentário proativo só guiado, sem spam, nunca em tela sensível");
            conferir(AcompanhamentoTela.resumoParaModelo(ctxTela).contains("Instagram")
                            && AcompanhamentoTela.resumoParaModelo(null).isEmpty(),
                    "tempo real 2.2.0: contexto injetado para responder da tela atual");
            conferir(Intencao.melhor("acompanha minha tela") != null
                            && Intencao.melhor("acompanha minha tela").tipo
                                    == Intencao.Tipo.ACOMPANHAR_TELA
                            && Intencao.melhor("para de olhar") != null
                            && Intencao.melhor("para de olhar").tipo
                                    == Intencao.Tipo.PARAR_OLHAR_TELA,
                    "tempo real 2.2.0: comandos caem na intenção certa");
            java.util.Map<String, Object> argsGuiado = new java.util.HashMap<>();
            argsGuiado.put("acao", "guiado");
            conferir(FerramentasLive.tipoDe("acompanhar_tela") == FerramentasLive.Tipo.CONSULTA
                            && FerramentasLive.rotear("acompanhar_tela", argsGuiado)
                                    .texto.equals("guiado")
                            && FerramentasLive.declaracoesJson().contains("acompanhar_tela"),
                    "tempo real 2.2.0: função acompanhar_tela declarada e roteada");


        // ===== 2.2.1: pausa explícita, sessão quente, tela inteira, áudio, boca, espera =====
        {
            long t = 5_000_000L;
            // A) pausa explícita: dirigida ao Mix; ambiente sem nome/janela não pausa
            Conversa cAmb = new Conversa();
            cAmb.ligar(t);
            Conversa.Decisao dAmb = cAmb.processarFala("pausa", t + Conversa.JANELA_CONVERSA_MS + 5000);
            conferir(dAmb.tipo != Conversa.TipoDecisao.PAUSAR_CONVERSA && !cAmb.pausadoConversa(),
                    "2.2.1 A: 'pausa' ambiente fora da janela e sem nome não pausa");
            Conversa cNome = new Conversa();
            cNome.ligar(t);
            Conversa.Decisao dNome = cNome.processarFala("Mix, pausa",
                    t + Conversa.JANELA_CONVERSA_MS + 5000);
            conferir(dNome.tipo == Conversa.TipoDecisao.PAUSAR_CONVERSA && cNome.pausadoConversa(),
                    "2.2.1 A: 'Mix, pausa' pausa mesmo fora da janela");
            Conversa.Decisao dPara = cNome.processarFala("para de ouvir",
                    t + Conversa.JANELA_CONVERSA_MS + 6000);
            conferir(dPara.tipo == Conversa.TipoDecisao.PAUSAR
                            && cNome.estado() == Conversa.Estado.PAUSADO,
                    "2.2.1 A: 'para de ouvir' na pausa desliga a escuta");
            conferir(Conversa.querPararDeOuvirExplicito("para de ouvir",
                            "para de ouvir".split(" "), false)
                            && !Conversa.querPausarExplicito("to falando com outra pessoa",
                            "to falando com outra pessoa".split(" "), true, true)
                            && Conversa.querPausarExplicito("mix fica quieto",
                            "mix fica quieto".split(" "), true, false)
                            && !Conversa.querPausarExplicito("pausa, corta de 10 a 20 segundos",
                            "pausa corta de 10 a 20 segundos".split(" "), true, true),
                    "2.2.1 A: explícito sim; intenção e comando com 'pausa' não");
            conferir(Conversa.comandoExplicitoRecente(t + 9000, t)
                            && !Conversa.comandoExplicitoRecente(t + 11000, t)
                            && !Conversa.comandoExplicitoRecente(t, 0),
                    "2.2.1 A: ferramenta de pausa exige comando explícito recente");

            // B) vigia por nível, latência, renovação preventiva, sessão zumbi
            VigiaTurno.Vigia vNivel = new VigiaTurno.Vigia();
            vNivel.nivelFalaUsuario(true, 1000);
            vNivel.nivelFalaUsuario(true, 1399);
            conferir(!vNivel.turnoAberto(), "2.2.1 B: pico curto de nível não abre turno");
            // 2.2.2: nem fala sustentada abre turno sem transcrição (era
            // o barulho/TV que fazia a vigia forçar e reconectar à toa).
            vNivel.nivelFalaUsuario(true, 1400);
            vNivel.nivelFalaUsuario(true, 3000);
            conferir(!vNivel.turnoAberto() && !vNivel.turnoPorNivel(),
                    "2.2.2 B: nível sustentado sem transcrição não abre turno");
            vNivel.nivelFalaUsuario(false, 3100);
            conferir(vNivel.avaliar(9000) == VigiaTurno.Acao.NADA,
                    "2.2.2 B: sem turno aberto a vigia não força nem reconecta");
            VigiaTurno.MedidorLatencia med = new VigiaTurno.MedidorLatencia();
            med.fimDaFala(10000);
            med.transcricao(10400);
            VigiaTurno.MedidorLatencia.Resultado rOk = med.primeiroAudio(11500);
            conferir(rOk.latenciaAudioMs == 1500 && rOk.latenciaTranscricaoMs == 400
                            && rOk.dentroDaMeta,
                    "2.2.1 B: latência dentro da meta de 2s medida por turno");
            med.reiniciar();
            med.fimDaFala(20000);
            VigiaTurno.MedidorLatencia.Resultado rSem = med.primeiroAudio(23500);
            conferir(!rSem.dentroDaMeta && rSem.motivo.contains("sem transcrição"),
                    "2.2.1 B: estouro sem transcrição registra o motivo");
            med.reiniciar();
            med.fimDaFala(30000);
            med.transcricao(31900);
            VigiaTurno.MedidorLatencia.Resultado rLenta = med.primeiroAudio(33000);
            conferir(!rLenta.dentroDaMeta && rLenta.motivo.contains("transcrição lenta"),
                    "2.2.1 B: estouro por transcrição lenta registra o motivo");
            conferir(RedeReconexao.deveRenovarSessao(9 * 60000, false, false, 5000, false, 0)
                            && !RedeReconexao.deveRenovarSessao(9 * 60000, true, false, 5000, false, 0)
                            && !RedeReconexao.deveRenovarSessao(9 * 60000, false, true, 5000, false, 0)
                            && !RedeReconexao.deveRenovarSessao(60000, false, false, 5000, false, 0)
                            && RedeReconexao.deveRenovarSessao(60000, false, false, 5000, true, 1000)
                            && RedeReconexao.deveRenovarSessao(60000, true, true, 0, true, 16000),
                    "2.2.1 B: renovação preventiva só em janela segura; goAway tem prazo");
            conferir(RedeReconexao.sessaoMortaPorSilencio(100000, 70000, 75000)
                            && !RedeReconexao.sessaoMortaPorSilencio(90000, 76000, 75000)
                            && !RedeReconexao.sessaoMortaPorSilencio(100000, 70000, 0),
                    "2.2.1 B: ping sem resposta detecta sessão zumbi; silêncio só não mata");
            conferir(RedeReconexao.deveForcarReconexao(true, true, false, 20000, 60000)
                            && !RedeReconexao.deveForcarReconexao(true, true, true, 20000, 60000)
                            && !RedeReconexao.deveForcarReconexao(true, true, false, 20000, 5000)
                            && !RedeReconexao.deveForcarReconexao(false, true, false, 20000, 60000),
                    "2.2.1 B: vigia do serviço força reconexão sem toque na bolinha");

            // C) tela inteira: intent, token, resize, troca de app, sessão viva
            conferir(CapturaLogica.usarConfigTelaInteira(34)
                            && CapturaLogica.usarConfigTelaInteira(35)
                            && !CapturaLogica.usarConfigTelaInteira(33),
                    "2.2.1 C: Android 14+ preseleciona tela inteira");
            conferir(!CapturaLogica.tokenGuardadoPodeIniciarAcompanhamento()
                            && CapturaLogica.decidirInicioAcompanhamento(true, 34)
                                    == CapturaLogica.InicioAcompanhamento.PEDIR_CONSENTIMENTO_TELA_INTEIRA,
                    "2.2.1 C: token guardado não inicia acompanhamento");
            conferir(CapturaLogica.classificarResize(2400, 1080, 1080, 2400, 0)
                            == CapturaLogica.ModoConteudo.TELA_INTEIRA,
                    "2.2.1 C: rotação da tela inteira não é app único");
            conferir(CapturaLogica.classificarResize(1080, 2400, 1080, 2400, 0)
                            == CapturaLogica.ModoConteudo.TELA_INTEIRA
                            && CapturaLogica.classificarResize(540, 1200, 1080, 2400, 0)
                                    == CapturaLogica.ModoConteudo.APP_UNICO
                            && CapturaLogica.classificarResize(1000, 2200, 1080, 2400, 1)
                                    == CapturaLogica.ModoConteudo.INDETERMINADO
                            && CapturaLogica.classificarResize(1000, 2200, 1080, 2400, 2)
                                    == CapturaLogica.ModoConteudo.APP_UNICO,
                    "2.2.1 C: resize classifica tela inteira/app único/indeterminado");
            conferir(CapturaLogica.deveRecriarLeitor(1080, 2400, 2400, 1080)
                            && !CapturaLogica.deveRecriarLeitor(1080, 2400, 1080, 2400),
                    "2.2.1 C: rotação recria o leitor no tamanho novo");
            conferir(CapturaLogica.decidirAposModoProjecao(false, true, false)
                            == CapturaLogica.AcaoModoProjecao.REPEDIR_TELA_INTEIRA
                            && CapturaLogica.decidirAposModoProjecao(false, true, true)
                                    == CapturaLogica.AcaoModoProjecao.AVISAR
                            && CapturaLogica.decidirAposModoProjecao(true, true, false)
                                    == CapturaLogica.AcaoModoProjecao.NADA,
                    "2.2.1 C: app único no acompanhamento repede tela inteira uma vez");
            conferir(CapturaLogica.reutilizarSessaoViva(true)
                            && !CapturaLogica.reutilizarSessaoViva(false),
                    "2.2.1 C: leitura avulsa reutiliza a sessão viva do acompanhamento");
            int[] assWhats = new int[32 * 18];
            int[] assInsta = new int[32 * 18];
            java.util.Arrays.fill(assWhats, 60);
            java.util.Arrays.fill(assInsta, 190);
            conferir(AcompanhamentoTela.trocouDeApp(assWhats, assInsta)
                            && !AcompanhamentoTela.trocouDeApp(assWhats, assWhats)
                            && AcompanhamentoTela.podeAnalisarMudanca(0.4, 10000, 8800)
                            && !AcompanhamentoTela.podeAnalisarMudanca(0.12, 10000, 8800),
                    "2.2.1 C: troca de app detectada por assinatura e fura a cota");

            // D) foco educado: duck, segurar, retomar; limitador
            conferir(SaidaVoz.PoliticaFoco.decidir(SaidaVoz.PoliticaFoco.FOCO_PERDA_TRANSITORIA_DUCK, true)
                            == SaidaVoz.PoliticaFoco.Acao.DUCK
                            && SaidaVoz.PoliticaFoco.fatorPara(SaidaVoz.PoliticaFoco.Acao.DUCK) < 1.0
                            && SaidaVoz.PoliticaFoco.decidir(SaidaVoz.PoliticaFoco.FOCO_PERDA_TRANSITORIA, true)
                                    == SaidaVoz.PoliticaFoco.Acao.SEGURAR
                            && SaidaVoz.PoliticaFoco.decidir(SaidaVoz.PoliticaFoco.FOCO_GANHO, true)
                                    == SaidaVoz.PoliticaFoco.Acao.RETOMAR
                            && SaidaVoz.PoliticaFoco.decidir(SaidaVoz.PoliticaFoco.FOCO_PERDA, true)
                                    == SaidaVoz.PoliticaFoco.Acao.REPEDIR
                            && SaidaVoz.PoliticaFoco.decidir(SaidaVoz.PoliticaFoco.FOCO_PERDA, false)
                                    == SaidaVoz.PoliticaFoco.Acao.PARAR,
                    "2.2.1 D (2.2.2): foco duck/segurar/retomar; perda definitiva na fala repede, calado para");
            conferir(SaidaVoz.PoliticaFoco.devePedirFoco(true, false)
                            && !SaidaVoz.PoliticaFoco.devePedirFoco(false, false)
                            && SaidaVoz.PoliticaFoco.deveSoltarFoco(false, true)
                            && !SaidaVoz.PoliticaFoco.deveSoltarFoco(true, true),
                    "2.2.1 D: foco só durante a fala; solta ao terminar");
            byte[] quente221 = new byte[4800];
            for (int i = 0; i < quente221.length / 2; i++) {
                int v = (i % 2 == 0) ? 30000 : -30000;
                quente221[i * 2] = (byte) (v & 0xff);
                quente221[i * 2 + 1] = (byte) ((v >> 8) & 0xff);
            }
            SaidaVoz.RampaGanho rampa221 = new SaidaVoz.RampaGanho(2.6, 3600);
            byte[] saida221 = SaidaVoz.aplicarGanhoComRampa(quente221, rampa221);
            int pico221 = 0;
            for (int i = 0; i < saida221.length / 2; i++) {
                pico221 = Math.max(pico221, Math.abs(SaidaVoz.amostra(saida221, i)));
            }
            conferir(pico221 <= (int) Math.round(SaidaVoz.TETO_PICO * 32767),
                    "2.2.1 D: limitador segura o pico mesmo com ganho alto");

            // E) boca por sprites: histerese, forma "o", arquivos
            PersonagemFlutuante.SeletorBoca seletor = new PersonagemFlutuante.SeletorBoca();
            conferir(seletor.atualizarAbertura(0.0, 0) == PersonagemFlutuante.Boca.FECHADA
                            && seletor.atualizarAbertura(0.2, 100) == PersonagemFlutuante.Boca.LEVE
                            && seletor.atualizarAbertura(0.12, 200) == PersonagemFlutuante.Boca.LEVE
                            && seletor.atualizarAbertura(0.05, 300) == PersonagemFlutuante.Boca.FECHADA,
                    "2.2.1 E: histerese da boca não treme entre fechada e leve");
            seletor.atualizarAbertura(0.5, 400);
            conferir(seletor.atualizarAbertura(0.55, 500) == PersonagemFlutuante.Boca.MEDIA
                            && seletor.atualizarAbertura(0.85, 600) == PersonagemFlutuante.Boca.ABERTA
                            && seletor.atualizarAbertura(0.62, 700) == PersonagemFlutuante.Boca.ABERTA
                            && seletor.atualizarAbertura(0.5, 800) == PersonagemFlutuante.Boca.MEDIA,
                    "2.2.1 E: média/aberta com histerese na descida");
            PersonagemFlutuante.SeletorBoca seletorO = new PersonagemFlutuante.SeletorBoca();
            seletorO.atualizarAbertura(0.55, 0);
            seletorO.atualizarAbertura(0.56, 100);
            conferir(seletorO.atualizarAbertura(0.57, 200) == PersonagemFlutuante.Boca.O
                            && seletorO.atualizarAbertura(0.6, 300) == PersonagemFlutuante.Boca.O
                            && seletorO.atualizarAbertura(0.95, 400) == PersonagemFlutuante.Boca.ABERTA,
                    "2.2.1 E: platô sustentado vira boca 'o'; pico vira aberta");
            conferir(PersonagemFlutuante.Boca.FECHADA.arquivo.equals("boca_fechada.png")
                            && PersonagemFlutuante.Boca.LEVE.arquivo.equals("boca_leve.png")
                            && PersonagemFlutuante.Boca.MEDIA.arquivo.equals("boca_media.png")
                            && PersonagemFlutuante.Boca.ABERTA.arquivo.equals("boca_aberta.png")
                            && PersonagemFlutuante.Boca.O.arquivo.equals("boca_o.png"),
                    "2.2.1 E: sprites de boca têm os nomes combinados");

            // Âncoras e variantes por pose (assets 2.2.1).
            double[] ancAlongar = PersonagemFlutuante.ancoraBoca(
                    PersonagemFlutuante.Pose.ALONGAR, false);
            double[] ancAgachar = PersonagemFlutuante.ancoraBoca(
                    PersonagemFlutuante.Pose.AGACHAR, false);
            double[] ancBase = PersonagemFlutuante.ancoraBoca(
                    PersonagemFlutuante.Pose.ESPERA_CRUZAR, false);
            conferir(ancAlongar[0] == 0.402 && ancAlongar[1] == 0.248 && ancAlongar[2] == 0.064
                            && ancAgachar[0] == 0.513 && ancAgachar[1] == 0.449
                            && ancAgachar[2] == 0.064
                            && ancBase[0] == 0.508 && ancBase[1] == 0.153 && ancBase[2] == 0.066,
                    "boca assets: âncoras por pose (alongar 0.402/0.248, agachar 0.513/0.449)");
            conferir(PersonagemFlutuante.Boca.ABERTA.arquivoParaPose(
                            PersonagemFlutuante.Pose.ALONGAR).equals("boca_alongar_aberta.png")
                            && PersonagemFlutuante.Boca.O.arquivoParaPose(
                                    PersonagemFlutuante.Pose.AGACHAR).equals("boca_agachar_o.png")
                            && PersonagemFlutuante.Boca.LEVE.arquivoParaPose(
                                    PersonagemFlutuante.Pose.BASE).equals("boca_leve.png"),
                    "boca assets: variantes boca_alongar_*/boca_agachar_* por pose");
            conferir(PersonagemFlutuante.poseParaEspera(EsperaPersonagem.GestoEspera.CRUZAR_BRACOS)
                            == PersonagemFlutuante.Pose.ESPERA_CRUZAR
                            && PersonagemFlutuante.poseParaEspera(EsperaPersonagem.GestoEspera.ALONGAR)
                                    == PersonagemFlutuante.Pose.ALONGAR
                            && PersonagemFlutuante.poseParaEspera(EsperaPersonagem.GestoEspera.AGACHAR)
                                    == PersonagemFlutuante.Pose.AGACHAR
                            && PersonagemFlutuante.poseParaEspera(EsperaPersonagem.GestoEspera.OLHAR_ESQUERDA) == null
                            && PersonagemFlutuante.arquivoPose(PersonagemFlutuante.Pose.AGACHAR, false)
                                    .equals("personagem_agachar.png")
                            && PersonagemFlutuante.arquivoPose(PersonagemFlutuante.Pose.APONTAR, true)
                                    .equals("personagem_apontar_esq.png"),
                    "poses assets: espera roteia para ESPERA_CRUZAR/ALONGAR/AGACHAR");

            // 2.2.2: sem escala extra (a boca 1,3x era a "mancha" da foto).
            conferir(PersonagemFlutuante.escalaBoca(PersonagemFlutuante.Boca.FECHADA) == 1.0
                            && PersonagemFlutuante.escalaBoca(PersonagemFlutuante.Boca.ABERTA) == 1.0
                            && PersonagemFlutuante.escalaBoca(PersonagemFlutuante.Boca.MEDIA) == 1.0
                            && PersonagemFlutuante.escalaBoca(PersonagemFlutuante.Boca.O) == 1.0
                            && PersonagemFlutuante.escalaBoca(PersonagemFlutuante.Boca.LEVE) == 1.0
                            && !PersonagemFlutuante.BOCA_POR_SPRITES,
                    "boca 2.2.2: todas as formas em escala 1,0 e sprites desligados");
            double[] ret = PersonagemFlutuante.retanguloBocaEscalado(580, 866,
                    PersonagemFlutuante.Pose.BASE, false, PersonagemFlutuante.Boca.ABERTA);
            conferir(ret[0] == 0 && ret[1] == 0 && ret[2] == 580 && ret[3] == 866,
                    "boca 2.2.2: aberta desenha no canvas do personagem, sem crescer");
            double[] retFechada = PersonagemFlutuante.retanguloBocaEscalado(580, 866,
                    PersonagemFlutuante.Pose.BASE, false, PersonagemFlutuante.Boca.FECHADA);
            conferir(retFechada[0] == 0 && retFechada[1] == 0
                            && retFechada[2] == 580 && retFechada[3] == 866,
                    "boca escala: fechada desenha sem escala (transparente)");
            double[] retAgachar = PersonagemFlutuante.retanguloBocaEscalado(580, 866,
                    PersonagemFlutuante.Pose.AGACHAR, false, PersonagemFlutuante.Boca.ABERTA);
            conferir(retAgachar[0] == 0 && retAgachar[1] == 0
                            && retAgachar[2] == 580 && retAgachar[3] == 866,
                    "boca 2.2.2: agachar também sem escala extra");

            // Espera natural: ocioso gera gestos espaçados; chamado cancela já
            double[] sorteioFixo = {0.1, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5};
            int[] idxSorteio = {0};
            EsperaPersonagem.Maquina espera = new EsperaPersonagem.Maquina(
                    () -> sorteioFixo[Math.min(idxSorteio[0]++, sorteioFixo.length - 1)]);
            espera.registrarAtividade(0);
            conferir(espera.atualizar(3000, false, false) == EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: ocioso curto ainda não gesticula");
            EsperaPersonagem.GestoEspera g1 = espera.atualizar(20000, false, false);
            conferir(g1 != EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: ocioso gera gesto de espera");
            espera.cancelar(20100);
            conferir(espera.atualizar(20100, false, false) == EsperaPersonagem.GestoEspera.NENHUM
                            && espera.atualizar(24000, false, false) == EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: chamado cancela a espera na hora");
            espera.registrarAtividade(30000);
            conferir(espera.atualizar(60000, true, false) == EsperaPersonagem.GestoEspera.NENHUM
                            && espera.atualizar(60000, false, true) == EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: conversa e apontamento bloqueiam a espera");
            // agachar: raro, só espera longa, nunca em sequência curta
            EsperaPersonagem.Maquina esperaAgacha = new EsperaPersonagem.Maquina(() -> 0.93);
            esperaAgacha.registrarAtividade(0);
            boolean agachouCedo = false;
            long primeiroAgachamento = -1;
            boolean repetiuCurto = false;
            EsperaPersonagem.GestoEspera anteriorAg = EsperaPersonagem.GestoEspera.NENHUM;
            for (long tt = 1000; tt <= 240000; tt += 500) {
                EsperaPersonagem.GestoEspera g = esperaAgacha.atualizar(tt, false, false);
                if (g == EsperaPersonagem.GestoEspera.AGACHAR
                        && anteriorAg != EsperaPersonagem.GestoEspera.AGACHAR) {
                    if (tt < EsperaPersonagem.ESPERA_LONGA_MS) agachouCedo = true;
                    if (primeiroAgachamento < 0) {
                        primeiroAgachamento = tt;
                    } else if (tt - primeiroAgachamento < EsperaPersonagem.AGACHAR_INTERVALO_MIN_MS) {
                        repetiuCurto = true;
                    }
                }
                anteriorAg = g;
            }
            conferir(!agachouCedo && primeiroAgachamento >= EsperaPersonagem.ESPERA_LONGA_MS,
                    "espera 2.2.1: agachar raro só sai na espera longa");
            conferir(!repetiuCurto,
                    "espera 2.2.1: agachar não repete em sequência curta");
            EsperaPersonagem.Maquina esperaPouso = new EsperaPersonagem.Maquina(() -> 0.5);
            esperaPouso.registrarAtividade(0);
            esperaPouso.pousoDePulo(1000, false, false);
            conferir(esperaPouso.atualizar(1100, false, false) == EsperaPersonagem.GestoEspera.AGACHAR
                            && esperaPouso.atualizar(2000, false, false) == EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: pouso de pulo dispara agachamento breve");
            EsperaPersonagem.Maquina esperaPousoBloq = new EsperaPersonagem.Maquina(() -> 0.5);
            esperaPousoBloq.pousoDePulo(1000, true, false);
            conferir(esperaPousoBloq.atualizar(1100, true, false) == EsperaPersonagem.GestoEspera.NENHUM,
                    "espera 2.2.1: pouso em conversa não agacha");
            conferir("personagem_espera_cruzar.png".equals(
                            EsperaPersonagem.arquivoSprite(EsperaPersonagem.GestoEspera.CRUZAR_BRACOS))
                            && "personagem_alongar.png".equals(
                                    EsperaPersonagem.arquivoSprite(EsperaPersonagem.GestoEspera.ALONGAR))
                            && "personagem_agachar.png".equals(
                                    EsperaPersonagem.arquivoSprite(EsperaPersonagem.GestoEspera.AGACHAR))
                            && EsperaPersonagem.arquivoSprite(EsperaPersonagem.GestoEspera.OLHAR_DIREITA) == null,
                    "espera 2.2.1: sprites de espera têm os nomes combinados");
            double[] trOlhar = EsperaPersonagem.transformacao(
                    EsperaPersonagem.GestoEspera.OLHAR_DIREITA, 0.5);
            double[] trAgachar = EsperaPersonagem.transformacao(
                    EsperaPersonagem.GestoEspera.AGACHAR, 0.5);
            conferir(trOlhar[0] > 0 && trOlhar[3] > 0 && trAgachar[1] < 1.0
                            && EsperaPersonagem.transformacao(
                                    EsperaPersonagem.GestoEspera.AGACHAR, 0)[1] == 1.0,
                    "espera 2.2.1: transformações suaves de olhar e agachar");
        }

        // ===== 2.2.2: correções da revisão do teste da 2.2.1 =====
        {
            // P0: toque rápido nunca vira toque longo (pausa)
            GestoToque g = new GestoToque(36);
            g.baixou(0, 100, 100);
            GestoToque.Fim fimRapido = g.soltou(120, 102, 101);
            conferir(fimRapido == GestoToque.Fim.TOQUE && !g.deveDispararLongo(700)
                            && !g.deveDispararLongo(5000),
                    "gesto 2.2.2: toque rápido abre o Mix e o aviso atrasado não pausa");
            boolean algumLongo = false;
            for (int i = 0; i < 20; i++) {
                long tg = i * 1000L;
                g.baixou(tg, 50, 50);
                g.moveu(53, 52);
                g.soltou(tg + 150, 53, 52);
                if (g.deveDispararLongo(tg + 620)) algumLongo = true;
            }
            conferir(!algumLongo, "gesto 2.2.2: 20 toques rápidos seguidos, nenhuma pausa");
            g.baixou(0, 100, 100);
            conferir(!g.deveDispararLongo(500) && g.deveDispararLongo(GestoToque.LONGO_MS)
                            && !g.deveDispararLongo(GestoToque.LONGO_MS + 100)
                            && g.soltou(900, 100, 100) == GestoToque.Fim.NADA,
                    "gesto 2.2.2: segurar parado pausa uma vez só e soltar não abre o Mix");
            g.baixou(0, 100, 100);
            g.moveu(200, 100);
            g.moveu(100, 100);
            conferir(!g.deveDispararLongo(800) && g.soltou(900, 100, 100) == GestoToque.Fim.ARRASTO,
                    "gesto 2.2.2: arrastar (mesmo voltando ao lugar) nunca pausa");
            g.baixou(0, 100, 100);
            g.cancelou();
            conferir(!g.deveDispararLongo(800), "gesto 2.2.2: gesto cancelado pelo sistema não pausa");
            g.baixou(0, 100, 100);
            conferir(g.soltou(450, 100, 100) == GestoToque.Fim.NADA && !g.deveDispararLongo(700),
                    "gesto 2.2.2: soltar no meio-termo não abre nem pausa");
        }

        // ----- 2.2.2: vigia de turno -----
        {
            VigiaTurno.Vigia v1 = new VigiaTurno.Vigia();
            for (long tt = 0; tt <= 3000; tt += 100) v1.nivelFalaUsuario(true, tt);
            conferir(!v1.turnoAberto() && v1.avaliar(9000) == VigiaTurno.Acao.NADA,
                    "vigia 2.2.2: barulho/nível sozinho nunca abre turno nem força o fim");

            VigiaTurno.Vigia v2 = new VigiaTurno.Vigia();
            v2.transcricaoUsuario("abre o video", 1000);
            for (long tt = 1000; tt <= 12000; tt += 100) v2.nivelFalaUsuario(true, tt);
            conferir(v2.avaliar(5400) == VigiaTurno.Acao.NADA
                            && v2.avaliar(5500) == VigiaTurno.Acao.FORCAR_FIM_TURNO
                            && v2.avaliar(10499) == VigiaTurno.Acao.NADA
                            && v2.avaliar(10500) == VigiaTurno.Acao.RECONECTAR,
                    "vigia 2.2.2: TV de fundo não segura o turno; transcrição parada 2,5 s fecha");

            VigiaTurno.Vigia v3 = new VigiaTurno.Vigia();
            boolean forcouFalando = false;
            for (long tt = 0; tt <= 10000; tt += 100) {
                if (tt % 800 == 0) v3.transcricaoUsuario("frase longa " + tt, tt);
                v3.nivelFalaUsuario(true, tt);
                if (v3.avaliar(tt) != VigiaTurno.Acao.NADA) forcouFalando = true;
            }
            conferir(!forcouFalando, "vigia 2.2.2: falando com transcrição chegando, nunca é cortado");

            VigiaTurno.Vigia v4 = new VigiaTurno.Vigia();
            v4.transcricaoUsuario("oi", 0);
            v4.nivelFalaUsuario(true, 500);
            v4.nivelFalaUsuario(false, 600);
            conferir(v4.avaliar(1199) == VigiaTurno.Acao.NADA
                            && v4.avaliar(3199) == VigiaTurno.Acao.NADA
                            && v4.avaliar(3200) == VigiaTurno.Acao.FORCAR_FIM_TURNO,
                    "vigia 2.2.2: parou de falar (700 ms) + 2 s sem resposta força o fim");
        }

        // ----- 2.2.2: protocolo -----
        {
            conferir(LiveProtocolo.montarFimAudio().equals("{\"realtimeInput\":{\"audioStreamEnd\":true}}"),
                    "protocolo 2.2.2: fim do turno forçado é audioStreamEnd (vale com VAD automático)");
            String setupMin = LiveProtocolo.montarSetup("modelo-x", "Charon", "persona", null, false);
            conferir(setupMin.contains("português do Brasil") && !setupMin.contains("languageCodes"),
                    "protocolo 2.2.2: setup mínimo sem languageCodes, idioma reforçado na instrução");
        }

        // ----- 2.2.2: interrupção em duas etapas e eco aprendido -----
        {
            Interrupcao.CorteSuave cs = new Interrupcao.CorteSuave();
            conferir(cs.disparou(1000, 860, 0.8) == Interrupcao.CorteSuave.Acao.ABAFAR
                            && cs.suspeitando()
                            && cs.disparou(1010, 900, 0.9) == Interrupcao.CorteSuave.Acao.NADA,
                    "corte 2.2.2: disparo abafa a voz (uma vez), não corta");
            conferir(cs.avaliar(1100, true, true) == Interrupcao.CorteSuave.Acao.NADA
                            && cs.avaliar(1310, true, true) == Interrupcao.CorteSuave.Acao.NADA
                            && cs.avaliar(1360, true, true) == Interrupcao.CorteSuave.Acao.CORTAR
                            && !cs.suspeitando(),
                    "corte 2.2.3: corta só com fala forte sustentada (450 ms + forte 250 ms)");
            Interrupcao.CorteSuave cs2 = new Interrupcao.CorteSuave();
            cs2.disparou(1000, 860, 0.8);
            conferir(cs2.avaliar(1200, false) == Interrupcao.CorteSuave.Acao.NADA
                            && cs2.avaliar(1899, false) == Interrupcao.CorteSuave.Acao.NADA
                            && cs2.avaliar(1900, false) == Interrupcao.CorteSuave.Acao.RESTAURAR
                            && Math.abs(cs2.razao() - 0.8) < 1e-9,
                    "corte 2.2.2: sem confirmação em 900 ms era eco: a voz volta");
            Interrupcao.CorteSuave cs3 = new Interrupcao.CorteSuave();
            cs3.disparou(1000, 860, 0.8);
            cs3.encerrar();
            conferir(!cs3.suspeitando() && cs3.avaliar(5000, false) == Interrupcao.CorteSuave.Acao.NADA,
                    "corte 2.2.2: confirmação do servidor encerra a suspeita");

            Interrupcao.Detector det222 = new Interrupcao.Detector();
            boolean disparouEco = false;
            for (long tt = 1000; tt <= 1400; tt += 32) {
                if (det222.alimentar(0.40, 0.5, true, tt, 0)) disparouEco = true;
            }
            double razaoEco = det222.razaoUltimoDisparo();
            det222.referencia().aprenderFalsoAlarme(razaoEco);
            boolean disparouDepois = false;
            for (long tt = 3000; tt <= 3600; tt += 32) {
                if (det222.alimentar(0.40, 0.5, true, tt, 0)) disparouDepois = true;
            }
            conferir(disparouEco && Math.abs(razaoEco - 0.8) < 0.01 && !disparouDepois,
                    "eco 2.2.2: falso alarme aprendido — o mesmo eco forte não corta de novo");
            boolean vozDele = false;
            for (long tt = 5000; tt <= 5400; tt += 32) {
                if (det222.alimentar(0.95, 0.5, true, tt, 0)) vozDele = true;
            }
            conferir(vozDele, "eco 2.2.2: depois de aprender, a voz dele por cima ainda interrompe");
        }

        // ----- 2.2.2: ganho do microfone congelado com o Mix falando -----
        {
            byte[] vozForte = new byte[1024];
            byte[] ecoFraco = new byte[1024];
            for (int i = 0; i < 512; i++) {
                short v = (short) (Math.sin(i * 0.3) * 8000);
                short e = (short) (Math.sin(i * 0.3) * 300);
                vozForte[2 * i] = (byte) v;
                vozForte[2 * i + 1] = (byte) (v >> 8);
                ecoFraco[2 * i] = (byte) e;
                ecoFraco[2 * i + 1] = (byte) (e >> 8);
            }
            AudioEntrada.Ganho gCong = new AudioEntrada.Ganho();
            for (int k = 0; k < 10; k++) gCong.aplicar(vozForte);
            double ganhoVoz = gCong.ganhoAtual();
            for (int k = 0; k < 60; k++) gCong.aplicar(ecoFraco, false);
            AudioEntrada.Ganho gLivre = new AudioEntrada.Ganho();
            for (int k = 0; k < 10; k++) gLivre.aplicar(vozForte);
            for (int k = 0; k < 60; k++) gLivre.aplicar(ecoFraco);
            conferir(gCong.ganhoAtual() == ganhoVoz && gLivre.ganhoAtual() > ganhoVoz * 3,
                    "ganho 2.2.2: congelado o eco não sobe o ganho (livre subiria, o erro da 2.2.1)");
            conferir(Math.abs(SaidaVoz.nivelBoca(vozForte) - (8000 / 32768.0 / Math.sqrt(2)) * 3.2) < 0.01
                            && SaidaVoz.nivelBoca(null) == 0,
                    "boca 2.2.2: nível da boca medido antes do ganho (RMS x 3,2)");
        }

        // ----- 2.2.3: fim do ciclo de interrupções falsas (teste 14/12 06:54) -----
        {
            // O eco sustenta "acima do eco" mas nunca fica FORTE com a
            // voz abafada: restaura no teto da suspeita, nunca corta.
            Interrupcao.CorteSuave csEco = new Interrupcao.CorteSuave();
            csEco.disparou(1000, 860, 0.6);
            boolean cortouEco = false;
            Interrupcao.CorteSuave.Acao ultimaEco = Interrupcao.CorteSuave.Acao.NADA;
            for (long tt = 1032; tt <= 2600; tt += 32) {
                ultimaEco = csEco.avaliar(tt, true, false);
                if (ultimaEco == Interrupcao.CorteSuave.Acao.CORTAR) cortouEco = true;
                if (ultimaEco == Interrupcao.CorteSuave.Acao.RESTAURAR) break;
            }
            conferir(!cortouEco && ultimaEco == Interrupcao.CorteSuave.Acao.RESTAURAR,
                    "eco 2.2.3: nível acima sem força nunca corta; restaura no teto da suspeita");
            // Fala forte que some no meio não confirma: o relógio da força zera.
            Interrupcao.CorteSuave csForte = new Interrupcao.CorteSuave();
            csForte.disparou(1000, 860, 0.9);
            conferir(csForte.avaliar(1100, true, true) == Interrupcao.CorteSuave.Acao.NADA
                            && csForte.avaliar(1250, true, false) == Interrupcao.CorteSuave.Acao.NADA
                            && csForte.avaliar(1400, true, true) == Interrupcao.CorteSuave.Acao.NADA
                            && csForte.avaliar(1660, true, true) == Interrupcao.CorteSuave.Acao.CORTAR,
                    "eco 2.2.3: força interrompida zera o relógio; forte contínuo corta");
            // Detector: troca de fonte reaprende o eco (não carrega o piso otimista).
            Interrupcao.Detector det223 = new Interrupcao.Detector();
            for (long tt = 1000; tt <= 3000; tt += 32) det223.alimentar(0.02, 0.5, true, tt, 0);
            double atenuacaoAec = det223.referencia().atenuacao();
            det223.trocarFonte();
            conferir(atenuacaoAec < 0.2
                            && det223.referencia().atenuacao() == Interrupcao.ATENUACAO_INICIAL,
                    "eco 2.2.3: trocar de fonte reaprende a atenuação do eco");
            // Forte: voz dele acima do eco da voz abafada; eco fraco não.
            conferir(det223.forte(0.30, 0.06) && !det223.forte(0.10, 0.06),
                    "eco 2.2.3: forte separa voz dele do eco da voz abafada");
            // Silêncio dele por 60 s simulados: eco proporcional nunca dispara
            // depois de aprendido (o teste do silêncio do roteiro).
            Interrupcao.Detector detSilencio = new Interrupcao.Detector();
            boolean disparouSilencio = false;
            for (long tt = 1000; tt <= 61000; tt += 32) {
                double saida = 0.5 + 0.2 * Math.sin(tt * 0.01);
                double micEco = saida * 0.55; // eco forte de fonte sem AEC
                if (detSilencio.alimentar(micEco, saida, true, tt, 0)) {
                    // disparo vira suspeita; sem força, restaura e aprende
                    detSilencio.referencia().aprenderFalsoAlarme(
                            detSilencio.razaoUltimoDisparo());
                    disparouSilencio = true;
                }
            }
            boolean disparouTarde = false;
            for (long tt = 62000; tt <= 70000; tt += 32) {
                double saida = 0.5 + 0.2 * Math.sin(tt * 0.01);
                if (detSilencio.alimentar(saida * 0.55, saida, true, tt, 0)) disparouTarde = true;
            }
            conferir(!disparouTarde,
                    "eco 2.2.3: silêncio dele — eco aprendido não dispara mais (60 s)");
            // Envio durante a suspeita vai atenuado (o servidor não confirma eco).
            conferir(FiltroEco.fatorEnvio(0.85, 0.5, true, true, true) == FiltroEco.FATOR_ECO
                            && FiltroEco.fatorEnvio(0.85, 0.5, true, true, false) == 1.0,
                    "eco 2.2.3: na suspeita o áudio vai atenuado; confirmado, vai cheio");
            // Fragmentos curtos de eco são eco; respostas dele não são.
            String falaMix = "Pronto, Rosielson, pode falar que eu tô ouvindo sim.";
            conferir(FiltroEco.ehEco("pode falar", falaMix, true, 500)
                            && FiltroEco.ehEco("tô ouvin", falaMix, true, 500)
                            && !FiltroEco.ehEco("sim", falaMix, true, 500)
                            && !FiltroEco.ehEco("que horas são", falaMix, true, 500)
                            && !FiltroEco.ehEco("para, outra coisa", falaMix, true, 500),
                    "eco 2.2.3: fragmento da própria fala é eco; fala dele não é");
            // Ganho: teto novo e teto menor com o Mix falando.
            AudioEntrada.Ganho g223 = new AudioEntrada.Ganho();
            byte[] blocoBaixo = new byte[1024];
            for (int i = 0; i < 512; i++) {
                short v = (short) (Math.sin(i * 0.3) * 650); // pico ~0,02
                blocoBaixo[2 * i] = (byte) v;
                blocoBaixo[2 * i + 1] = (byte) (v >> 8);
            }
            for (int k = 0; k < 40; k++) g223.aplicar(blocoBaixo);
            double picoFalando = AudioEntrada.nivelPico(g223.aplicar(blocoBaixo, false));
            conferir(g223.ganhoAtual() <= AudioEntrada.Ganho.GANHO_MAX
                            && picoFalando <= 0.02 * AudioEntrada.Ganho.GANHO_MAX_FALANDO + 0.02,
                    "ganho 2.2.3: teto 24x e, falando, o eco não passa de 20x");
            g223.reiniciar();
            conferir(g223.ganhoAtual() == 1.0, "ganho 2.2.3: reiniciar zera o ganho aprendido");
        }

        // ----- 2.2.3: medidor de voz pós-ganho -----
        {
            AudioEntrada.EstatisticasTurno st = new AudioEntrada.EstatisticasTurno();
            byte[] bruto = new byte[1024];
            byte[] comGanho = new byte[1024];
            for (int i = 0; i < 512; i++) {
                short b = (short) (Math.sin(i * 0.3) * 800);   // pico bruto ~0,024
                short g = (short) (Math.sin(i * 0.3) * 16000); // pico pós-ganho ~0,49
                bruto[2 * i] = (byte) b;
                bruto[2 * i + 1] = (byte) (b >> 8);
                comGanho[2 * i] = (byte) g;
                comGanho[2 * i + 1] = (byte) (g >> 8);
            }
            for (int k = 0; k < 5; k++) {
                st.registrar(bruto);
                st.registrarPosGanho(comGanho);
            }
            conferir(st.nivelVoz() > 0.2 && st.nivelVozBruto() == 0 && st.blocosVozPos() == 5,
                    "medidor 2.2.3: nivelVoz reflete a voz pós-ganho (não marca 0.000)");
            AudioEntrada.EstatisticasTurno stBaixa = new AudioEntrada.EstatisticasTurno();
            byte[] fraco = new byte[1024];
            for (int i = 0; i < 512; i++) {
                short b = (short) (Math.sin(i * 0.3) * 1600); // pico 0,049, RMS ~0,035
                fraco[2 * i] = (byte) b;
                fraco[2 * i + 1] = (byte) (b >> 8);
            }
            for (int k = 0; k < 5; k++) stBaixa.registrar(fraco);
            conferir(stBaixa.vozBaixa() == (stBaixa.nivelVozBruto() < 0.015),
                    "medidor 2.2.3: vozBaixa continua medindo o nível bruto do aparelho");
        }

        // ----- 2.2.3: aplicativo pelo pacote, sem adivinhar -----
        {
            conferir(IdentificadorApp.nomeAmigavel("com.instagram.android").equals("Instagram")
                            && IdentificadorApp.nomeAmigavel("com.whatsapp").equals("WhatsApp")
                            && IdentificadorApp.nomeAmigavel("com.google.android.youtube").equals("YouTube")
                            && IdentificadorApp.nomeAmigavel("").isEmpty()
                            && IdentificadorApp.nomeAmigavel(null).isEmpty()
                            && IdentificadorApp.nomeAmigavel("com.exemplo.meuapp", "Meu App").equals("Meu App"),
                    "app 2.2.3: pacote vira nome certo; sem pacote, nenhum chute");
            AcompanhamentoTela.Contexto gemini = AcompanhamentoTela.interpretarContexto(
                    "SENSIVEL: NAO\nAPP: YouTube\nTELA: vídeos\nELEMENTOS: vídeos em tela cheia",
                    1000);
            AcompanhamentoTela.Contexto fundido = IdentificadorApp.mesclar(
                    gemini, "com.instagram.android", null);
            conferir(fundido.aplicativo.equals("Instagram")
                            && fundido.tela.equals("vídeos"),
                    "app 2.2.3: pacote manda no nome (Instagram não vira YouTube)");
            AcompanhamentoTela.Contexto semPacote = IdentificadorApp.mesclar(gemini, "", null);
            conferir(semPacote.aplicativo.isEmpty()
                            && AcompanhamentoTela.resumoParaModelo(semPacote).contains("NÃO chute"),
                    "app 2.2.3: sem pacote o modelo é proibido de chutar o aplicativo");
            conferir(IdentificadorApp.instrucaoComApp("Instagram").contains("APP: Instagram"),
                    "app 2.2.3: instrução fixa o aplicativo conhecido");
            AcompanhamentoTela.Contexto vazio = new AcompanhamentoTela.Contexto();
            AcompanhamentoTela.Contexto sensivel = new AcompanhamentoTela.Contexto();
            sensivel.sensivel = true;
            conferir(!AcompanhamentoTela.contextoSubstituivel(vazio)
                            && AcompanhamentoTela.contextoSubstituivel(fundido)
                            && AcompanhamentoTela.contextoSubstituivel(sensivel),
                    "app 2.2.3: contexto vazio não apaga contexto bom; sensível substitui");
            conferir(AcompanhamentoTela.proximaEsperaCota(0) == 60_000
                            && AcompanhamentoTela.proximaEsperaCota(60_000) == 120_000
                            && AcompanhamentoTela.proximaEsperaCota(240_000) == 300_000
                            && AcompanhamentoTela.proximaEsperaCota(300_000) == 300_000
                            && !AcompanhamentoTela.podeAnalisarAposCota(1000, 2000)
                            && AcompanhamentoTela.podeAnalisarAposCota(2000, 2000),
                    "cota 2.2.3: backoff da análise dobra até 5 min e respeita o prazo");
        }

        // ----- 2.2.3: flutuante só fora do app (ordem dos estados) -----
        {
            conferir(!EstadoBolha.deveMostrarBolha(true, true, true, true)
                            && EstadoBolha.deveMostrarBolha(true, true, true, false)
                            && !EstadoBolha.deveMostrarBolha(true, true, false, false)
                            && !EstadoBolha.deveMostrarBolha(true, false, true, false),
                    "flutuante 2.2.3: aparece só fora do app, com permissão e modo ligado");
        }

        // ----- 2.2.2: foco por turno, colchão e nível que está tocando -----
        {
            conferir(SaidaVoz.PoliticaFoco.fatorPara(SaidaVoz.PoliticaFoco.Acao.REPEDIR)
                            == SaidaVoz.PoliticaFoco.FATOR_DUCK,
                    "foco 2.2.2: perda definitiva na fala continua abafada, sem mute");
            conferir(!SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(false, true, 5000)
                            && !SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(true, true, 299)
                            && SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(true, true, 300)
                            && !SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(true, false, 1499)
                            && SaidaVoz.PoliticaFoco.deveSoltarFocoTurno(true, false, 1500),
                    "foco 2.2.2: segura o turno inteiro; solta com turno completo +300 ms ou 1,5 s parado");
            conferir(SaidaVoz.PoliticaFoco.pedirFocoDeNovo(1000, 0)
                            && !SaidaVoz.PoliticaFoco.pedirFocoDeNovo(2999, 1000)
                            && SaidaVoz.PoliticaFoco.pedirFocoDeNovo(3000, 1000),
                    "foco 2.2.2: repede no máximo a cada 2 s");
            conferir(!SaidaVoz.PoliticaFoco.segurarEsgotado(1000, 6999)
                            && SaidaVoz.PoliticaFoco.segurarEsgotado(1000, 7000)
                            && !SaidaVoz.PoliticaFoco.segurarEsgotado(0, 99999),
                    "foco 2.2.2: fala segurada tem prazo de 6 s");

            SaidaVoz.Colchao col = new SaidaVoz.Colchao();
            int b100 = 100 * SaidaVoz.Colchao.BYTES_POR_MS;
            conferir(!col.podeTocar(b100, false, 0) && !col.podeTocar(b100 * 2, false, 100)
                            && col.podeTocar(b100 * 3, false, 150),
                    "colchão 2.2.2: começo do turno junta ~300 ms antes de tocar");
            conferir(col.podeTocar(10, false, 200), "colchão 2.2.2: depois de começar, toca direto");
            col.secou();
            conferir(!col.podeTocar(b100, false, 1000) && col.podeTocar(b100 * 2, false, 1010),
                    "colchão 2.2.2: depois de uma seca no meio, junta ~200 ms");
            col.novoTurno();
            conferir(col.podeTocar(b100, true, 5000), "colchão 2.2.2: turno completo toca o que tem");
            col.novoTurno();
            conferir(!col.podeTocar(48, false, 6000) && !col.podeTocar(48, false, 6449)
                            && col.podeTocar(48, false, 6450),
                    "colchão 2.2.2: nunca espera mais que 450 ms");
            col.novoTurno();
            conferir(!col.podeTocar(0, false, 7000), "colchão 2.2.2: fila vazia não toca");

            SaidaVoz.NivelTocando nt = new SaidaVoz.NivelTocando();
            nt.escreveu(960, 0.2, 0.4);
            nt.escreveu(960, 0.6, 0.9);
            conferir(nt.faltaTocar(1000) == 920 && Math.abs(nt.nivelEm(0) - 0.2) < 1e-9
                            && Math.abs(nt.nivelEcoEm(100) - 0.4) < 1e-9,
                    "nível 2.2.2: o pedaço escrito primeiro é o que soa primeiro");
            conferir(Math.abs(nt.nivelEm(960) - 0.6) < 1e-9 && Math.abs(nt.nivelEcoEm(1500) - 0.9) < 1e-9
                            && !nt.tocouTudo(1500),
                    "nível 2.2.2: a boca e o eco seguem a posição de reprodução");
            conferir(nt.nivelEm(1920) == 0 && nt.tocouTudo(1920), "nível 2.2.2: tudo tocado = boca fecha");
            nt.escreveu(960, 0.5, 0.5);
            nt.reiniciar();
            conferir(nt.tocouTudo(0) && nt.nivelEm(0) == 0, "nível 2.2.2: corte (flush) zera junto");
        }

        // ----- 2.2.2: privacidade do registro, pausa com nome, apontar -----
        {
            String resumoPriv = Privacidade.resumo("Mix, abre o vídeo do Vasco");
            conferir(resumoPriv.equals("[6 palavras, 26 caracteres]") && !resumoPriv.contains("Vasco")
                            && Privacidade.resumo(null).equals("[vazio]")
                            && Privacidade.resumo("   ").equals("[vazio]")
                            && Privacidade.resumo("oi").equals("[1 palavra, 2 caracteres]"),
                    "privacidade 2.2.2: o registro guarda só o tamanho do que foi falado");

            conferir(!Conversa.querPausarExplicito("fica quieto", "fica quieto".split(" "), false, true)
                            && !Conversa.querPausarExplicito("pausa", "pausa".split(" "), false, true)
                            && Conversa.querPausarExplicito("mix fica quieto",
                                    "mix fica quieto".split(" "), true, false)
                            && Conversa.querPausarExplicito("mix pausa", "mix pausa".split(" "), true, true),
                    "pausa 2.2.2: só com o nome (\"Mix, pausa\"); janela aberta sozinha não pausa");
            conferir(Conversa.gatilhoPausa("mix fica quieto", "mix fica quieto".split(" ")).equals("fica quieto")
                            && Conversa.gatilhoPausa("mix pausa", "mix pausa".split(" ")).equals("pausa")
                            && Conversa.gatilhoPausa("abre o video", "abre o video".split(" ")).isEmpty(),
                    "pausa 2.2.2: o registro diz o motivo (gatilho) sem gravar a frase");

            EstadoBolha.definirExecutorApontamento(null);
            List<ApontarTela.Ponto> pts = new ArrayList<>();
            ApontarTela.Ponto pt = new ApontarTela.Ponto();
            pt.x = 0.5;
            pt.y = 0.5;
            pts.add(pt);
            long agoraAp = System.currentTimeMillis();
            EstadoBolha.apontar(pts);
            conferir(EstadoBolha.tirarPendente(agoraAp + 100) == pts
                            && EstadoBolha.tirarPendente(agoraAp + 200) == null,
                    "apontar 2.2.2: pontos sem o personagem de pé ficam guardados (uma vez)");
            EstadoBolha.apontar(pts);
            conferir(EstadoBolha.tirarPendente(System.currentTimeMillis()
                            + EstadoBolha.VALIDADE_PENDENTE_MS + 1000) == null,
                    "apontar 2.2.2: pontos guardados vencem em 8 s");
            final List<Integer> recebidos = new ArrayList<>();
            EstadoBolha.apontar(pts);
            EstadoBolha.definirExecutorApontamento(new EstadoBolha.ExecutorApontamento() {
                @Override public void apontar(List<ApontarTela.Ponto> p) { recebidos.add(p.size()); }
                @Override public void cancelar() {}
            });
            conferir(recebidos.size() == 1 && recebidos.get(0) == 1,
                    "apontar 2.2.2: quando o personagem aparece, os pontos guardados saem");
            EstadoBolha.definirExecutorApontamento(null);
            EstadoBolha.cancelarApontamento();
        }

        System.out.println(falhas == 0 ? "TODOS OS TESTES PASSARAM" : falhas + " FALHAS");
        if (falhas > 0) System.exit(1);
    }
}
