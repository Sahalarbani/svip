#!/usr/bin/env python3
"""Guard: logika parsing asset updater terhadap nama asset rilis nyata.

Kasus nyata 2026-12-23: v1.2.0 mencari prefix "SVIP-Gecko-" tetapi
asset sejak v1.2.1 bernama "SVIPGecko-...", popup update tidak pernah
muncul. Guard ini memastikan kedua pola dikenali updater Gecko,
updater Lite tidak mengambil asset Gecko, dan sebaliknya.
"""

def parse(name, prefixes):
    for prefix in prefixes:
        if name.lower().startswith(prefix.lower()) and name.lower().endswith(".apk"):
            v = name[len(prefix):-4].lstrip("vV")
            v = "".join(c for c in v if c.isdigit() or c == ".").strip(".") \
                if v and (v[0].isdigit()) else ""
            # Ambil hanya awalan numerik seperti di UpdateManager.
            out = ""
            for c in name[len(prefix):-4].lstrip("vV"):
                if c.isdigit() or c == ".":
                    out += c
                else:
                    break
            return out.strip(".") or None
    return None

GECKO64 = ["SVIPGecko-arm64-v8a-", "SVIP-Gecko-arm64-v8a-"]
GECKO32 = ["SVIPGecko-armeabi-v7a-", "SVIP-Gecko-armeabi-v7a-"]
LITE = ["SVIP-Lite-"]
OLD_LITE = ["SVIP-"]  # updater Lite <= v1.1.2

CASES = [
    # (nama asset nyata, prefixes, versi diharapkan)
    ("SVIP-Gecko-arm64-v8a-v1.2.0.apk", GECKO64, "1.2.0"),
    ("SVIPGecko-arm64-v8a-v1.2.1.apk", GECKO64, "1.2.1"),
    ("SVIPGecko-arm64-v8a-v1.2.3.apk", GECKO64, "1.2.3"),
    ("SVIP-Gecko-arm64-v8a-v1.2.4.apk", GECKO64, "1.2.4"),
    ("SVIP-Gecko-armeabi-v7a-v1.2.0.apk", GECKO32, "1.2.0"),
    ("SVIPGecko-armeabi-v7a-v1.2.4.apk", GECKO32, "1.2.4"),
    ("SVIP-Lite-v1.1.3.apk", LITE, "1.1.3"),
    ("SVIP-Lite-v1.1.5.apk", LITE, "1.1.5"),
    # Isolasi: Lite tidak mengambil Gecko, Gecko tidak mengambil Lite/ABI lain.
    ("SVIPGecko-arm64-v8a-v1.2.4.apk", LITE, None),
    ("SVIP-Gecko-arm64-v8a-v1.2.4.apk", LITE, None),
    ("SVIP-Lite-v1.1.5.apk", GECKO64, None),
    ("SVIPGecko-armeabi-v7a-v1.2.4.apk", GECKO64, None),
    # Updater Lite lama (prefix SVIP-) harus melewati asset Gecko nama lama:
    # sisa nama mulai huruf, versi kosong -> dilewati.
    ("SVIP-Gecko-arm64-v8a-v1.2.4.apk", OLD_LITE, None),
]

failed = 0
for name, prefixes, expected in CASES:
    got = parse(name, prefixes)
    if got != expected:
        print(f"FAIL {name} prefixes={prefixes} got={got} expected={expected}")
        failed += 1
print(f"{len(CASES)-failed}/{len(CASES)} kasus parsing asset benar")
raise SystemExit(1 if failed else 0)
