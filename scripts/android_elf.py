import struct


def verify_elf(data, abi):
    machines = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62), "x86": (1, 3)}
    elf_class, machine = machines[abi]
    if len(data) < 64 or data[:6] != b"\x7fELF" + bytes((elf_class, 1)) or struct.unpack_from("<H", data, 18)[0] != machine:
        raise ValueError(f"Wrong ELF architecture for {abi}")
    if elf_class == 2:
        start = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        align_at, fmt = 48, "<Q"
    else:
        start = struct.unpack_from("<I", data, 28)[0]
        size, count = struct.unpack_from("<HH", data, 42)
        align_at, fmt = 28, "<I"
    if size < align_at + struct.calcsize(fmt) or start + size * count > len(data):
        raise ValueError(f"Invalid ELF program headers for {abi}")
    loads = [struct.unpack_from(fmt, data, offset + align_at)[0]
             for offset in range(start, start + size * count, size)
             if struct.unpack_from("<I", data, offset)[0] == 1]
    if not loads or min(loads) < (16384 if elf_class == 2 else 4096):
        raise ValueError(f"Invalid ELF load alignment for {abi}")


def verify_hardening(data, abi):
    verify_elf(data, abi)
    if struct.unpack_from("<H", data, 16)[0] != 3:
        raise ValueError("Native library is not ET_DYN")
    if data[4] == 2:
        start = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        entry = "<qQ"
        def segment(at):
            kind, flags, offset, _, _, length = struct.unpack_from("<IIQQQQ", data, at)
            return kind, flags, offset, length
    else:
        start = struct.unpack_from("<I", data, 28)[0]
        size, count = struct.unpack_from("<HH", data, 42)
        entry = "<iI"
        def segment(at):
            kind, offset, _, _, length, _, flags = struct.unpack_from("<IIIIIII", data, at)
            return kind, flags, offset, length
    segments = [segment(at) for at in range(start, start + size * count, size)]
    if any(kind == 1 and flags & 3 == 3 for kind, flags, _, _ in segments):
        raise ValueError("Writable executable native segment")
    stacks = [flags for kind, flags, _, _ in segments if kind == 0x6474E551]
    if len(stacks) != 1 or stacks[0] & 1:
        raise ValueError("Missing or executable GNU_STACK")
    if not any(kind == 0x6474E552 and length for kind, _, _, length in segments):
        raise ValueError("Missing GNU_RELRO")
    dynamic = [(offset, length) for kind, _, offset, length in segments if kind == 2]
    if len(dynamic) != 1:
        raise ValueError("Missing or duplicate PT_DYNAMIC")
    offset, length = dynamic[0]
    width = struct.calcsize(entry)
    if not length or length % width or offset + length > len(data):
        raise ValueError("Invalid dynamic table")
    tags = []
    for at in range(offset, offset + length, width):
        tag, value = struct.unpack_from(entry, data, at)
        if tag == 0:
            break
        tags.append((tag, value))
    else:
        raise ValueError("Unterminated dynamic table")
    if any(tag in (15, 22, 29) or (tag == 30 and value & 4) for tag, value in tags):
        raise ValueError("Unexpected RPATH, RUNPATH, or TEXTREL")
    if not any(tag == 24 or (tag == 30 and value & 8) or (tag == 0x6FFFFFFB and value & 1)
               for tag, value in tags):
        raise ValueError("Missing immediate binding for full RELRO")
