"""Rebuild the ARM64 backend from pinned local inputs, without editing the upstream checkout."""

import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
COMMIT = "7f49ebf99b6b973f1f43dee451079d662d8de0f7"
AAR_SHA = "07a8f71ef890afed8c6087a56220e6d558a492804276ee2dd7cb7f6262242027"


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def run(*args, **kwargs):
    subprocess.run([str(a) for a in args], check=True, **kwargs)


def prepare(repo, aar, temp):
    if digest(aar) != AAR_SHA:
        raise ValueError("Expected the unmodified Android ONNX Runtime 1.20.0 AAR")
    src = temp / "KataGomo"
    src.mkdir()
    archive = temp / "engine.tar"
    run("git", "-C", repo, "-c", "core.autocrlf=false", "archive", "--format=tar",
        "--output", archive, COMMIT, "cpp")
    with tarfile.open(archive) as data:
        data.extractall(src, filter="data")
    env = dict(os.environ, GIT_CEILING_DIRECTORIES=str(temp))
    run("git", "apply", "--check", HERE / "katagomo-mobile.patch", cwd=src, env=env)
    run("git", "apply", HERE / "katagomo-mobile.patch", cwd=src, env=env)
    ort = temp / "ort"
    with zipfile.ZipFile(aar) as data:
        for item in data.namelist():
            if item.startswith("headers/") or item == "jni/arm64-v8a/libonnxruntime.so":
                data.extract(item, ort)
    return src, ort


def compile_android(args, temp):
    src, ort = prepare(args.katagomo, args.ort, temp)
    bin_dir = temp / "arm"
    runtime = ort / "jni/arm64-v8a/libonnxruntime.so"
    toolchain = (args.ndk / "build/cmake/android.toolchain.cmake").resolve()
    run("cmake", "-G", "Ninja", "-S", HERE, "-B", bin_dir,
        "-DCMAKE_TOOLCHAIN_FILE=" + toolchain.as_posix(),
        "-DANDROID_ABI=arm64-v8a", "-DANDROID_PLATFORM=android-21", "-DANDROID_STL=c++_static",
        "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DCMAKE_BUILD_TYPE=Release",
        "-DKATA_ROOT=" + src.as_posix(), "-DORT_INCLUDE=" + (ort / "headers").as_posix(),
        "-DORT_LIB=" + runtime.as_posix())
    run("cmake", "--build", bin_dir, "--parallel", max(1, args.jobs))
    exe = ".exe" if os.name == "nt" else ""
    strip = next((args.ndk / "toolchains/llvm/prebuilt").glob("*/bin/llvm-strip" + exe))
    readelf = strip.with_name("llvm-readelf" + exe)
    out = temp / "out"
    out.mkdir()
    run(strip, "-o", out / "libkatago.so", bin_dir / "katago")
    run(strip, "-o", out / "libgomoku_rules.so", bin_dir / "libgomoku_rules.so")
    shutil.copyfile(runtime, out / runtime.name)
    for lib in sorted(out.iterdir()):
        info = subprocess.check_output([readelf, "-lW", lib], text=True)
        segments = [row.split() for row in info.splitlines() if row.lstrip().startswith("LOAD")]
        if not segments or any(int(row[-1], 0) < 16384 for row in segments):
            raise ValueError("ELF segment alignment failed for " + lib.name)
        print(lib.name, lib.stat().st_size, digest(lib))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copytree(out, args.output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--katagomo", type=Path, required=True, help="local KataGomo Git checkout")
    parser.add_argument("--ort", type=Path, required=True, help="onnxruntime-android-1.20.0.aar")
    parser.add_argument("--ndk", type=Path, required=True, help="Android NDK r27c")
    parser.add_argument("--output", type=Path, required=True, help="a new output directory")
    parser.add_argument("--jobs", type=int, default=2)
    args = parser.parse_args()
    if args.output.exists():
        parser.error("Select a new output directory. Existing builds are never replaced.")
    with tempfile.TemporaryDirectory(prefix="b24-") as folder:
        compile_android(args, Path(folder).resolve())
