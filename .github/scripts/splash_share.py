#!/usr/bin/env python3
"""Prints the share of a screenshot's pixels that match the studio splash colour (#01161C).

Standard library only, so it runs on any CI runner. Usage: splash_share.py screen.png
"""
import struct
import sys
import zlib

TARGET = (0x01, 0x16, 0x1C)


def pixels(path):
    data = open(path, "rb").read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
    pos, idat, width, height, ctype = 8, b"", 0, 0, 0
    while pos < len(data):
        length, kind = struct.unpack(">I4s", data[pos:pos + 8])
        chunk = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", chunk)
            assert depth == 8 and interlace == 0 and ctype in (2, 6), "unsupported PNG"
        elif kind == b"IDAT":
            idat += chunk
        pos += 12 + length
    bpp = 4 if ctype == 6 else 3
    raw = zlib.decompress(idat)
    stride = width * bpp
    prev = bytearray(stride)
    i = 0
    for _ in range(height):
        f = raw[i]
        line = bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if f == 1:
                line[x] = (line[x] + a) & 255
            elif f == 2:
                line[x] = (line[x] + b) & 255
            elif f == 3:
                line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        yield line, bpp, width
        prev = line


def main():
    hit = total = 0
    for line, bpp, width in pixels(sys.argv[1]):
        for x in range(0, width * bpp, bpp * 4):  # every 4th pixel is plenty
            total += 1
            if all(abs(line[x + k] - TARGET[k]) <= 6 for k in range(3)):
                hit += 1
    print(round(100 * hit / max(total, 1)))


if __name__ == "__main__":
    main()
