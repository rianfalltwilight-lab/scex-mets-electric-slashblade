"""生成资源提升合同：仅操作临时副本，验证拒绝、回滚及重复应用。"""
from contextlib import redirect_stdout
import importlib.util
from io import StringIO
import json
from pathlib import Path
import shutil
import tempfile
from unittest.mock import patch
import si_slashblade_validation as validation


ROOT = Path(__file__).resolve().parents[1]


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def snapshot(directory):
    return {path.relative_to(directory).as_posix(): path.read_bytes()
            for path in directory.rglob("*") if path.is_file()}


def clean(directory):
    check(not list(directory.rglob(".datagen-*")), "临时提升文件没有清理")


def main():
    spec = importlib.util.spec_from_file_location("si_blade_data_contract_target", ROOT / "scripts/si-slashblade-data.py")
    promoter = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(promoter)
    original_resources = ROOT / "src/main/resources"
    original_baseline = ROOT / "src/validation/resources/si-slashblade-approved-defaults.json"
    real_before = snapshot(original_resources)
    baseline_before = original_baseline.read_bytes()
    passed = []
    (ROOT / "build").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="data-contracts-", dir=ROOT / "build") as directory:
        temporary = Path(directory)
        project = temporary / "project"
        resources = project / "src/main/resources"
        baseline = project / "src/validation/resources/si-slashblade-approved-defaults.json"
        generated = temporary / "generated"
        shutil.copytree(original_resources, resources)
        baseline.parent.mkdir(parents=True)
        baseline.write_bytes(baseline_before)
        approved = validation.decode(baseline_before)
        paths = {f"data/si_slashblade/{folder}/{blade}.json" for blade in approved["blades"]
                 for folder in ("recipe", "advancement/recipes", "slashblade/named_blades/legacy")}
        paths |= {"data/si_slashblade/recipe/iridium_reflector_component.json", "data/slashblade/tags/item/swords.json"}
        for name in paths:
            destination = generated / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            # Valid provider-equivalent content with deliberately different bytes makes
            # every replacement observable, without changing any approved gameplay rule.
            source = (resources / name).read_bytes()
            validation.decode(source)
            destination.write_bytes(b"\n" + source)

        with patch.object(promoter, "ROOT", project), patch.object(validation, "BASELINE", baseline):
            before = snapshot(project)
            invalid = generated / "data/si_slashblade/recipe/trblade_first.json"
            valid_bytes = invalid.read_bytes()
            altered = validation.decode(valid_bytes)
            altered["key"]["B"]["request"]["kill"] = 0
            invalid.write_text(json.dumps(altered), encoding="utf-8")
            with patch.object(promoter.os, "replace", wraps=promoter.os.replace) as replacements:
                try:
                    promoter.promote(generated, apply=True)
                except ValueError as failure:
                    check("trblade_first" in str(failure) and "kill" in str(failure), "失败没有来自独立门槛基准")
                else:
                    raise AssertionError("门槛被降低的生成数据未被拒绝")
                check(replacements.call_count == 0, "基准失败后仍开始替换正式资源")
            check(snapshot(project) == before, "基准失败污染了正式模拟目录")
            clean(project)
            invalid.write_bytes(valid_bytes)
            passed.append("独立基准拒绝且正式目录全字节不变")

            real_replace = promoter.os.replace
            calls = []

            def fail_second_replace(source, destination):
                destination = Path(destination)
                check(destination.is_relative_to(resources), "测试替换越出临时资源目录")
                calls.append(destination)
                if len(calls) == 2:
                    check(snapshot(project) != before, "失败注入前没有发生真实的第一次替换")
                    raise OSError("合同注入：第二次 os.replace 失败")
                return real_replace(source, destination)

            with patch.object(promoter.os, "replace", side_effect=fail_second_replace):
                try:
                    promoter.promote(generated, apply=True)
                except OSError as failure:
                    check("第二次 os.replace" in str(failure), "没有到达预定替换失败点")
                else:
                    raise AssertionError("第二次替换失败未向调用者传播")
            check(len(calls) == 2, "没有实际执行两次替换尝试")
            check(snapshot(project) == before, "中途失败没有恢复全部原始资源字节")
            clean(project)
            passed.append("第二次替换失败回滚已替换文件且无临时残留")

            with patch.object(promoter.os, "replace", wraps=real_replace) as replacements, redirect_stdout(StringIO()):
                changes = promoter.promote(generated, apply=True)
            check(changes == [], "等价生成输出改变了资源语义")
            check(replacements.call_count == len(paths), "成功路径没有实际提升全部不同字节输出")
            expected = dict(before)
            for name in paths:
                expected[f"src/main/resources/{name}"] = (generated / name).read_bytes()
            check(snapshot(project) == expected, "成功提升未精确写入生成文件或改动了其他资源")
            clean(project)
            passed.append("合法生成输出完整应用且无额外资源变化")

            after_first = snapshot(project)
            with patch.object(promoter.os, "replace", wraps=real_replace) as replacements, redirect_stdout(StringIO()):
                changes = promoter.promote(generated, apply=True)
            check(changes == [] and replacements.call_count == 0, "重复提升仍报告变化或执行替换")
            check(snapshot(project) == after_first, "重复提升改变了正式模拟目录字节")
            clean(project)
            passed.append("连续成功应用零语义差异零替换")

    check(snapshot(original_resources) == real_before and original_baseline.read_bytes() == baseline_before,
          "合同测试修改了真实资源或批准基准")
    print(json.dumps({"success": True, "checks": len(passed), "passed": passed}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
