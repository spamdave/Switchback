# Signing setup and installing from your phone

Every push builds Switchback on GitHub Actions. Once the four signing secrets
below are in place, each build is signed with your key and published as a
GitHub release with the APK attached. Until then, builds still pass but only
produce an unsigned debug APK, as a downloadable workflow artifact.

All of this can be done from an Android phone. It takes about 15 minutes.

## 1. Create the keystore (Termux)

The keystore holds the private key that signs every Switchback update.

1. Install **Termux** from F-Droid (https://f-droid.org/packages/com.termux/)
   or from its GitHub releases page. The Play Store version is outdated.
   Also install **Termux:API** from the same place. It lets you copy the
   result to the clipboard.
2. Open Termux and run these one at a time. Answer `y` to any prompts:

   ```sh
   pkg update
   pkg install openjdk-17 termux-api
   termux-setup-storage
   ```

   `termux-setup-storage` asks for file access. Allow it, so the keystore can
   be saved to your Downloads folder.
3. Create the keystore:

   ```sh
   keytool -genkeypair -v \
     -keystore ~/storage/downloads/switchback-release.keystore \
     -storetype PKCS12 -alias switchback \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

   It asks for a password twice. Use a long one and store it in your password
   manager now. Then it asks for your name, organization and so on. Any
   answers work, and you can leave most of them blank. Type `yes` to confirm.

   A PKCS12 keystore uses the same password for the store and the key, so
   you only have one password.
4. Copy the keystore to the clipboard as text:

   ```sh
   base64 -w0 ~/storage/downloads/switchback-release.keystore | termux-clipboard-set
   ```

   If the clipboard command doesn't work, write the text to a file and copy
   it from a text editor instead:
   `base64 -w0 ~/storage/downloads/switchback-release.keystore > ~/storage/downloads/keystore-base64.txt`

## 2. Add the four repository secrets

The GitHub mobile app can't edit secrets, so use your phone's browser. If the
page looks cramped, turn on the browser's **Desktop site** option.

1. Go to https://github.com/spamdave/Switchback/settings/secrets/actions
2. Tap **New repository secret** four times to add:

   | Name                | Value                                             |
   | ------------------- | ------------------------------------------------- |
   | `KEYSTORE_BASE64`   | Paste the clipboard text from step 1.4            |
   | `KEYSTORE_PASSWORD` | The password you chose                            |
   | `KEY_ALIAS`         | `switchback`                                      |
   | `KEY_PASSWORD`      | The same password again                           |

   The names must match exactly. Stray spaces or line breaks in the pasted
   base64 are fine, because the workflow strips them.

## 3. Keep a private copy of the keystore. This matters.

**Android only installs an update if it's signed with the same key as the
app already on the phone.** If you lose `switchback-release.keystore` or its
password, you can't update Switchback. You would have to uninstall it, and
uninstalling deletes every hike stored on the phone.

GitHub secrets can't be read back, so the repository isn't a backup.

- Save `switchback-release.keystore` (in your Downloads folder) as an
  attachment in your password manager, next to its password. A private cloud
  folder you control also works. Keep at least two copies.
- Never commit the keystore to the repository. `.gitignore` already blocks
  `*.keystore` and `*.jks`.
- Delete `keystore-base64.txt` if you made one, and clear the clipboard.

## 4. Build and install

1. Start a build. Pushing a commit does this. You can also open the
   repository's **Actions** tab, choose **Build**, and tap **Run workflow**.
2. When the run turns green, open **Releases** on the repository page. Builds
   from the default branch are marked *Latest*. Builds from other branches
   are marked *Pre-release*.
3. Tap `switchback-0.1.N.apk` under **Assets** to download it, then open it.
   The first time, Android asks you to allow installs from your browser:
   **Settings → Install unknown apps → (your browser) → Allow**.
4. Play Protect may warn that it doesn't recognise the developer. Tap **More
   details → Install anyway**. This is normal for an app you sign yourself.

Later releases install over the top and keep your data, because they are
signed with the same key.

## How versions work

- `versionCode` is the workflow's run number, so it always increases and
  Android accepts each new APK as an update. Don't rename
  `.github/workflows/build.yml`, because that restarts the count.
- `versionName` is `0.1.<run number>`, and the release tag is `v0.1.<run number>`.
