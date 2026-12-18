#!/usr/bin/env python3
"""Choose an available phone on the newest installed iOS runtime; never assume a model name."""
import json,re,sys
groups=json.load(sys.stdin)["devices"]
choices=[]
for key,devices in groups.items():
    match=re.fullmatch(r"com\.apple\.CoreSimulator\.SimRuntime\.iOS-([0-9-]+)",key)
    if not match: continue
    version=tuple(map(int,match[1].split("-")))
    for d in devices:
        if d.get("isAvailable") and d["name"].startswith("iPhone"):
            choices.append((version, "Pro" not in d["name"], d["name"], d["udid"]))
if not choices: sys.exit("No available iPhone simulator runtime; check the runner image and selected Xcode.")
print(max(choices)[-1])
