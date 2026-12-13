# My Wellness App — Android APK + Free iOS Home Screen App (v0.0.2)

Both Android and iPhone share the exact same single web bundle inside `app/src/main/assets/www/` (including your wellness app and all secret arcade games).

## Android: Build APK in the Cloud with GitHub Actions (Free, No Android Studio)
1. Create a GitHub repository and upload all files from this folder (including `.github/workflows/build-apk.yml`).
2. Open the **Actions** tab and wait ~2 minutes for **Build Android APK & iOS PWA** to finish.
3. Download `com.mywellness.app-v0.0.2-debug-apk` from **Artifacts**, transfer `app-debug.apk` to your Android phone, and tap to install.
   - *Tip when resetting to v0.0.1 (code 1):* Export a JSON backup first, uninstall any older debug build with a higher version code, then install the fresh v0.0.1 APK and import your backup.

## iPhone / iPad: Free Home Screen App via GitHub Pages ($0 Forever, Never Expires)
1. In your GitHub repo, go to **Settings > Pages**.
2. Under **Build and deployment > Source**, select **GitHub Actions**.
3. Re-run (or push to) the workflow — the `deploy-ios-pwa` job publishes `app/src/main/assets/www/` to your free GitHub Pages URL.
4. Open that URL in **Safari** on your iPhone, tap **Share**, and tap **Add to Home Screen**. It launches full-screen offline with your app icon and all secret arcade games.

## Local Android Build (Optional)
- Open this folder in **Android Studio** and click **Build > Build Bundle(s) / APK(s) > Build APK(s)**, or run `gradle assembleDebug`.

## Package Details
- Application Name: My Wellness App
- Package ID: com.mywellness.app
- Version: 0.0.2 (code 2)
- Min SDK: Android 24 · Target SDK: Android 35
- Shared App Bundle: `app/src/main/assets/www/index.html`
