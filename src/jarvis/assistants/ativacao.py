"""Palavra de ativacao e modo nao perturbe: o portao que decide se um comando vale.

Enquanto a sessao de voz vive, o audio vai para o Google (e assim que a conversa
funciona). O portao age na transcricao e nas ferramentas:

- Com o filtro ligado, comando so executa se a fala chamou o Jarvis pelo nome
  (palavra de ativacao, padrao "Jarvis") ou se ele foi chamado ha pouco (janela de
  conversa, para nao precisar repetir o nome a cada frase).
- No modo nao perturbe, nenhuma ferramenta executa, exceto desligar o proprio modo
  (e a hora). Ele volta a ouvir comandos quando o Rosielson chama pelo nome e pede
  para voltar.

Limite honesto: e um filtro de comando, nao um microfone desligado — a sessao de
voz continua aberta com o Google enquanto o Jarvis roda.
"""

from __future__ import annotations

import re
import time
import unicodedata
from collections.abc import Callable

JANELA_CONVERSA_S = 45.0
MSG_NAO_CHAMADO = (
    "IGNORAR: o Rosielson nao te chamou pelo nome agora. Nao execute nada e nao "
    "comente esta instrucao; apenas continue a conversa se ele falar com voce."
)
MSG_NAO_PERTURBE = (
    "IGNORAR: o modo nao perturbe esta ligado. Nao execute nada; so volte a agir "
    "quando o Rosielson te chamar pelo nome e pedir para voltar a ouvir."
)
FERRAMENTAS_LIVRES_NO_DND = frozenset({"set_do_not_disturb", "current_time"})


def _normalizar(texto: str) -> str:
    sem_acento = unicodedata.normalize("NFKD", texto).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-z0-9 ]+", " ", sem_acento.lower())


class PortaoAtivacao:
    """Estado de ativacao: palavra de ativacao, janela de conversa e nao perturbe."""

    def __init__(
        self,
        palavra: str = "jarvis",
        filtro_ligado: bool = True,
        janela_s: float = JANELA_CONVERSA_S,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._palavra = _normalizar(palavra).strip() or "jarvis"
        self._filtro = filtro_ligado
        self._janela_s = janela_s
        self._clock = clock
        self._ultima_chamada = float("-inf")
        self._dnd = False
        # Comeca liberado: o filtro so passa a valer quando a sessao de voz liga
        # (modo texto nao tem esse portao).
        self._ativo = False

    # ------------------------------------------------------------------ estado
    @property
    def palavra(self) -> str:
        return self._palavra

    @property
    def nao_perturbe(self) -> bool:
        return self._dnd

    def ligar_filtro(self) -> None:
        """A sessao de voz comecou: passa a exigir a palavra de ativacao."""
        self._ativo = True
        self._ultima_chamada = self._clock()  # a primeira conversa nao precisa do nome

    def definir_palavra(self, palavra: str) -> None:
        limpa = _normalizar(palavra).strip()
        if limpa:
            self._palavra = limpa

    def definir_nao_perturbe(self, ligar: bool) -> None:
        self._dnd = ligar
        if not ligar:
            self._ultima_chamada = self._clock()

    # ------------------------------------------------------------------ escuta
    def ouvir(self, texto: str) -> bool:
        """Registra uma fala transcrita; True se ela chamou o Jarvis pelo nome."""
        if self._palavra in _normalizar(texto).split():
            self._ultima_chamada = self._clock()
            return True
        return False

    def chamado(self) -> bool:
        """True se ele foi chamado pelo nome agora ou dentro da janela de conversa."""
        if not self._ativo or not self._filtro:
            return True
        return (self._clock() - self._ultima_chamada) <= self._janela_s

    def pode_executar(self, ferramenta: str) -> bool:
        """True se a ferramenta pode rodar agora (portao de ativacao + nao perturbe)."""
        if self._dnd and ferramenta not in FERRAMENTAS_LIVRES_NO_DND:
            return False
        if ferramenta in FERRAMENTAS_LIVRES_NO_DND:
            return True
        return self.chamado()

    def mensagem_bloqueio(self, ferramenta: str) -> str:
        if self._dnd and ferramenta not in FERRAMENTAS_LIVRES_NO_DND:
            return MSG_NAO_PERTURBE
        return MSG_NAO_CHAMADO

    def estado_visual(self) -> str:
        """Estado para a janela: dnd, aguardando (esperando o nome) ou listening."""
        if self._dnd:
            return "dnd"
        if self._ativo and self._filtro and not self.chamado():
            return "aguardando"
        return "listening"
