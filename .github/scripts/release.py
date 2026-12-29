#!/usr/bin/env python3
"""Checks that the Maven repository a release is made of is complete, and zips it.

    release.py <version> <repository dir> <output dir>

Writes koto-<version>-maven.zip, its .sha256, LICENSES.txt (in the zip too) and notes.md, the release's text. Any part
missing, or not the version's, ends it with an error and no zip.
"""
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DESKTOPS = {"macos-arm64": "libkoto.dylib", "linux-x64": "libkoto.so", "linux-arm64": "libkoto.so",
            "windows-x64": "koto.dll", "windows-arm64": "koto.dll"}
IOS = ["koto-iosarm64", "koto-iossimulatorarm64"]
MODULES = ["koto", "koto-android", "koto-jvm", *IOS, "koto-js", "koto-wasm-js", "koto-desktop",
           *(f"koto-runtime-{d}" for d in DESKTOPS)]


def text(path):
    return (ROOT / path).read_text(encoding="utf-8")


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def missing(repository, group, version, abis):
    """What the repository lacks, or has wrong, as lines to print."""
    base = repository / group.replace(".", "/")
    found = sorted(d.name for d in base.iterdir() if d.is_dir()) if base.is_dir() else []
    yield from (f"{m}: not there" for m in MODULES if m not in found)
    yield from (f"{m}: not expected" for m in found if m not in MODULES)
    for module in (m for m in MODULES if m in found):
        home = base / module / version
        versions = [d.name for d in (base / module).iterdir() if d.is_dir()]
        if versions != [version]:
            yield f"{module}: has {versions}, not {version}"
        if not (home / f"{module}-{version}.pom").is_file():
            yield f"{module}: no .pom"
        metadata = home / f"{module}-{version}.module"
        if not metadata.is_file():
            yield f"{module}: no .module"
            continue
        # Every file a build could ask for by the metadata, and every module of koto's own it points to.
        for variant in json.loads(metadata.read_text(encoding="utf-8"))["variants"]:
            name = f"{module} {variant['name']}"
            for file in variant.get("files", []):
                path = home / file["url"]
                if not path.is_file():
                    yield f"{name}: no {file['url']}"
                elif path.stat().st_size != file["size"] or sha256(path) != file["sha256"]:
                    yield f"{name}: {file['url']} isn't the file its metadata describes"
            there = variant.get("available-at")
            if there and not (home / there["url"]).resolve().is_file():
                yield f"{name}: no {there['url']}"
            for other in variant.get("dependencies", []):
                if other["group"] == group and (other["module"] not in found or other["version"] != {"requires": version}):
                    yield f"{name}: needs {other['module']} {other['version']}"

    def inside(module, file, *entries):
        path = base / module / version / file
        if not path.is_file():
            yield f"{module}: no {file}"
            return
        with zipfile.ZipFile(path) as archive:
            sizes = {i.filename: i.file_size for i in archive.infolist()}
        yield from (f"{module}: no {e} in {file}" for e in entries if not any(n.endswith(e) and s for n, s in sizes.items()))

    yield from inside("koto-android", f"koto-android-{version}.aar", "classes.jar", *(f"jni/{a}/libkoto.so" for a in abis))
    for module in IOS:
        yield from inside(module, f"{module}-{version}.klib", "manifest")
        yield from inside(module, f"{module}-{version}-cinterop-koto.klib", "libkoto-c.a")
    for desktop, library in DESKTOPS.items():
        module = f"koto-runtime-{desktop}"
        yield from inside(module, f"{module}-{version}.jar", f"natives/{desktop}/{library}", f"natives/{desktop}/{library}.sha256")


def licenses():
    """The library's own, miniaudio's, and those in licenses/."""
    files = [("koto", ROOT / "LICENSE.md"), ("miniaudio", ROOT / "miniaudio/LICENSE")]
    files += [(p.stem, p) for p in sorted((ROOT / "licenses").glob("*.txt"))]
    return "\n\n".join(f"{'=' * 80}\n{name}\n{'=' * 80}\n\n{p.read_text(encoding='utf-8').strip()}" for name, p in files) + "\n"


def notes(group, version, archive, digest):
    """The version's section of the changelog, or what's unreleased, and how to use the zip."""
    sections = dict(re.findall(r"^## \[(.+?)\][^\n]*\n(.*?)(?=^## \[|^\[.+?\]: |\Z)", text("CHANGELOG.md"), re.M | re.S))
    changes = (sections.get(version) or sections.get("Unreleased") or "").strip()
    return (f"{changes}\n\n" if changes else "") + (
        f"`{archive}` is a Maven repository with every platform's files; the library is `{group}:koto:{version}` "
        "(README, Installation). `koto.js` and `koto.wasm` are what a web page includes.\n\n"
        f"SHA-256 of the zip: `{digest}`\n")


def main(version, repository, output):
    repository, output = Path(repository), Path(output)
    group = re.search(r"^GROUP=(\S+)$", text("gradle.properties"), re.M)[1]
    abis = re.findall(r'"(.+?)"', re.search(r"^val androidAbis = listOf\((.*)\)$", text("kotlin/koto/build.gradle.kts"), re.M)[1])
    problems = list(missing(repository, group, version, abis))
    if problems:
        sys.exit("Not a complete release:\n" + "\n".join(f"  {p}" for p in problems))

    output.mkdir(parents=True, exist_ok=True)
    (output / "LICENSES.txt").write_text(licenses(), encoding="utf-8", newline="\n")
    archive = output / f"koto-{version}-maven.zip"
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as z:
        z.write(output / "LICENSES.txt", "LICENSES.txt")
        for path in sorted(p for p in repository.rglob("*") if p.is_file()):
            z.write(path, path.relative_to(repository).as_posix())
    digest = sha256(archive)
    (output / f"{archive.name}.sha256").write_text(f"{digest}  {archive.name}\n", encoding="utf-8", newline="\n")
    (output / "notes.md").write_text(notes(group, version, archive.name, digest), encoding="utf-8", newline="\n")
    print(f"{archive.name}: {archive.stat().st_size} bytes, {len(MODULES)} modules, Android {', '.join(abis)}\n{digest}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
