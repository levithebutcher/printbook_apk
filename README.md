# PrintBook

Offline Android printing & photo/ID studio app built on top of [`zsozso01/platen`](https://github.com/zsozso01/platen), targeting direct USB OTG printing on **Epson EcoTank L3310** (ESC/P-R) alongside standard IPP/Wi-Fi printers.

## Status — Phase 1 Complete

* **Glassmorphic UI Shell (Jetpack Compose)**
  * Floating pill bottom navigation bar with 4 tabs: **Home**, **Photo**, **ID**, **Print**
  * **6 Color-Wise Themes** (persisted locally): Ocean Glass, Emerald Mint, Sunset Amber, Royal Violet, Monochrome Pro, Light Frost
  * **Home** tab with quick actions, printer status card, and offline Recent/Saved Files list
  * Separate **Settings** screen and **About** sub-screen
  * `Epson L3310 • Offline Studio` status shown exclusively in the **Print** tab
* **Epson ESC/P-R Stack (Pure Kotlin)**
  * `:protocol:escpr` — byte-level ESC/P-R job/page/raster encoder (`@EJL 1284.4`, `REMOTE1`, `ESCPR`, `setq`, `setj`, `sttp`, `dsnd` RGB24 + PackBits RLE, `endp`, `endj`)
  * `:backend:escpr` — banded `SideRasterizer` → ESC/P-R backend
  * `:route:usb` — `EscprJobProtocol` + automatic detection in `UsbJobProtocol` for Seiko Epson (`0x04B8`) / IEEE 1284 `ESCP` printers
  * Verified via unit tests and debug APK build *(real physical Epson L3310 USB OTG print test pending)*

## Interactive UI Preview

Open [printbook_ui_preview.html](printbook_ui_preview.html) in a browser to preview the layout and all 6 color themes.

## Build

```bash
cd platen
./gradlew :protocol:escpr:test :backend:escpr:test :route:usb:test :core:engine:test :app:assembleDebug
```

## Planned Phase 2

* **Photo** tab: selective lightweight tools inspired by [`T8RIN/ImageToolbox`](https://github.com/T8RIN/ImageToolbox) (Apache-2.0)
* **ID** tab: passport/visa/stamp A4 & 4×6" sheet builder adapted from [`riyadmondol2006/IDSheet-Studio`](https://github.com/riyadmondol2006/IDSheet-Studio) (MIT)

## Open-Source References & Credits

* [`zsozso01/platen`](https://github.com/zsozso01/platen) — Apache-2.0 (base project)
* [`riyadmondol2006/IDSheet-Studio`](https://github.com/riyadmondol2006/IDSheet-Studio) — MIT
* [`T8RIN/ImageToolbox`](https://github.com/T8RIN/ImageToolbox) — Apache-2.0
* `epson-inkjet-printer-escpr` (`mrnuke/epson-printer-escpr-improved`) — GPL-2.0 (wire-format reference)
