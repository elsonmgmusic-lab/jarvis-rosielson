"""Rotina: lembretes por voz, modo nao perturbe e palavra de ativacao.

Lembrete e so aviso falado na hora marcada: nunca executa acao sozinho. Os lembretes
ficam em ``lembretes.json`` na pasta de dados do usuario e sobrevivem a reinicio.
Quem avisa na hora e a sessao de voz (live_assistant pergunta a esta lista).
"""

from __future__ import annotations

import json
import logging
import re
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

from jarvis.assistants.ativacao import PortaoAtivacao
from jarvis.config import Settings, pasta_usuario
from jarvis.ui import preferencias

logger = logging.getLogger(__name__)

ARQUIVO_LEMBRETES = "lembretes.json"
MAX_TEXTO = 300
DIAS_SEMANA = {
    "segunda": 0, "terca": 1, "quarta": 2, "quinta": 3,
    "sexta": 4, "sabado": 5, "domingo": 6,
}
MESES = [
    "janeiro", "fevereiro", "marco", "abril", "maio", "junho", "julho",
    "agosto", "setembro", "outubro", "novembro", "dezembro",
]


def _sem_acento(texto: str) -> str:
    import unicodedata

    return unicodedata.normalize("NFKD", texto).encode("ascii", "ignore").decode().lower()


def parse_quando(texto: str, agora: datetime | None = None) -> datetime | None:
    """Entende hora falada: "em 20 minutos", "amanha as 9", "hoje as 18:30", "segunda as 9".

    Devolve None quando nao da para entender (o Jarvis pede para repetir).
    """
    agora = agora or datetime.now()
    limpo = _sem_acento(" ".join(str(texto).split()))
    relativo = re.search(r"em\s+(\d+)\s*(minuto|minutos|min|hora|horas|h)\b", limpo)
    if relativo:
        quantidade = int(relativo.group(1))
        if relativo.group(2).startswith("h"):
            return agora + timedelta(hours=quantidade)
        return agora + timedelta(minutes=quantidade)
    hora = re.search(r"(?:as\s*)?(\d{1,2})(?:[:h](\d{2}))?\s*(?:horas|h)?\b", limpo)
    if not hora:
        return None
    h = int(hora.group(1))
    m = int(hora.group(2) or 0)
    if h > 23 or m > 59:
        return None
    alvo = agora.replace(hour=h, minute=m, second=0, microsecond=0)
    if "amanha" in limpo:
        return alvo + timedelta(days=1)
    for nome, dia in DIAS_SEMANA.items():
        if nome in limpo:
            delta = (dia - agora.weekday()) % 7
            candidato = alvo + timedelta(days=delta)
            if delta == 0 and candidato <= agora:
                candidato += timedelta(days=7)
            return candidato
    if alvo <= agora:  # "as 9" sem dia, ja passou: entende amanha
        alvo += timedelta(days=1)
    return alvo


def _arquivo() -> Path:
    return pasta_usuario() / ARQUIVO_LEMBRETES


def carregar_lembretes() -> list[dict[str, Any]]:
    try:
        dados = json.loads(_arquivo().read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return []
    if not isinstance(dados, list):
        return []
    return [item for item in dados if isinstance(item, dict) and "quando" in item]


def _salvar_lembretes(itens: list[dict[str, Any]]) -> None:
    arquivo = _arquivo()
    arquivo.parent.mkdir(parents=True, exist_ok=True)
    arquivo.write_text(json.dumps(itens, ensure_ascii=False, indent=2), encoding="utf-8")


def lembretes_vencidos(agora: datetime | None = None) -> list[dict[str, Any]]:
    """Lembretes cuja hora chegou (e marca como avisados)."""
    agora = agora or datetime.now()
    itens = carregar_lembretes()
    vencidos = []
    for item in itens:
        try:
            quando = datetime.fromisoformat(str(item["quando"]))
        except ValueError:
            continue
        if quando <= agora and not item.get("avisado"):
            item["avisado"] = True
            vencidos.append(item)
    if vencidos:
        _salvar_lembretes([i for i in itens if not i.get("avisado")])
    return vencidos


def _descrever_quando(quando: datetime, agora: datetime) -> str:
    hora = quando.strftime("%H:%M")
    if quando.date() == agora.date():
        return f"hoje as {hora}"
    if quando.date() == (agora + timedelta(days=1)).date():
        return f"amanha as {hora}"
    return f"dia {quando.day} de {MESES[quando.month - 1]} as {hora}"


class RotinaTools:
    """Lembretes, nao perturbe e palavra de ativacao."""

    TOOL_NAMES = (
        "set_reminder",
        "list_reminders",
        "cancel_reminder",
        "set_do_not_disturb",
        "set_wake_word",
    )

    def __init__(self, settings: Settings, portao: PortaoAtivacao) -> None:
        self._settings = settings
        self._portao = portao

    def set_reminder(self, texto: str, quando: str) -> str:
        """Cria um lembrete falado para a hora marcada.

        Args:
            texto: o que lembrar (ex.: "postar o story da DSL").
            quando: hora falada (ex.: "amanha as 9", "em 20 minutos", "hoje as 18:30").
        """
        limpo = " ".join(str(texto).split())[:MAX_TEXTO]
        if not limpo:
            return "Me fala o que voce quer lembrar, Rosielson."
        momento = parse_quando(quando)
        if momento is None:
            return (
                "Nao entendi a hora do lembrete. Fala assim: amanha as 9, "
                "ou em 20 minutos."
            )
        itens = carregar_lembretes()
        itens.append(
            {
                "texto": limpo,
                "quando": momento.isoformat(timespec="seconds"),
                "criado_em": datetime.now().isoformat(timespec="seconds"),
            }
        )
        _salvar_lembretes(itens)
        return f"Anotado, Rosielson: {_descrever_quando(momento, datetime.now())} eu te lembro de {limpo}."

    def list_reminders(self) -> str:
        """Lista os lembretes marcados, do mais proximo para o mais distante."""
        agora = datetime.now()
        itens = []
        for item in carregar_lembretes():
            try:
                quando = datetime.fromisoformat(str(item["quando"]))
            except ValueError:
                continue
            itens.append((quando, str(item.get("texto", ""))))
        if not itens:
            return "Voce nao tem lembrete marcado, Rosielson."
        itens.sort()
        partes = [
            f"{_descrever_quando(quando, agora)}: {texto}" for quando, texto in itens[:10]
        ]
        return "Seus lembretes: " + "; ".join(partes) + "."

    def cancel_reminder(self, texto: str = "") -> str:
        """Cancela lembretes que casam com o texto falado (vazio = todos).

        Args:
            texto: trecho do lembrete (ex.: "story"); vazio cancela todos.
        """
        itens = carregar_lembretes()
        if not itens:
            return "Voce nao tem lembrete marcado, Rosielson."
        alvo = _sem_acento(" ".join(str(texto).split()))
        restantes = [
            item for item in itens if alvo and alvo not in _sem_acento(str(item.get("texto", "")))
        ]
        cancelados = len(itens) - len(restantes)
        if cancelados == 0:
            return "Nao achei lembrete com esse texto."
        _salvar_lembretes(restantes)
        return f"Pronto: cancelei {cancelados} lembrete(s)."

    def set_do_not_disturb(self, ligar: bool) -> str:
        """Liga ou desliga o modo nao perturbe (ele para de executar comandos).

        Args:
            ligar: True liga o nao perturbe; False volta a ouvir comandos.
        """
        self._portao.definir_nao_perturbe(bool(ligar))
        if ligar:
            return (
                "Modo nao perturbe ligado, Rosielson. Nao executo comandos ate voce "
                "me chamar pelo nome e pedir para voltar."
            )
        return "Voltei a ouvir seus comandos, Rosielson."

    def set_wake_word(self, palavra: str) -> str:
        """Troca a palavra de ativacao (o nome que ele chama para o Jarvis agir).

        Args:
            palavra: a palavra nova (ex.: "computador").
        """
        limpa = " ".join(str(palavra).split())[:40]
        if not limpa:
            return "Me fala a palavra nova, Rosielson."
        self._portao.definir_palavra(limpa)
        preferencias.atualizar({preferencias.CHAVE_PALAVRA_ATIVACAO: limpa})
        return f"Pronto: agora eu so executo comando quando voce falar {limpa}."
