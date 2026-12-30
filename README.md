# compiler-playground

A playground for experimenting with [Jolt](https://github.com/jolt-lang/jolt),
[light-cljs](https://github.com/isaksky/light-cljs) and their shared compiler code.

## Repository layout

- `jolt/` — Copy of [`jolt-lang/jolt`](https://github.com/jolt-lang/jolt) managed as a `git subtree`.
- [`blood-jolt/`](blood-jolt/README.md) — Blood compiler and VM, imported from the Jolt spike at `e3b0ca279` with its project history.
- [`katamari/`](katamari/README.md) — Portable reader and runtime primitives used by both Blood compilers.
- [`light-cljs/`](light-cljs/README.md) — ClojureScript compiler, embedded JavaScript VM and browser compilers, imported as a squashed subtree.
- [`code-generators/generated-project/`](code-generators/generated-project/README.md) — Profiled Clojure workloads, independent oracles, reload and watch-stream checks.
- [`benchmarks/`](benchmarks/blood-gate/README.md) — Comparisons against Chez Jolt and a pinned Blood Jolt baseline.
- `code-generators/oracle-workloads/` — Seeded Clojure workload generator with independent reference oracles (runs on `jolt`).
- `experiments/core-match/` — `core.match` & sentinel-throw correctness/adversarial tests and cross-runtime benchmark harness (with optional Chez `call/1cc` `core.match-jolt` comparison).
- `.gitmodules` — Root mirror of `jolt/.gitmodules` with `jolt/` path prefixes so `jolt/vendor/*` submodules initialize cleanly in this repository without modifying `jolt/.gitmodules`.

## Getting started

After cloning, initialize `jolt`'s vendored submodules:

```bash
git submodule update --init --recursive
```

### Blood workspace

Install Blood 0.0.26, Clang 16+ and `jq`. Blood Jolt also needs libffi
(`libffi-dev` on Ubuntu, included with the macOS Command Line Tools).
Run these commands from the playground root. The workspace manifest and
lockfile cover both compilers and their shared packages.

```sh
make bloodlint
make katamari-test
make bloodtest
make light-cljs-test
make katamari-smoke
target/blood-jolt/jolt -e '(+ 1 (* 2 3))'
light-cljs/target/light-cljs -e '(mapv inc [1 2 3])'
```

`make katamari-smoke` builds both CLIs and runs a shared
[`.cljc` fixture](ci/katamari.cljc). To build just one, use `make bloodbuild`
or `make light-cljs-build`. With Babashka, Node 26 and `wasm-ld` installed,
`make light-cljs-wasm` builds and checks Playground and Scripter.

For differential checks, install Babashka and put Chez Jolt on your path.
Run `bb code-generators/generated-project/test.bb --chez jolt --blood target/blood-jolt/jolt`.
See the [performance gate guide](benchmarks/blood-gate/README.md) for the
additional baseline compiler and timing checks.

## Working with the `light-cljs` subtree

The import commit contains the complete upstream
[d92012121 tree](https://github.com/isaksky/light-cljs/tree/d92012121c1b4e77f0cb9cdc4c72f1773e31df1f).
Subsequent commits integrate it with Katamari. To bring upstream changes
into a clean integration branch, fetch the desired revision and merge it
with the same prefix and squash mode.

```sh
git fetch --no-tags https://github.com/isaksky/light-cljs.git master
git subtree merge --prefix=light-cljs --squash FETCH_HEAD
```

Keep independent fixes in their own commits. In a fresh clone, run the
fetch above before the first split so Git has the recorded upstream commit.
You can skip the subtree merge when exporting a fix.

Run `git subtree split --prefix=light-cljs` and cherry-pick the corresponding
split commit onto a branch based on upstream master. A full split includes
workspace-relative dependencies on Katamari that currently require this
repository. The root workflow runs both consumers. Workflows nested inside
the subtree only run in the standalone repository.

## Working with the `jolt` subtree

Configure the `jolt` remote once per clone (skipping upstream tags so they don't mix with this repo's tags):

```bash
git remote add jolt https://github.com/jolt-lang/jolt.git
git config remote.jolt.tagOpt --no-tags
```

### Pull upstream changes from `jolt`

```bash
git fetch jolt main
git subtree pull --prefix=jolt jolt main --squash
git submodule update --init --recursive
```

If upstream adds or renames a submodule in `jolt/.gitmodules`, mirror that entry in the root `.gitmodules` with the `jolt/` prefix.

### Transfer changes back to `jolt`

Keep commits touching `jolt/` self-contained, then push a split branch to `jolt`:

```bash
git fetch jolt main
git subtree push --prefix=jolt jolt <branch-name>
```

Because the mirrored `.gitmodules` lives at the repository root (outside `jolt/`), it is excluded from `git subtree split`/`push`, while `jolt/.gitmodules` and `jolt/vendor/*` gitlinks transfer cleanly.

## License

Licensed under the [Eclipse Public License 2.0](LICENSE). Third-party components under `jolt/` retain their respective licenses (see [jolt/NOTICE](jolt/NOTICE)).
