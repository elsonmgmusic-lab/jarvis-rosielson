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
