"""Builds ready-to-use cheatclient profiles from the live config as a template."""

import json
import os
import shutil

SRC = r"C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11\config\cheatclient.json"
DST = r"C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11\config\cheatclient\profiles"

HUD_MINIMAL = {
    "FpsWidget": {"Offset X": -170.0, "Offset Y": -60.0},
    "TpsWidget": {"Offset X": -170.0, "Offset Y": -40.0},
    "SpeedWidget": {"Offset X": -170.0, "Offset Y": -20.0},
    "PotionsWidget": {"Offset X": -170.0, "Offset Y": 10.0},
    "TargetHUD": {"Offset X": 0.0, "Offset Y": 40.0},
    "Notifications": {"Offset X": 240.0, "Offset Y": -150.0},
    "HudStats": {"Offset X": -230.0, "Offset Y": -90.0},
    "MediaPlayer": {"Offset X": -120.0, "Offset Y": -130.0},
}

HUD_FULL = {
    "CoordWidget": {"Offset X": -170.0, "Offset Y": -120.0},
    "FpsWidget": {"Offset X": -170.0, "Offset Y": -100.0},
    "TpsWidget": {"Offset X": -170.0, "Offset Y": -80.0},
    "SpeedWidget": {"Offset X": -170.0, "Offset Y": -60.0},
    "PotionsWidget": {"Offset X": -170.0, "Offset Y": -30.0},
    "KeybindsWidget": {"Offset X": -170.0, "Offset Y": 20.0},
    "PlayerListWidget": {"Offset X": 150.0, "Offset Y": -120.0},
    "StaffWidget": {"Offset X": 150.0, "Offset Y": -70.0},
    "InventoryWidget": {"Offset X": 150.0, "Offset Y": -20.0},
    "ContainerWidget": {"Offset X": 150.0, "Offset Y": 50.0},
    "TargetHUD": {"Offset X": 0.0, "Offset Y": 40.0},
    "Notifications": {"Offset X": -60.0, "Offset Y": -160.0},
    "HudStats": {"Offset X": -230.0, "Offset Y": 60.0},
    "MediaPlayer": {"Offset X": -120.0, "Offset Y": -130.0},
}

SWORD_HVH = {
    "KillAura": {"enabled": True, "settings": {
        "Trigger": "Auto", "Range": 3.0, "FOV": 180.0, "Ignore Walls": True,
        "Silent Aim": True, "Trigger Lock": True, "Crit Wait": 0.0,
        "Attack Chance": 100.0, "Randomize Delay": "Off", "Sort": "FOV",
        "Shield Breaker": True, "Pause In Inventory": False}},
    "Criticals": {"enabled": True, "settings": {"Mode": "Legit"}},
    "Velocity": {"enabled": True, "settings": {"Horizontal": 0.0, "Vertical": 0.0, "Chance": 100.0}},
    "AutoTotem": {"enabled": True, "settings": {"Mode": "Health", "Health": 10.0, "Delay": 80.0}},
    "AutoArmor": {"enabled": True, "settings": {"Delay": 150.0}},
    "Sprint": {"enabled": True, "settings": {"AllDirections": False}},
    "NoSlow": {"enabled": True, "settings": {"Mode": "Consumables"}},
}

MACE_HVH = {
    "MaceKiller": {"enabled": True, "settings": {
        "Mode": "Force", "SpoofFall": 10.0, "MinCharge": 0.5, "Cone": 40.0,
        "MinFall": 1.5, "AutoSwitch": True, "PauseOnUse": False}},
    "KillAura": {"enabled": True, "settings": {
        "Trigger": "Auto", "Range": 3.0, "FOV": 120.0, "Ignore Walls": True,
        "Silent Aim": True, "Trigger Lock": True, "Crit Wait": 0.0,
        "Attack Chance": 100.0, "Randomize Delay": "Off", "Sort": "FOV"}},
    "Velocity": {"enabled": True, "settings": {"Horizontal": 0.0, "Vertical": 0.0, "Chance": 100.0}},
    "AutoTotem": {"enabled": True, "settings": {"Mode": "Health", "Health": 12.0, "Delay": 80.0}},
    "AutoArmor": {"enabled": True, "settings": {"Delay": 150.0}},
    "Sprint": {"enabled": True},
}

LEGIT_SWORD = {
    "KillAura": {"enabled": True, "settings": {
        "Trigger": "Auto", "Range": 2.9, "FOV": 60.0, "Ignore Walls": False,
        "Silent Aim": False, "Trigger Lock": True, "Lock Angle": 5.0,
        "Crit Wait": 6.0, "Attack Chance": 100.0, "Randomize Delay": "Vulcan",
        "Sort": "FOV", "Shield Breaker": False}},
    "Criticals": {"enabled": True, "settings": {"Mode": "Legit"}},
    "Sprint": {"enabled": True},
    "AutoTotem": {"enabled": True, "settings": {"Mode": "Health", "Health": 8.0, "Delay": 150.0}},
}


def build(template, combat, hud):
    modules = {}
    for name, entry in template["modules"].items():
        modules[name] = {"enabled": False, "settings": dict(entry.get("settings") or {})}

    for name, override in combat.items():
        if name not in modules:
            continue
        modules[name]["enabled"] = override.get("enabled", True)
        modules[name]["settings"].update(override.get("settings") or {})

    for name, positions in hud.items():
        if name not in modules:
            continue
        modules[name]["enabled"] = True
        modules[name]["settings"].update(positions)

    return {"modules": modules}


def main():
    with open(SRC, "r", encoding="utf-8") as handle:
        template = json.load(handle)

    os.makedirs(DST, exist_ok=True)
    jobs = {
        "хвх_меч.json": build(template, SWORD_HVH, HUD_MINIMAL),
        "хвх_булава.json": build(template, MACE_HVH, HUD_MINIMAL),
        "легит_меч.json": build(template, LEGIT_SWORD, {
            "FpsWidget": {"Offset X": -170.0, "Offset Y": -60.0},
            "SpeedWidget": {"Offset X": -170.0, "Offset Y": -40.0},
        }),
        "hud_полный.json": build(template, {}, HUD_FULL),
    }
    for name, payload in jobs.items():
        path = os.path.join(DST, name)
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(payload, handle, ensure_ascii=False, indent=2)
        enabled = sum(1 for m in payload["modules"].values() if m["enabled"])
        print(f"{name}: {enabled} modules enabled, {os.path.getsize(path)} bytes")


if __name__ == "__main__":
    main()
