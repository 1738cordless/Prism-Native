#!/usr/bin/env python3
"""Hello Games HGPAK v2 archives (No Man's Sky: NMSARC.*.pak) and Switch .nvb shader binaries.

Layout of an HGPAK v2 archive (all little-endian u64 after the 8-byte magic):
  - 0x00: b'HGPAK\\0\\0\\0' (magic)
  - 0x08: version (2)
  - 0x10: file count (entry 0 is the newline-separated manifest of file[1..n-1] paths)
  - 0x18: block count (128 KiB = 0x20000 uncompressed blocks)
  - 0x20: compressed flag (0 = raw, 1 = Oodle Kraken 128 KiB blocks)
  - 0x28: data offset (0x30 + file_count * 32 + (block_count * 8 if compressed else 0))
  - 0x30: file table, file_count * 32 bytes: {u64 hash_lo, u64 hash_hi, u64 offset, u64 size}
          where offset is data_offset + decompressed byte offset of the entry.
  - block table (when compressed != 0): block_count * 8 bytes of compressed block sizes.
          Each block in the data area starts at a 16-byte aligned offset; a block whose
          stored size equals 0x20000 is stored uncompressed, otherwise it is an Oodle stream
          decoding to 0x20000 bytes (including the final block, zero-padded to 0x20000).

Switch .nvb shader binary (shaders/code/bin/switch/*.nvb):
  - +0x00: u64 ctrl_off, +0x08: u64 code_off
  - at ctrl_off: {u64 hdr_size (0x20), u64 hash, u64 zero, u64 ctrl_len}, followed by NVN control (0x98761234)
  - at code_off: {u64 hdr_size (0x20), u64 hash, u64 zero, u64 code_len}, followed by NVN code (0x12345678 / 0x12345679)

The Oodle streams are decoded by the decoder the caller passes (oodle(compressed, raw_len) -> bytes),
using the game's own OodleLZ_Decompress on the phone/Mac or DM_OODLE_OOZ on a PC.
PEANUTS(upstream-candidate): Hello Games HGPAK v2 reader for No Man's Sky."""
import struct, sys

MAGIC = b'HGPAK\x00\x00\x00'
BLOCK_SIZE = 0x20000


def nvb_shader(d):
    """Parse a Switch .nvb binary into (control_bytes, code_bytes), or None if malformed."""
    n = len(d)
    if n < 0x60:
        return None
    ctrl_off, code_off = struct.unpack_from('<2Q', d, 0)
    if ctrl_off < 0x10 or ctrl_off + 0x20 > n or code_off < 0x10 or code_off + 0x20 > n:
        return None
    ch0, _, _, clen = struct.unpack_from('<4Q', d, ctrl_off)
    kh0, _, _, klen = struct.unpack_from('<4Q', d, code_off)
    c_start = ctrl_off + ch0
    k_start = code_off + kh0
    if ch0 < 0x20 or kh0 < 0x20 or clen < 0x24 or klen < 0x30:
        return None
    if c_start + clen > n or k_start + klen > n:
        return None
    return bytes(d[c_start:c_start + clen]), bytes(d[k_start:k_start + klen])


def pair_label(rel, name):
    """Label for a .nvb shader inside an HGPAK archive.
    Vertex/fragment pairs named *_vert_*.nvb and *_frag_*.nvb share a #var label so
    shader_split.var_pairs() records them in shader_pairs.tsv."""
    slash = name.rfind('/')
    dirp, base = (name[:slash + 1], name[slash + 1:]) if slash >= 0 else ('', name)
    if '_vert_' in base:
        return f'/{rel}#{dirp}{base.replace("_vert_", "_", 1)}#var'
    if '_frag_' in base:
        return f'/{rel}#{dirp}{base.replace("_frag_", "_", 1)}#var'
    return f'/{rel}#{name}'


def entries(d, label, oodle, only_ext=('.nvb',)):
    """Yield (name, data) for matching entries of an HGPAK v2 archive.
    Reads the manifest (entry 0) first and returns immediately if no entry matches only_ext,
    skipping non-shader archives without decompressing their data blocks."""
    def bad(why):
        sys.exit(f'[RED] {label}: {why}')

    n = len(d)
    if n < 0x30:
        bad(f'{n:#x} bytes: shorter than an HGPAK header')
    magic, ver, nfiles, nblocks, comp, doff = struct.unpack_from('<8s5Q', d, 0)
    if magic != MAGIC:
        bad(f'magic {magic!r}, not HGPAK')
    if ver != 2:
        bad(f'HGPAK version {ver}, only version 2 is supported')
    if nfiles < 1:
        return

    ftab_end = 0x30 + nfiles * 32
    btab_end = ftab_end + (nblocks * 8 if comp else 0)
    if doff < btab_end or doff > n:
        bad(f'data offset {doff:#x} inconsistent with {nfiles} files and {nblocks} blocks (file size {n:#x})')

    file_ents = [struct.unpack_from('<4Q', d, 0x30 + i * 32) for i in range(nfiles)]

    if comp:
        blk_sizes = struct.unpack_from(f'<{nblocks}Q', d, ftab_end)
        blk_offs = []
        pos = doff
        for csz in blk_sizes:
            if pos + csz > n:
                bad(f'compressed block at {pos:#x} (len {csz:#x}) passes archive end {n:#x}')
            blk_offs.append(pos)
            pos = (pos + csz + 15) & ~15
        cache = {}

        def get_block(bi):
            blk = cache.get(bi)
            if blk is not None:
                return blk
            if bi < 0 or bi >= nblocks:
                bad(f'block index {bi} out of range ({nblocks})')
            csz = blk_sizes[bi]
            raw = bytes(d[blk_offs[bi]:blk_offs[bi] + csz])
            if csz == BLOCK_SIZE:
                dec = raw
            else:
                dec = oodle(raw, BLOCK_SIZE)
                if dec is None or len(dec) != BLOCK_SIZE:
                    bad(f'block {bi}: Oodle stream ({csz:#x} B) did not decode to {BLOCK_SIZE:#x} B')
            # Keep a small sliding cache (current + previous block) to bound RAM on 8 GB handhelds
            if len(cache) >= 4:
                oldest = min(cache)
                if oldest < bi - 1:
                    del cache[oldest]
            cache[bi] = dec
            return dec

        def read_span(off, sz):
            if sz == 0:
                return b''
            b0 = off // BLOCK_SIZE
            b1 = (off + sz - 1) // BLOCK_SIZE
            if b0 == b1:
                o = off - b0 * BLOCK_SIZE
                return get_block(b0)[o:o + sz]
            out = bytearray()
            rem = sz
            cur = off
            while rem > 0:
                bi = cur // BLOCK_SIZE
                o = cur - bi * BLOCK_SIZE
                take = min(rem, BLOCK_SIZE - o)
                out.extend(get_block(bi)[o:o + take])
                cur += take
                rem -= take
            return bytes(out)
    else:
        def read_span(off, sz):
            start = doff + off
            if start + sz > n:
                bad(f'entry at {start:#x} (len {sz:#x}) passes archive end {n:#x}')
            return bytes(d[start:start + sz])

    # Entry 0 is the newline-separated manifest of file paths for entries[1..nfiles-1]
    m_off = file_ents[0][2] - doff
    m_sz = file_ents[0][3]
    if m_off < 0:
        bad(f'manifest offset {file_ents[0][2]:#x} before data offset {doff:#x}')
    manifest = read_span(m_off, m_sz).decode('utf-8', 'replace').splitlines()

    exts = tuple(e.lower() for e in only_ext) if only_ext else None
    wanted = []
    for i in range(1, nfiles):
        nm = manifest[i - 1] if i - 1 < len(manifest) else f'#{i}'
        if exts is None or nm.lower().endswith(exts):
            wanted.append((i, nm))
    if not wanted:
        return

    # Yield in offset order so the 4-block sliding cache never decodes a block twice
    wanted.sort(key=lambda t: file_ents[t[0]][2])
    for i, nm in wanted:
        fo = file_ents[i][2] - doff
        fsz = file_ents[i][3]
        if fo < 0:
            bad(f'{nm}: offset {file_ents[i][2]:#x} before data offset {doff:#x}')
        yield nm, read_span(fo, fsz)
