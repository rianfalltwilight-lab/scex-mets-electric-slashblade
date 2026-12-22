"""静态资源合同；批准基准独立于生产定义和数据生成器。"""
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[1]
BASELINE = ROOT / "src/validation/resources/si-slashblade-approved-defaults.json"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def no_duplicate_keys(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"JSON 重复键：{key}")
        result[key] = value
    return result


def decode(raw):
    return json.loads(raw, object_pairs_hook=no_duplicate_keys)


def enchantments(entries):
    result = {entry["id"]: entry["lvl"] for entry in entries}
    require(len(result) == len(entries), "附魔列表存在重复 ID")
    return result


def arguments(text):
    slots, next_slot = set(), 1
    for token in re.finditer(r"%(?:(\d+)\$)?([%A-Za-z])", text):
        index, kind = token.groups()
        if kind == "%":
            continue
        require(kind == "s", f"不支持的翻译占位符：{token.group()}")
        slots.add(int(index) if index else next_slot)
        if not index:
            next_slot += 1
    return slots


def validate_resources(names, read, modern=True):
    baseline = decode(BASELINE.read_text(encoding="utf-8"))
    blades = baseline["blades"]
    recipe_ids = set(blades) | {"iridium_reflector_component"}
    definitions = {f"data/si_slashblade/slashblade/named_blades/legacy/{name}.json" for name in blades}
    require({n for n in names if n.startswith("data/si_slashblade/slashblade/named_blades/") and n.endswith(".json")} == definitions, "命名刀清单错误")
    require({n for n in names if n.startswith("data/si_slashblade/recipe/") and n.endswith(".json")} == {f"data/si_slashblade/recipe/{name}.json" for name in recipe_ids}, "配方清单错误")
    for name, expected in blades.items():
        definition = decode(read(f"data/si_slashblade/slashblade/named_blades/legacy/{name}.json"))
        properties = definition["properties"]
        require(definition["item"] == definition["name"] == f"si_slashblade:{name}", f"{name}：物品／刀铭错误")
        for field, value in {"max_damage": expected["durability"], "attack_base": expected["attack"], "slash_art": expected["art"]}.items():
            require(properties.get(field) == value, f"{name}：{field} 偏离批准基准")
        require(sorted(properties.get("special_effects", [])) == sorted(expected["effects"]), f"{name}：默认 SE 错误")
        require(enchantments(definition.get("enchantments", [])) == expected["enchantments"], f"{name}：默认附魔错误")
        recipe = decode(read(f"data/si_slashblade/recipe/{name}.json"))
        require(recipe["type"] == "slashblade:shaped_blade" and recipe["blade"] == f"si_slashblade:legacy/{name}", f"{name}：配方类型／定义错误")
        require(recipe["result"] == {"id": f"si_slashblade:{name}"}, f"{name}：配方结果错误")
        ingredient, approved = recipe["key"]["B"], expected["input"]
        require(ingredient["type"] == "slashblade:blade" and ingredient["items"] == [approved["item"]], f"{name}：前置物品错误")
        request = ingredient["request"]
        for field in ("kill", "proud_soul", "refine"):
            require(request.get(field, 0) == approved[field], f"{name}：{field} 门槛偏离批准基准")
        require(request.get("name", "slashblade:none") == approved["name"], f"{name}：前置铭刀要求错误")
        require(enchantments(request.get("enchantments", [])) == approved["enchantments"], f"{name}：前置附魔要求错误")
        require(not request.get("sword_type", []), f"{name}：新增了未批准的前置刀类型限制")
    for name in recipe_ids:
        recipe = decode(read(f"data/si_slashblade/recipe/{name}.json"))
        require(recipe.get("neoforge:conditions") == [{"type": "si_slashblade:recipes_enabled"}], f"{name}：配方开关条件错误")
    if modern:
        tag = decode(read("data/slashblade/tags/item/swords.json"))
        require(tag.get("replace", False) is False and sorted(tag["values"]) == sorted(f"si_slashblade:{name}" for name in blades), "swords 标签必须追加全部十刀")
    required = {f"item.si_slashblade.{name}" for name in recipe_ids}
    required |= {f"slash_art.si_slashblade.{name}" for name in baseline["custom_arts"]}
    required |= {f"se.si_slashblade.{name}" for name in baseline["effects"]}
    if modern:
        required |= {f"tooltip.si_slashblade.{name}" for name in baseline["tooltip_arguments"]}
    previous = None
    for locale in (("en_us", "zh_cn", "ja_jp") if modern else ("en_us", "zh_cn")):
        language = decode(read(f"assets/si_slashblade/lang/{locale}.json"))
        require(required <= set(language), f"{locale}：缺少必需词条 {sorted(required - set(language))}")
        require(all(isinstance(value, str) and value.strip() for value in language.values()), f"{locale}：空白或非文本词条")
        if previous is not None:
            require(set(language) == set(previous), f"{locale}：三语键集不一致")
            for key in language:
                require(arguments(language[key]) == arguments(previous[key]), f"{locale}：{key} 参数不一致")
        if modern:
            for key, count in baseline["tooltip_arguments"].items():
                require(arguments(language[f"tooltip.si_slashblade.{key}"]) == set(range(1, count + 1)), f"{locale}：{key} 参数不符合调用约定")
        previous = language
    return {"recipes": len(recipe_ids), "named_blades": len(blades), "approved_defaults": True, "required_translations": True, "swords_tag": modern}
