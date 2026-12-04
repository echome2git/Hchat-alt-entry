#!/usr/bin/env python3
# 按设备码签发订单识别的永久卡密。密钥与 app/src/main/assets/license_secret.txt 相同。
import hashlib
import hmac
import pathlib
import sys

CODE_LEN = 16
SIG_LEN = 32
ROOT = pathlib.Path(__file__).resolve().parents[1]
SECRET_FILE = ROOT / "app" / "src" / "main" / "assets" / "license_secret.txt"


def normalize(raw):
    out = []
    for ch in raw or "":
        if "a" <= ch <= "f":
            ch = ch.upper()
        if ("0" <= ch <= "9") or ("A" <= ch <= "F"):
            out.append(ch)
    return "".join(out)


def sign(secret, payload):
    digest = hmac.new(secret, payload.encode("utf-8"), hashlib.sha256).hexdigest().upper()
    return digest[:SIG_LEN]


def main():
    if len(sys.argv) != 2:
        print("用法: python3 apps/fcocr/tools/mint_key.py <设备码>", file=sys.stderr)
        return 1
    secret_text = SECRET_FILE.read_text(encoding="utf-8").strip()
    secret = bytes.fromhex(normalize(secret_text))
    code = normalize(sys.argv[1])
    if len(code) != CODE_LEN:
        print("设备码应为 16 位十六进制，当前长度 " + str(len(code)), file=sys.stderr)
        return 1
    print(code + "." + sign(secret, "F." + code))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
