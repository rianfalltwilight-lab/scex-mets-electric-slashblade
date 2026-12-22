"""调用 NeoForge DataProvider；验证全部输出后才允许提升到正式资源。"""
from pathlib import Path
import argparse
import json
import os
import subprocess
import tempfile
from si_slashblade_validation import ROOT, decode, require, validate_resources


def normalized(value):
    if isinstance(value, dict):
        return {key: sorted((normalized(row) for row in item), key=lambda row: row["id"])
                if key == "enchantments" and isinstance(item, list) else normalized(item)
                for key, item in value.items()}
    if isinstance(value, list):
        return [normalized(item) for item in value]
    return value


def promote(generated, apply=False):
    resources = ROOT / "src/main/resources"
    baseline = decode((ROOT / "src/validation/resources/si-slashblade-approved-defaults.json").read_bytes())
    expected = {f"data/si_slashblade/{folder}/{name}.json" for name in baseline["blades"]
                for folder in ("recipe", "advancement/recipes", "slashblade/named_blades/legacy")}
    expected |= {"data/si_slashblade/recipe/iridium_reflector_component.json", "data/slashblade/tags/item/swords.json"}
    files = {path.relative_to(generated).as_posix(): path for path in generated.rglob("*.json")
             if ".cache" not in path.relative_to(generated).parts}
    require(set(files) == expected, f"数据生成清单不符：缺 {sorted(expected-set(files))}；多 {sorted(set(files)-expected)}")
    # Read every result and validate the combined view before touching any tracked file.
    output = {name: path.read_bytes() for name, path in files.items()}
    for raw in output.values():
        decode(raw)
    names = {path.relative_to(resources).as_posix() for path in resources.rglob("*") if path.is_file()} | expected
    validate_resources(names, lambda name: output[name] if name in output else (resources/name).read_bytes())
    changes = [name for name in sorted(output)
               if not (resources/name).exists() or normalized(decode(output[name])) != normalized(decode((resources/name).read_bytes()))]
    if apply:
        # Temporary siblings are created only after all provider/contract checks pass.
        prepared, replaced, originals = [], [], {}
        try:
            for name in sorted(output):
                destination = resources/name
                if destination.exists() and destination.read_bytes() == output[name]:
                    continue
                destination.parent.mkdir(parents=True, exist_ok=True)
                originals[destination] = destination.read_bytes() if destination.exists() else None
                with tempfile.NamedTemporaryFile(dir=destination.parent, prefix=".datagen-", delete=False) as stream:
                    prepared.append((Path(stream.name), destination))
                    stream.write(output[name])
            for temporary, destination in prepared:
                os.replace(temporary, destination)
                replaced.append(destination)
        except BaseException:
            for destination in reversed(replaced):
                original = originals[destination]
                if original is None:
                    destination.unlink(missing_ok=True)
                else:
                    destination.write_bytes(original)
            raise
        finally:
            for temporary, unused in prepared:
                temporary.unlink(missing_ok=True)
    print(json.dumps({"generated_files": len(output), "semantic_changes": changes, "applied": apply}, ensure_ascii=False))
    return changes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--apply", action="store_true")
    action.add_argument("--check", action="store_true", help="默认；不修改正式资源，有语义差异即失败")
    parser.add_argument("--generated-dir", type=Path, help="检查已生成的输出，省略时调用 runData")
    args = parser.parse_args()
    if args.generated_dir:
        changes = promote(args.generated_dir.resolve(), args.apply)
    else:
        parent = ROOT/"build"
        parent.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="si-datagen-", dir=parent) as directory:
            command = [str(ROOT/("gradlew.bat" if os.name == "nt" else "gradlew")), "runData", "--offline",
                       "--no-daemon", "--console=plain", f"-PbladeDataOutput={directory}"]
            subprocess.run(command, cwd=ROOT, check=True)
            changes = promote(Path(directory), args.apply)
    if changes and not args.apply:
        raise SystemExit("生成结果与正式资源有语义差异，未写入；请审阅后使用 --apply。")


if __name__ == "__main__":
    main()
