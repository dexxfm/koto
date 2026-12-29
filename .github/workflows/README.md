# .github/workflows/

Everything here is started **by hand**, from the Actions tab or with `gh workflow run`: no push, pull request, tag or
schedule starts a workflow. Every job that needs miniaudio builds it, with the C API, for its own target. All of them run
on GitHub's standard runners.

| Workflow | What it does |
| :--- | :--- |
| [`ci.yml`](ci.yml) | One job per platform (jvm matrix / js / wasm / ios / android), or the one picked. Each builds the native library once, then builds and tests the Kotlin library on it. |
| [`release.yml`](release.yml) | Runs all of `ci.yml`, then puts the library on the [releases page](https://github.com/dexxfm/koto/releases). See [Releasing](#releasing). |
| [`publish.yml`](publish.yml) | Releases to Maven Central. It needs [secrets](#maven-central) this repository doesn't have. |

Nothing holds a pull request back, so run CI on its branch before merging it:

```sh
gh workflow run ci.yml --ref <branch>              # all platforms
gh workflow run ci.yml --ref <branch> -f jobs=ios  # jvm, web, ios or android alone
```

| Job | Runner | Runs |
| :--- | :--- | :--- |
| `jvm` | macOS arm64, Linux x64/arm64, Windows x64/arm64 | `:desktop:cmakeBuild`, `:desktop:test` (the loader), `:kotlin:koto:jvmTest` (miniaudio, through `libkoto` loaded out of its runtime jar). On the Mac also the generator's fixture test and `apiCheck`. On Linux, a check that `libkoto.so` needs no C++ runtime. Leaves `libkoto` as the artifact `c-<os>-<arch>`. |
| `web-runtime` | Linux | `cmakeBuild_wasm`: `koto.js` and `koto.wasm`, handed to the next two as an artifact (`KOTO_WASM_PREBUILT`). |
| `js`, `wasm` | Linux | `jsBrowserTest`, `wasmJsBrowserTest`, in headless Chrome. |
| `ios` | macOS 26 | compiles `iosArm64`; `iosSimulatorArm64Test` in whichever iPhone the runner has (`-PiosSimulatorDevice`). |
| `android` | Linux | `assemble`, then `connectedAndroidDeviceTest` in an x86_64 emulator. |

The actions are named by full commit, with the version beside it: a tag can be moved to other code, a commit can't.

## Caches

The repo gets 10 GB of Actions cache; past that, GitHub evicts least-recently-used entries. A run can
restore caches from its own ref and from `main` only, so the rules are:

- **Gradle** ([`setup-gradle-cached`](../actions/setup-gradle-cached/action.yml)): written only by `main`;
  transforms, JDKs, dependencies and build-cache excluded.
- **emsdk** ([`setup-emsdk`](../actions/setup-emsdk/action.yml)): saved on a miss by any ref, keyed on
  `emsdkVersion`.
- **AVD** (2+ GB, fixed key): saved only by `main`.

miniaudio's own compile isn't cached: a minute or two per target.

Check usage with `gh cache list --sort size_in_bytes` and `gh api repos/{owner}/{repo}/actions/cache/usage`.

## Releasing

1. In [CHANGELOG.md](../../CHANGELOG.md), move what's under `[Unreleased]` to a `## [<version>] - <date>` section, and
   merge that to `main`. It becomes the release's text; without the section, `[Unreleased]` does.
2. *Actions → Release → Run workflow*, on `main`, with the version; or `gh workflow run release.yml -f version=<version>`.

The version is upstream's that the code is based on, and a count of our own releases of it: `0.1.1.1`, `0.1.1.2`. Upstream's
tags (`0.1.1`) come along with its changes, so ours never have the same name.

What the run does:

1. **`version`** refuses what isn't three or four numbers, and a version whose tag exists.
2. **`ci`** is all of `ci.yml`: a failure on any platform ends the release here.
3. **`library`**, on a Mac, as only that builds iOS's klibs too: publishes every module to a directory
   (`publishAllPublicationsToReleaseRepository`), each desktop's `libkoto` out of `ci`'s artifacts.
   [`release.py`](../scripts/release.py) then checks it, file by file against the modules' own metadata, and ends the run if
   anything is missing or empty.
4. **`release`** creates the tag, at the commit the run was started on, and the release. Started on another branch than
   `main`, the run skips this one: a rehearsal, with the files in its `release` artifact.

| File | Is |
| :--- | :--- |
| `koto-<version>-maven.zip` | a Maven repository with every module below, and `LICENSES.txt` |
| `koto-<version>-maven.zip.sha256` | its SHA-256, as `sha256sum --check` reads it |
| `LICENSES.txt` | koto's license, and those of what is built into it |
| `koto.js`, `koto.wasm` | the web runtime: they aren't in the web klibs, as webpack never sees a klib's resources |

| Module of `io.github.dexxfm.koto` | Carries |
| :--- | :--- |
| `koto` (+ `koto-jvm`, `koto-android`, `koto-iosarm64`, `koto-iossimulatorarm64`, `koto-js`, `koto-wasm-js`) | the Kotlin API. The iOS klibs embed miniaudio and the C API; the AAR has `libkoto.so` per ABI. |
| `koto-desktop` | `KotoLoader`, which `koto-jvm` depends on; its metadata picks the runtime jars. |
| `koto-runtime-{macos-arm64, linux-x64, linux-arm64, windows-x64, windows-arm64}` | one platform's `libkoto`. |

Only a Mac makes a complete repository: elsewhere Gradle leaves iOS out and still succeeds.

## Taking in upstream's changes

This is a fork of [Erkko68/koto](https://github.com/Erkko68/koto), with its own group name and its own releases; the
Kotlin packages are upstream's.

```sh
git remote add upstream https://github.com/Erkko68/koto.git   # once
git fetch upstream --no-tags
git switch -c upstream-<version> main
git merge upstream/main
git submodule update --init
```

Then:

- **Merge, don't rebase**: `main` keeps its history, and the next merge starts from this one.
- **Workflows**: a merge can bring triggers back, or new workflows with their own. This must print nothing:
  `grep -nE '^ +(push|pull_request|pull_request_target|schedule|workflow_run|release):( *$| *[{[])' .github/workflows/*.yml | grep -v 'release.yml:.*release:'`.
  Actions the merge brings are named by tag: put the commit in.
- **`gradle.properties`**: `GROUP` and the `POM_` addresses stay ours.
- **miniaudio**: if the submodule moved, `git -C miniaudio describe --tags --exact-match` names the release it's at.
- Run `ci.yml` on the branch, then merge it with a merge commit: squashed, the next merge meets the same changes again.

## Maven Central

`publish.yml` builds the libraries as a release does and runs `publishToMavenCentral`. The upload is validated, then waits
on [central.sonatype.com](https://central.sonatype.com/publishing/deployments) for "Publish": a version on Maven Central
can't be changed or removed, so that last click is by hand. It needs the group's namespace registered there, and these
secrets (*Settings → Secrets and variables → Actions*):

| Secret | Purpose |
| :--- | :--- |
| `MAVENCENTRAL_USERNAME` / `MAVENCENTRAL_PASSWORD` | Central Portal user token. |
| `SIGNING_KEY` | ASCII-armored PGP private key (`gpg --export-secret-keys --armor <id>`); its public half on `keyserver.ubuntu.com`. |
| `SIGNING_KEY_ID` | Last 8 hex chars of the key fingerprint. |
| `SIGNING_PASSWORD` | PGP key passphrase. |

The vanniktech publish plugin reads them as `ORG_GRADLE_PROJECT_*` env vars; signing
activates automatically because the convention plugin gates on `signingInMemoryKeyId`
([build-logic/src/main/kotlin/koto-publish.gradle.kts](../../build-logic/src/main/kotlin/koto-publish.gradle.kts)).
