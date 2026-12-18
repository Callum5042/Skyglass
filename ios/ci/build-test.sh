#!/bin/bash
# Run from the repository root, on macOS with Xcode, an installed iOS simulator and XcodeGen.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
out="$ROOT/ios/results"
dd="$ROOT/ios/DerivedData"
mkdir -p "$out"
python3 -m unittest discover -s ios/tests -v
python3 ios/prepare.py
(cd ios && xcodegen generate)
project=(-project ios/Skyglass.xcodeproj -scheme Skyglass)
xcodebuild -version
xcrun simctl list runtimes
xcodebuild "${project[@]}" -showdestinations | tee "$out/destinations.txt"
udid="$(xcrun simctl list -j devices available | python3 ios/ci/select-iphone.py "$out/destinations.txt")"
echo "Testing eligible iPhone simulator $udid"
if ! xcrun simctl list devices booted | grep -F "$udid" >/dev/null; then xcrun simctl boot "$udid"; fi
xcrun simctl bootstatus "$udid" -b
# A real-device target is compile checked only. No team, key, secret or Apple upload.
xcodebuild "${project[@]}" -configuration Release -destination 'generic/platform=iOS' -derivedDataPath "$dd/device" CODE_SIGNING_ALLOWED=NO build
# The same simulator .app exercised by XCUITest is packaged for downstream use.
xcodebuild "${project[@]}" -configuration Debug -destination "id=$udid" -derivedDataPath "$dd/sim" -parallel-testing-enabled NO -resultBundlePath "$out/Skyglass.xcresult" test
app="$dd/sim/Build/Products/Debug-iphonesimulator/Skyglass.app"
test -f "$app/Sky/index.html"; test -s "$app/Sky/catalog.js"
ditto -c -k --keepParent "$app" "$out/Skyglass-iPhone-Simulator.zip"
xcrun simctl launch "$udid" com.skyglass.ios -skyglass-demo
sleep 4
xcrun simctl io "$udid" screenshot "$out/Skyglass-iPhone.png"
