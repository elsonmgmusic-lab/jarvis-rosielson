"""Captura de tela do Windows (so quando o Rosielson pede) em PNG.

Usa BitBlt via ctypes (sem dependencia nova) e monta o PNG com zlib da biblioteca
padrao. A imagem fica em memoria: nada e salvo em disco.
"""

from __future__ import annotations

import struct
import zlib

from jarvis.os_integration import windows


def _chunk(tipo: bytes, dados: bytes) -> bytes:
    return (
        struct.pack(">I", len(dados))
        + tipo
        + dados
        + struct.pack(">I", zlib.crc32(tipo + dados) & 0xFFFFFFFF)
    )


def png_de_bgra(largura: int, altura: int, pixels_bgra: bytes) -> bytes:
    """Monta um PNG RGB a partir de pixels BGRA (formato do BitBlt), de baixo p/ cima."""
    linhas = bytearray()
    passo = largura * 4
    for y in range(altura - 1, -1, -1):  # DIB vem invertido
        linha = pixels_bgra[y * passo : (y + 1) * passo]
        rgb = bytearray(largura * 3)
        rgb[0::3] = linha[2::4]
        rgb[1::3] = linha[1::4]
        rgb[2::3] = linha[0::4]
        linhas.append(0)
        linhas.extend(rgb)
    ihdr = struct.pack(">IIBBBBB", largura, altura, 8, 2, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _chunk(b"IHDR", ihdr)
        + _chunk(b"IDAT", zlib.compress(bytes(linhas), 6))
        + _chunk(b"IEND", b"")
    )


def capturar_tela_png() -> bytes | None:
    """Foto da tela principal em PNG; None fora do Windows ou se algo falhar."""
    if not windows.IS_WINDOWS:
        return None
    import ctypes

    user32 = ctypes.windll.user32  # type: ignore[attr-defined]
    gdi32 = ctypes.windll.gdi32  # type: ignore[attr-defined]
    largura = user32.GetSystemMetrics(0)
    altura = user32.GetSystemMetrics(1)
    if largura <= 0 or altura <= 0:
        return None
    hdc_tela = user32.GetDC(0)
    hdc_mem = gdi32.CreateCompatibleDC(hdc_tela)
    bitmap = gdi32.CreateCompatibleBitmap(hdc_tela, largura, altura)
    try:
        gdi32.SelectObject(hdc_mem, bitmap)
        SRCCOPY = 0x00CC0020
        if not gdi32.BitBlt(hdc_mem, 0, 0, largura, altura, hdc_tela, 0, 0, SRCCOPY):
            return None

        class BITMAPINFOHEADER(ctypes.Structure):
            _fields_ = [
                ("biSize", ctypes.c_uint32),
                ("biWidth", ctypes.c_int32),
                ("biHeight", ctypes.c_int32),
                ("biPlanes", ctypes.c_uint16),
                ("biBitCount", ctypes.c_uint16),
                ("biCompression", ctypes.c_uint32),
                ("biSizeImage", ctypes.c_uint32),
                ("biXPelsPerMeter", ctypes.c_int32),
                ("biYPelsPerMeter", ctypes.c_int32),
                ("biClrUsed", ctypes.c_uint32),
                ("biClrImportant", ctypes.c_uint32),
            ]

        cabecalho = BITMAPINFOHEADER()
        cabecalho.biSize = ctypes.sizeof(BITMAPINFOHEADER)
        cabecalho.biWidth = largura
        cabecalho.biHeight = altura
        cabecalho.biPlanes = 1
        cabecalho.biBitCount = 32
        cabecalho.biCompression = 0
        buffer = ctypes.create_string_buffer(largura * altura * 4)
        if not gdi32.GetDIBits(hdc_mem, bitmap, 0, altura, buffer, ctypes.byref(cabecalho), 0):
            return None
        return png_de_bgra(largura, altura, buffer.raw)
    finally:
        gdi32.DeleteObject(bitmap)
        gdi32.DeleteDC(hdc_mem)
        user32.ReleaseDC(0, hdc_tela)
