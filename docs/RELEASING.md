# Building and releasing Modern Leanback

## Signing: one permanent key

Android requires every installable APK to be signed. You do not need a purchased certificate or a certificate authority for GitHub APK distribution: a self-signed Android release key is sufficient.

Use one permanent **release keystore** for all public versions. Back up the keystore, alias and passwords securely. Losing the key prevents compatible updates to existing sideloaded installations. Changing the key is especially problematic on the Android 7 devices targeted here.

Do not use the machine's standard Android debug key for public releases, and do not generate a fresh release key on every CI run. Updates to a release-signed installation must use that same permanent release key. If upgrading from a debug-signed development build, moving to the public release key requires a one-time uninstall/reinstall and therefore a configuration backup/migration.

Official references: [Android app signing](https://developer.android.com/studio/publish/app-signing) and [GitHub Actions secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets).

Before the first run, set `modern` as the default branch in the GitHub repository settings. If GitHub has disabled Actions for the fork, enable the workflows in the Actions tab. The manual debug-build button is available once the workflow is on the default branch.

## 1. Generate the key locally

Example for macOS/Linux with a JDK installed:

```sh
mkdir -p "$HOME/.local/share/modern-leanback"
keytool -genkeypair -v \
  -keystore "$HOME/.local/share/modern-leanback/release.p12" \
  -storetype PKCS12 \
  -alias modernleanback \
  -keyalg RSA -keysize 3072 -validity 10000
```

Answer the interactive prompts locally. PKCS12 normally uses the same password for the store and key. Keep the key outside this repository. The private file and passwords must never be committed or attached to a GitHub release. A certificate fingerprint is public; the private key is not.

## 2. Configure four GitHub repository secrets

Open **Settings → Secrets and variables → Actions → New repository secret** in `Ranatos/ModernLeanback`:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded contents of the permanent keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `modernleanback`, if generated as above |
| `ANDROID_KEY_PASSWORD` | Private-key password; usually the same as the store password for PKCS12 |

On macOS, copy the encoded keystore directly to the clipboard, then paste it into the secret value:

```sh
base64 < "$HOME/.local/share/modern-leanback/release.p12" | tr -d '\n' | pbcopy
```

Alternatively, with GitHub CLI installed and authenticated:

```sh
base64 < "$HOME/.local/share/modern-leanback/release.p12" | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD
gh secret set ANDROID_KEY_ALIAS
gh secret set ANDROID_KEY_PASSWORD
```

The last three commands prompt for values. Base64 is encoding, not encryption; treat the encoded value like the private keystore. Keep an independent backup rather than relying solely on GitHub Secrets.

## 3. Build a public version

1. On `modern`, set `versionName` and increase `versionCode` in `app/build.gradle`.
2. Commit and push the version and all intended changes.
3. Create a matching tag and push it. For the current version:

   ```sh
   git switch modern
   git push origin modern
   git tag -a v1.1.1 -m "Modern Leanback 1.1.1"
   git push origin v1.1.1
   ```

Use a new version and tag for later releases; do not move published tags backwards. The tag must point to a commit contained in `modern` and exactly match `v` plus `versionName`.

The **Signed release APK** workflow restores the keystore to a temporary file, builds `assembleRelease`, verifies the APK signature with Android 7 compatibility, calculates SHA-256, and uploads the APK/checksum to a **draft GitHub Release**. It removes the temporary keystore even if a build fails. No signing secrets are exposed to the pull-request build workflow.

Review the draft, edit its generated notes, test the APK and publish it when ready. Prepared notes for this version are in [RELEASE-NOTES-1.1.1.txt](RELEASE-NOTES-1.1.1.txt). A rerun can update an existing draft, but the workflow refuses to overwrite a published release. Missing signing secrets fail the build; unsigned/debug-signed APKs are not substituted for a release.

## Local signed build

Point the build at the permanent keystore and enter passwords without including them in shell history:

```sh
export ANDROID_KEYSTORE_FILE="$HOME/.local/share/modern-leanback/release.p12"
export ANDROID_KEY_ALIAS=modernleanback
printf 'Keystore password: '
read -r -s ANDROID_KEYSTORE_PASSWORD
printf '\n'
export ANDROID_KEYSTORE_PASSWORD
export ANDROID_KEY_PASSWORD="$ANDROID_KEYSTORE_PASSWORD"
./gradlew --no-configuration-cache :app:assembleRelease
python3 scripts/collect-apk.py release --tag v1.1.1
unset ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_PASSWORD
```

Use a separate prompt for `ANDROID_KEY_PASSWORD` if it differs. Avoid `--debug` logging with signing secrets. Release workflows disable Gradle's configuration cache so signing configuration is not stored there.

Output: `dist/ModernLeanback-1.1.1-release.apk` and its `.sha256` file. The Gradle build rejects a release invocation without the complete signing environment. Debug builds continue to work without any release secrets.

## Workflow scope

- `.github/workflows/build.yml`: debug build on pushes to `modern`, pull requests targeting `modern`, or manual dispatch; artifacts retained for 14 days. CI debug signing is disposable.
- `.github/workflows/release.yml`: signed release on `v*` tag pushes; requires the four secrets and permission for GitHub Actions to write repository contents.

Both workflows use JDK 17, the checked-in Gradle wrapper and SDK 35 / Build Tools 35.0.0. Action revisions are pinned to commit IDs. A local build does not replace the first hosted Actions run, which also validates the GitHub runner environment.
