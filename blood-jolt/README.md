# Blood Jolt

Experimental Blood-hosted Jolt compiler, explicit-stack Scheme-style bytecode VM, runtime, and Tier 1 ARM64/x86-64 JIT.

Build, check, test, and run from this directory with **Blood `0.0.26`**:

```sh
blood pkg fetch
blood check --all-errors
blood lint src/
blood test --all-reaching --timeout 60
blood test -k jolt_jit_ --release --timeout 60
mkdir -p ../target/blood-jolt
blood build jolt.cli.main --opt 3 --lto thin -o ../target/blood-jolt/jolt
../target/blood-jolt/jolt -e '(+ 1 (* 2 3))'
```

From the repository root, run `bb benchmarks/blood-gate.bb quick` to check
performance against pinned Blood and Chez. The [performance gate guide](../benchmarks/blood-gate/README.md)
covers targeted checks, full and stress runs, and baseline review.

See [VERIFICATION.md](VERIFICATION.md) for bounded model checks and property tests, and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party table licenses.

## Embedded Clojure sources

The release build uses the checked-in generated module. To rebuild it from
the playground root, initialize the submodules and run:

```sh
git submodule update --init --recursive
bb blood-jolt/scripts/gen_embedded_stdlib.bb
git diff -- blood-jolt/src/comp/embedded_stdlib.blood
```

The generator reads the sibling Jolt subtree's standard library, compatibility
sources and vendored CLI, filesystem and process libraries. The 11 files under
`stdlib-overrides/` preserve the GPU and native code from the original Blood
Jolt checkout (`jolt-lang/jolt` at `e3b0ca279`) that differs from Jolt v0.8.37.
They take precedence over the same relative paths in `jolt/stdlib/`. When
updating the subtree, compare these files with the new release and remove
overrides that are now identical before regenerating.
