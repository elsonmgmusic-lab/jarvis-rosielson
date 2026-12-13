"""Ferramentas de programacao do Rosielson: comandos FIXOS de voz para o projeto dele.

Lista fechada, sem terminal livre: cada ferramenta roda UM script PowerShell conhecido
(pasta ``scripts_rosielson`` do pacote, ou ``scripts-rosielson`` na raiz do projeto em
desenvolvimento), com parametros fixos (pasta do projeto e JDK vindos das configuracoes).
Nenhum texto falado vira comando: a IA so escolhe QUAL comando fixo chamar.

Publicar APK exige duas confirmacoes: o Rosielson confirma por voz (parametro
``confirmar``) e clica em "Sim" na janela do Windows. A etapa final do Firebase continua
manual no console (nenhuma credencial nova embutida aqui).

Ditado: ``dev_type_text`` digita o texto ditado na janela do VS Code (teclas Unicode via
SendInput, sem dependencia nova); ``dev_start_dictation``/``dev_stop_dictation`` ligam e
desligam a digitacao por voz do proprio Windows (Win+H) com o VS Code em foco.
"""

from __future__ import annotations

import logging
import subprocess
from collections.abc import Callable
from pathlib import Path

from jarvis.config import Settings, pasta_pacote
from jarvis.os_integration import windows

logger = logging.getLogger(__name__)

ONLY_WINDOWS = "Esta acao so funciona no Windows."
MSG_SEM_SCRIPT = "Nao encontrei os scripts de programacao do Jarvis neste computador."
MSG_SEM_PROJETO = "Nao encontrei a pasta do projeto neste computador."
MSG_CONFIRMAR_PUBLICAR = (
    "CONFIRMACAO_NECESSARIA: pergunte ao Rosielson, em uma frase, se ele confirma publicar "
    "o APK agora (subir para o servidor e conferir). So chame de novo com confirmar=True "
    "depois que ele disser que sim."
)
MSG_PUBLICAR_CANCELADO = "Publicacao cancelada: a confirmacao nao foi dada."
MAX_TEXTO_DITADO = 4000

# comando logico -> arquivo .ps1 (fixo; nunca vem da fala)
SCRIPTS: dict[str, str] = {
    "abrir_projeto": "abrir-projeto.ps1",
    "baixar_atualizacoes": "baixar-atualizacoes.ps1",
    "gerar_apk": "gerar-apk.ps1",
    "publicar_apk": "publicar-apk.ps1",
    "gerar_exe": "gerar-exe.ps1",
}

# Tempo maximo de cada script (segundos), por comando logico.
TIMEOUTS: dict[str, float] = {
    "abrir_projeto": 60.0,
    "baixar_atualizacoes": 300.0,
    "gerar_apk": 1800.0,
    "publicar_apk": 1800.0,
    "gerar_exe": 1800.0,
}

# O mesmo, por nome de ferramenta (o registro usa como timeout da ferramenta, entao o
# subprocesso nunca passa do tempo que a IA espera).
TOOL_TIMEOUTS: dict[str, float] = {
    "dev_open_project": TIMEOUTS["abrir_projeto"],
    "dev_pull_updates": TIMEOUTS["baixar_atualizacoes"],
    "dev_build_apk": TIMEOUTS["gerar_apk"],
    "dev_publish_apk": TIMEOUTS["publicar_apk"],
    "dev_build_exe": TIMEOUTS["gerar_exe"],
    "dev_start_dictation": 30.0,
    "dev_stop_dictation": 30.0,
    "dev_type_text": 120.0,
}


def _pastas_scripts(settings: Settings) -> list[Path]:
    """Onde os .ps1 podem estar: raiz do projeto (dev) ou dentro do pacote (instalado)."""
    return [
        settings.project_root / "scripts-rosielson",
        pasta_pacote() / "scripts_rosielson",
    ]


def _achar_script(settings: Settings, comando: str) -> Path | None:
    nome = SCRIPTS[comando]
    for pasta in _pastas_scripts(settings):
        caminho = pasta / nome
        if caminho.is_file():
            return caminho
    return None


def _resumir_saida(saida: str, codigo: int) -> str:
    """Extrai a frase falavel da saida do script (linha JARVIS_RESULT:)."""
    resultado = ""
    detalhes: list[str] = []
    for linha in saida.splitlines():
        texto = linha.strip()
        if texto.startswith("JARVIS_RESULT:"):
            resultado = texto.removeprefix("JARVIS_RESULT:").strip()
        elif texto.startswith("JARVIS_DETALHE:"):
            detalhes.append(texto.removeprefix("JARVIS_DETALHE:").strip())
    if resultado:
        return resultado
    if codigo == 0:
        return "Pronto, terminou sem erro."
    detalhe = detalhes[-1] if detalhes else "o script parou com erro"
    return f"Nao deu certo: {detalhe[:160]}"


class DevTools:
    """Comandos fixos de programacao (VS Code, Git, APK, EXE, ditado) para o Rosielson."""

    TOOL_NAMES: tuple[str, ...] = (
        "dev_open_project",
        "dev_pull_updates",
        "dev_build_apk",
        "dev_publish_apk",
        "dev_build_exe",
        "dev_start_dictation",
        "dev_stop_dictation",
        "dev_type_text",
    )

    def __init__(
        self,
        settings: Settings,
        confirm: Callable[[str, str], bool] | None = None,
    ) -> None:
        """Cria as ferramentas de programacao.

        Args:
            settings: configuracoes (pasta do projeto, JDK e tempos limite).
            confirm: confirmacao manual (titulo, mensagem) -> bool; None usa a janela
                Sim/Nao do Windows.
        """
        self._settings = settings
        self._confirm = confirm or (lambda titulo, mensagem: windows.confirm_dialog(titulo, mensagem))
        self._ditando = False

    # ------------------------------------------------------------- infraestrutura
    def _rodar_script(self, comando: str) -> str:
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        projeto = Path(self._settings.dev_project_path)
        if not projeto.is_dir():
            logger.warning("pasta do projeto nao encontrada: %s", projeto)
            return MSG_SEM_PROJETO
        script = _achar_script(self._settings, comando)
        if script is None:
            logger.warning("script de programacao nao encontrado: %s", comando)
            return MSG_SEM_SCRIPT
        args = [
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(script),
            "-Projeto",
            str(projeto),
            "-Jdk",
            str(self._settings.dev_jdk_path),
        ]
        logger.info("rodando comando fixo de programacao: %s", comando)
        try:
            proc = subprocess.run(
                args,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=TIMEOUTS[comando],
                check=False,
            )
        except subprocess.TimeoutExpired:
            logger.error("comando %s passou do tempo maximo", comando)
            return "Demorou demais e eu parei de esperar. Confira a tela do computador."
        except OSError:
            logger.exception("nao consegui rodar o comando %s", comando)
            return "Nao consegui rodar esse comando neste computador."
        saida = f"{proc.stdout}\n{proc.stderr}"
        logger.info("comando %s terminou com codigo %s", comando, proc.returncode)
        return _resumir_saida(saida, proc.returncode)

    def _focar_vscode(self) -> bool:
        """Traz a janela do VS Code para frente; True se achou a janela."""
        for janela in windows.list_windows():
            if janela.process.lower() == "code.exe":
                windows.focus_window(janela.hwnd)
                return True
        return False

    # ------------------------------------------------------------- comandos fixos
    def dev_open_project(self) -> str:
        """Abre o VS Code ja na pasta do projeto do Rosielson (PainelChamada)."""
        return self._rodar_script("abrir_projeto")

    def dev_pull_updates(self) -> str:
        """Baixa as atualizacoes do projeto do GitHub (git pull) e resume o que mudou."""
        return self._rodar_script("baixar_atualizacoes")

    def dev_build_apk(self) -> str:
        """Gera o APK assinado do app do motorista (Gradle assembleRelease com o JDK certo)."""
        return self._rodar_script("gerar_apk")

    def dev_publish_apk(self, confirmar: bool = False) -> str:
        """Publica o APK gerado: copia, confere o hash, sobe para o servidor e confere de novo.

        So roda com confirmar=True (o Rosielson confirmou por voz) e com o clique em "Sim"
        na janela do Windows. O passo final no Firebase fica aberto na tela para ele.

        Args:
            confirmar: True somente depois que o Rosielson disser que sim por voz.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        if confirmar is not True:
            return MSG_CONFIRMAR_PUBLICAR
        if not self._confirm(
            "Publicar APK",
            "Publicar o APK agora? Ele sobe para o servidor e a conferencia de hash roda "
            "em seguida. O passo final no Firebase fica para voce confirmar na tela.",
        ):
            return MSG_PUBLICAR_CANCELADO
        return self._rodar_script("publicar_apk")

    def dev_build_exe(self) -> str:
        """Gera o instalador EXE do programa (npm run dist, electron-builder)."""
        return self._rodar_script("gerar_exe")

    # -------------------------------------------------------------------- ditado
    def dev_start_dictation(self) -> str:
        """Comeca o ditado por voz do Windows (Win+H) com o VS Code em foco."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        if self._ditando:
            return "O ditado ja esta ligado. Pode falar."
        focou = self._focar_vscode()
        windows.press_win_h()
        self._ditando = True
        if focou:
            return "Ditado ligado no VS Code. Clique no editor e fale; diga 'parar de ditar' para encerrar."
        return "Ditado ligado. Abra o VS Code, clique no editor e fale; diga 'parar de ditar' para encerrar."

    def dev_stop_dictation(self) -> str:
        """Para o ditado por voz do Windows (Win+H de novo)."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        if not self._ditando:
            return "O ditado ja esta desligado."
        windows.press_win_h()
        self._ditando = False
        return "Ditado desligado."

    def dev_type_text(self, texto: str) -> str:
        """Digita no VS Code o texto que o Rosielson ditou, exatamente como ele falou.

        Args:
            texto: o texto ditado por ele (codigo ou texto comum), sem acrescentar nada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        conteudo = str(texto)
        if not conteudo.strip():
            return "Nao ouvi o texto para digitar. Pode repetir?"
        if len(conteudo) > MAX_TEXTO_DITADO:
            return "Esse texto e longo demais para digitar de uma vez. Dite em partes menores."
        focou = self._focar_vscode()
        windows.type_text(conteudo)
        if focou:
            return "Digitei no VS Code."
        return "Digitei na janela em foco. Confira se caiu no lugar certo."
