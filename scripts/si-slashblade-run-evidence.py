"""为现有 Gradle 游戏测试准备与核验同一份运行输入；不启动游戏。"""
from pathlib import Path
import argparse
import hashlib
import json
import uuid
import tomllib
from datetime import datetime, timezone
from si_slashblade_validation import ROOT, require


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fingerprint(rows):
    encoded = json.dumps(rows, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()


def collect(root, run_dir, build_dir, mode, execution="classes", runtime_inputs=()):
    rows = {}
    def add(path, kind):
        if path.is_file():
            resolved = path.resolve()
            rows[str(resolved)] = {"path": str(resolved), "sha256": sha(resolved), "kind": kind}
    source_set = "contracts" if mode == "contracts" else "acceptance"
    for directory in ("src/main", "src/validation", f"src/{source_set}", "scripts", "gradle"):
        for path in (root / directory).rglob("*"):
            if "__pycache__" not in path.parts:
                add(path, "source")
    for name in ("build.gradle", "settings.gradle", "gradle.properties", "gradlew", "gradlew.bat", "dependencies.sha256.json"):
        add(root / name, "source")
    if execution == "classes":
        for path in (root / "libs").glob("*.jar"):
            add(path, "dependency")
        for source in ("main", source_set):
            classes = build_dir / "classes/java" / source
            require(any(classes.rglob("*.class")), f"缺少实际执行的 {source} 编译输入；prepare 必须在 classes 任务后执行")
            for folder in (classes, build_dir / "resources" / source):
                for path in folder.rglob("*"):
                    add(path, "compiled")
    jars = list((run_dir / "mods").glob("*.jar"))
    if execution == "jars":
        require(jars or any(path.suffix.lower() == ".jar" for path in runtime_inputs), "打包运行须提供实际 mods/*.jar 或 --runtime-input JAR")
    for path in jars:
        add(path, "runtime")
    for path in runtime_inputs:
        require(path.is_file(), f"显式运行输入不存在：{path}")
        add(path, "runtime")
    return sorted(rows.values(), key=lambda row: row["path"])


def configuration(path):
    """只比较启动时明确给出的有效配置；新增默认键和注释不改变原条件。"""
    raw = path.read_text(encoding="utf-8-sig")
    if path.suffix == ".toml":
        return tomllib.loads(raw)
    if path.suffix == ".json":
        return json.loads(raw)
    # Minecraft server.properties 使用标准 Java Properties；通过 Java 自身的
    # 转义规则处理常见反斜线/续行，键值不依赖注释或文件顺序。
    import re
    lines, pending = [], ""
    for line in raw.splitlines():
        line = pending + (line.lstrip() if pending else line)
        if len(line) - len(line.rstrip("\\")) & 1:
            pending = line[:-1]
        else:
            lines.append(line); pending = ""
    if pending:
        lines.append(pending)
    def unescape(value):
        return re.sub(r"\\u([0-9a-fA-F]{4})|\\(.)", lambda m: chr(int(m[1], 16)) if m[1] else {"t":"\t","n":"\n","r":"\r","f":"\f"}.get(m[2],m[2]), value)
    result = {}
    for line in lines:
        line = line.lstrip()
        if not line or line.startswith(("#", "!")):
            continue
        match = re.match(r"((?:\\.|[^\s=:])*)(?:\s*[=:]\s*|\s+)?(.*)", line)
        result[unescape(match[1])] = unescape(match[2])
    return result


def configuration_inputs(run_dir):
    folders = [run_dir / "config", run_dir / "defaultconfigs"]
    folders += list(run_dir.glob("*/serverconfig")) + list(run_dir.glob("saves/*/serverconfig"))
    paths = {run_dir / "server.properties"}
    for folder in folders:
        paths.update(path for path in folder.rglob("*") if path.suffix in (".toml", ".json", ".properties"))
    return [{"path":str(path.resolve()), "startup_sha256":sha(path), "values":configuration(path)}
            for path in sorted(paths) if path.is_file()]


def subset(expected, actual, path):
    if isinstance(expected, dict):
        require(isinstance(actual, dict), f"配置结构已改变：{path}")
        for key, value in expected.items():
            require(key in actual, f"启动配置键被删除：{path}/{key}")
            subset(value, actual[key], f"{path}/{key}")
    else:
        require(type(expected) is type(actual) and expected == actual, f"启动配置值已改变：{path}")


def verify_inputs(manifest):
    for row in manifest["inputs"]:
        path = Path(row["path"])
        require(path.is_file() and sha(path) == row["sha256"], f"运行输入已改变：{path}")
    context = manifest["execution_context"]
    current = collect(Path(context["root"]), Path(context["run_dir"]), Path(context["build_dir"]), manifest["mode"],
                      context["execution"], [Path(path) for path in context["runtime_inputs"]])
    require(current == manifest["inputs"], "运行期间输入文件清单改变（包括新增或删除）")
    for row in manifest["configuration_inputs"]:
        subset(row["values"], configuration(Path(row["path"])), row["path"])


def prepare(root, run_dir, mode, settings, build_dir, execution="classes", runtime_inputs=()):
    require(run_dir.is_dir(), f"运行目录不存在：{run_dir}")
    inputs = collect(root, run_dir, build_dir, mode, execution, runtime_inputs)
    configurations = configuration_inputs(run_dir)
    require(any(row["kind"] == "source" for row in inputs), "缺少源码输入")
    fingerprints = {kind: fingerprint([row for row in inputs if row["kind"] == kind])
                    for kind in ("source", "dependency", "compiled", "runtime")}
    fingerprints["configuration"] = fingerprint(configurations)
    fingerprints["settings"] = fingerprint(settings)
    manifest = {"schema_version": 1, "run_id": str(uuid.uuid4()), "mode": mode,
                "created_utc": datetime.now(timezone.utc).isoformat(), "settings": settings,
                "fingerprints": fingerprints, "inputs": inputs, "configuration_inputs": configurations,
                "execution_context":{"root":str(root),"run_dir":str(run_dir),"build_dir":str(build_dir),
                                     "execution":execution,"runtime_inputs":[str(path) for path in runtime_inputs]}}
    path = run_dir / "validation-inputs.json"
    path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    return {"run_id": manifest["run_id"], "mode": mode, "manifest": str(path), "manifest_sha256": sha(path), "inputs": len(inputs)}


def verify(run_dir, mode, result_path):
    path = run_dir / "validation-inputs.json"
    manifest = json.loads(path.read_text(encoding="utf-8"))
    result = json.loads(result_path.read_text(encoding="utf-8"))
    require(manifest["schema_version"] == 1 and manifest["mode"] == mode, "运行模式或清单版本不符")
    require(result.get("success") is True, f"游戏测试未通过：{result_path}")
    require(result.get("run_id") == manifest["run_id"] and result.get("validation_mode") == mode, "结果属于其他运行或模式")
    require(result.get("validation_inputs_sha256") == sha(path), "结果与本次输入清单未绑定")
    require(result.get("validation_fingerprints") == manifest["fingerprints"], "结果输入指纹不符")
    verify_inputs(manifest)
    return {"verified": True, "run_id": manifest["run_id"], "mode": mode, "manifest_sha256": sha(path), "result_sha256": sha(result_path)}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=("prepare", "verify"))
    parser.add_argument("--run-dir", type=Path, required=True)
    parser.add_argument("--mode", required=True)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--build-dir", type=Path, default=Path("build"))
    parser.add_argument("--execution", choices=("classes", "jars"), default="classes")
    parser.add_argument("--runtime-input", type=Path, action="append", default=[], help="实际启动的附加 JAR／参数文件，可重复")
    parser.add_argument("--setting", action="append", default=[])
    parser.add_argument("--result", type=Path)
    args = parser.parse_args()
    root, run_dir = args.root.resolve(), args.run_dir.resolve()
    if args.action == "prepare":
        settings = {}
        for setting in args.setting:
            require("=" in setting, f"模式配置必须为 key=value：{setting}")
            key, value = setting.split("=", 1)
            require(key not in settings, f"重复模式配置：{key}")
            settings[key] = value
        build_dir = args.build_dir if args.build_dir.is_absolute() else root / args.build_dir
        result = prepare(root, run_dir, args.mode, settings, build_dir.resolve(), args.execution, [path.resolve() for path in args.runtime_input])
    else:
        require(args.result is not None, "verify 必须指定 --result")
        result = verify(run_dir, args.mode, args.result if args.result.is_absolute() else run_dir / args.result)
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
