#!/usr/bin/env python3
"""Fail when the docs disagree with the code.

Checks every tracked Markdown file:

- links to other files in the repository point at something that exists;
- the versions, protocol number and pins in FACTS match the source they come from;
- the phrases in STALE, which describe things that are gone, do not come back.
"""

import os
import pathlib
import re
import subprocess
import sys
import urllib.parse

ROOT = pathlib.Path(__file__).resolve().parent.parent

# Files that describe the past on purpose.
HISTORY = ()
SKIP = ("node_modules/",)


def read(path, pattern):
    target = path if isinstance(path, pathlib.Path) else ROOT / path
    match = re.search(pattern, target.read_text(), re.M)
    if not match:
        sys.exit(f"check-docs: no match for {pattern!r} in {path}")
    return match.group(1)


def git(*args):
    return subprocess.run(["git", "-C", *args], capture_output=True, text=True, check=True).stdout


def gitlink(path):
    # The checked-out commit, so an update is checked before it is staged.
    if (ROOT / path / ".git").exists():
        return git(ROOT / path, "rev-parse", "HEAD").strip()
    return git(ROOT, "ls-files", "--stage", path).split()[1]


VERSION = read("gradle.properties", r"^WALLET_VERSION_NAME=(.+)$")
CODE = read("gradle.properties", r"^WALLET_VERSION_CODE=(.+)$")
NDK = read("gradle.properties", r"^ANDROID_NDK_VERSION=(.+)$")
PIN = read("docs/upstream/darkfi-revision.txt", r"\A([0-9a-f]{40})$")
TLS = read("gradle.properties", r"^LIGHTWALLET_TLS_PIN_SHA256=([0-9a-f]{64})$")
BLACKHAWK = gitlink("third_party/blackhawk")

# (what, the value from the code, a pattern whose first group must equal it)
FACTS = [
    ("version", VERSION, r"^\*\*(?:Source version: )?(\d+\.\d+\.\d+)\*\* \("),
    ("version", VERSION, r"Android[^|\n]*\| `(\d+\.\d+\.\d+)`"),
    ("version", VERSION, r"`WALLET_VERSION_NAME` \| `([^`]+)`"),
    ("version code", CODE, r"`?WALLET_VERSION_CODE`?(?:=| \| `)(\d+)"),
    ("version code", CODE, r"changelogs/(\d+)\.txt"),
    ("NDK version", NDK, r"NDK\W{1,5}(\d+\.\d+\.\d+)"),
    ("NDK version", NDK, r"ndk/(\d+\.\d+\.\d+)"),
    ("DarkFi pin", PIN[:9], r"DarkFi (?:pin )?`([0-9a-f]{9})`"),
    ("DarkFi pin", PIN, r"DarkFi \| `([0-9a-f]{40})`"),
    ("Blackhawk commit", BLACKHAWK, r"third_party/blackhawk` at `([0-9a-f]{40})`"),
    ("TLS pin", TLS, r"`([0-9a-f]{64})`"),
]
# The native versions need Blackhawk (submodule or BLACKHAWK_ROOT), which not every checkout has.
BLACKHAWK_DIR = pathlib.Path(os.environ.get("BLACKHAWK_ROOT") or (ROOT / "third_party/blackhawk"))
if (BLACKHAWK_DIR / "Cargo.lock").exists():
    CRATE = read(BLACKHAWK_DIR / "crates/blackhawk/Cargo.toml", r'^version = "(.+)"')
    UNIFFI = read(BLACKHAWK_DIR / "Cargo.lock", r'name = "uniffi"\nversion = "(.+)"')
    ARTI = read(BLACKHAWK_DIR / "Cargo.lock", r'name = "arti-client"\nversion = "(\d+\.\d+)')
    PROTO = read(
        BLACKHAWK_DIR / "crates/blackhawk/src/lightwallet_client/types.rs",
        r'CLIENT_PROTO_VERSION: &str = "(.+)"',
    )
    FACTS += [
        ("Blackhawk version", CRATE, r"[Bb]lackhawk`? (?:\| )?`(0\.\d+\.\d+)`"),
        ("UniFFI version", UNIFFI, r"UniFFI`? (?:\| )?`(\d+\.\d+\.\d+)`"),
        ("Arti version", ARTI, r"Arti\W{1,5}(\d+\.\d+)"),
        ("proto version", PROTO, r"[Pp]roto(?:col)?(?: version| \|)? `(\d+\.\d+\.\d+)`"),
    ]
STALE = [
    (r"UnifOMR v[123]\b", "the protocol is UnifOMR v4 (`unifomr-v4`, proto 4.0.0)"),
    (r"unifomr-v2", "the wire scheme is `unifomr-v4`"),
    (r"unifomr_mvp_limits\.md", "the canonical spec is `docs/unifomr-v4.md`"),
    (r"setStrictOmrOnly|strict_omr_only|strictOmrOnly", "the setting is `unifomrV4Enabled` / `darkfi_unifomr_v4`"),
    (
        r"FetchPirMessages|GetClueKeyBucket|GetUnifOmrDigestFromPool|RegisterOmrClue",
        "removed in proto 4.0.0",
    ),
    (r"rust/darkfi-mobile-ffi|darkfi_mobile_ffi", "the native library is Blackhawk"),
    (r"darkirc_exec|build-darkirc-android", "DarkIRC runs inside the app"),
    (r"tor-android|jtorctl", "Tor is Arti, inside Blackhawk"),
    (r"crash-(?:android-)?lib", "there is no crash module"),
    (r"[Ss]upplemental trial|gap trial", "UnifOMR never falls back to trial decryption"),
]


def main():
    errors = []
    files = subprocess.run(
        ["git", "-C", ROOT, "ls-files", "--cached", "--others", "--exclude-standard", "*.md"],
        capture_output=True, text=True, check=True,
    ).stdout.split("\n")
    for name in filter(None, files):
        path = ROOT / name
        if name.startswith(SKIP) or not path.exists():
            continue
        text = path.read_text()
        for match in re.finditer(r"\]\(<?([^)\s>]+)>?\)", text):
            target = urllib.parse.unquote(match.group(1).split("#")[0])
            if not target or re.match(r"[a-z]+:", target):
                continue
            if not (path.parent / target).exists():
                errors.append(f"{name}:{line(text, match)}: broken link {match.group(1)}")
        if name in HISTORY:
            continue
        for what, value, pattern in FACTS:
            for match in re.finditer(pattern, text, re.M):
                if match.group(1) != value:
                    errors.append(f"{name}:{line(text, match)}: {what} {match.group(1)}, the code says {value}")
        for pattern, why in STALE:
            for match in re.finditer(pattern, text):
                errors.append(f"{name}:{line(text, match)}: '{match.group(0)}': {why}")
    print("\n".join(errors) if errors else f"check-docs: ok ({VERSION}, DarkFi {PIN[:9]})")
    return 1 if errors else 0


def line(text, match):
    return text.count("\n", 0, match.start()) + 1


if __name__ == "__main__":
    sys.exit(main())
