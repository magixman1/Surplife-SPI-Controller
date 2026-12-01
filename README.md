# Surplife BT SPI LED Controller (Android APK)

Custom Kotlin & Jetpack Compose Android application built specifically for the **Surplife BT SPI LED Controller (DC 5V USB, PIXEL QTY ≤ 2048)**.

## Included Features
- **BLE Auto-Discovery & Quick Reconnect**: Scans for `LEDnetWF` / `Surplife` / `Zengge` BLE peripherals and saves your controller MAC address locally.
- **Solid Color & Brightness**: Real-time RGB sliders, master brightness scaling, and instant color presets.
- **Addressable SPI Effects**: Built-in Symphony/SPI dynamic animations with adjustable speed and brightness.
- **SPI Strip Calibration (`PIXEL QTY ≤ 2048`)**:
  - Configurable pixel count from `1` to `2048` (with quick presets for 30, 60, 150, 300, 600 LEDs).
  - **RGB Signal Order Swap** (`RGB`, `GRB` for WS2812B, `RBG`, `GBR`, `BRG`, `BGR`) to fix mismatched color channels directly in the app.
  - Selectable IC protocols (`WS2812B / SK6812`, `SM16703`, `UCS1903`, `WS2811`, `TM1814`).

## Compiling the APK on GitHub
1. Extract this `.zip` archive into a new GitHub repository (make sure `.github/workflows/build_apk.yml` is preserved at the root).
2. Note: If your repository doesn't yet contain `gradle/wrapper/gradle-wrapper.jar`, run `gradle wrapper` locally once or add a Gradle setup step (`uses: gradle/actions/setup-gradle@v3`) in GitHub Actions.
3. Push to `main` or trigger **Actions -> Build Surplife SPI APK -> Run workflow**, then download `SurplifeSPIController-debug.apk`.
