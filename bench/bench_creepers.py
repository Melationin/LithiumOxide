#!/usr/bin/env python3
"""
Fast 1-round (default) A/B/C benchmark for 2,400 Creepers crowding in a 4x4 stone room
(40t warmup + 160t sprint).

Usage:
  python3 bench/bench_creepers.py                # 1 round, no JFR
  python3 bench/bench_creepers.py --reps 2       # 2 interleaved rounds
  python3 bench/bench_creepers.py --jfr          # also record JFR for oxide_all_on
  python3 bench/bench_creepers.py --count 2400 --warmup 40 --sprint 160
"""
import argparse
import json
import pathlib
import shutil
import statistics
import subprocess
import sys
import time

BENCH_WORK_DIR = pathlib.Path("/var/tmp/lithiumoxide-bench")
sys.path.insert(0, str(BENCH_WORK_DIR))
import bench_ab as B

JCMD = "/home/zhddsj/cpp/redstone-cpp/fabric-bench/jdk25/bin/jcmd"
REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
MOD_JAR = REPO_ROOT / "build" / "libs" / "lithiumoxide-1.0.0.jar"
CONFIG_FILE = B.SERVER_DIR / "config" / "lithiumoxide.properties"


def run_one(
    tag: str,
    with_oxide: bool,
    extra_jvm_args=None,
    jfr_path: pathlib.Path | None = None,
    count: int = 2400,
    warmup: int = 40,
    sprint: int = 160,
    sprints: int = 1,
):
    B.ensure_no_stray_server()
    B.set_treatment(with_oxide, MOD_JAR)
    if CONFIG_FILE.exists():
        CONFIG_FILE.unlink()
    B.reset_world("void-base")
    if jfr_path is not None and jfr_path.exists():
        jfr_path.unlink()

    proc, lf = B.start_server(extra_jvm_args=extra_jvm_args)
    rc = None
    try:
        ok, _ = B.wait_done(proc)
        if not ok:
            raise RuntimeError(
                f"Start failed ({tag}):\n{B.LOG.read_text(errors='replace')[-2000:]}"
            )
        rc = B.connect_rcon()
        rc.cmd("weather clear")
        rc.cmd("time set 6000")
        for cx in range(-1, 2):
            for cz in range(-1, 2):
                rc.cmd(f"forceload add {cx * 16} {cz * 16} {cx * 16} {cz * 16}")
        time.sleep(0.4)
        for cmd in (
            "fill -1 63 -1 4 63 4 minecraft:stone",
            "fill -1 64 -1 -1 66 4 minecraft:stone",
            "fill 4 64 -1 4 66 4 minecraft:stone",
            "fill -1 64 -1 4 66 -1 minecraft:stone",
            "fill -1 64 4 4 66 4 minecraft:stone",
        ):
            r = rc.cmd(cmd)
            if "Successfully" not in r:
                raise RuntimeError(f"Room build failed: {cmd} -> {r}")
        rc.cmd("gamerule max_entity_cramming 0")
        rc.cmd("gamerule mob_griefing false")

        t_spawn = time.time()
        rc.cmd("tick freeze")
        for i in range(count):
            x = 0.5 + (i % 5) * 0.7
            z = 0.5 + ((i // 5) % 5) * 0.7
            rc.cmd(
                f"summon minecraft:creeper {x:.2f} 64.0 {z:.2f} "
                "{PersistenceRequired:1b,Invulnerable:1b}"
            )
        rc.cmd("tick unfreeze")
        print(
            f"[{tag}] spawned {count} creepers in {time.time() - t_spawn:.1f}s (pid={proc.pid})",
            flush=True,
        )
        time.sleep(0.2)

        w = B.run_sprint(rc, warmup)
        print(
            f"[{tag}] warmup {warmup}t: server_mspt={w['server_ms_per_tick']} "
            f"wall_mspt={w['wall_ms_per_tick']}",
            flush=True,
        )

        if jfr_path is not None:
            r_jfr = subprocess.run(
                [
                    JCMD,
                    str(proc.pid),
                    "JFR.start",
                    "name=prof",
                    "settings=profile",
                    f"filename={jfr_path}",
                    "jdk.ExecutionSample#period=1ms",
                    "jdk.NativeMethodSample#period=1ms",
                ],
                capture_output=True,
                text=True,
            )
            print(f"[{tag}] JFR.start rc={r_jfr.returncode}: {r_jfr.stdout.strip()}", flush=True)

        samples = []
        res = None
        for _ in range(max(1, sprints)):
            r = B.run_sprint(rc, sprint)
            if r["server_ms_per_tick"] is not None:
                samples.append(r["server_ms_per_tick"])
            res = r
        if samples:
            res["server_ms_per_tick"] = statistics.median(samples)
        res["mspt_samples"] = samples
        print(
            f"[{tag}] sprint {sprint}t: mspt={res['server_ms_per_tick']} samples={res.get('mspt_samples')} "
            f"tps={res['server_tps']} wall_mspt={res['wall_ms_per_tick']} "
            f"wall={res['sprint_wall_s']}s",
            flush=True,
        )

        if jfr_path is not None:
            r_stop = subprocess.run(
                [JCMD, str(proc.pid), "JFR.stop", "name=prof", f"filename={jfr_path}"],
                capture_output=True,
                text=True,
            )
            print(f"[{tag}] JFR.stop rc={r_stop.returncode}: {r_stop.stdout.strip()}", flush=True)
            res["jfr_bytes"] = jfr_path.stat().st_size if jfr_path.exists() else 0

        res["tag"] = tag
        res["count"] = count
        res["warmup_mspt"] = w["server_ms_per_tick"]
    finally:
        B.stop_server(proc, rc, lf)
    return res


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--reps", type=int, default=1)
    ap.add_argument("--count", type=int, default=2400)
    ap.add_argument("--sprints", type=int, default=1, help="measured sprints per arm (median)")
    ap.add_argument("--arms", default="pure_lithium,oxide_all_on,oxide_no_collision_cache",
                    help="comma separated arms to run")
    ap.add_argument("--warmup", type=int, default=40)
    ap.add_argument("--sprint", type=int, default=160)
    ap.add_argument("--jfr", action="store_true")
    ap.add_argument("--out", type=pathlib.Path, default=BENCH_WORK_DIR / "bench-creepers-2400-current.json")
    args = ap.parse_args()

    arms = [
        ("pure_lithium", False, None),
        ("oxide_all_on", True, None),
        ("oxide_no_collision_cache", True, ["-Dlithiumoxide.mixin.entity.collision_cache=false"]),
    ]
    wanted = {a.strip() for a in args.arms.split(",") if a.strip()}
    arms = [a for a in arms if a[0] in wanted]
    if not arms:
        sys.exit("no arm matches: " + args.arms)
    print("arms:", [a[0] for a in arms], flush=True)
    results = {name: [] for name, _, _ in arms}
    for rep in range(args.reps):
        order = arms if rep % 2 == 0 else list(reversed(arms))
        for name, with_oxide, jvm_args in order:
            r = run_one(
                f"{name}_rep{rep}",
                with_oxide,
                extra_jvm_args=jvm_args,
                count=args.count,
                warmup=args.warmup,
                sprint=args.sprint,
                sprints=args.sprints,
            )
            results[name].append(r)

    summary = {}
    for name, runs in results.items():
        mspts = [r["server_ms_per_tick"] for r in runs]
        summary[name] = {
            "mean_mspt": round(statistics.mean(mspts), 3),
            "runs_mspt": mspts,
            "mean_wall_mspt": round(statistics.mean(r["wall_ms_per_tick"] for r in runs), 3),
        }

    base_key = "pure_lithium" if "pure_lithium" in summary else next(iter(summary))
    base = summary[base_key]["mean_mspt"]
    for name, s in summary.items():
        s["vs_lithium_pct"] = round((s["mean_mspt"] - base) / base * 100.0, 2) if base else 0.0

    jfr_run = (
        run_one(
            "oxide_all_on_jfr",
            True,
            jfr_path=BENCH_WORK_DIR / "creepers-2400-current.jfr",
            count=args.count,
            warmup=args.warmup,
            sprint=args.sprint,
            sprints=args.sprints,
        )
        if args.jfr
        else None
    )

    B.set_treatment(True, MOD_JAR)
    dst = B.SERVER_DIR / "world"
    if dst.exists():
        shutil.rmtree(dst)

    out = {"summary": summary, "results": results, "jfr_run": jfr_run}
    args.out.write_text(json.dumps(out, indent=2))
    print("SUMMARY:", json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    main()
