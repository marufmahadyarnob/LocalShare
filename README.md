# LocalShare

LocalShare is a native offline Android Wi-Fi file and text sharing app built with Kotlin, Jetpack Compose, and an embedded HTTP server.

## Automated APK Builds (GitHub Actions)

Every push to the `main` branch (or a manual run from the **Actions** tab) automatically triggers `.github/workflows/build-apk.yml` to compile the Android project (`:app:assembleDebug`) and upload the APK without requiring any secrets.

### How to Download the APK from Actions
1. Open your repository on GitHub and click the **Actions** tab.
2. Select the **Build LocalShare Debug APK** workflow (or click the latest completed workflow run).
3. Scroll down to the **Artifacts** section.
4. Click **LocalShare-APK** to download the ZIP containing `app-debug.apk` (retained for 30 days).

You can also trigger a build manually anytime by going to **Actions → Build LocalShare Debug APK → Run workflow**.

---

## Automated GitHub Releases

Pushing a version tag matching `v*` (such as `v1.0.0`, `v1.0.1`) automatically triggers `.github/workflows/release-apk.yml`, which builds the APK, attaches it to a new GitHub Release, and publishes release notes.

### How to Publish a Release
Create and push a version tag from your local repository:

```bash
git tag v1.0.0
git push origin v1.0.0
```

### Where to Download Release APKs
1. Open your repository on GitHub.
2. Click **Releases** on the right-hand sidebar (or go to `/releases`).
3. Under the version you want (e.g., `LocalShare v1.0.0`), expand **Assets** and download the `.apk` file directly (`LocalShare-v1.0.0.apk` for production-signed releases, or `LocalShare-v1.0.0-debug.apk` when release signing secrets are not configured).

---

## Release Signing Configuration (Optional)

- **Without secrets (default):** Release builds fall back cleanly to a **Debug/Test APK** (`LocalShare-<version>-debug.apk`) signed with the debug key, clearly labeled in the release notes.
- **Production-signed releases:** To publish a **production-signed** release APK (`LocalShare-<version>.apk`), add the following repository secrets under **Settings → Secrets and variables → Actions**:
  - `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore containing a key with alias `upload` (as configured in `app/build.gradle.kts`).
  - `STORE_PASSWORD`: Keystore password.
  - `KEY_PASSWORD`: Key password for the `upload` alias.

Generate `KEYSTORE_BASE64` from an existing `.jks` file using:
```bash
base64 -w 0 my-upload-key.jks
```
