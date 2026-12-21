# Skyglass for iPhone

An offline, portrait iPhone app targeting iOS 16+. The UIKit host embeds a local 2D sky chart in WebKit. It never loads a website. The same Android star catalogue, constellation figures/lore, classic Stellarium illustrations, VIIRS light-pollution map, deep-sky catalogue, object facts, licensed photos and meteor-shower dates are bundled at build time. JS planetary and lunar positions use the vendored MIT [Astronomy Engine v2.1.19](https://github.com/cosinekitty/astronomy/tree/v2.1.19); the original license is in `Web/vendor/LICENSE.txt`. Image credits/licenses are shown on the relevant detail card, not stripped from the assets.

**Explore:** drag the chart, pinch to zoom, or tap a named object. Search for an HR or Messier number, planet, star name or constellation, open its card and tap **Find in sky**. In manual mode Find centres it; in pointing mode it guides you toward it. Tonight shows the next astronomical dusk/dawn, Moon illumination, active showers and objects above your observer's horizon now. Display controls labels, stick figures, illustrations, Milky Way band, grid, horizon, deep-sky objects, faint-star limit and red mode. Match my sky samples the original offline light-pollution grid (on iOS 16.4+) and applies its Bortle estimate.

**Observe:** the initial observer is explicitly marked **Greenwich example**, *not* your current location. Enter latitude/longitude in Display, or choose **Use my location**. True-north pointing additionally needs a GPS/location fix and the phone's motion sensors. The optional rear camera renders locally beneath the chart; turn on pointing for alignment. The bare simulator needs neither permission nor a camera. Hardware calibration, camera alignment, battery use and performance need a physical-device field test. No account, network request, recording, background location or Apple service is required at runtime.

**Scope:** this is a first iPhone port, not a pixel-for-pixel Compose/OpenGL reimplementation. Jupiter’s four Galilean moons appear at high zoom. Planet cards include their credited moon galleries and rise/set times; Saturn’s live moon positions and some of Android’s detailed planning features remain unported. The Milky Way is a schematic Galactic-plane band, not a textured survey. Star positions use catalogue proper motion and annual parallax, and Astronomy Engine’s EQJ-to-horizon rotation. The sky map is geometric; rise/set event estimates include refraction. Do not use for navigation or pointing optics at the Sun.

## Test without Apple hardware

Open this branch's **Actions → iPhone build and simulator tests** run. Its macOS runner compiles an unsigned device build, boots an available iPhone simulator, launches the app and exercises Search → Andromeda → Find, Tonight, location fallback and camera-unavailable behavior using deterministic sky conditions. The **Skyglass-iPhone-Simulator** artifact has a PNG you can view on Windows/Android and a zipped simulator app. **Skyglass-XCTest** contains XCTest results and additional screenshots. A simulator build cannot be installed on a real iPhone; no signed IPA or TestFlight build is produced.

## Local build (Mac)

Install Xcode with an iOS Simulator runtime, XcodeGen (`brew install xcodegen`) and Python 3. From the repository root:

```sh
python3 ios/prepare.py
(cd ios && xcodegen generate)
open ios/Skyglass.xcodeproj
```

Select scheme **Skyglass** and an iPhone simulator, then Run. For physical-device testing use your own signing team in Xcode. To run the full hosted checks locally from a clean worktree: `bash ios/ci/build-test.sh`. Use a fresh results directory on repeat runs (Xcode will not overwrite an existing xcresult). No Android SDK, external star API or Apple credentials are needed for CI. The app bundle embeds the data; running prepare after shared asset changes is required when building manually.

Portable checks: `python3 -m unittest discover -s ios/tests -v`; after `prepare.py`, optionally run `python3 ios/tests/browser_smoke.py` with Playwright + Chromium installed. Local simulator install from the artifact: unzip the inner Skyglass-iPhone-Simulator.zip on a compatible Mac, run `xcrun simctl install booted Skyglass.app` then `xcrun simctl launch booted com.skyglass.ios`.
