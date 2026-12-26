"""Takes the system partition out of an Android image:  python3 system.py system.img system.ext4
The image is a disk with a "super" partition, which holds the others in pieces and a table of where they are."""
import struct, sys

SECTOR = 512
with open(sys.argv[1], 'rb') as f, open(sys.argv[2], 'wb') as out:
    # The disk's own table of partitions.
    f.seek(SECTOR); head = f.read(92); assert head[:8] == b'EFI PART', 'not a disk image'
    table, = struct.unpack_from('<Q', head, 72); count, size = struct.unpack_from('<II', head, 80)
    f.seek(table * SECTOR); entries = [f.read(size) for _ in range(count)]
    start = next(struct.unpack_from('<Q', e, 32)[0] for e in entries if e[56:128].decode('utf-16le').strip('\0') == 'super') * SECTOR
    # The table inside it comes after 4 KB of nothing and two copies of a 4 KB description.
    f.seek(start + 3 * 4096); t = f.read(1 << 18); magic, _, _, length = struct.unpack_from('<IHHI', t); assert magic == 0x414C5030, 'no table of partitions'
    parts, n, part_size, pieces, _, piece_size = struct.unpack_from('<6I', t, 80)
    for i in range(n):
        at = length + parts + i * part_size
        if t[at:at + 36].strip(b'\0') != b'system': continue
        first, many = struct.unpack_from('<II', t, at + 40)
        for p in range(first, first + many):
            sectors, kind, where, _ = struct.unpack_from('<QIQI', t, length + pieces + p * piece_size); assert kind == 0
            f.seek(start + where * SECTOR); left = sectors * SECTOR
            while left: b = f.read(min(left, 1 << 24)); assert b, 'the image is cut short'; out.write(b); left -= len(b)
        break
    else: sys.exit('no system partition')
