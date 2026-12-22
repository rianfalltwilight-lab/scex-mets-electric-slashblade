from pathlib import Path
import argparse
import hashlib
import json
import re
import tomllib
import zipfile
from si_slashblade_validation import ROOT, BASELINE, decode, require, validate_resources


def validate(jar, version):
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), "JAR 存在重复条目")
        metadata = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        require(any(mod["modId"] == "si_slashblade" and mod["version"] == version for mod in metadata["mods"]), "模组版本不符")
        if version != "0.1.0-dev.1":
            require({"META-INF/licenses/LICENSE-METS.txt", "META-INF/licenses/THIRD-PARTY-NOTICES.md"} <= set(names), "缺少许可证")
        require(not any("/contracts/" in name or "/acceptance/" in name or "/validation/" in name or name == BASELINE.name or
                        name.startswith(("META-INF/jarjar/", "com/singularity_iteration/", "com/miophas/", "mods/flammpfeil/")) for name in names),
                "测试或依赖内容混入主 JAR")
        for name in names:
            if name.endswith(".json"):
                decode(archive.read(name))
        # 上游资源映射只保存在原研发工作区；缺失时如实报告未核对，不当作通过。
        mapping_file = ROOT / "audit/resource-mapping.json"
        for mapping in decode(mapping_file.read_text(encoding="utf-8")) if mapping_file.is_file() else ():
            name = mapping["target"].replace("\\", "/").split("src/main/resources/", 1)[1]
            require(hashlib.sha256(archive.read(name)).hexdigest() == mapping["sha256"], f"原始资源哈希不同：{name}")
        if re.fullmatch(r"0\.1\.0-dev\.(?:[1-8]|4\.1)", version):
            # 保留历史版本的原合同，不强套 dev.9 才引入的提示和标签。
            baseline = decode(BASELINE.read_text(encoding="utf-8"))
            ids = set(baseline["blades"])
            recipes = ids if version in {"0.1.0-dev.1", "0.1.0-dev.2", "0.1.0-dev.3"} else ids | {"iridium_reflector_component"}
            require({name for name in names if name.startswith("data/si_slashblade/recipe/") and name.endswith(".json")} ==
                    {f"data/si_slashblade/recipe/{name}.json" for name in recipes}, "历史配方清单错误")
            require({name for name in names if name.startswith("data/si_slashblade/slashblade/named_blades/") and name.endswith(".json")} ==
                    {f"data/si_slashblade/slashblade/named_blades/legacy/{name}.json" for name in ids}, "历史命名刀清单错误")
            previous = None
            for locale in ("en_us", "zh_cn"):
                language = decode(archive.read(f"assets/si_slashblade/lang/{locale}.json"))
                for prefix, expected in (("item.si_slashblade.", recipes), ("slash_art.si_slashblade.", baseline["custom_arts"]), ("se.si_slashblade.", baseline["effects"])):
                    require({key for key in language if key.startswith(prefix)} == {prefix + name for name in expected}, "历史词条清单错误")
                require(previous is None or set(language) == previous, "历史语言键集不一致")
                previous = set(language)
            checks = {"recipes": len(recipes), "named_blades": len(ids), "historical_scope": True}
        else:
            checks = validate_resources(names, archive.read)
    return {"version": version, "file": jar.name, "size": jar.stat().st_size,
            "sha256": hashlib.sha256(jar.read_bytes()).hexdigest(), "json_valid": True, "original_resources_hash_equal": True if mapping_file.is_file() else None,
            "test_mod_and_dependency_classes_absent": True, **checks,
            "scope": "静态制品与独立默认规则检查；不代表游戏行为或客户端验收"}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("version", nargs="?", default=re.search(r"version\s*=\s*'([^']+)'", (ROOT / "build.gradle").read_text(encoding="utf-8")).group(1))
    parser.add_argument("--build-dir", default="build")
    parser.add_argument("--resources", type=Path, help="只检查资源目录，不生成或读取 JAR")
    parser.add_argument("--no-report", action="store_true", help="不写 audit 报告")
    args = parser.parse_args()
    if args.resources:
        root = args.resources.resolve()
        names = {path.relative_to(root).as_posix() for path in root.rglob("*") if path.is_file()}
        result = validate_resources(names, lambda name: (root / name).read_bytes())
    else:
        result = validate(ROOT / args.build_dir / f"libs/si-slashblade-integration-{args.version}.jar", args.version)
        if not args.no_report:
            output = ROOT / f"audit/tests/artifact-{args.version}.json"
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
