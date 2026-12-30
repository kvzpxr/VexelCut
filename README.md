# VexelCut — Video & Photo Editor

A CapCut-inspired Android video and image editor written in **Kotlin**, **Jetpack Compose (Material 3)**, and **AndroidX Media3** (`ExoPlayer` + `Transformer` + `Effects`), configured to **edit, build, and generate APKs directly inside Visual Studio Code** — no Android Studio required.

## Editor Layout
- **Preview** on top, then play, undo/redo and full screen, then the **timeline**, then the **tool bar**.
- The tool bar changes with what is selected (clip, text, sticker, overlay or cover-up mask). The back arrow returns to all tools.
- A tool opens its controls where the timeline was. The tick closes them.

## Timeline
- The white line stays in the middle and you **swipe the footage under it**. A careful drag stops where you lift your finger; a quick flick glides.
- **Pinch** to zoom in for precise cuts.
- **Tap** a clip to select it, then drag its white handles to **trim**. The edge snaps to the line.
- **Long-press** a clip and drag to **reorder**.
- **Split** cuts at the line.
- Music, text, sticker and overlay bars sit under the clips. Tap one to select it, drag it to move it, drag its ends to resize it.
- The small square between two clips opens **transitions**. **+** adds more videos or photos.

## Features
1. **Clips** — Multi-select import (up to 25 items), split, trim, reorder, speed (`0.25x–4x`), volume/mute, photo duration, rotate 90°, duplicate, delete, save a frame, and Undo/Redo.
2. **Text & Captions** — Presets (`Classic`, `Subtitle`, `Impact`, `Neon`, `Badge`, `Minimal`), drag-to-position on the live preview, color/size/bold/box/stroke controls.
3. **Transitions Between Clips** — `Dissolve`, `Fade Black`, `Flash`, `Slide Left`, `Slide Right`, `Zoom In`, and `Wipe` with duration slider (`0.2s–2.0s`), live preview, and **Apply All**.
4. **Video Cover Editor** — Pick any timeline frame **or** a custom photo, add title & badge, save JPEG (also exported to `Pictures/VexelCut`).
5. **Color Grading & Extras** — Temperature, Tint, Contrast, Brightness, Exposure, Highlights, Shadows, Saturation, Fade, Vignette, Sharpness, 10 filter presets, aspect ratios (`9:16`, `16:9`, `1:1`, `4:5`), background music mixing, and MP4 export to `Movies/VexelCut`.

## Known Limits
- **Video** picture-in-picture overlays show in the preview but are **not included in exports**. Picture overlays are.
- This version of the editor compiles and its timeline maths pass their tests, but it has **not yet been run on a phone or emulator**.

## Build & Generate APK in VS Code (No Android Studio Needed)
1. Open this `VexelCut` folder in **Visual Studio Code**.
2. Install the recommended extensions when prompted (Kotlin, Gradle, Java).
3. Press **`Ctrl+Shift+B`** (Default Build Task: **Build Debug APK**).
   - On the first run, the script **automatically**:
     - Installs the **Android SDK Command Line Tools**, **Platform 35**, **Build-Tools 35.0.0**, and **platform-tools** (`setup_sdk.ps1`).
     - Downloads **Gradle 8.9** if needed.
     - Mirrors the project locally if opened from a network path.
     - Builds the APK and saves it to **`output/VexelCut-debug.apk`**.

### Extra VS Code Tasks (`Terminal → Run Task...`)
- **Build Debug APK** (`Ctrl+Shift+B`) — Builds `output/VexelCut-debug.apk`
- **Build Release APK** — Builds `output/VexelCut-release.apk`
- **Clean & Build Debug APK** — Full clean rebuild
- **Build & Install on Phone (USB)** — Builds, installs via `adb`, and launches VexelCut on your Android phone
- **Setup Android SDK (No Android Studio)** — Installs Android SDK Platform 35 standalone

### Or Run Outside VS Code
Double-click **`build_apk.bat`** (or run `.\build_apk.ps1 -AutoSetupSdk` in PowerShell).

## Automated APK Releases (GitHub Actions)
Pushing to `main` (or triggering the **Auto Build & Release APK** workflow manually) automatically:
1. Analyzes commits and diffs since the previous release tag using AI to determine the next semantic version `x.y.z` (major, minor, or patch) and release notes.
   - Uses `GEMINI_API_KEY` or `OPENAI_API_KEY` if configured in repository secrets, otherwise uses **GitHub Models** via the built-in `GITHUB_TOKEN`, with a deterministic semver fallback.
2. Updates `versionName` and `versionCode` in `app/build.gradle.kts` and builds the Android APKs with Gradle 8.9.
   - Optionally signs the release APK if `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` secrets are set.
3. Publishes a GitHub Release (`vX.Y.Z`) with the built APK assets attached.

## License
This project is licensed under the [MIT License](LICENSE).
