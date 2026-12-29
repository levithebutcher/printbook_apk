# PrintBook

Offline Android printing & person photo studio app by **levithebutcher** (`io.github.levithebutcher.printbook`), supporting direct USB OTG printing on **Epson EcoTank L3310** (ESC/P-R) alongside standard IPP/Wi-Fi printers.

## Features

* **Glassmorphic UI Shell (Jetpack Compose)**
  * Floating liquid-glass pill bottom navigation bar with thumb drag & dual-speed droplet animation
  * **6 Color-Wise Themes** (*Monochrome Pro* default, Ocean Glass, Emerald Mint, Sunset Amber, Royal Violet, Light Frost)
  * **Home** tab with quick actions, printer status card, and offline Recent/Saved Files
  * Separate **Settings** screen and symmetric **About** sub-screen (with offline avatar & APK/repo Share dialog)
* **Photo Studio (`Photo` Tab — Phase 2)**
  * System Camera & Gallery picker (`rememberSaveable` safe return)
  * **Crop:** 4-corner manual crop box, aspect presets, Auto-Straighten + Angle slider (`-45°..+45°`), Rotate 90°, Flip H/V, and external editor handoff
  * **BG:** Offline on-device ML Kit background removal + `Restore` / `Erase` touch-up brush + Reset Mask
  * **Adjust:** One-tap filters + 8 sliders (`Exposure`, `Brightness`, `Contrast`, `Shadows`, `Saturation`, `Warmth`, `Tint`, `Sharpness`)
  * **Text:** Optional Name & DOB/Date bottom strip (Overlay default — zero photo compression!) with full color/opacity/height options
  * **Sheet:** Exact-mm grid packing starting from the **top-left corner** (`4×6"`, `5×7"`, `A4`, `Letter`) + PDF export & direct Print handoff
* **Epson ESC/P-R Stack (Pure Kotlin)**
  * `:protocol:escpr`, `:backend:escpr`, and `EscprJobProtocol` auto-routing for Seiko Epson (`0x04B8`) / IEEE 1284 `ESCP` printers

## Interactive UI Preview

Open [printbook_ui_preview.html](printbook_ui_preview.html) in a browser to preview the layout and all 6 color themes.

## Build

```bash
./gradlew :protocol:escpr:test :backend:escpr:test :route:usb:test :core:engine:test :app:testDebugUnitTest :app:assembleDebug
```

## Planned Phase 3

* **`ID` Tab:** Aadhaar / PAN / Voter ID front+back card scanner, 4-corner perspective crop, exact `85.6 × 54 mm` sizing on A4, and Doc Sharp / B&W photocopy cleanup.

## Open-Source Credits & Licenses

PrintBook is developed by **levithebutcher** and incorporates printing/layout components adapted from open-source projects:

* [`zsozso01/platen`](https://github.com/zsozso01/platen) — Apache-2.0 (base IPP/USB/rendering engine; see [LICENSE](LICENSE))
* [`riyadmondol2006/IDSheet-Studio`](https://github.com/riyadmondol2006/IDSheet-Studio) — MIT (sheet layout math reference)
* [`T8RIN/ImageToolbox`](https://github.com/T8RIN/ImageToolbox) — Apache-2.0 (photo editor UX ideas)
* `epson-inkjet-printer-escpr` (`mrnuke/epson-printer-escpr-improved`) — GPL-2.0 (ESC/P-R wire-format reference)
