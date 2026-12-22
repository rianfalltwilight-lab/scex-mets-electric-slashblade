"""校验器自身的正例和坏数据反例；仅临时目录写入，不构建、不启动游戏。"""
import importlib.util
import json
from pathlib import Path
import tempfile
from si_slashblade_validation import ROOT, decode, require, validate_resources


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


evidence = load("run_evidence", ROOT / "scripts/si-slashblade-run-evidence.py")
passed = []


def rejects(name, action):
    try:
        action()
    except (ValueError, FileNotFoundError, KeyError):
        passed.append(name)
        return
    raise AssertionError(f"坏数据被错误接受：{name}")


resources = ROOT / "src/main/resources"
original = {path.relative_to(resources).as_posix(): path.read_bytes() for path in resources.rglob("*") if path.is_file()}
validate_resources(set(original), original.__getitem__)
passed.append("批准资源正例")


def mutated(name, changes):
    entries = dict(original)
    for path, change in changes.items():
        document = decode(entries[path])
        change(document)
        entries[path] = json.dumps(document).encode()
    rejects(name, lambda: validate_resources(set(entries), entries.__getitem__))


langs = [f"assets/si_slashblade/lang/{locale}.json" for locale in ("zh_cn", "en_us", "ja_jp")]
mutated("三语同时删全部提示", {path: lambda value: [value.pop(key) for key in list(value) if key.startswith("tooltip.")] for path in langs})
mutated("十刀标签漏一刀", {"data/slashblade/tags/item/swords.json": lambda value: value["values"].pop()})
mutated("合成门槛被降为零", {"data/si_slashblade/recipe/trblade_first.json": lambda value: value["key"]["B"]["request"].update(kill=0)})
mutated("默认 SA 改成其他已注册技能", {"data/si_slashblade/slashblade/named_blades/legacy/trblade_first.json": lambda value: value["properties"].update(slash_art="slashblade:judgement_cut")})
mutated("默认 XII 附魔被钳低", {"data/si_slashblade/slashblade/named_blades/legacy/craftrev_extra.json": lambda value: value["enchantments"][0].update(lvl=5)})
mutated("默认 SE 被删除", {"data/si_slashblade/slashblade/named_blades/legacy/mrblade_final.json": lambda value: value["properties"].update(special_effects=[])})
mutated("三语同时漏占位参数", {path: lambda value: value.update({"tooltip.si_slashblade.energy": "无参数"}) for path in langs})
mutated("三语同时删除实际配方门槛", {path: lambda value: value.pop("tooltip.si_slashblade.recipe.requirement") for path in langs})
mutated("配方开关被移除", {"data/si_slashblade/recipe/trblade_first.json": lambda value: value.pop("neoforge:conditions")})
rejects("重复 JSON 键", lambda: decode('{"key":1,"key":2}'))

temporary_parent = ROOT / "build"
temporary_parent.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory(prefix="validation-contracts-", dir=temporary_parent) as directory:
    root = Path(directory); run = root / "run"; run.mkdir()
    source = root / "src/main/source.txt"; source.parent.mkdir(parents=True); source.write_text("current")
    compiled = root / "build/classes/java/main/Main.class"; compiled.parent.mkdir(parents=True); compiled.write_bytes(b"compiled")
    test_class = root / "build/classes/java/contracts/Contract.class"; test_class.parent.mkdir(parents=True); test_class.write_bytes(b"test-compiled")
    config = run / "config/settings.toml"; config.parent.mkdir(); config.write_text("[recipe]\nenabled = true\n")
    properties = run / "server.properties"; properties.write_text("# original\nserver-port=25690\nmotd=SCEX\\: test\n")
    evidence.prepare(root, run, "contracts", {"fixture":"true"}, root / "build")
    manifest_path = run / "validation-inputs.json"; manifest = json.loads(manifest_path.read_text())
    result = {"success":True,"run_id":manifest["run_id"],"validation_mode":"contracts", "validation_inputs_sha256":evidence.sha(manifest_path),"validation_fingerprints":manifest["fingerprints"]}
    result_path = run / "result.json"
    def write_result(): result_path.write_text(json.dumps(result))
    write_result(); evidence.verify(run,"contracts",result_path); passed.append("运行身份正例")
    result["run_id"] = "stale-run"; write_result()
    rejects("旧运行成功回执", lambda: evidence.verify(run,"contracts",result_path))
    result["run_id"] = manifest["run_id"]; write_result()
    rejects("运行模式混用", lambda: evidence.verify(run,"flight",result_path))
    source.write_text("changed")
    rejects("源码运行中改变", lambda: evidence.verify(run,"contracts",result_path)); source.write_text("current")
    compiled.write_bytes(b"stale")
    rejects("实际编译物改变", lambda: evidence.verify(run,"contracts",result_path)); compiled.write_bytes(b"compiled")
    added_source = source.with_name("added.txt"); added_source.write_text("new input")
    rejects("新增源码清单漂移", lambda: evidence.verify(run,"contracts",result_path)); added_source.unlink()
    config.write_text("# regenerated\n[recipe]\nenabled=true\nextra_default=1\n")
    properties.write_text("# regenerated\nmotd=SCEX: test\nserver-port=25690\nnew-default=true\n")
    evidence.verify(run,"contracts",result_path); passed.append("正常配置注释及新增默认值")
    config.write_text("[recipe]\nenabled=false\n")
    rejects("显式配置值改变", lambda: evidence.verify(run,"contracts",result_path))
    config.write_text("[recipe]\nenabled=true\n")
    mods = run / "mods"; mods.mkdir(); candidate = mods / "candidate.jar"; candidate.write_bytes(b"actual-runtime")
    evidence.prepare(root,run,"contracts",{},root/"unexecuted-build","jars")
    manifest=json.loads(manifest_path.read_text())
    require(not any(row["kind"]=="compiled" for row in manifest["inputs"]),"打包运行错误声称执行 classes")
    result.update(run_id=manifest["run_id"],validation_inputs_sha256=evidence.sha(manifest_path),validation_fingerprints=manifest["fingerprints"])
    write_result(); evidence.verify(run,"contracts",result_path); passed.append("打包运行只绑定实际 JAR")
    candidate.write_bytes(b"other-candidate")
    rejects("实际候选 JAR 改变",lambda:evidence.verify(run,"contracts",result_path))

print(json.dumps({"success":True,"checks":len(passed),"passed":passed},ensure_ascii=False,indent=2))
