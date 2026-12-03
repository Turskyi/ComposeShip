# Known Gaps in macOS Release Documentation

This file tracks gaps and ambiguities discovered in the reference docs (`AI_MACOS_RELEASE.md`) and how they were resolved.

### 1. Installer Identity Distinction
- **Gap**: The reference doc mentions `IDENTITY` and `IDENTITY_INSTALLER`. `security find-identity -p codesigning` might not clearly distinguish them to a user.
- **Resolution**: The tool should look for both `3rd Party Mac Developer Application` and `3rd Party Mac Developer Installer` prefixes specifically.

### 2. Notarization vs. Upload
- **Gap**: The reference doc uses `altool --upload-app` for the final step. For modern macOS apps, `notarytool` is required for notarization *before* or *during* upload, especially for Developer ID distribution. For Mac App Store, `altool` is still used for submission, but the credentials management is slightly different.
- **Resolution**: Provide clear fields for API Key Path, Key ID, and Issuer ID, which are the modern standard for both `notarytool` and `altool`.

### 3. Entitlements File Path
- **Gap**: The reference doc hardcodes entitlements paths (e.g., `composeApp/src/desktopMain/entitlements/entitlements.plist`). Different CMP projects might use different paths.
- **Resolution**: The tool should attempt to auto-detect these files in `src/desktopMain/entitlements` but allow the user to specify them if not found.

### 4. JVM Hardened Runtime & Sandbox
- **Gap**: The reference doc lists several mandatory entitlements. If a user misses one, the app crashes on launch.
- **Resolution**: The tool should provide a "Verify Entitlements" step that checks for the presence of mandatory JVM flags (`allow-jit`, `allow-unsigned-executable-memory`, etc.) before signing.

### 5. Provisioning Profile Requirement for TestFlight / App Store Connect
- **Gap**: TestFlight / App Store Connect requires an embedded provisioning profile (`embedded.provisionprofile`) in the main `.app` bundle. If missing, App Store Connect rejects TestFlight distribution with warning/error `90889`.
- **Resolution**: Search across candidate locations (`src/desktopMain/entitlements/app.provisionprofile`, `src/desktopMain/entitlements/embedded.provisionprofile`, `src/main/entitlements/app.provisionprofile`, etc.) and log an explicit warning if no provisioning profile is found.

### 6. Ktor ServiceLoader Reflection Trap in ProGuard Release Builds
- **Gap**: Parameterless `HttpClient { ... }` on JVM uses Java `ServiceLoader` reflection to discover available HTTP client engine containers. In ProGuard release builds (`packageReleasePkg`), ProGuard obfuscates or strips `META-INF/services/io.ktor.client.HttpClientEngineContainer` and engine containers, causing `ServiceConfigurationError: Provider CIOEngineContainer not found` during `main()` execution and an immediate silent JVM launch failure (`Failed to launch JVM`).
- **Resolution**:
  1. Always explicitly specify the engine constructor on JVM, e.g., `HttpClient(CIO) { ... }`, to bypass runtime `ServiceLoader` reflection entirely.
  2. Maintain explicit ProGuard keep rules in `proguard-desktop-rules.pro` for `io.ktor.client.engine.cio.**` and `io.ktor.client.engine.**`.

### 7. macOS App Extension Provisioning and Signing
- **Gap**: A build can place `.appex` bundles under `Contents/PlugIns`, but signing only the host app leaves extensions without their own embedded provisioning profiles and signatures.
- **Resolution**: The release flow discovers each `.appex`, resolves a matching profile from the app module's conventional entitlements directories, checks that the profile's application identifier authorizes the extension bundle ID, embeds the profile, ensures the extension has a display name and boolean App Sandbox entitlement, removes and verifies the absence of quarantine attributes recursively (including on the embedded profile), then signs and verifies it before the host app. Missing, mismatched, or ambiguous profiles stop the release. An application extension's `widget.provisionprofile` is supported through the generic bundle-ID-suffix matching rule; there is no product-specific extension path in ComposeShip.
