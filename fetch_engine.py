"""Fetch the pinned upstream Android library and check the published SHA-256."""
import hashlib, pathlib, urllib.request
url = 'https://github.com/heiher/hev-socks5-tunnel/releases/download/2.20.0/hev-socks5-tunnel.aar'
expected = 'ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9'
with urllib.request.urlopen(url, timeout=60) as r:
    data = r.read(4*1024*1024)
if hashlib.sha256(data).hexdigest() != expected:
    raise SystemExit('Engine checksum mismatch. Build stopped.')
p = pathlib.Path(__file__).resolve().parent / 'app/libs/hev-socks5-tunnel.aar'
p.parent.mkdir(parents=True, exist_ok=True)
p.write_bytes(data)
print('Verified:', p)
