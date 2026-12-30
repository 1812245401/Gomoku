"""Verify the offline payload and recompute the tablet comparison for Yiyan. Python 3.9+."""
import argparse
import csv
import hashlib
import statistics
import struct
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ARM = "lib/arm64-v8a/"
ASSETS = ROOT / "app/src/main/assets"
WEIGHT = "assets/zhizi-b24.onnx"
MODEL = "0654cddd8361315d524fd6e706cd0e7014ed4e2c22587d645229464afdcb45e0"
SAMPLES = {
    "annotated-tablet.png": "b8f00e79ad8400edd2dc45f08e33721a6c84614d907572437b7f70d73e893549",
    "renju.sgf": "b74ea6a9949d6ee6c49740927da9506d3d2c761266b17da101a93d25e193ad9c",
    "renju-07.png": "d2ef5a4a0cd4b80159b0ed20c646bcdb016cb79d6d2dde896ebfc214c8ed3fb2",
}
LIBS = {"libgomoku_rules.so", "libkatago.so", "libonnxruntime.so"}


def check(ok, message):
    if not ok:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def verify_elf(data, name):
    check(data[:6] == b"\x7fELF\x02\x01", name + " must be ELF64 little endian")
    check(struct.unpack_from("<H", data, 18)[0] == 183, name + " must be AArch64")
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    loads = 0
    for index in range(count):
        kind, _, file_offset, addr, _, _, _, align = struct.unpack_from(
            "<IIQQQQQQ", data, offset + size * index)
        if kind == 1:
            check(align >= 16384 and (addr - file_offset) % 16384 == 0,
                  name + " has a LOAD segment incompatible with 16 KiB pages")
            loads += 1
    check(loads, "Missing LOAD segment in " + name)


def verify_package(apk):
    expected = {ARM + name: ROOT / "app/src/main/jniLibs/arm64-v8a" / name for name in LIBS}
    expected[WEIGHT] = ASSETS / "zhizi-b24.onnx"
    expected["assets/engine.cfg"] = ASSETS / "engine.cfg"
    for path in (ASSETS / "notices").glob("*.txt"):
        expected["assets/notices/" + path.name] = path
    with zipfile.ZipFile(apk) as z:
        check(z.testzip() is None, "Corrupt APK")
        names = z.namelist()
        check(len(names) == len(set(names)), "Duplicate package entries")
        payload = {n for n in names if n.startswith(("lib/", "assets/")) and not n.endswith("/")}
        check(payload == set(expected), f"Unexpected payload difference {payload ^ set(expected)}")
        for name, path in expected.items():
            data = z.read(name)
            check(data == path.read_bytes(), "Source and APK differ in " + name)
            if name.startswith(ARM):
                verify_elf(data, name)
            if name == WEIGHT:
                check(digest(data) == MODEL and len(data) == 27105701, "Unexpected b24 weight")
            if name.startswith(ARM) or name == WEIGHT:
                print(name, len(data), digest(data))
    print("APK SHA-256", digest(apk.read_bytes()))


def verify_data():
    for name, expected in SAMPLES.items():
        data = (ROOT / "qa/samples" / name).read_bytes()
        check(digest(data) == expected, "Fixture changed " + name)
    with (ROOT / "qa/b24-tablet.csv").open(encoding="utf-8", newline="") as file:
        rows = list(csv.DictReader(file))
    check(len(rows) == 104, "Incomplete comparison")
    delta, changed = [], 0
    for row in rows:
        diff = abs(float(row["fp32_white_expected"]) - float(row["mobile_white_expected"])) * 100
        check(abs(float(row["absolute_diff_pp"]) - diff) < .0001, "Inconsistent difference")
        delta.append(diff)
        if row["fp32_best_GTP"] != row["mobile_best_GTP"]:
            changed += 1
            check(float(row["fp32_policy_at_mobile_best"]) == float(row["fp32_max_policy"]),
                  "Different highest policy value at the recorded precision")
    slow, fast = (statistics.median(float(row[key]) for row in rows)
                  for key in ("fp32_ms", "mobile_ms"))
    print(f"Tablet median {slow:.4f} -> {fast:.4f} ms ({slow / fast:.2f}x)")
    print(f"White expected score delta (pp): mean {statistics.mean(delta):.4f}, max {max(delta):.4f}")
    print(f"Same policy argmax {len(rows) - changed}/{len(rows)}, alternate tied maxima {changed}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="Path to the APK to check")
    args = parser.parse_args()
    verify_package(args.apk)
    verify_data()
