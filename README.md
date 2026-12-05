# FunGlass (Lightweight iOS 27 UI/UX Port for Vivo Funtouch OS 15)

Lightweight, modular Xposed/Vector project targeting **Vivo V27 5G (Funtouch OS 15 / Android 15)** with **zero local Android SDK required** (builds in the cloud via GitHub Actions).

## Project Documentation
- `ROADMAP.md` — Full phased milestone checklist (Phases 0–4) and tracking rules.
- `CHANGELOG.md` — Version history, verified device baseline, and test log template.
- `AGENTS.md` — Architecture, crash-safety, and lightweight performance constraints for Codex/AI agents.

## Cloud Build Setup (No Android Studio Needed)
1. Create a new GitHub repository and upload/push all files from this ZIP.
2. Open the **Actions** tab on GitHub — **Build Debug APK** runs automatically on every push.
3. Download **`FunGlass-debug-apk`** from the workflow run's Artifacts.
4. Install the APK on your Vivo V27 5G, enable **FunGlass** in **Vector -> Modul**, check **System UI** (`com.android.systemui`), and tap **Terapkan**.
5. Reload SystemUI without losing temp root:
   ```bash
   adb shell su -c "pkill -f com.android.systemui"
   ```
   *(Or use **Soft reboot** in RootMyVivo.)*
