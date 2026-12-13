"""Testes das ferramentas de programacao (tools/dev_tools.py) da versao Rosielson.

Sem Windows de verdade: as funcoes nativas sao substituidas por dublês e nenhum script
PowerShell roda aqui. O que se testa e o contrato: lista fechada de comandos, confirmacao
obrigatoria para publicar, resumo falavel da saida e o estado do ditado.
"""

from __future__ import annotations

from pathlib import Path

import pytest

from jarvis.config import Settings
from jarvis.os_integration import windows
from jarvis.tools import dev_tools
from jarvis.tools.app_tools import APPS
from jarvis.tools.dev_tools import DevTools, _resumir_saida


@pytest.fixture
def settings(tmp_path: Path) -> Settings:
    projeto = tmp_path / "PainelChamada"
    projeto.mkdir()
    return Settings(
        api_key="x",
        project_root=tmp_path,
        dev_project_path=str(projeto),
        dev_jdk_path=str(tmp_path / "jdk17"),
    )


@pytest.fixture
def no_windows(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", True)


def test_capcut_na_lista_de_apps() -> None:
    assert APPS["capcut"] == ("CapCut", ("CapCut.exe",))


def test_resumo_pega_a_linha_jarvis_result() -> None:
    saida = "ruido\nJARVIS_RESULT: APK versao 2.0.18 gerado.\nmais ruido"
    assert _resumir_saida(saida, 0) == "APK versao 2.0.18 gerado."


def test_resumo_de_erro_usa_o_ultimo_detalhe() -> None:
    saida = "JARVIS_DETALHE: primeiro\nJARVIS_DETALHE: ultimo problema"
    assert _resumir_saida(saida, 1) == "Nao deu certo: ultimo problema"


def test_resumo_sem_marcador_e_sem_erro() -> None:
    assert _resumir_saida("saida qualquer", 0) == "Pronto, terminou sem erro."


def test_publicar_sem_confirmacao_de_voz_nao_roda(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    rodou: list[str] = []
    monkeypatch.setattr(
        DevTools, "_rodar_script", lambda self, comando: rodou.append(comando) or "rodou"
    )
    tools = DevTools(settings, confirm=lambda t, m: True)
    resposta = tools.dev_publish_apk()
    assert resposta.startswith("CONFIRMACAO_NECESSARIA")
    assert rodou == []


def test_publicar_com_voz_mas_sem_clique_nao_roda(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    rodou: list[str] = []
    monkeypatch.setattr(
        DevTools, "_rodar_script", lambda self, comando: rodou.append(comando) or "rodou"
    )
    tools = DevTools(settings, confirm=lambda t, m: False)
    assert tools.dev_publish_apk(confirmar=True) == dev_tools.MSG_PUBLICAR_CANCELADO
    assert rodou == []


def test_publicar_com_as_duas_confirmacoes_roda(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    rodou: list[str] = []
    monkeypatch.setattr(
        DevTools, "_rodar_script", lambda self, comando: rodou.append(comando) or "publicado"
    )
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert tools.dev_publish_apk(confirmar=True) == "publicado"
    assert rodou == ["publicar_apk"]


def test_fora_do_windows_recusa(settings: Settings, monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", False)
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert tools.dev_build_apk() == dev_tools.ONLY_WINDOWS
    assert tools.dev_type_text("ola") == dev_tools.ONLY_WINDOWS


def test_script_ausente_avisa(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(dev_tools, "_achar_script", lambda settings, comando: None)
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert tools.dev_build_apk() == dev_tools.MSG_SEM_SCRIPT


def test_ditado_liga_e_desliga_uma_vez(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    apertos: list[str] = []
    monkeypatch.setattr(windows, "press_win_h", lambda: apertos.append("win+h"))
    monkeypatch.setattr(windows, "list_windows", lambda *a, **k: [])
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert "Ditado ligado" in tools.dev_start_dictation()
    assert "ja esta ligado" in tools.dev_start_dictation()
    assert tools.dev_stop_dictation() == "Ditado desligado."
    assert "ja esta desligado" in tools.dev_stop_dictation()
    assert apertos == ["win+h", "win+h"]


def test_ditar_texto_digita_e_respeita_limites(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    digitados: list[str] = []
    monkeypatch.setattr(windows, "type_text", digitados.append)
    monkeypatch.setattr(windows, "list_windows", lambda *a, **k: [])
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert "Digitei" in tools.dev_type_text("const x = 1;")
    assert digitados == ["const x = 1;"]
    assert "Nao ouvi" in tools.dev_type_text("   ")
    assert "longo demais" in tools.dev_type_text("a" * (dev_tools.MAX_TEXTO_DITADO + 1))
    assert digitados == ["const x = 1;"]


def test_scripts_existem_no_pacote() -> None:
    pasta = Path(dev_tools.__file__).resolve().parent.parent / "scripts_rosielson"
    for nome in dev_tools.SCRIPTS.values():
        assert (pasta / nome).is_file(), nome


# ------------------------------------------------------------- auto-atualizacao
@pytest.fixture
def pasta_jarvis(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Path:
    pasta = tmp_path / "jarvis-rosielson"
    (pasta / "src" / "jarvis").mkdir(parents=True)
    (pasta / "pyproject.toml").write_text("[project]\n", encoding="utf-8")
    monkeypatch.setattr(dev_tools, "_pasta_jarvis", lambda settings: pasta)
    return pasta


def test_marcadores_da_atualizacao() -> None:
    saida = "ruido\nJARVIS_REINICIAR: sim\nJARVIS_NOVO_EXE: C:\\dist\\Jarvis.exe\n"
    marcadores = dev_tools._marcadores_atualizacao(saida)
    assert marcadores == {"reiniciar": "sim", "novo_exe": "C:\\dist\\Jarvis.exe"}


def test_se_atualizar_ja_atualizado_nao_pede_confirmacao(
    settings: Settings, no_windows: None, pasta_jarvis: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(
        DevTools,
        "_preparar_atualizacao",
        lambda self, pasta: {
            "resultado": "Ja estou atualizado, Rosielson. Nada novo no GitHub nem na pasta.",
            "reiniciar": "nao",
        },
    )
    reiniciou: list[bool] = []
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: reiniciou.append(True))
    assert "Ja estou atualizado" in tools.dev_self_update()
    assert reiniciou == []


def test_se_atualizar_falha_no_pull_mantem_versao_atual(
    settings: Settings, no_windows: None, pasta_jarvis: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(
        DevTools,
        "_preparar_atualizacao",
        lambda self, pasta: {
            "resultado": "Nao consegui baixar do GitHub agora e a pasta nao tem nada novo. "
            "Continuo na versao atual.",
            "reiniciar": "nao",
        },
    )
    reiniciou: list[bool] = []
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: reiniciou.append(True))
    resposta = tools.dev_self_update(confirmar=True)
    assert "Continuo na versao atual" in resposta
    assert reiniciou == []


def test_se_atualizar_sem_sim_nao_reinicia(
    settings: Settings, no_windows: None, pasta_jarvis: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(
        DevTools,
        "_preparar_atualizacao",
        lambda self, pasta: {"resultado": "Atualizacao pronta.", "reiniciar": "sim"},
    )
    lancou: list[bool] = []
    monkeypatch.setattr(
        DevTools, "_lancar_reiniciador", lambda self, pasta, preparo: lancou.append(True) or True
    )
    reiniciou: list[bool] = []
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: reiniciou.append(True))
    assert tools.dev_self_update().startswith("CONFIRMACAO_NECESSARIA")
    assert lancou == []
    assert reiniciou == []


def test_se_atualizar_com_sim_reinicia(
    settings: Settings, no_windows: None, pasta_jarvis: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(
        DevTools,
        "_preparar_atualizacao",
        lambda self, pasta: {"resultado": "Atualizacao pronta.", "reiniciar": "sim"},
    )
    lancou: list[bool] = []
    monkeypatch.setattr(
        DevTools, "_lancar_reiniciador", lambda self, pasta, preparo: lancou.append(True) or True
    )
    reiniciou: list[bool] = []
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: reiniciou.append(True))
    assert tools.dev_self_update(confirmar=True) == dev_tools.MSG_REINICIANDO
    assert lancou == [True]
    assert reiniciou == [True]


def test_se_atualizar_sem_pasta_avisa(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(dev_tools, "_pasta_jarvis", lambda settings: None)
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: None)
    assert tools.dev_self_update(confirmar=True) == dev_tools.MSG_SEM_PASTA_JARVIS


def test_se_atualizar_fora_do_windows_recusa(
    settings: Settings, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", False)
    tools = DevTools(settings, confirm=lambda t, m: True, reiniciar=lambda: None)
    assert tools.dev_self_update(confirmar=True) == dev_tools.ONLY_WINDOWS


# ------------------------------------------------- pedidos de comando novo
@pytest.fixture
def pasta_usuario_tmp(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Path:
    pasta = tmp_path / "dados-jarvis"
    monkeypatch.setattr(dev_tools, "pasta_usuario", lambda: pasta)
    return pasta


def test_pedido_nao_atendido_e_registrado(
    settings: Settings, pasta_usuario_tmp: Path
) -> None:
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert "Anotei" in tools.log_unknown_request("manda um zap pro motorista")
    conteudo = (pasta_usuario_tmp / dev_tools.ARQUIVO_PEDIDOS).read_text(encoding="utf-8")
    assert "manda um zap pro motorista" in conteudo
    assert "Nao entendi" in tools.log_unknown_request("   ")


def test_aprende_isso_salva_especificacao(
    settings: Settings, pasta_usuario_tmp: Path
) -> None:
    tools = DevTools(settings, confirm=lambda t, m: True)
    resposta = tools.save_command_request(
        "manda o relatorio pra loja",
        "gerar o relatorio de entregas do dia e deixar pronto para enviar",
        "confirmar por voz antes de gerar",
    )
    assert "Pedido salvo" in resposta
    arquivos = list((pasta_usuario_tmp / dev_tools.PASTA_PEDIDOS_COMANDO).glob("*.md"))
    assert len(arquivos) == 1
    conteudo = arquivos[0].read_text(encoding="utf-8")
    assert "manda o relatorio pra loja" in conteudo
    assert "confirmar por voz antes de gerar" in conteudo
    assert "se atualiza" in conteudo
    assert "Preciso da frase" in tools.save_command_request("", "")


def test_persona_tem_fluxo_de_comando_inexistente() -> None:
    from jarvis.persona import build_system_prompt

    prompt = build_system_prompt({}, ["VS Code"])
    assert "ainda nao existe" in prompt
    assert "log_unknown_request" in prompt
    assert "save_command_request" in prompt
    assert "dev_self_update" in prompt
    assert "dev_call_claude" in prompt
    assert "Deixa comigo" in prompt


# ----------------------------------------------------------- chamar a Muse
def test_chamar_claude_abre_e_envia(
    settings: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    abertos: list[str] = []
    digitados: list[str] = []
    enters: list[bool] = []
    monkeypatch.setattr(windows, "open_with_shell", abertos.append)
    monkeypatch.setattr(dev_tools, "_dormir", lambda segundos: None)
    monkeypatch.setattr(windows, "list_windows", lambda *a, **k: [])
    monkeypatch.setattr(windows, "type_text", digitados.append)
    monkeypatch.setattr(windows, "press_enter", lambda: enters.append(True))
    tools = DevTools(settings, confirm=lambda t, m: True)
    assert "Abri a Muse" in tools.dev_call_claude()
    assert abertos == [settings.dev_claude_url]
    assert digitados == []
    assert "Mandei pra Muse" in tools.dev_call_claude("cria um comando novo\npra mim")
    assert digitados == ["cria um comando novo pra mim"]
    assert enters == [True]


def test_comandos_aprendidos_compara_e_consome(
    pasta_usuario_tmp: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    dev_tools.registrar_comandos_antes()
    assert dev_tools.comandos_aprendidos() == []
    dev_tools.registrar_comandos_antes()
    arquivo = pasta_usuario_tmp / dev_tools.ARQUIVO_COMANDOS_ANTES
    import json

    dados = json.loads(arquivo.read_text(encoding="utf-8"))
    dados["comandos"] = dados["comandos"][:-1]  # finge que o ultimo comando e novo
    arquivo.write_text(json.dumps(dados), encoding="utf-8")
    aprendidos = dev_tools.comandos_aprendidos()
    assert aprendidos == [dev_tools._nomes_comandos_atuais()[-1]]
    assert dev_tools.comandos_aprendidos() == []  # registro consumido


# ----------------------------------------------------------- editar video
@pytest.fixture
def pasta_videos(tmp_path: Path) -> Settings:
    entrada = tmp_path / "Videos-DSL" / "entrada"
    entrada.mkdir(parents=True)
    return Settings(
        api_key="x",
        project_root=tmp_path,
        dev_project_path=str(tmp_path / "PainelChamada"),
        dev_videos_path=str(entrada),
    )


def test_editar_video_sem_video_avisa(
    pasta_videos: Settings, no_windows: None
) -> None:
    tools = DevTools(pasta_videos, confirm=lambda t, m: True)
    assert "Nao achei video" in tools.dev_edit_video("tira as pausas")


def test_editar_video_envia_e_registra(
    pasta_videos: Settings,
    no_windows: None,
    pasta_usuario_tmp: Path,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    entrada = Path(pasta_videos.dev_videos_path)
    (entrada / "pc699.mp4").write_bytes(b"video")
    enviadas: list[str] = []
    monkeypatch.setattr(
        DevTools,
        "dev_call_claude",
        lambda self, mensagem="": enviadas.append(mensagem) or "Mandei pra Muse.",
    )
    tools = DevTools(pasta_videos, confirm=lambda t, m: True)
    resposta = tools.dev_video_send_claude("melhora a voz e a imagem")
    assert "pc699.mp4" in resposta
    assert "melhora a voz e a imagem" in enviadas[0]
    assert (pasta_usuario_tmp / dev_tools.ARQUIVO_VIDEO_PEDIDO).is_file()


def test_status_video_pronto_abre_resultado(
    pasta_videos: Settings,
    no_windows: None,
    pasta_usuario_tmp: Path,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    import json
    import time

    entrada = Path(pasta_videos.dev_videos_path)
    (entrada / "pc699.mp4").write_bytes(b"video")
    monkeypatch.setattr(
        DevTools, "dev_call_claude", lambda self, mensagem="": "Mandei pra Muse."
    )
    tools = DevTools(pasta_videos, confirm=lambda t, m: True)
    tools.dev_video_send_claude("melhora a voz")
    assert "Ainda editando" in tools.dev_video_status()

    prontos = entrada.parent / "prontos"
    prontos.mkdir()
    time.sleep(0.02)
    (prontos / "pc699-editado.mp4").write_bytes(b"pronto")
    (prontos / "pc699-editado.txt").write_text("Pausas removidas e legenda aplicada.")
    abertos: list[object] = []
    monkeypatch.setattr(windows, "open_with_shell", abertos.append)
    resposta = tools.dev_video_status()
    assert "Video pronto" in resposta
    assert "Pausas removidas" in resposta
    assert abertos and "pc699-editado.mp4" in str(abertos[0])
    assert "Nao tem pedido" in tools.dev_video_status()


# --------------------------------------------------- editor de video local
def test_parse_tempo_falado() -> None:
    assert dev_tools.parse_tempo("10") == 10.0
    assert dev_tools.parse_tempo("20 segundos") == 20.0
    assert dev_tools.parse_tempo("1:20") == 80.0
    assert dev_tools.parse_tempo("1 minuto e 20") == 80.0
    assert dev_tools.parse_tempo("2 minutos") == 120.0
    assert dev_tools.parse_tempo("01:02:03") == 3723.0
    with pytest.raises(ValueError):
        dev_tools.parse_tempo("abc")


def test_segmentos_manter_com_margem() -> None:
    silencios = [(2.0, 4.0), (8.0, 9.0)]
    segmentos = dev_tools.segmentos_manter(silencios, 12.0, margem=0.15)
    assert segmentos[0] == (0.0, 2.15)
    assert segmentos[1][0] == pytest.approx(3.85)
    assert segmentos[-1][1] == 12.0
    filtro = dev_tools.filtro_cortes(segmentos)
    assert "concat=n=3" in filtro


def test_parse_silencedetect() -> None:
    saida = "silence_start: 2.5\nsilence_end: 4.0 | silence_duration: 1.5\n"
    assert dev_tools.parse_silencedetect(saida) == [(2.5, 4.0)]


def test_comandos_ffmpeg_montados() -> None:
    corte = dev_tools.comando_corte("ffmpeg", Path("a.mp4"), Path("b.mp4"), 10.0, 20.0)
    assert corte[:3] == ["ffmpeg", "-y", "-ss"] and "10.000" in corte
    audio = dev_tools.comando_audio("ffmpeg", Path("a.mp4"), Path("b.mp4"))
    assert any("loudnorm" in parte for parte in audio)
    previa = dev_tools.comando_previa("ffmpeg", Path("a.mp4"), Path("b.mp4"))
    assert any("faststart" in parte for parte in previa)
    juntar = dev_tools.comando_juntar("ffmpeg", [Path("1.mp4"), Path("2.mp4")], Path("s.mp4"))
    assert any("concat=n=2" in parte for parte in juntar)


def test_legenda_ass_karaoke_amarela() -> None:
    ass = dev_tools.gerar_ass([(0.0, 0.4, "Ola"), (0.4, 0.9, "mundo")])
    assert "\\k40" in ass and "\\k50" in ass
    assert "&H0000FFFF" in ass  # amarelo
    assert "Dialogue: 0,0:00:00.00" in ass


def test_tirar_pausas_fluxo_com_ffmpeg_falso(
    pasta_videos: Settings, no_windows: None, monkeypatch: pytest.MonkeyPatch
) -> None:
    entrada = Path(pasta_videos.dev_videos_path)
    (entrada / "video.mp4").write_bytes(b"video")
    monkeypatch.setattr(DevTools, "_achar_ffmpeg", lambda self: "ffmpeg")
    monkeypatch.setattr(DevTools, "_duracao", lambda self, ffmpeg, video: 10.0)
    chamadas: list[list[str]] = []

    def executar_falso(self: DevTools, args: list[str], timeout: float) -> tuple[int, str]:
        chamadas.append(args)
        if "silencedetect" in " ".join(args):
            return 0, "silence_start: 3.0\nsilence_end: 5.0\n"
        Path(args[-1]).write_bytes(b"editado")
        return 0, ""

    monkeypatch.setattr(DevTools, "_executar", executar_falso)
    abertos: list[object] = []
    monkeypatch.setattr(windows, "open_with_shell", abertos.append)
    tools = DevTools(pasta_videos, confirm=lambda t, m: True)
    resposta = tools.dev_video_remove_pauses()
    assert "tirei as pausas" in resposta
    assert abertos and "sem-pausas" in str(abertos[0])
    assert (entrada / "video.mp4").read_bytes() == b"video"  # original intacto


def test_cortar_tempos_invalidos(pasta_videos: Settings, no_windows: None) -> None:
    tools = DevTools(pasta_videos, confirm=lambda t, m: True)
    assert "Nao entendi os tempos" in tools.dev_video_cut("abc", "20")
    assert "maior que o inicial" in tools.dev_video_cut("20", "10")
