"""Visao de tela: "le o que ta na tela" — so sob pedido explicito, nunca em segundo plano.

A foto da tela vai para o modelo de visao do Google com a chave do proprio Rosielson
(mesmo destino da voz). Janela sensivel conhecida (senha, banco) pede confirmacao
com clique antes de capturar. A imagem nao e salva em disco.
"""

from __future__ import annotations

import logging
from collections.abc import Callable

from jarvis.config import Settings
from jarvis.os_integration import windows
from jarvis.os_integration.captura import capturar_tela_png

logger = logging.getLogger(__name__)

ONLY_WINDOWS = "Isso so funciona no Windows."
MAX_RESPOSTA = 4000
# Janelas que pedem confirmacao com clique antes da foto da tela.
SENSIVEIS = (
    "senha", "password", "banco", "bank", "caixa", "1password", "keepass",
    "bitwarden", "lastpass", "autenticador", "authenticator",
)
PROMPT_PADRAO = (
    "Leia esta tela para o Rosielson em portugues, de forma curta e falada: primeiro "
    "o que a tela e, depois o texto importante (erro, comentarios, resposta, valores). "
    "Nao leia codigo linha a linha; resuma. Se nao der para ler algo, diga."
)


def janela_sensivel(titulo: str, processo: str) -> bool:
    texto = f"{titulo} {processo}".lower()
    return any(marca in texto for marca in SENSIVEIS)


class ScreenTools:
    """Ferramenta de leitura de tela (permissao propria "Ver a tela")."""

    TOOL_NAMES = ("read_screen",)

    def __init__(
        self,
        settings: Settings,
        confirm: Callable[[str, str], bool] | None = None,
        capturar: Callable[[], bytes | None] | None = None,
        visao: Callable[[bytes, str], str] | None = None,
    ) -> None:
        self._settings = settings
        self._confirm = confirm
        self._capturar = capturar or capturar_tela_png
        self._visao = visao or self._visao_google

    def _visao_google(self, png: bytes, pergunta: str) -> str:
        from google import genai
        from google.genai import types

        client = genai.Client(api_key=self._settings.api_key)
        resposta = client.models.generate_content(
            model=self._settings.text_model,
            contents=[
                types.Part.from_bytes(data=png, mime_type="image/png"),
                pergunta or PROMPT_PADRAO,
            ],
        )
        return (resposta.text or "").strip()

    def read_screen(self, pergunta: str = "") -> str:
        """Tira uma foto da tela agora e le/resume o que esta escrito.

        So captura quando o Rosielson pede. Se a janela em foco parecer sensivel
        (senha, banco), pede confirmacao com clique antes.

        Args:
            pergunta: o que ele quer saber da tela (ex.: "qual e o erro?"); vazio =
                leitura geral resumida.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        janela = windows.janela_em_foco()
        if janela is not None and janela_sensivel(janela.title, janela.process):
            confirmar = self._confirm or (
                lambda titulo, mensagem: windows.confirm_dialog(
                    titulo, mensagem, timeout_s=self._settings.confirm_timeout_s
                )
            )
            confirmou = confirmar(
                "Ver a tela",
                f"A janela aberta parece sensivel ({janela.title or janela.process}). "
                "Posso tirar a foto da tela mesmo assim?",
            )
            if not confirmou:
                return "Nao olhei a tela, Rosielson. A janela aberta e sensivel."
        logger.info("capturando a tela a pedido do Rosielson")
        png = self._capturar()
        if not png:
            return "Nao consegui tirar a foto da tela agora."
        try:
            texto = self._visao(png, " ".join(str(pergunta).split()))
        except Exception:  # noqa: BLE001 - visao nunca derruba o Jarvis
            logger.exception("falha ao ler a tela")
            return "Tirei a foto, mas nao consegui ler a tela agora. Tenta de novo?"
        if not texto:
            return "Olhei a tela, mas nao consegui ler o que esta escrito."
        return texto[:MAX_RESPOSTA]
