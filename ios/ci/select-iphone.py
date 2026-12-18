#!/usr/bin/env python3
"""Choose an available phone on the newest installed iOS runtime; never assume a model name."""
import json,pathlib,re,sys
# simctl can list runtimes installed for OTHER versions of Xcode on a hosted runner.
# Use only devices that xcodebuild itself advertises for this app's scheme.
lines=pathlib.Path(sys.argv[1]).read_text().split("Ineligible destinations",1)[0].splitlines()
eligible={m.group(1).lower() for line in lines
          if re.search(r"platform:\s*iOS Simulator(?:,|\s*})",line)
          for m in [re.search(r"\bid:\s*([0-9A-F-]{36})\b",line,re.I)] if m}

groups=json.load(sys.stdin)["devices"]
choices=[]
for key,devices in groups.items():
    match=re.fullmatch(r"com\.apple\.CoreSimulator\.SimRuntime\.iOS-([0-9-]+)",key)
    if not match: continue
    version=tuple(map(int,match[1].split("-")))
    for d in devices:
        if d.get("isAvailable") and d["name"].startswith("iPhone") and d["udid"].lower() in eligible:
            model=re.search(r"iPhone (\d+)",d["name"])
            choices.append((version, int(model[1]) if model else 0, "Pro" not in d["name"], d["name"], d["udid"]))
if not choices: sys.exit("No available iPhone simulator runtime; check the runner image and selected Xcode.")
print(max(choices)[-1])
