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

Auto-atualizacao: ``dev_self_update`` atualiza o proprio Jarvis por dois caminhos — novidade
no GitHub (``git pull`` na pasta do Jarvis) e/ou arquivos locais mais novos na pasta (mudanca
feita pelo VS Code/Claude Code). Testa o codigo novo, gera a versao nova quando instalado e,
so com o sim por voz, fecha e reabre ja atualizado (processo auxiliar desacoplado). Qualquer
falha mantem a versao atual rodando.
"""

from __future__ import annotations

import logging
import os
import re
import subprocess
import sys
import threading
import unicodedata
from datetime import datetime
from collections.abc import Callable
from pathlib import Path

from jarvis.config import Settings, congelado, pasta_pacote, pasta_usuario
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
MSG_SEM_PASTA_JARVIS = (
    "Nao encontrei a pasta do codigo do Jarvis neste computador. A primeira instalacao "
    "continua manual; depois disso eu me atualizo sozinho."
)
MSG_CONFIRMAR_REINICIAR = (
    "CONFIRMACAO_NECESSARIA: pergunte ao Rosielson, em uma frase, se pode fechar e abrir "
    "ja atualizado agora. So chame de novo com confirmar=True depois que ele disser que sim."
)
MSG_REINICIANDO = "Vou fechar e abrir ja atualizado, Rosielson. Um instante."
MAX_TEXTO_DITADO = 4000

# comando logico -> arquivo .ps1 (fixo; nunca vem da fala)
SCRIPTS: dict[str, str] = {
    "abrir_projeto": "abrir-projeto.ps1",
    "baixar_atualizacoes": "baixar-atualizacoes.ps1",
    "gerar_apk": "gerar-apk.ps1",
    "publicar_apk": "publicar-apk.ps1",
    "gerar_exe": "gerar-exe.ps1",
    "atualizar_jarvis": "atualizar-jarvis.ps1",
    "status_projeto": "status-projeto.ps1",
    "rodar_testes": "rodar-testes.ps1",
}

# Tempo maximo de cada script (segundos), por comando logico.
TIMEOUTS: dict[str, float] = {
    "abrir_projeto": 60.0,
    "baixar_atualizacoes": 300.0,
    "gerar_apk": 1800.0,
    "publicar_apk": 1800.0,
    "gerar_exe": 1800.0,
    "atualizar_jarvis": 1800.0,
    "status_projeto": 300.0,
    "rodar_testes": 1800.0,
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
    "dev_self_update": TIMEOUTS["atualizar_jarvis"],
    "log_unknown_request": 30.0,
    "save_command_request": 30.0,
    "dev_call_claude": 120.0,
    "dev_edit_video": 3600.0,
    "dev_video_status": 60.0,
    "dev_video_send_claude": 180.0,
    "dev_video_remove_pauses": 1800.0,
    "dev_video_cut": 1800.0,
    "dev_video_join": 1800.0,
    "dev_video_subtitles": 3600.0,
    "dev_video_improve_audio": 1800.0,
    "dev_video_preview": 1800.0,
    "dev_type_here": 60.0,
    "dev_dictate_here": 60.0,
    "dev_project_changes": 300.0,
    "dev_run_tests": 1800.0,
    "dev_read_last_error": 30.0,
}

MSG_SEM_FFMPEG = (
    "Nao encontrei o ffmpeg neste computador e nao consegui instalar sozinho. "
    "Instala pelo site gyan.dev ou com o comando winget install Gyan.FFmpeg, "
    "e me fala de novo."
)

# Comando "editar video": o Jarvis e a ponte por voz; quem edita e a Muse (Kaggle).
EXTENSOES_VIDEO = (".mp4", ".mov", ".mkv", ".avi", ".webm", ".m4v")
ARQUIVO_VIDEO_PEDIDO = "video-pedido.json"
LIMITE_VIDEO_GRANDE = 100 * 1024 * 1024  # acima disso, avisa que pode precisar do app

# Estado para anunciar, depois de reiniciar, os comandos aprendidos na atualizacao.
ARQUIVO_COMANDOS_ANTES = "comandos-antes.json"
NAVEGADORES = ("chrome.exe", "msedge.exe", "firefox.exe", "brave.exe", "opera.exe")

# Pedidos que o Jarvis ainda nao sabe fazer (viram comando novo depois).
ARQUIVO_PEDIDOS = "pedidos-nao-atendidos.txt"
PASTA_PEDIDOS_COMANDO = "pedidos-de-comando"
MAX_PEDIDO = 500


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


def _marcadores_atualizacao(saida: str) -> dict[str, str]:
    """Le os marcadores da auto-atualizacao (reiniciar, novo exe, instalador)."""
    marcadores: dict[str, str] = {}
    for linha in saida.splitlines():
        texto = linha.strip()
        for prefixo, chave in (
            ("JARVIS_REINICIAR:", "reiniciar"),
            ("JARVIS_NOVO_EXE:", "novo_exe"),
            ("JARVIS_INSTALADOR:", "instalador"),
        ):
            if texto.startswith(prefixo):
                marcadores[chave] = texto.removeprefix(prefixo).strip()
    return marcadores


def _dormir(segundos: float) -> None:
    """Pausa curta (separada para os testes nao esperarem de verdade)."""
    import time

    time.sleep(segundos)


def _nomes_comandos_atuais() -> list[str]:
    """Nomes falaveis dos comandos de programacao desta versao (para comparar depois)."""
    from jarvis.tools.permissoes import nome_amigavel

    return [nome_amigavel(nome) for nome in DevTools.TOOL_NAMES]


def registrar_comandos_antes() -> None:
    """Guarda os comandos atuais antes de reiniciar (base do anuncio de aprendidos)."""
    import json

    try:
        pasta = pasta_usuario()
        pasta.mkdir(parents=True, exist_ok=True)
        (pasta / ARQUIVO_COMANDOS_ANTES).write_text(
            json.dumps({"comandos": _nomes_comandos_atuais()}, ensure_ascii=False),
            encoding="utf-8",
        )
    except OSError:
        logger.exception("nao consegui guardar os comandos atuais")


def comandos_aprendidos() -> list[str]:
    """Comandos novos desde a ultima atualizacao (consome o registro; vazio = nenhum)."""
    import json

    arquivo = pasta_usuario() / ARQUIVO_COMANDOS_ANTES
    try:
        dados = json.loads(arquivo.read_text(encoding="utf-8"))
        arquivo.unlink()
    except (OSError, ValueError):
        return []
    antes = dados.get("comandos") if isinstance(dados, dict) else None
    if not isinstance(antes, list):
        return []
    conhecidos = {str(nome) for nome in antes}
    return [nome for nome in _nomes_comandos_atuais() if nome not in conhecidos]


# ------------------------------------------------------- editor de video local
def parse_tempo(texto: str) -> float:
    """Converte tempo falado em segundos: "10", "10 segundos", "1:20", "1 minuto e 20".

    Raises:
        ValueError: texto que nao da para entender como tempo.
    """
    limpo = " ".join(str(texto).strip().lower().split())
    if not limpo:
        raise ValueError("tempo vazio")
    if ":" in limpo:
        partes = limpo.split(":")
        if len(partes) not in (2, 3) or not all(p.replace(",", ".").replace(".", "", 1).isdigit() for p in partes):
            raise ValueError(f"tempo invalido: {texto!r}")
        numeros = [float(p.replace(",", ".")) for p in partes]
        if len(numeros) == 2:
            return numeros[0] * 60 + numeros[1]
        return numeros[0] * 3600 + numeros[1] * 60 + numeros[2]
    total = 0.0
    resto = limpo
    padroes = (
        (r"(\d+(?:[.,]\d+)?)\s*(?:h|hora|horas)\b", 3600.0),
        (r"(\d+(?:[.,]\d+)?)\s*(?:min|minuto|minutos)\b", 60.0),
        (r"(\d+(?:[.,]\d+)?)\s*(?:s|seg|segundo|segundos)\b", 1.0),
    )
    achou = False
    for padrao, fator in padroes:
        encontrado = re.search(padrao, resto)
        if encontrado:
            total += float(encontrado.group(1).replace(",", ".")) * fator
            resto = resto[: encontrado.start()] + " " + resto[encontrado.end() :]
            achou = True
    resto = resto.replace(" e ", " ").strip()
    if resto:
        try:
            total += float(resto.replace(",", "."))
            achou = True
        except ValueError:
            raise ValueError(f"tempo invalido: {texto!r}") from None
    if not achou or total < 0:
        raise ValueError(f"tempo invalido: {texto!r}")
    return total


def parse_silencedetect(saida: str) -> list[tuple[float, float]]:
    """Extrai os trechos de silencio (inicio, fim) da saida do silencedetect."""
    silencios: list[tuple[float, float]] = []
    inicio: float | None = None
    for linha in saida.splitlines():
        achou_inicio = re.search(r"silence_start:\s*([\d.]+)", linha)
        if achou_inicio:
            inicio = float(achou_inicio.group(1))
            continue
        achou_fim = re.search(r"silence_end:\s*([\d.]+)", linha)
        if achou_fim and inicio is not None:
            silencios.append((inicio, float(achou_fim.group(1))))
            inicio = None
    return silencios


def segmentos_manter(
    silencios: list[tuple[float, float]], duracao: float, margem: float = 0.15
) -> list[tuple[float, float]]:
    """Trechos com fala para manter, com margem de seguranca nas bordas do silencio."""
    manter: list[tuple[float, float]] = []
    cursor = 0.0
    for inicio, fim in silencios:
        corte_inicio = min(inicio + margem, duracao)
        if corte_inicio > cursor:
            manter.append((cursor, corte_inicio))
        cursor = max(cursor, fim - margem)
    if cursor < duracao:
        manter.append((cursor, duracao))
    return [(a, b) for a, b in manter if b - a > 0.05]


def filtro_cortes(segmentos: list[tuple[float, float]]) -> str:
    """filter_complex que mantem so os trechos com fala (trim + concat)."""
    partes: list[str] = []
    rotulos: list[str] = []
    for i, (inicio, fim) in enumerate(segmentos):
        partes.append(f"[0:v]trim=start={inicio:.3f}:end={fim:.3f},setpts=PTS-STARTPTS[v{i}]")
        partes.append(f"[0:a]atrim=start={inicio:.3f}:end={fim:.3f},asetpts=PTS-STARTPTS[a{i}]")
        rotulos.append(f"[v{i}][a{i}]")
    partes.append("".join(rotulos) + f"concat=n={len(segmentos)}:v=1:a=1[vout][aout]")
    return ";".join(partes)


def comando_corte(ffmpeg: str, entrada: Path, saida: Path, inicio: float, fim: float) -> list[str]:
    return [
        ffmpeg, "-y", "-ss", f"{inicio:.3f}", "-to", f"{fim:.3f}", "-i", str(entrada),
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
        "-c:a", "aac", "-b:a", "160k", str(saida),
    ]


def comando_juntar(ffmpeg: str, entradas: list[Path], saida: Path) -> list[str]:
    args = [ffmpeg, "-y"]
    for entrada in entradas:
        args += ["-i", str(entrada)]
    rotulos = "".join(f"[{i}:v][{i}:a]" for i in range(len(entradas)))
    args += [
        "-filter_complex", rotulos + f"concat=n={len(entradas)}:v=1:a=1[vout][aout]",
        "-map", "[vout]", "-map", "[aout]",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
        "-c:a", "aac", "-b:a", "160k", str(saida),
    ]
    return args


def comando_audio(ffmpeg: str, entrada: Path, saida: Path) -> list[str]:
    """Melhora basica: corta grave de fundo, reduz ruido leve e normaliza o volume."""
    return [
        ffmpeg, "-y", "-i", str(entrada), "-c:v", "copy",
        "-af", "highpass=f=80,afftdn=nf=-25,loudnorm=I=-16:TP=-1.5:LRA=11",
        "-c:a", "aac", "-b:a", "160k", str(saida),
    ]


def comando_previa(ffmpeg: str, entrada: Path, saida: Path) -> list[str]:
    """Previa leve para WhatsApp: 720p, arquivo pequeno, abre rapido."""
    return [
        ffmpeg, "-y", "-i", str(entrada),
        "-vf", "scale='min(720,iw)':-2", "-c:v", "libx264", "-preset", "veryfast",
        "-crf", "28", "-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart", str(saida),
    ]


def comando_legenda(ffmpeg: str, entrada: Path, arquivo_ass: Path, saida: Path) -> list[str]:
    caminho = str(arquivo_ass).replace("\\", "/").replace(":", "\\:")
    return [
        ffmpeg, "-y", "-i", str(entrada),
        "-vf", f"subtitles='{caminho}'",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
        "-c:a", "copy", str(saida),
    ]


def _tempo_ass(segundos: float) -> str:
    centesimos = int(round(segundos * 100))
    horas, resto = divmod(centesimos, 360000)
    minutos, resto = divmod(resto, 6000)
    segs, cent = divmod(resto, 100)
    return f"{horas}:{minutos:02d}:{segs:02d}.{cent:02d}"


def gerar_ass(palavras: list[tuple[float, float, str]], por_linha: int = 3) -> str:
    """Legenda ASS no padrao do Rosielson: branca, palavra atual amarela (karaoke)."""
    cabecalho = (
        "[Script Info]\nTitle: Legenda Jarvis\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\n\n"
        "[V4+ Styles]\n"
        "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, "
        "BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, "
        "BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n"
        # Primary = amarelo (palavra ja cantada no karaoke), Secondary = branco (ainda nao)
        "Style: Padrao,Arial Black,64,&H0000FFFF,&H00FFFFFF,&H00000000,&H64000000,"
        "-1,0,0,0,100,100,0,0,1,4,2,2,40,40,120,1\n\n"
        "[Events]\n"
        "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
    )
    eventos: list[str] = []
    for i in range(0, len(palavras), por_linha):
        grupo = palavras[i : i + por_linha]
        inicio = grupo[0][0]
        fim = grupo[-1][1]
        texto = ""
        for p_inicio, p_fim, palavra in grupo:
            duracao_cs = max(1, int(round((p_fim - p_inicio) * 100)))
            texto += f"{{\\k{duracao_cs}}}{palavra} "
        eventos.append(
            f"Dialogue: 0,{_tempo_ass(inicio)},{_tempo_ass(fim)},Padrao,,0,0,0,,{texto.strip()}"
        )
    return cabecalho + "\n".join(eventos) + "\n"


JANELAS_CONVERSA = (
    "whatsapp", "instagram", "messenger", "direct", "telegram", "discord",
    "gmail", "outlook", "e-mail", "email",
)


def _janela_de_conversa(titulo: str, processo: str) -> bool:
    texto = f"{titulo} {processo}".lower()
    return any(marca in texto for marca in JANELAS_CONVERSA)


def _slug_pedido(frase: str) -> str:
    """Nome de arquivo curto e seguro a partir da frase do pedido."""
    sem_acento = unicodedata.normalize("NFKD", frase).encode("ascii", "ignore").decode()
    slug = re.sub(r"[^a-z0-9]+", "-", sem_acento.lower()).strip("-")
    return (slug[:48].strip("-") or "comando")


def _eh_pasta_jarvis(pasta: Path) -> bool:
    return (pasta / "pyproject.toml").is_file() and (pasta / "src" / "jarvis").is_dir()


def _pasta_jarvis(settings: Settings) -> Path | None:
    """Pasta do codigo do Jarvis: configurada, a do projeto (fonte) ou a conhecida."""
    configurada = getattr(settings, "dev_jarvis_path", "") or ""
    if configurada and _eh_pasta_jarvis(Path(configurada)):
        return Path(configurada)
    if not congelado() and _eh_pasta_jarvis(settings.project_root):
        return settings.project_root
    for candidata in (
        Path.home() / "Documents" / "jarvis-rosielson",
        Path.home() / "jarvis-rosielson",
    ):
        if _eh_pasta_jarvis(candidata):
            return candidata
    return None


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
        "dev_self_update",
        "log_unknown_request",
        "save_command_request",
        "dev_call_claude",
        "dev_edit_video",
        "dev_video_status",
        "dev_video_send_claude",
        "dev_video_remove_pauses",
        "dev_video_cut",
        "dev_video_join",
        "dev_video_subtitles",
        "dev_video_improve_audio",
        "dev_video_preview",
        "dev_type_here",
        "dev_dictate_here",
        "dev_project_changes",
        "dev_run_tests",
        "dev_read_last_error",
    )

    def __init__(
        self,
        settings: Settings,
        confirm: Callable[[str, str], bool] | None = None,
        reiniciar: Callable[[], None] | None = None,
    ) -> None:
        """Cria as ferramentas de programacao.

        Args:
            settings: configuracoes (pasta do projeto, JDK e tempos limite).
            confirm: confirmacao manual (titulo, mensagem) -> bool; None usa a janela
                Sim/Nao do Windows.
            reiniciar: encerra este processo para o reiniciador abrir a versao nova;
                None usa o encerramento padrao (com folga para a fala terminar).
        """
        self._settings = settings
        self._confirm = confirm or (lambda titulo, mensagem: windows.confirm_dialog(titulo, mensagem))
        self._reiniciar = reiniciar or self._encerrar_para_reiniciar
        self._ditando = False

    @staticmethod
    def _encerrar_para_reiniciar() -> None:
        """Encerra o processo depois de uma folga (a frase de aviso termina de falar)."""
        timer = threading.Timer(8.0, os._exit, args=(0,))
        timer.daemon = True
        timer.start()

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

    # --------------------------------------------------------- auto-atualizacao
    def _preparar_atualizacao(self, pasta: Path) -> dict[str, str]:
        """Roda atualizar-jarvis.ps1 e devolve resultado + marcadores (sem reiniciar)."""
        script = _achar_script(self._settings, "atualizar_jarvis")
        if script is None:
            return {"resultado": MSG_SEM_SCRIPT, "reiniciar": "nao"}
        modo = "instalado" if congelado() else "fonte"
        args = [
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(script),
            "-PastaJarvis",
            str(pasta),
            "-Modo",
            modo,
            "-PythonExe",
            sys.executable,
        ]
        logger.info("auto-atualizacao: preparando (modo %s)", modo)
        try:
            proc = subprocess.run(
                args,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=TIMEOUTS["atualizar_jarvis"],
                check=False,
            )
        except subprocess.TimeoutExpired:
            logger.error("auto-atualizacao passou do tempo maximo")
            return {
                "resultado": "A atualizacao demorou demais e eu parei. Continuo na versao atual.",
                "reiniciar": "nao",
            }
        except OSError:
            logger.exception("nao consegui rodar a auto-atualizacao")
            return {"resultado": "Nao consegui rodar a atualizacao neste computador.", "reiniciar": "nao"}
        saida = f"{proc.stdout}\n{proc.stderr}"
        preparo = _marcadores_atualizacao(saida)
        preparo["resultado"] = _resumir_saida(saida, proc.returncode)
        preparo.setdefault("reiniciar", "nao")
        logger.info("auto-atualizacao preparada: reiniciar=%s", preparo["reiniciar"])
        return preparo

    def _lancar_reiniciador(self, pasta: Path, preparo: dict[str, str]) -> bool:
        """Lanca o reiniciador desacoplado (espera este processo fechar e abre o novo)."""
        script = None
        for pasta_scripts in _pastas_scripts(self._settings):
            candidato = pasta_scripts / "reiniciar-jarvis.ps1"
            if candidato.is_file():
                script = candidato
                break
        if script is None:
            logger.warning("reiniciador nao encontrado")
            return False
        args = [
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            str(script),
            "-PidAntigo",
            str(os.getpid()),
            "-PastaJarvis",
            str(pasta),
            "-PythonExe",
            sys.executable,
        ]
        if preparo.get("novo_exe"):
            args += ["-NovoExe", preparo["novo_exe"]]
        if preparo.get("instalador"):
            args += ["-Instalador", preparo["instalador"]]
            if congelado():
                args += ["-ExeInstalado", sys.executable]
        try:
            subprocess.Popen(
                args,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                creationflags=getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0)
                | getattr(subprocess, "DETACHED_PROCESS", 0),
            )
        except OSError:
            logger.exception("nao consegui lancar o reiniciador")
            return False
        return True

    def dev_self_update(self, confirmar: bool = False) -> str:
        """Atualiza o proprio Jarvis e reinicia ja na versao nova.

        Cobre os dois caminhos: novidade no GitHub (git pull) e arquivos locais mais
        novos na pasta (mudanca do VS Code/Claude Code). Testa o codigo novo e, quando
        instalado, gera a versao nova. So fecha e reabre com confirmar=True (o sim por
        voz). Sem novidade, responde que ja esta atualizado. Qualquer falha mantem a
        versao atual rodando.

        Args:
            confirmar: True somente depois que o Rosielson disser que sim por voz.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        pasta = _pasta_jarvis(self._settings)
        if pasta is None:
            return MSG_SEM_PASTA_JARVIS
        preparo = self._preparar_atualizacao(pasta)
        if preparo.get("reiniciar") != "sim":
            return preparo["resultado"]
        if confirmar is not True:
            return MSG_CONFIRMAR_REINICIAR
        if not self._lancar_reiniciador(pasta, preparo):
            return (
                "A versao nova esta pronta, mas nao consegui preparar a reabertura. "
                "Continuo nesta versao; feche e abra o Jarvis para entrar nela."
            )
        registrar_comandos_antes()
        self._reiniciar()
        return MSG_REINICIANDO

    # ----------------------------------------------------------- chamar a Muse
    def _focar_navegador(self) -> bool:
        """Traz a janela do navegador para frente; True se achou."""
        for janela in windows.list_windows():
            if janela.process.lower() in NAVEGADORES:
                windows.focus_window(janela.hwnd)
                return True
        return False

    def dev_call_claude(self, mensagem: str = "") -> str:
        """Abre a pagina da Muse no navegador e, se houver mensagem, digita e envia.

        O login na Muse e do Rosielson (feito uma vez na janela do site); o Jarvis
        nunca ve a senha. Sem mensagem, so abre a pagina e foca a janela.

        Args:
            mensagem: texto para digitar no chat da Muse e enviar (Enter). Vazio =
                so abrir a pagina.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        texto = " ".join(str(mensagem).split())[:MAX_TEXTO_DITADO]
        windows.open_with_shell(self._settings.dev_claude_url)
        _dormir(3.0)
        focou = self._focar_navegador()
        if not texto:
            if focou:
                return "Abri a Muse. Pode falar que eu escrevo pra ela."
            return "Abri a Muse no navegador. Confira a janela e pode falar."
        windows.type_text(texto)
        windows.press_enter()
        logger.info("mensagem enviada para a Muse (%d caracteres)", len(texto))
        return "Mandei pra Muse. Da uma olhada na tela pra confirmar que caiu no chat."

    # ----------------------------------------------------------- editar video
    def _achar_video(self, arquivo: str) -> Path | None:
        """Video pedido: o apontado por nome/caminho ou o mais novo da pasta de entrada."""
        pasta = Path(self._settings.dev_videos_path)
        if arquivo.strip():
            apontado = Path(arquivo.strip())
            if apontado.is_file():
                return apontado
            candidato = pasta / apontado.name
            if candidato.is_file():
                return candidato
            return None
        if not pasta.is_dir():
            return None
        videos = [
            item
            for item in pasta.iterdir()
            if item.is_file() and item.suffix.lower() in EXTENSOES_VIDEO
        ]
        if not videos:
            return None
        return max(videos, key=lambda item: item.stat().st_mtime)

    def _registrar_video_pedido(self, video: Path, instrucoes: str) -> None:
        import json

        try:
            pasta = pasta_usuario()
            pasta.mkdir(parents=True, exist_ok=True)
            (pasta / ARQUIVO_VIDEO_PEDIDO).write_text(
                json.dumps(
                    {
                        "arquivo": video.name,
                        "instrucoes": instrucoes,
                        "enviado_em": datetime.now().timestamp(),
                    },
                    ensure_ascii=False,
                ),
                encoding="utf-8",
            )
        except OSError:
            logger.exception("nao consegui registrar o pedido de video")

    def dev_video_send_claude(self, instrucoes: str = "", arquivo: str = "") -> str:
        """Manda um video para a Muse melhorar (voz de estudio e imagem com IA).

        Caminho opcional e pesado: abre o chat da Muse, envia as instrucoes e
        acompanha. Quem melhora e a Muse (pipeline Kaggle). Anexar o arquivo no chat
        e um clique do Rosielson. Para a edicao basica, use as ferramentas locais.

        Args:
            instrucoes: o que ele quer no video (ex.: "melhora a voz e a imagem").
            arquivo: nome ou caminho do video; vazio = o mais novo da pasta de entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video = self._achar_video(arquivo)
        if video is None:
            return (
                "Nao achei video na pasta de entrada. Coloca o video em "
                "Documentos, Videos-DSL, entrada, e me fala de novo."
            )
        pedidos = " ".join(str(instrucoes).split())[:MAX_PEDIDO]
        mensagem = (
            f"Muse, edita esse video pra mim: {video.name}. "
            f"O que eu quero: {pedidos or 'edicao padrao de venda, com legenda'}. "
            "Quando ficar pronto, me devolve o video editado aqui no chat com um "
            "resumo curto do que foi feito."
        )
        resultado = self.dev_call_claude(mensagem)
        if "Mandei pra Muse" not in resultado:
            return resultado
        self._registrar_video_pedido(video, pedidos)
        grande = ""
        try:
            if video.stat().st_size > LIMITE_VIDEO_GRANDE:
                grande = (
                    " Esse video e grande: se o site nao aceitar o anexo, manda pelo "
                    "aplicativo da Muse no celular."
                )
        except OSError:
            pass
        return (
            f"Enviei as instrucoes pra Muse. Agora anexa o video {video.name} no chat: "
            f"clica no clipe de anexo e escolhe ele na pasta de entrada.{grande} "
            "A edicao leva alguns minutos na fila; me pergunta 'e o video?' que eu confiro."
        )

    def dev_video_status(self) -> str:
        """Confere se o video editado ja voltou; se sim, abre para ele assistir."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        import json

        try:
            pedido = json.loads(
                (pasta_usuario() / ARQUIVO_VIDEO_PEDIDO).read_text(encoding="utf-8")
            )
            enviado_em = float(pedido.get("enviado_em", 0))
        except (OSError, ValueError, AttributeError):
            return "Nao tem pedido de video em andamento. Me fala 'edita esse video' para comecar."
        pastas = [
            Path(self._settings.dev_videos_path).parent / "prontos",
            Path.home() / "Downloads",
        ]
        candidatos: list[Path] = []
        for pasta in pastas:
            if pasta.is_dir():
                candidatos += [
                    item
                    for item in pasta.iterdir()
                    if item.is_file()
                    and item.suffix.lower() in EXTENSOES_VIDEO
                    and item.stat().st_mtime > enviado_em
                ]
        if not candidatos:
            return (
                "Ainda editando. A Muse esta trabalhando no video; a fila de edicao "
                "leva alguns minutos. Me pergunta de novo daqui a pouco."
            )
        pronto = max(candidatos, key=lambda item: item.stat().st_mtime)
        windows.open_with_shell(pronto)
        resumo = ""
        texto_resumo = pronto.with_suffix(".txt")
        if texto_resumo.is_file():
            try:
                linhas = texto_resumo.read_text(encoding="utf-8", errors="replace").splitlines()
                resumo = " Resumo: " + " ".join(linhas[:3])[:240]
            except OSError:
                resumo = ""
        try:
            (pasta_usuario() / ARQUIVO_VIDEO_PEDIDO).unlink()
        except OSError:
            pass
        return f"Video pronto: {pronto.name}. Abri pra voce assistir.{resumo}"

    # --------------------------------------------------- editor de video local
    def _executar(self, args: list[str], timeout: float) -> tuple[int, str]:
        """Roda um comando fixo (ffmpeg/winget) e devolve (codigo, saida)."""
        try:
            proc = subprocess.run(
                args,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=timeout,
                check=False,
            )
        except subprocess.TimeoutExpired:
            return 1, "tempo esgotado"
        except OSError:
            return 1, "nao consegui rodar o comando"
        return proc.returncode, f"{proc.stdout}\n{proc.stderr}"

    def _achar_ffmpeg(self) -> str | None:
        """ffmpeg configurado, no PATH, junto do pacote ou instalado via winget."""
        import shutil

        configurado = self._settings.dev_ffmpeg_path
        if configurado and Path(configurado).is_file():
            return configurado
        achado = shutil.which("ffmpeg")
        if achado:
            return achado
        junto = pasta_pacote() / "ffmpeg" / "ffmpeg.exe"
        if junto.is_file():
            return str(junto)
        logger.info("ffmpeg nao encontrado; tentando instalar com winget")
        codigo, _ = self._executar(
            [
                "winget", "install", "--id", "Gyan.FFmpeg", "--silent",
                "--accept-package-agreements", "--accept-source-agreements",
            ],
            600.0,
        )
        if codigo == 0:
            return shutil.which("ffmpeg")
        return None

    def _duracao(self, ffmpeg: str, video: Path) -> float:
        _, saida = self._executar([ffmpeg, "-i", str(video)], 60.0)
        achou = re.search(r"Duration:\s*(\d+):(\d+):([\d.]+)", saida)
        if not achou:
            return 0.0
        return int(achou.group(1)) * 3600 + int(achou.group(2)) * 60 + float(achou.group(3))

    def _saida_prontos(self, video: Path, sufixo: str) -> Path:
        """Arquivo de saida na pasta prontos, sem nunca sobrescrever."""
        prontos = Path(self._settings.dev_videos_path).parent / "prontos"
        prontos.mkdir(parents=True, exist_ok=True)
        destino = prontos / f"{video.stem}-{sufixo}.mp4"
        contador = 2
        while destino.exists():
            destino = prontos / f"{video.stem}-{sufixo}-{contador}.mp4"
            contador += 1
        return destino

    def _abrir_resultado(self, destino: Path, antes: float, depois: float, feito: str) -> str:
        windows.open_with_shell(destino)
        tempos = ""
        if antes and depois:
            tempos = f" Era {antes:.0f} segundos, ficou {depois:.0f}."
        return f"Pronto: {feito} O arquivo e {destino.name}, ja abri pra voce assistir.{tempos}"

    def _video_ou_aviso(self, arquivo: str) -> tuple[Path | None, str]:
        video = self._achar_video(arquivo)
        if video is None:
            return None, (
                "Nao achei video na pasta de entrada. Coloca o video em "
                "Documentos, Videos-DSL, entrada, e me fala de novo."
            )
        return video, ""

    def dev_video_remove_pauses(self, arquivo: str = "") -> str:
        """Tira as pausas e silencios do video (ffmpeg, com margem para nao cortar fala).

        Args:
            arquivo: nome ou caminho do video; vazio = o mais novo da pasta de entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            return aviso
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        limiar = self._settings.dev_silence_db
        codigo, saida = self._executar(
            [
                ffmpeg, "-i", str(video),
                "-af", f"silencedetect=noise={limiar}dB:d=0.6",
                "-f", "null", "-",
            ],
            600.0,
        )
        duracao = self._duracao(ffmpeg, video)
        segmentos = segmentos_manter(
            parse_silencedetect(saida), duracao, self._settings.dev_silence_margin_s
        )
        if not segmentos or (len(segmentos) == 1 and segmentos[0][1] - segmentos[0][0] >= duracao - 0.2):
            return "Nao achei pausas para tirar nesse video. Ele ja esta enxuto."
        destino = self._saida_prontos(video, "sem-pausas")
        codigo, _ = self._executar(
            [
                ffmpeg, "-y", "-i", str(video),
                "-filter_complex", filtro_cortes(segmentos),
                "-map", "[vout]", "-map", "[aout]",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-c:a", "aac", "-b:a", "160k", str(destino),
            ],
            TIMEOUTS["atualizar_jarvis"],
        )
        if codigo != 0 or not destino.is_file():
            return "Nao consegui tirar as pausas. O video original continua intacto."
        return self._abrir_resultado(
            destino, duracao, self._duracao(ffmpeg, destino), "tirei as pausas."
        )

    def dev_video_cut(self, inicio: str, fim: str, arquivo: str = "") -> str:
        """Corta o video entre dois tempos falados (ex.: de "10" a "20 segundos").

        Args:
            inicio: tempo inicial falado (ex.: "10", "1:20", "1 minuto e 5").
            fim: tempo final falado.
            arquivo: nome ou caminho do video; vazio = o mais novo da entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        try:
            comeco = parse_tempo(inicio)
            termino = parse_tempo(fim)
        except ValueError:
            return "Nao entendi os tempos do corte. Fala assim: corta de 10 a 20 segundos."
        if termino <= comeco:
            return "O tempo final precisa ser maior que o inicial."
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            return aviso
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        destino = self._saida_prontos(video, "cortado")
        codigo, _ = self._executar(
            comando_corte(ffmpeg, video, destino, comeco, termino), 1800.0
        )
        if codigo != 0 or not destino.is_file():
            return "Nao consegui cortar o video. O original continua intacto."
        return self._abrir_resultado(
            destino, self._duracao(ffmpeg, video), self._duracao(ffmpeg, destino),
            f"cortei de {comeco:.0f} a {termino:.0f} segundos.",
        )

    def dev_video_join(self) -> str:
        """Junta todos os videos da pasta de entrada, na ordem dos nomes."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        pasta = Path(self._settings.dev_videos_path)
        videos = sorted(
            item
            for item in pasta.iterdir()
            if item.is_file() and item.suffix.lower() in EXTENSOES_VIDEO
        ) if pasta.is_dir() else []
        if len(videos) < 2:
            return "Preciso de pelo menos dois videos na pasta de entrada para juntar."
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        destino = self._saida_prontos(videos[0], "junto")
        codigo, _ = self._executar(comando_juntar(ffmpeg, videos, destino), 1800.0)
        if codigo != 0 or not destino.is_file():
            return "Nao consegui juntar os videos. Os originais continuam intactos."
        return self._abrir_resultado(
            destino, 0.0, self._duracao(ffmpeg, destino),
            f"juntei {len(videos)} videos em um so.",
        )

    def _transcrever(self, video: Path) -> list[tuple[float, float, str]] | None:
        """Transcreve com Whisper local (CPU); None se nao der (instala na 1a vez)."""
        try:
            from faster_whisper import WhisperModel
        except ImportError:
            logger.info("faster-whisper ausente; instalando")
            codigo, _ = self._executar(
                [sys.executable, "-m", "pip", "install", "faster-whisper", "--quiet"], 900.0
            )
            if codigo != 0:
                return None
            try:
                from faster_whisper import WhisperModel
            except ImportError:
                return None
        try:
            modelo = WhisperModel(
                self._settings.dev_whisper_model, device="cpu", compute_type="int8"
            )
            segmentos, _info = modelo.transcribe(
                str(video), language="pt", word_timestamps=True
            )
            palavras: list[tuple[float, float, str]] = []
            for segmento in segmentos:
                for palavra in segmento.words or []:
                    texto = palavra.word.strip()
                    if texto:
                        palavras.append((float(palavra.start), float(palavra.end), texto))
            return palavras
        except Exception:  # noqa: BLE001 - transcricao nunca derruba o Jarvis
            logger.exception("falha na transcricao local")
            return None

    def dev_video_subtitles(self, arquivo: str = "") -> str:
        """Coloca legenda automatica queimada no video (Whisper local, padrao dele).

        Args:
            arquivo: nome ou caminho do video; vazio = o mais novo da pasta de entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            return aviso
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        palavras = self._transcrever(video)
        if not palavras:
            return (
                "Nao consegui transcrever o video aqui. Na primeira vez o modelo de "
                "legenda baixa sozinho e demora; tenta de novo em alguns minutos."
            )
        destino = self._saida_prontos(video, "legendado")
        arquivo_ass = destino.with_suffix(".ass")
        arquivo_ass.write_text(gerar_ass(palavras), encoding="utf-8")
        codigo, _ = self._executar(
            comando_legenda(ffmpeg, video, arquivo_ass, destino), 3600.0
        )
        if codigo != 0 or not destino.is_file():
            return "Nao consegui queimar a legenda. O original continua intacto."
        return self._abrir_resultado(
            destino, 0.0, self._duracao(ffmpeg, destino),
            "legenda colocada, branca com a palavra amarela acompanhando a fala.",
        )

    def dev_video_improve_audio(self, arquivo: str = "") -> str:
        """Melhora o audio basico: menos ruido de fundo e volume normalizado.

        Args:
            arquivo: nome ou caminho do video; vazio = o mais novo da pasta de entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            return aviso
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        destino = self._saida_prontos(video, "audio")
        codigo, _ = self._executar(comando_audio(ffmpeg, video, destino), 1800.0)
        if codigo != 0 or not destino.is_file():
            return "Nao consegui melhorar o audio. O original continua intacto."
        return self._abrir_resultado(
            destino, 0.0, self._duracao(ffmpeg, destino),
            "audio limpo e volume normalizado.",
        )

    def dev_video_preview(self, arquivo: str = "") -> str:
        """Gera a previa leve para WhatsApp (720p, arquivo pequeno).

        Args:
            arquivo: nome ou caminho do video; vazio = o mais novo da entrada/prontos.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            prontos = Path(self._settings.dev_videos_path).parent / "prontos"
            recentes = sorted(
                (i for i in prontos.iterdir() if i.is_file() and i.suffix.lower() in EXTENSOES_VIDEO),
                key=lambda i: i.stat().st_mtime,
            ) if prontos.is_dir() else []
            if not recentes:
                return aviso
            video = recentes[-1]
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is None:
            return MSG_SEM_FFMPEG
        destino = self._saida_prontos(video, "previa")
        codigo, _ = self._executar(comando_previa(ffmpeg, video, destino), 1800.0)
        if codigo != 0 or not destino.is_file():
            return "Nao consegui gerar a previa. O original continua intacto."
        return self._abrir_resultado(
            destino, 0.0, self._duracao(ffmpeg, destino),
            "previa leve pronta para o WhatsApp.",
        )

    def dev_edit_video(self, instrucoes: str = "", arquivo: str = "") -> str:
        """Edicao basica local completa: tira pausas, melhora o audio e legenda.

        Roda no PC com ffmpeg e Whisper local, sem depender da Muse nem do Kaggle.
        Melhorias pesadas (voz de estudio, imagem com IA) sao do comando
        dev_video_send_claude.

        Args:
            instrucoes: o que ele quer (ex.: "tira as pausas e coloca legenda");
                vazio = edicao completa padrao.
            arquivo: nome ou caminho do video; vazio = o mais novo da entrada.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        video, aviso = self._video_ou_aviso(arquivo)
        if video is None:
            return aviso
        pedidos = " ".join(str(instrucoes).split()).lower()
        quer_pausas = not pedidos or "pausa" in pedidos or "silencio" in pedidos
        quer_audio = not pedidos or "audio" in pedidos or "som" in pedidos or "ruido" in pedidos
        quer_legenda = not pedidos or "legenda" in pedidos
        etapas: list[str] = []
        atual = video
        if quer_pausas:
            resultado = self.dev_video_remove_pauses(str(atual))
            if resultado.startswith("Pronto:"):
                etapas.append("pausas tiradas")
                atual = self._ultimo_pronto("sem-pausas") or atual
            elif "ja esta enxuto" in resultado:
                etapas.append("sem pausas para tirar")
            else:
                return resultado
        if quer_audio:
            resultado = self.dev_video_improve_audio(str(atual))
            if resultado.startswith("Pronto:"):
                etapas.append("audio melhorado")
                atual = self._ultimo_pronto("audio") or atual
            else:
                return resultado
        if quer_legenda:
            resultado = self.dev_video_subtitles(str(atual))
            if resultado.startswith("Pronto:"):
                etapas.append("legenda colocada")
                atual = self._ultimo_pronto("legendado") or atual
            else:
                return resultado
        ffmpeg = self._achar_ffmpeg()
        if ffmpeg is not None and atual != video:
            destino = self._saida_prontos(video, "editado")
            codigo, _ = self._executar(
                [ffmpeg, "-y", "-i", str(atual), "-c", "copy", str(destino)], 600.0
            )
            if codigo == 0 and destino.is_file():
                atual = destino
        windows.open_with_shell(atual)
        return (
            f"Edicao pronta, Rosielson: {', '.join(etapas)}. "
            f"O arquivo final e {atual.name}, ja abri pra voce assistir."
        )

    # ---------------------------------------------- ditado em qualquer janela
    def dev_type_here(self, texto: str, confirmar: bool = False) -> str:
        """Digita o texto ditado na janela em foco agora (nao so no VS Code).

        Em janela de conversa (WhatsApp, Instagram, Direct), primeiro anuncia a
        janela e pede confirmacao por voz; nunca aperta Enter sozinho — enviar
        continua sendo o clique do Rosielson.

        Args:
            texto: o texto ditado para digitar.
            confirmar: True depois que ele confirmar a janela de conversa.
        """
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        limpo = " ".join(str(texto).split())
        if not limpo:
            return "Nao entendi o texto para digitar. Pode repetir?"
        if len(limpo) > MAX_TEXTO_DITADO:
            return "Texto muito longo para digitar de uma vez."
        janela = windows.janela_em_foco()
        nome_janela = (janela.title or janela.process) if janela else "a janela aberta"
        if janela is not None and _janela_de_conversa(janela.title, janela.process) and not confirmar:
            return (
                f"CONFIRMACAO_NECESSARIA: Vou digitar em {nome_janela}. "
                "Posso digitar? (Eu nao aperto enviar; o envio e seu clique.)"
            )
        windows.type_text(limpo)
        return f"Digitei em {nome_janela}. Confere na tela; enviar e com voce."

    def dev_dictate_here(self) -> str:
        """Abre o ditado por voz do Windows (Win+H) na janela em foco atual."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        janela = windows.janela_em_foco()
        nome_janela = (janela.title or janela.process) if janela else "a janela aberta"
        windows.press_win_h()
        return f"Ditado aberto em {nome_janela}. Pode falar que o Windows escreve."

    # --------------------------------------------------- projeto: mudou/testes
    def dev_project_changes(self) -> str:
        """Fala o que mudou no projeto: arquivos alterados e commits novos no GitHub."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        return self._rodar_script("status_projeto")

    def dev_run_tests(self) -> str:
        """Roda os testes do projeto e fala o resultado resumido (passou ou falhou)."""
        if not windows.IS_WINDOWS:
            return ONLY_WINDOWS
        resultado = self._rodar_script("rodar_testes")
        self._guardar_saida("ultimo-teste.txt", resultado)
        return resultado

    def dev_read_last_error(self) -> str:
        """Le o erro do ultimo teste/build que falhou, resumido."""
        arquivo = pasta_usuario() / "ultimo-teste.txt"
        try:
            texto = arquivo.read_text(encoding="utf-8")
        except OSError:
            return "Nao tenho erro guardado. Roda os testes primeiro que eu guardo o resultado."
        linhas = [
            linha.strip()
            for linha in texto.splitlines()
            if any(marca in linha.lower() for marca in ("error", "erro", "failed", "falhou", "assert"))
        ]
        if not linhas:
            return "O ultimo teste nao mostrou erro. " + texto[:300]
        return "O erro foi: " + " | ".join(linhas[:5])[:1500]

    def _guardar_saida(self, nome: str, texto: str) -> None:
        try:
            destino = pasta_usuario() / nome
            destino.parent.mkdir(parents=True, exist_ok=True)
            destino.write_text(texto, encoding="utf-8")
        except OSError:
            logger.warning("nao consegui guardar a saida em %s", nome, exc_info=True)

    def _ultimo_pronto(self, sufixo: str) -> Path | None:
        prontos = Path(self._settings.dev_videos_path).parent / "prontos"
        if not prontos.is_dir():
            return None
        candidatos = [
            i for i in prontos.iterdir()
            if i.is_file() and f"-{sufixo}" in i.stem and i.suffix.lower() in EXTENSOES_VIDEO
        ]
        if not candidatos:
            return None
        return max(candidatos, key=lambda i: i.stat().st_mtime)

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

    # ------------------------------------------------- pedidos de comando novo
    def log_unknown_request(self, pedido: str) -> str:
        """Registra um pedido que o Jarvis ainda nao sabe fazer, para virar comando novo.

        Args:
            pedido: o que o Rosielson pediu, nas palavras dele (resumo curto).
        """
        texto = " ".join(str(pedido).split())[:MAX_PEDIDO]
        if not texto:
            return "Nao entendi o pedido para registrar. Pode repetir?"
        try:
            pasta = pasta_usuario()
            pasta.mkdir(parents=True, exist_ok=True)
            carimbo = datetime.now().strftime("%Y-%m-%d %H:%M")
            with (pasta / ARQUIVO_PEDIDOS).open("a", encoding="utf-8") as arquivo:
                arquivo.write(f"{carimbo} | {texto}\n")
        except OSError:
            logger.exception("nao consegui registrar o pedido nao atendido")
            return "Nao consegui anotar esse pedido agora."
        logger.info("pedido nao atendido registrado")
        return "Anotei esse pedido para virar comando novo depois."

    def save_command_request(
        self, frase: str, o_que_deve_acontecer: str, confirmacoes: str = ""
    ) -> str:
        """Salva a especificacao de um comando novo pedido pelo Rosielson ("aprende isso").

        O Jarvis nao cria nem executa codigo novo: quem implementa e testa e a Muse ou o
        Claude Code, pelo GitHub; o Jarvis recebe o comando pronto pelo "se atualiza".

        Args:
            frase: a frase falada que deve disparar o comando.
            o_que_deve_acontecer: o que o comando deve fazer, nas palavras dele.
            confirmacoes: confirmacoes necessarias antes de agir (vazio = nenhuma).
        """
        frase_limpa = " ".join(str(frase).split())[:MAX_PEDIDO]
        descricao = " ".join(str(o_que_deve_acontecer).split())[:MAX_PEDIDO]
        confirmacoes_limpas = " ".join(str(confirmacoes).split())[:MAX_PEDIDO]
        if not frase_limpa or not descricao:
            return "Preciso da frase do comando e do que ele deve fazer para salvar o pedido."
        slug = _slug_pedido(frase_limpa)
        carimbo = datetime.now()
        conteudo = (
            f"# Pedido de comando novo: {frase_limpa}\n\n"
            f"- **Data do pedido:** {carimbo.strftime('%Y-%m-%d %H:%M')}\n"
            f"- **Frase falada:** \"{frase_limpa}\"\n"
            f"- **O que deve acontecer:** {descricao}\n"
            f"- **Confirmacoes necessarias:** {confirmacoes_limpas or 'nenhuma informada'}\n"
            "- **Status:** aguardando implementacao\n\n"
            "## Como implementar (Muse / Claude Code)\n\n"
            "Seguir o padrao da secao 6 do CLAUDE.md: comando FIXO novo (script proprio "
            "ou ferramenta fechada), entrada em SCRIPTS/TIMEOUTS/TOOL_TIMEOUTS quando for "
            "script, nome em TOOL_NAMES, permissao no mapa de permissoes.py, frase mapeada "
            "em persona.py e teste em tests/. Nada de terminal livre nem codigo gerado em "
            "tempo de execucao. Depois de publicar no GitHub, o Jarvis recebe pelo comando "
            "\"se atualiza\". Ao concluir, mover este pedido para Concluidas no PENDENCIAS.md.\n"
        )
        try:
            pasta = pasta_usuario() / PASTA_PEDIDOS_COMANDO
            pasta.mkdir(parents=True, exist_ok=True)
            destino = pasta / f"{carimbo.strftime('%Y%m%d-%H%M')}-{slug}.md"
            destino.write_text(conteudo, encoding="utf-8")
        except OSError:
            logger.exception("nao consegui salvar o pedido de comando")
            return "Nao consegui salvar esse pedido agora."
        logger.info("pedido de comando salvo: %s", destino.name)
        return (
            "Pedido salvo. Quem cria e testa o comando e a Muse ou o Claude Code, pelo "
            "GitHub; quando ficar pronto, e so me falar 'se atualiza' que eu recebo."
        )
