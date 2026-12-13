"""Testes do TOP 5: tela, ditado em qualquer janela, projeto, lembretes e ativacao."""

from __future__ import annotations

from datetime import datetime
from pathlib import Path

import pytest

from jarvis.assistants.ativacao import PortaoAtivacao
from jarvis.config import Settings
from jarvis.os_integration import windows
from jarvis.os_integration.captura import png_de_bgra
from jarvis.tools import rotina_tools
from jarvis.tools.dev_tools import DevTools
from jarvis.tools.rotina_tools import RotinaTools, parse_quando
from jarvis.tools.screen_tools import ScreenTools, janela_sensivel

# ---------------------------------------------------------- palavra de ativacao
def test_portao_so_executa_quando_chamado() -> None:
    agora = [100.0]
    portao = PortaoAtivacao("jarvis", filtro_ligado=True, clock=lambda: agora[0])
    portao.ligar_filtro()
    assert portao.pode_executar("open_app") is True  # janela inicial da sessao
    agora[0] += 120.0
    assert portao.pode_executar("open_app") is False  # fala de fundo nao e comando
    assert portao.ouvir("a tv esta falando sozinha") is False
    assert portao.ouvir("Jarvis, abre o CapCut") is True
    assert portao.pode_executar("open_app") is True
    agora[0] += 30.0  # dentro da janela de conversa
    assert portao.pode_executar("open_app") is True


def test_nao_perturbe_bloqueia_e_volta() -> None:
    portao = PortaoAtivacao("jarvis", filtro_ligado=True)
    portao.ligar_filtro()
    portao.definir_nao_perturbe(True)
    assert portao.pode_executar("open_app") is False
    assert portao.pode_executar("set_do_not_disturb") is True  # saida sempre livre
    assert portao.estado_visual() == "dnd"
    portao.definir_nao_perturbe(False)
    assert portao.pode_executar("open_app") is True


def test_palavra_configuravel() -> None:
    portao = PortaoAtivacao("computador", filtro_ligado=True)
    portao.ligar_filtro()
    portao._ultima_chamada = float("-inf")
    assert portao.ouvir("jarvis, abre") is False
    assert portao.ouvir("computador, abre") is True


# ------------------------------------------------------------------- lembretes
def test_parse_quando_falado() -> None:
    agora = datetime(2026, 12, 13, 15, 0)  # domingo
    assert parse_quando("em 20 minutos", agora) == datetime(2026, 12, 13, 15, 20)
    assert parse_quando("amanha as 9", agora) == datetime(2026, 12, 14, 9, 0)
    assert parse_quando("hoje as 18:30", agora) == datetime(2026, 12, 13, 18, 30)
    assert parse_quando("segunda as 9", agora) == datetime(2026, 12, 14, 9, 0)
    assert parse_quando("as 9", agora) == datetime(2026, 12, 14, 9, 0)  # ja passou
    assert parse_quando("depois", agora) is None


def test_lembrete_cria_lista_cancela(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(rotina_tools, "pasta_usuario", lambda: tmp_path)
    tools = RotinaTools(Settings(api_key="teste"), PortaoAtivacao())
    resposta = tools.set_reminder("postar o story", "amanha as 9")
    assert "Anotado" in resposta and "postar o story" in resposta
    assert "postar o story" in tools.list_reminders()
    assert "cancelei 1" in tools.cancel_reminder("story")
    assert "nao tem lembrete" in tools.list_reminders()
    assert "Nao entendi a hora" in tools.set_reminder("x", "depois")


# ------------------------------------------------------------------------ tela
def test_png_de_bgra_valido() -> None:
    png = png_de_bgra(2, 2, bytes(16))
    assert png.startswith(b"\x89PNG\r\n\x1a\n")


def test_janela_sensivel() -> None:
    assert janela_sensivel("Caixa - Internet Banking", "chrome.exe") is True
    assert janela_sensivel("Instagram", "chrome.exe") is False


def test_ler_tela_bloqueia_janela_sensivel_sem_clique(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", True)
    monkeypatch.setattr(
        windows,
        "janela_em_foco",
        lambda: windows.Window(process="chrome.exe", title="Banco - senha", hwnd=1),
    )
    tools = ScreenTools(
        Settings(api_key="teste"),
        confirm=lambda titulo, msg: False,
        capturar=lambda: b"png",
        visao=lambda png, pergunta: "nunca deveria ler",
    )
    assert "sensivel" in tools.read_screen()


def test_ler_tela_comum(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", True)
    monkeypatch.setattr(
        windows,
        "janela_em_foco",
        lambda: windows.Window(process="chrome.exe", title="Instagram", hwnd=1),
    )
    tools = ScreenTools(
        Settings(api_key="teste"),
        confirm=lambda titulo, msg: True,
        capturar=lambda: b"png",
        visao=lambda png, pergunta: "Tem 3 comentarios novos no Reel.",
    )
    assert "comentarios" in tools.read_screen("o que tem de novo?")


# --------------------------------------------------------- ditado em qualquer janela
def test_ditar_em_conversa_pede_confirmacao(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", True)
    monkeypatch.setattr(
        windows,
        "janela_em_foco",
        lambda: windows.Window(process="chrome.exe", title="WhatsApp Web", hwnd=1),
    )
    digitados: list[str] = []
    monkeypatch.setattr(windows, "type_text", digitados.append)
    tools = DevTools(Settings(api_key="teste"), confirm=lambda t, m: True)
    resposta = tools.dev_type_here("oi, tudo bem?")
    assert "Posso digitar?" in resposta and not digitados
    resposta = tools.dev_type_here("oi, tudo bem?", confirmar=True)
    assert "Digitei" in resposta and digitados == ["oi, tudo bem?"]


def test_ditar_em_janela_comum_direto(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(windows, "IS_WINDOWS", True)
    monkeypatch.setattr(
        windows,
        "janela_em_foco",
        lambda: windows.Window(process="Code.exe", title="operador.html", hwnd=1),
    )
    digitados: list[str] = []
    monkeypatch.setattr(windows, "type_text", digitados.append)
    tools = DevTools(Settings(api_key="teste"), confirm=lambda t, m: True)
    assert "Digitei" in tools.dev_type_here("const x = 1")
    assert digitados == ["const x = 1"]
