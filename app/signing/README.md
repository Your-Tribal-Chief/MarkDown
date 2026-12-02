# Signing key for CI test builds

`markforge-test.jks` signs the APKs that CI publishes, so every new build installs as an update over the
previous one (Android refuses updates signed with a different key, and CI would otherwise generate a new
random debug key on every run).

This key is **public** (it is in this repository), so it only proves that a build came from this repo's CI.
Before publishing MarkForge anywhere (e.g. Play Store), create a private key and give CI these repository
secrets instead; the build uses them automatically when they are set:

- `MARKFORGE_KEYSTORE_B64`: the keystore file, base64-encoded
- `MARKFORGE_KEYSTORE_PASSWORD`, `MARKFORGE_KEY_ALIAS`, `MARKFORGE_KEY_PASSWORD`
