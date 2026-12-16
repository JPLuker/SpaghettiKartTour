#!/usr/bin/env python3
"""Make or check a signed tester-update feed (android TesterUpdates.kt).

The feed is one JSON file:
  {"manifest": "<manifest JSON, as a string>", "signature": "<hex DER ECDSA P-256 / SHA-256>"}
signed over the manifest string's UTF-8 bytes with the feed key's private
half. The app carries only the public half (TOUR_TESTER_FEED_KEY, the hex
DER SubjectPublicKeyInfo this script prints with `public-key`).

The private key is never in the repository. It is made once by whoever owns
the tester channel (`openssl ecparam -name prime256v1 -genkey -noout -out
feed-key.pem`) and kept as a secret; this script only uses it.

  make_feed.py public-key --key feed-key.pem
  make_feed.py sign --key feed-key.pem --apk app.apk \\
      --apk-url https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/<id> \\
      --package com.izzy.kart.tour.debug --version-code 1234 --version-name 2.0.0 \\
      --git-sha <sha> --signer-sha256 <hex> [--signer-lineage <hex> ...] [--notes "..."] --out feed.json
  make_feed.py verify --feed feed.json --public-key <hex>

Uses the openssl command line tool only.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile


def openssl(*args, data=None):
    return subprocess.run(["openssl", *args], input=data, check=True, capture_output=True).stdout


def public_key_hex(key_path):
    return openssl("pkey", "-in", key_path, "-pubout", "-outform", "DER").hex()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def sign(args):
    if not re.fullmatch(r"https://api\.github\.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/[1-9][0-9]*",
                        args.apk_url):
        sys.exit("apk-url must be a release asset API URL of JPLuker/SpaghettiKartTour-TesterFeed "
                 "(https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/<id>)")
    signer = args.signer_sha256.lower().replace(":", "")
    if len(signer) != 64:
        sys.exit("signer-sha256 must be the APK signing certificate's SHA-256 (64 hex digits)")
    manifest = {
        "schema": 1,
        "channel": args.channel,
        "packageName": args.package,
        "versionCode": args.version_code,
        "versionName": args.version_name,
        "gitSha": args.git_sha,
        "apkUrl": args.apk_url,
        "apkSize": os.path.getsize(args.apk),
        "apkSha256": sha256_file(args.apk),
        "signerSha256": signer,
        "signerLineage": [s.lower().replace(":", "") for s in args.signer_lineage],
        "notes": args.notes,
    }
    text = json.dumps(manifest, separators=(",", ":"), sort_keys=True)
    signature = openssl("dgst", "-sha256", "-sign", args.key, data=text.encode("utf-8"))
    feed = {"manifest": text, "signature": signature.hex()}
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(feed, f, indent=1)
    print(f"wrote {args.out}: {args.package} {args.version_code}, apk sha256 {manifest['apkSha256']}")


def verify(args):
    with open(args.feed, encoding="utf-8") as f:
        feed = json.load(f)
    with tempfile.TemporaryDirectory() as tmp:
        der = os.path.join(tmp, "pub.der")
        sig = os.path.join(tmp, "sig.der")
        with open(der, "wb") as f:
            f.write(bytes.fromhex(args.public_key))
        with open(sig, "wb") as f:
            f.write(bytes.fromhex(feed["signature"]))
        pem = openssl("pkey", "-pubin", "-inform", "DER", "-in", der)
        pem_path = os.path.join(tmp, "pub.pem")
        with open(pem_path, "wb") as f:
            f.write(pem)
        r = subprocess.run(["openssl", "dgst", "-sha256", "-verify", pem_path, "-signature", sig],
                           input=feed["manifest"].encode("utf-8"), capture_output=True)
    if r.returncode != 0:
        sys.exit("signature does not verify")
    print("signature verifies:", json.loads(feed["manifest"])["versionCode"])


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    k = sub.add_parser("public-key")
    k.add_argument("--key", required=True)
    s = sub.add_parser("sign")
    s.add_argument("--key", required=True)
    s.add_argument("--apk", required=True)
    s.add_argument("--apk-url", required=True)
    s.add_argument("--package", required=True)
    s.add_argument("--version-code", type=int, required=True)
    s.add_argument("--version-name", default="")
    s.add_argument("--git-sha", default="")
    s.add_argument("--signer-sha256", required=True)
    s.add_argument("--signer-lineage", nargs="*", default=[])
    s.add_argument("--channel", default="tester")
    s.add_argument("--notes", default="")
    s.add_argument("--out", required=True)
    v = sub.add_parser("verify")
    v.add_argument("--feed", required=True)
    v.add_argument("--public-key", required=True)
    a = p.parse_args()
    if a.cmd == "public-key":
        print(public_key_hex(a.key))
    elif a.cmd == "sign":
        sign(a)
    else:
        verify(a)


if __name__ == "__main__":
    main()
