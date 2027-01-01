"""Compare signer certificates in APK Signature Scheme v2 blocks."""
import hashlib
import struct
import sys


def certificate_digest(path):
    data = open(path, "rb").read()
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        raise ValueError("APK has no ZIP end record")
    directory = struct.unpack_from("<I", data, eocd + 16)[0]
    size = struct.unpack_from("<Q", data, directory - 24)[0]
    block = data[directory - size - 8:directory]
    if block[-16:] != b"APK Sig Block 42":
        raise ValueError("APK has no signing block")

    def take(value):
        length = struct.unpack_from("<I", value)[0]
        if length > len(value) - 4:
            raise ValueError("Invalid length in signing block")
        return value[4:4 + length], value[4 + length:]

    position = 8
    while position < len(block) - 24:
        length = struct.unpack_from("<Q", block, position)[0]
        identifier = struct.unpack_from("<I", block, position + 8)[0]
        value = block[position + 12:position + 8 + length]
        position += 8 + length
        if identifier == 0x7109871A:
            signers, _ = take(value)
            signer, remaining = take(signers)
            if remaining:
                raise ValueError("Expected a single signer")
            signed, _ = take(signer)
            _, rest = take(signed)
            certificates, _ = take(rest)
            certificate, _ = take(certificates)
            return hashlib.sha256(certificate).hexdigest()
    raise ValueError("APK has no v2 signature")


old, new = map(certificate_digest, sys.argv[1:3])
if old != new:
    raise SystemExit("Signing certificates differ")
print("Signing certificate matches existing version:", new)
