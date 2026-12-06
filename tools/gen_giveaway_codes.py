"""Generates KL Travel free Pro giveaway codes. Mirrors GiveawayCode.kt's algorithm exactly
(same SECRET, same SHA-256-based checksum) so every code this prints validates in the app.

Usage: python3 gen_giveaway_codes.py [count]   (default count: 50)
"""
import hashlib
import secrets
import sys

SECRET = "KLVentures-Giveaway-v1-pQ7xR2"


def sha256_hex(s: str) -> str:
    return hashlib.sha256(s.encode("utf-8")).hexdigest()


def gen_code() -> str:
    nonce = secrets.token_hex(6).upper()  # 6 bytes -> 12 hex digits
    checksum = sha256_hex(SECRET + nonce)[:4].upper()
    full = nonce + checksum
    return "-".join(full[i:i + 4] for i in range(0, 16, 4))


if __name__ == "__main__":
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 50
    seen = set()
    codes = []
    while len(codes) < n:
        c = gen_code()
        if c not in seen:
            seen.add(c)
            codes.append(c)
    for c in codes:
        print(c)
