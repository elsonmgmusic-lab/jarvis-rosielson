"""Testes da personalidade (persona.py) e da coerencia com a lista fechada de ferramentas.

Versao do Rosielson: tom direto, chama ele pelo nome (padrao "Rosielson"), pronuncia
DSL/CNPJ letra por letra e conhece os comandos fixos de programacao.
"""

from __future__ import annotations

import re
from pathlib import Path

from jarvis.config import Settings
from jarvis.persona import build_system_prompt
from jarvis.tools import ToolRegistry

FOLDERS = {"area de trabalho": Path("/casa/Desktop")}


def test_persona_sem_nome_usa_rosielson() -> None:
    texto = build_system_prompt(FOLDERS, ["calculadora"])
    assert "assistente pessoal de Rosielson" in texto
    assert "Chama o usuario de\nRosielson" in texto or "Chama o usuario de Rosielson" in texto
    assert '"senhor"' not in texto


def test_persona_com_nome() -> None:
    texto = build_system_prompt(FOLDERS, ["calculadora"], user_name="  Carlos   Silva ")
    assert "assistente pessoal de Carlos Silva" in texto
    assert "Carlos" in texto


def test_persona_nome_so_com_espacos_usa_padrao() -> None:
    assert "assistente pessoal de Rosielson" in build_system_prompt(FOLDERS, [], user_name="   ")


def test_persona_pronuncia_e_contexto() -> None:
    texto = build_system_prompt(FOLDERS, ["calculadora"])
    assert "de-esse-ele" in texto
    assert "ce-ene-pe-jota" in texto
    assert "DSL Distribuidora" in texto
    assert "Lanmix" in texto
    assert "Assistencia UNI" in texto


def test_persona_publicar_exige_confirmacao() -> None:
    texto = build_system_prompt(FOLDERS, ["calculadora"])
    assert "dev_publish_apk" in texto
    assert "Confirma publicar o APK" in texto


def test_persona_lista_pastas_e_apps() -> None:
    texto = build_system_prompt(FOLDERS, ["calculadora", "paint"])
    assert "area de trabalho:" in texto
    assert "calculadora, paint" in texto


def test_ferramentas_citadas_existem_no_registry(tmp_path: Path) -> None:
    registry = ToolRegistry(
        Settings(api_key="x", project_root=tmp_path), confirm=lambda t, m: False
    )
    texto = build_system_prompt(registry.guard.user_folders(), registry.app_names)
    citadas = set(re.findall(r"\b[a-z]+(?:_[a-z]+)+\b", texto))
    assert citadas, "a persona deveria citar ferramentas pelo nome"
    assert citadas <= set(registry.names)


def test_persona_exige_portugues_do_brasil(tmp_path) -> None:
    from jarvis.persona import build_system_prompt

    prompt = build_system_prompt({"area de trabalho": tmp_path}, ["calculadora"])
    assert "portugues do BRASIL" in prompt
    assert "vosso" in prompt  # citado como proibido
