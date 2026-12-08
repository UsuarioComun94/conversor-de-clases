import math
import struct


def decode_wav(raw, samples, name):
    def check(ok):
        if not ok:
            raise ValueError(f'Formato/muestras incorrectos: {name}')
    check(len(raw) >= 12 and raw[:4] == b'RIFF' and raw[8:12] == b'WAVE')
    check(struct.unpack_from('<I', raw, 4)[0] + 8 == len(raw))
    offset, fmt, data = 12, None, None
    while offset < len(raw):
        check(offset + 8 <= len(raw))
        kind, size = struct.unpack_from('<4sI', raw, offset)
        start = offset + 8
        end = start + size
        check(end + (size & 1) <= len(raw))
        if kind == b'fmt ':
            check(fmt is None and size >= 16)
            fmt = struct.unpack_from('<HHIIHH', raw, start)
        elif kind == b'data':
            check(data is None)
            data = memoryview(raw)[start:end]
        offset = end + (size & 1)
    check(fmt is not None and data is not None)
    code, channels, rate, byte_rate, alignment, bits = fmt
    check(channels == 1 and rate == 16000)
    check((code, bits, alignment) in ((1, 16, 2), (3, 32, 4)))
    check(byte_rate == rate * alignment and len(data) == samples * alignment)
    if code == 1:
        return bytes(data), 'pcm_s16le'
    pcm = bytearray(samples * 2)
    for i, (value,) in enumerate(struct.iter_unpack('<f', data)):
        check(math.isfinite(value) and -1.0 <= value <= 1.0)
        struct.pack_into('<h', pcm, i * 2, min(32767, round(value * 32768)))
    return bytes(pcm), 'pcm_f32le'
