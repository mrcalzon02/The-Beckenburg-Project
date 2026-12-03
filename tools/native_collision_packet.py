"""Read the named component records from a native HCS2 collision packet."""

import struct


def split_native(path):
    raw = path.read_bytes()
    magic, count, total = struct.unpack_from('>III', raw)
    assert magic == 0x48435332
    cursor = 12
    parts = []
    for _ in range(count):
        start = cursor
        size, = struct.unpack_from('>H', raw, cursor)
        cursor += 2
        name = raw[cursor:cursor + size].decode('utf8')
        cursor += size
        _, faces = struct.unpack_from('>BI', raw, cursor)
        cursor += 5 + 37 * faces
        parts.append((name, faces, raw[start:cursor]))
    assert cursor == len(raw) and sum(part[1] for part in parts) == total
    return parts
