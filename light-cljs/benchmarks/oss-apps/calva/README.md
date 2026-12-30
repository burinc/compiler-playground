# Calva (`BetterThanTomorrow/calva`)

Pinned head-to-head comparison harness for `light-cljs` vs `shadow-cljs` `3.5.15` on Calva's `:calva-lib` library bundle and `:test` Node suite.

## Pinned Inputs

- **Upstream repo:** `BetterThanTomorrow/calva`
- **Commit:** `7f76c2358527cd30afc1516f4d8ad155e4b38da3` (tarball SHA-256 in [`inputs.edn`](inputs.edn))
- **`dartclojure` immutable pin:** Instead of floating `0.2.23-SNAPSHOT`, both compilers consume the exact timestamped Clojars artifact `dartclojure-0.2.23-20230930.231403-1.jar` (`c222658518fd62be52c4c9d34e05082b486851aad626c99a77b38b1d80c573fd`), extracted to `shadow/vendor/dartclojure` (`:local/root`) and `light/vendor/org.clojars.liverm0r--dartclojure`.
- **ClojureScript source extraction (light-cljs only):** `org.clojure/clojurescript` `1.12.145` supplies `cljs.spec.alpha`, `cljs.spec.gen.alpha`, and `cljs.tagged-literals` (required by `zprint.spec` and `edamame`).
- **Runtime npm packages (13 pinned versions matching `package-lock.json`):** `@codemirror/autocomplete` (`6.20.4`), `@codemirror/commands` (`6.11.1`), `@codemirror/language` (`6.13.1`), `@codemirror/search` (`6.7.2`), `@codemirror/state` (`6.7.6`), `@codemirror/view` (`6.43.15`), `acorn` (`8.15.0`), `jsonc-parser` (`3.3.1`), `parinfer` (`3.12.0`), `posthtml-parser` (`0.13.2`), `strip-ansi` (`7.2.0`), `vscode-oniguruma` (`2.0.1`), `vscode-textmate` (`9.3.2`). Installed into `CACHE/npm` during `--fetch` and symlinked as `node_modules` into both `DEST/light/` and `DEST/shadow/`.

## Fairness Matrix

| Dimension | `light-cljs` | `shadow-cljs` (`3.5.15`) |
| --- | --- | --- |
| Primary build | `:calva-lib` (`:target :esm`, `out/release/calva.repl.input.evaluate.js`) | `:calva-lib` (`:target :node-library`, `out/release/cljs-lib.js`) |
| Named exports | Exact 76 exports from upstream `shadow-cljs.edn` | Exact 76 exports from upstream `shadow-cljs.edn` |
| Bundle count | 1 JS file | 1 JS file |
| Source maps | `false` | `false` |
| External JS | External ESM `import` (`acorn`, `jsonc-parser`, `parinfer`, `posthtml-parser`, `vscode-oniguruma`, `vscode-textmate`, Node builtins) | External CJS `require` (same packages and Node builtins) |
| Asserts | Elided (release default) | Elided (release default) |
| Pseudo-names | `false` | `false` |
| Macro memory limit | `:macro-memory-limit 268435456` (256 MiB; `dumch.parse/widget-parser` runs `instaparse.core/defparser` and exceeds the 64 MiB default) | JVM `-Xmx4g` |
| Test build | `:test` (`:target :node-test`, `out/test/light-cljs.test-runner.js`, `:closure-defines {calva.trail/enabled? false}` under `:release`) | `:test` (`:target :node-test`, `out/test/cljs-lib-tests.js`, `:closure-defines {calva.trail/enabled? false}`) |
| Dev build | `compile calva-lib` (`out/dev/`, 482 files including source maps) | `compile calva-lib` (`out/dev/cljs-lib.js`, loader stub + `.shadow-cljs` build dir) |
| `sci` & `cljs.spec.alpha` | Faithfully ported (not stubbed) | Included from Maven deps |
| JVM-only deps omitted on light | `tools.cli`, `diffutils`, `text-diff`, `sci.impl.reflector`, `sci.impl.types`, `resources-optimizer-maven-plugin` | Resolved via Maven (unused at runtime) |

## Porting Summary (`stage.bb` + `shims/`)

- **`shadow/`:** Unmodified upstream `src/cljs-lib/`, vendored immutable `dartclojure` `:local/root`, `deps.edn` standardized on `thheller/shadow-cljs` `3.5.15` with `:aliases {:shadow {:extra-deps {tortue/spy ... nubank/matcher-combinators ... no.cjohansen/lookup ...} :jvm-opts ["-Xmx4g"] :main-opts ["-m" "shadow.cljs.devtools.cli"]}}`.
- **`light/overrides/` (`.lcljs` overrides; upstream `src/cljs-lib/` stays unmodified):**
  - `shims/calva_port/reader_buffer.lcljs`, `shims/calva_port/reader_format.lcljs`, `shims/resolver.inc` (adapted from `../logseq/port/validation/`).
  - `calva/repl/webview/copy_button.lcljs` (`:refer-macros` -> `:refer`).
  - Test files using `cljs.test` `:refer-macros` / `:include-macros` rewritten to plain `:refer`.
  - `calva/repl/webview/{core,sidebar}.lcljs` and `core_test.lcljs` (`(js/require "crypto")` -> `["crypto" :default node-crypto]` for ESM compatibility while keeping `randomUUID` monkey-patchable in tests).
  - Workarounds for remaining `light-cljs` gaps listed below: `calva/fmt/inferer.lcljs` & `calva/repl/input/highlighting.lcljs` (`:default` imports for CJS-only UMD packages).
- **`light/vendor/` (in-place patches to `.cljc` files so two-file loading never re-reads unpatched `.cljc` clauses):**
  - `org.clojure/tools.reader` `1.6.0` (`.lcljs` overrides): drop `:require-macros`, `goog.string`/`goog.array` replacements, `reader_types.clj` macros merged.
  - `rewrite-clj` `1.3.59`: `StringBuffer` -> `reader-buffer`, `goog.string.format` -> `reader-format`, drop `:require-macros`/`:include-macros`, expose `node/whitespace` macros under `:lcljs`.
  - `dev.weavejester/cljfmt` `0.16.4`: drop `:require-macros` and inline 5 static EDN resource maps quoted (`'`).
  - `borkdude/edamame` `1.3.22`: drop `:require-macros`, `StringBuffer` -> `reader-buffer`, `deftime` `#?(:lcljs true ...)`.
  - `org.babashka/sci` `0.8.40`: drop `:require-macros`, `StringBuffer` -> `reader-buffer`, `gobj/set` -> `aset`, guard `cljs.analyzer.api/resolve` nil in `copy_vars.cljc` and `cljs.cljc`, replace unused `cljs.analyzer.api/ns-publics` in `core.cljc`'s `copy-ns` macro with `{}`.
  - `zprint` `1.2.9`: strip `:require-macros`, require `zprint.macros` / `zprint.smacros` under `:lcljs`.
  - `cljs.spec.alpha`, `cljs.spec.gen.alpha`, `cljs.tagged-literals`: extracted from pinned `clojurescript` `1.12.145`.
  - `better-cond` `2.1.4`: drop `clojure.core.specs.alpha` / `clojure.spec.alpha` macro-arg specs and expand `defnc`/`defnc-` directly.
  - `instaparse` `1.4.12`: normalize CRLF, convert `macros.clj` -> `macros.cljc`, merge `:require` clauses, expose `defparser`/`precompile-cljs-grammar`/`PRINT`/`success` under `:lcljs`, extract raw regexp patterns via `.-source` (stripping `add-beginning-constraint`'s leading `^`) in `defparser`/`precompile-cljs-grammar`, replace `goog.i18n.uChar` with `codePointAt`/`String.fromCodePoint`.
  - `dartclojure` (`0.2.23-20230930.231403-1`): drop `:require-macros`, inline `widget-parser.bnf` string in `dumch/parse.cljc`.
  - `vvvvalvalval/supdate` `0.2.3`: drop `:require-macros`.
  - `camel-snake-kebab` `0.4.3`: drop `:require-macros`, add `:lcljs` 4-entry converter lookup table matching `../logseq/port/namespaces.bb`.
  - `no.cjohansen/replicant` `2026.07.1`: strip `:require-macros`, provide `with-dev-key` identity macro in `replicant/env.cljc`.
  - `com.lambdaisland/garden` `1.10.609`: replace `goog.string.format`, strip `:require-macros`, expose macros under `:lcljs`, remove redundant `macroexpand` calls in `garden.selectors`.
  - `tortue/spy` `2.15.0`: merge `spy/test/cljs.clj` `assert-expr` methods into `spy/core.cljc`, require `cljs.test` and expose `spy/test.cljc` macros under `:lcljs`.
  - `nubank/matcher-combinators` `3.9.1`: omit `goog.Uri` protocol branch under `:lcljs`, replace `:refer-macros` with `:refer`.

## Commands

```sh
# Fetch and stage (first run)
bb benchmarks/oss-apps/calva/stage.bb target/oss-apps-work/calva/cache target/oss-apps-work/calva/stage --fetch

# Offline restage
bb benchmarks/oss-apps/calva/stage.bb target/oss-apps-work/calva/cache target/oss-apps-work/calva/stage

# shadow-cljs
(cd target/oss-apps-work/calva/stage/shadow && clojure -M:shadow release calva-lib)
(cd target/oss-apps-work/calva/stage/shadow && clojure -M:shadow release test && node out/test/cljs-lib-tests.js)

# light-cljs
(cd target/oss-apps-work/calva/stage/light && /path/to/target/light-cljs release calva-lib --no-cache --stats)
(cd target/oss-apps-work/calva/stage/light && /path/to/target/light-cljs release test --stats && node out/test/light-cljs.test-runner.js)
```

## Single-Pass Smoke Verification Results

Measured on `target/oss-apps-work/calva/stage` with prebuilt `target/light-cljs`, `clojure -M:shadow` (`3.5.15`), and Node `v26.12.1`:

| Build / Scenario | `light-cljs` | `shadow-cljs` (`3.5.15`) |
| --- | --- | --- |
| Clean `:calva-lib` release | 10,057 ms, 238 ns, 19,271 macro calls, 1,758 MB peak RSS | 13.90 s, 290 files (235 compiled), 0 warnings |
| `:calva-lib` files / raw / gzip | 1 file, `1,534,456` B / `396,344` B, 76 exports | 1 file, `1,750,451` B / `433,512` B, 76 exports |
| `:calva-lib` clean SHA-256 | `b7ddee2fccdb5c6b051842ef4c85d91a84adc70ca05d99fdc8652b277ec5e912` | `7185ae1a3cc722b68c340b2d68109328830b1fa15bad6318807864336cbe21e2` |
| Warm unchanged `:calva-lib` | 91 ms (`cache.hits 238`, `cache.output.reused 1`), same SHA-256 | 13.31 s (1 compiled), same SHA-256 |
| Leaf edit (`calva.state` `atom {}` -> `{:bench-rev 12345}`) | 10,109 ms (`cache.hits 106`, `cache.misses 132`), SHA-256 `29603ae43cf56225c0707be4baa07526acd8d5110522b17f37f487257f67d854` | 16.48 s (15 compiled), SHA-256 `04c0b241a1ca07c582a1fcb6025be7f9f3226b85f7ddb4745ce1da0ba6fc26b6` |
| `:test` release build | 3,714 ms, 351 ns, 35,502 macro calls, 894 MB RSS, 1 file (`4,394,628` B / `723,246` B) | 27.86 s, 407 files (346 compiled), 1 file (`4,377,283` B / `841,219` B) |
| `:test` SHA-256 | `d8c42565b88126c50b07e16082e61dbd6d8d5579a938d44514b0691ca1f9871f` | `d09f74240ddb647608d81f60f470239b45578e3b18edfc009ae8eaaea0869643` |
| `:test` Node execution | 509 tests, 2,161 assertions, **0 failures, 0 errors** (exit `0`) | 509 tests, 2,161 assertions, **0 failures, 0 errors** (exit `0`) |
| Dev `compile calva-lib` | 12,434 ms, 238 ns, 482 files in `out/dev/` | 6.40 s, 290 files (289 compiled), 1 stub file (`60,292` B) |

Runtime smoke checks in Node on `light-cljs`'s `out/release/calva.repl.input.evaluate.js` verified `exports count: 76` and live calls to `prettyPrint` (exercises `zprint` + `sci` + `cljs.spec.alpha` + `edamame`), `dart2clj` (`dartclojure` + `instaparse` + `better-cond` + `rewrite-clj`), `html2hiccup` (`posthtml-parser` + `camel-snake-kebab`), `js2cljs` (`acorn` + `zprint`), `parseEdn`, `readConfigEdn` (`supdate`), `setStateValue`/`getStateValue`, and `wordCharacter`.

## Steady-State Runtime Workloads

[`bench.mjs`](bench.mjs) executes five deterministic, CLJS-heavy workloads against either the `light-cljs` ESM release bundle or the `shadow-cljs` CJS release bundle, validating SHA-256 output checksums across every iteration and round and emitting a single `__OSS_BENCH_JSON__ ` line:

| Scenario | Exported API | Base Iters (`scale=1.0`) | Libraries Exercised |
| --- | --- | --- | --- |
| `pretty-print` | `prettyPrint` (with `;!zprint` directives) | `3` | `zprint`, `rewrite-clj`, `cljs.spec.alpha`, `sci`, `edamame` |
| `format-text` | `formatText` + `jsify` | `4` | `cljfmt`, `rewrite-clj`, `cljs.tools.reader` |
| `dart2clj` | `dart2clj` | `2` | `instaparse` (GLL), `dartclojure`, `better-cond`, `rewrite-clj`, `zprint` |
| `parse-forms` | `parseForms` | `100` | `cljs.tools.reader`, `clj->js` |
| `html2hiccup` | `html2hiccup` | `6` | `posthtml-parser`, `cljify`, `camel-snake-kebab`, `zprint` |

```sh
# Fast smoke / parity check (override warmup, rounds, scale, or scenarios via OSS_BENCH_OPTS or CLI flags)
OSS_BENCH_OPTS='{"warmup":1,"rounds":1,"scale":0.1}' \
  node benchmarks/oss-apps/calva/bench.mjs \
  --target light \
  --bundle target/oss-apps-work/smoke/calva/light/out/release/calva.repl.input.evaluate.js

OSS_BENCH_OPTS='{"warmup":1,"rounds":1,"scale":0.1}' \
  node benchmarks/oss-apps/calva/bench.mjs \
  --target shadow \
  --bundle target/oss-apps-work/smoke/calva/shadow/out/release/cljs-lib.js
```

## Leaf Edit (`:leaf-file` / `:leaf-edit`)

- Both compilers edit `src/cljs-lib/src/calva/repl/webview/greeting.cljs`:
  `:heading "This is the Calva REPL Output view."` -> `:heading "This is the Calva REPL Output view. [%d]"` (reachable from `:showReplOutputWebviewPanel` / `:showReplOutputSidebar`; survives `:advanced` DCE; `compare.bb check` observed 140 hits / 98 misses on `light-cljs` and 392,945 B vs 430,080 B gzip -9).

## Known `light-cljs` Gaps (Remaining)

Fixed during suite bring-up: `cljs.reader/read-string` `#=` dispatch with `:default`/`:readers`, `:as` aliases containing `>` (e.g. `dart->clj`), and `cljs.test/file-and-line`.

Remaining workarounds / config requirements:

1. **`macroexpand` inside `defmacro` unavailable (worked around in `garden/selectors.cljc`):**
   ```sh
   target/light-cljs -e '(defmacro foo [x] `(inc ~x)) (defmacro bar [x] (macroexpand `(foo ~x))) (println (bar 1))'
   # Error: macroexpand service is not installed
   ```
2. **`eval` inside `defmacro` unavailable (worked around in `camel_snake_kebab/internals/macros.cljc`, matching `../logseq/port/namespaces.bb`):**
   ```sh
   target/light-cljs -e '(defmacro m [] (eval (list (quote +) 1 2))) (println (m))'
   # Error: compiler eval service is not installed
   ```
3. **ESM named imports emitted for CJS-only UMD packages (`parinfer`, `vscode-oniguruma`, `vscode-textmate`):** Using `["parinfer" :as parinfer]` + `(parinfer/indentMode ...)` emits `import { indentMode as ... } from "parinfer"`, which Node ESM rejects with `SyntaxError: The requested module 'parinfer' does not provide an export named 'indentMode'`. Worked around via `["..." :default ...]` in `calva/fmt/inferer.lcljs` and `calva/repl/input/highlighting.lcljs`.
4. **Default 64 MiB `--macro-memory-limit` exceeded by `dumch.parse/widget-parser` (`instaparse.core/defparser`):** Fails with `Fault.MemoryLimit`; configured to `268435456` (256 MiB) in `light/light-cljs.edn`.
