"""Compare closed-loop throughput and request p99 in fresh Jolt processes."""
import argparse
import math
import os
from pathlib import Path
import random
import statistics
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
SOURCE = (HERE / "threaded-gc.clj.in").read_text()
BLOOD = os.environ.get("BLOOD_JOLT", str(HERE.parents[1] / "target/blood-jolt/jolt"))
CHEZ = os.environ.get("CHEZ_JOLT", "jolt")
MODES = {"Chez": (CHEZ, "request"), "Blood": (BLOOD, "request"),
         "Blood arena": (BLOOD, "jolt.arena/call-with-arena request")}


def measure(mode, force_gc, throughput_only=False):
    binary, call = MODES[mode]
    program = SOURCE.replace("RUN-REQUEST", call).replace("FORCE-GC", str(force_gc).lower())
    requests = 8192 if throughput_only else 1024
    program = (program.replace("REQUEST-COUNT", str(requests))
               .replace("THROUGHPUT-ONLY", str(throughput_only).lower())
               .replace("FINAL-GC", "nil" if throughput_only else "(System/gc)"))
    with tempfile.TemporaryDirectory() as directory:
        script = Path(directory) / "run.clj"
        script.write_text(program)
        output = subprocess.check_output([binary, str(script)], text=True, timeout=120)
    rows = [line.split() for line in output.splitlines() if line.strip()]
    workers = [r[1:] for r in rows if r[0] == "WORKER"]
    expected = requests * 127 + sum(range(requests)) + 4095
    times = sorted(int(r[1]) for r in rows if r[0] == "NS")
    if workers != [[str(expected), str(requests)]] * 4 or len(times) != (0 if throughput_only else requests * 4):
        raise ValueError(f"Incomplete workload or checksum mismatch: {workers}")
    wall, = [int(r[1]) for r in rows if r[0] == "WALL"]
    rate = requests * 4 * 1e9 / wall
    return rate, None if throughput_only else times[math.ceil(.99 * len(times)) - 1] / 1e6


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--rps", action="store_true", help="measure sustained throughput with natural GC")
    args = parser.parse_args()
    rng = random.Random(731)
    results = {(mode, forced): [] for forced in ((False,) if args.rps else (False, True)) for mode in MODES}
    for trial in range(5):
        order = list(results)
        rng.shuffle(order)
        for config in order:
            rate, p99 = measure(*config, throughput_only=args.rps)
            results[config].append((rate, p99))
            if args.rps:
                print(f"round {trial+1} {config[0]}: {rate:.0f} req/s", flush=True)
                continue
            print(f"round {trial+1} {config}: {rate:.0f} req/s, p99 {p99:.3f} ms", flush=True)
    print("Medians across five fresh processes")
    for (mode, forced), samples in results.items():
        if args.rps:
            print(f"{mode:12} {statistics.median(r for r, _ in samples):8.0f} req/s")
            continue
        rate, p99 = map(statistics.median, zip(*samples))
        print(f"{mode:12} periodic GC={forced!s:5} {rate:8.0f} req/s  p99 {p99:.3f} ms")
