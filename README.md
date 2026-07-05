# LocalShare

Fast, local-network file sharing between Windows and Android — no cloud, no
accounts, no manual pairing. Open the app on both devices and they discover
each other automatically; pick a device, pick a file (or a whole folder), and
send.

Two native clients sharing one lightweight network protocol:

- **Windows** — C#/.NET 8, WPF (`Windows/FileShareApp.Windows`)
- **Android** — Kotlin, Jetpack Compose, min SDK 26 (Android 8.0+) (`Android/`)

> The internal project/namespace name in the code is still `FileShareApp` for
> historical reasons — the product itself, its icon, and everything the user
> sees is branded **LocalShare**.

## Features

- **Zero-config discovery** — devices find each other over the LAN automatically (UDP broadcast), no IP addresses or manual connection steps.
- **Fast transfers** — multiple parallel TCP streams (1–8, configurable), large I/O buffers, no TLS overhead (trusted local network only).
- **Files or whole folders** — folder structure is preserved on the receiving end.
- **Minimal UI** — a single "Send file" button on the home screen, gear icon for settings, no clutter.
- **Light / dark theme**, plus a system-theme option on Android.
- **English and Russian UI**, English by default.
- **Animated slide-up notification** on the receiving device with Accept / Decline.

## How it works

### 1. Discovery — no manual connection step
Each app broadcasts a small UDP `hello` packet on port **47500** every 2
seconds, containing its name, platform, and the TCP port it listens on. Both
apps listen on that same port, so they discover each other within a couple of
seconds — similar to AirDrop. A device that stops broadcasting for 6 seconds
is considered offline and removed from the list.

### 2. Transfer — throughput first
- Port **47600**, plain TCP, intentionally **no TLS** — this is a deliberate
  trade-off for maximum throughput on a trusted local network.
- The sender opens a **control connection** first and sends a small JSON
  header describing what it wants to send (file/folder list and sizes). The
  receiver replies `accept` or `decline`.
- Once accepted, the sender opens **several parallel TCP connections**
  (3 by default, configurable 1–8) and distributes files across them from a
  shared queue — this measurably improves total throughput on Wi-Fi 6 /
  gigabit Ethernet compared to a single stream, especially with many small
  files.
- 1 MB read/write and socket buffers to reduce syscall overhead.
- Files are streamed directly (never buffered fully in memory), so there's no
  practical file-size limit.
- Folders are sent recursively, preserving relative paths.
- No application-level checksums — TCP already guarantees byte-accurate
  delivery, so this is a deliberate trade-off in favor of speed.

### 3. Typical flow
1. User A taps "Send file" → sees the list of devices on the network → picks
   a recipient → picks files or a folder.
2. The recipient gets an animated card sliding up from the bottom of the
   screen, showing the sender's name and how much is being sent, with
   Accept / Decline buttons.
3. Nothing needs to be done to establish the connection — that already
   happened during discovery. The only action is tapping Accept.
4. Files are saved into the folder configured in Settings (a "Documents/LocalShare"
   folder by default on Windows; on Android you must pick a folder yourself via
   the system picker, since direct filesystem access is restricted on modern
   Android versions).

## Settings (both platforms)

- Theme: light / dark (Android also has a "system" option).
- Language: English / Russian (English by default).
- Download folder.
- Device name, as shown to other devices.
- Number of parallel transfer streams (1–8).

Settings are edited on their own screen and only written to disk when you
press **Save** — nothing is persisted just from typing in a field or moving a
slider.

On Android, closing the app (back button / swiping it away from Recents) also
stops the background service completely — discovery broadcast and the file
listener both shut down, instead of silently running forever in the
background.

## Building

### Windows
1. Install **Visual Studio 2022** (Community is fine) with the **".NET
   desktop development"** workload, which includes the .NET 8 SDK.
2. Open `Windows/FileShareApp.Windows/FileShareApp.Windows.csproj`.
3. Build (`Release`, `win-x64`) inside Visual Studio, or from the command
   line:
   ```
   cd Windows/FileShareApp.Windows
   dotnet publish -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true
   ```
   The resulting `.exe` is fully self-contained (bundles the .NET runtime) and
   appears in `bin/Release/net8.0-windows/win-x64/publish/`.
4. Allow network access in the Windows Firewall prompt on first run — without
   this, UDP discovery will not work.

### Android
1. Install **Android Studio**.
2. Open the `Android/` folder (not the repository root) in Android Studio and
   let Gradle sync.
3. Run on a device or emulator with **Android 8.0 (API 26)** or newer.
4. Grant the notification permission on first launch (Android 13+) — it's
   used by the foreground service that keeps file reception active while the
   app is open.
5. Open Settings and pick a download folder — received files have nowhere to
   go until you do (a Storage Access Framework requirement on modern
   Android).

To build a release APK from the command line:
```
cd Android
gradle assembleDebug        # requires Gradle installed and on PATH — see note below
# or, for a signed release build, use Android Studio's
# Build → Generate Signed Bundle / APK... wizard.
```

**Note:** this repository does not include a Gradle Wrapper (`gradlew`), so
there is no `gradlew` script to run — Android Studio manages its own bundled
Gradle version automatically. The easiest way to build without the command
line is **Build → Build App Bundle(s) / APK(s) → Build APK(s)** from inside
Android Studio; the resulting file appears at
`app/build/outputs/apk/debug/app-debug.apk`. If you do want a command-line
build, either install Gradle yourself and run the `gradle` command as shown
above, or generate a wrapper once via `gradle wrapper --gradle-version 8.7`
so you get a working `gradlew` for next time.

**Also note:** if your Windows username contains non-ASCII characters (e.g.
Cyrillic), the Android Gradle Plugin will refuse to build with a path-related
error. `Android/gradle.properties` already sets
`android.overridePathCheck=true` to work around this — no action needed
unless you've removed that line.

## Building automatically with GitHub Actions

This repo includes three workflows under `.github/workflows/`:

- **`windows-build.yml`** — builds the Windows `.exe` on every push/PR that
  touches `Windows/`, and uploads it as a downloadable build artifact (visible
  under the Actions tab → the specific run → "Artifacts").
- **`android-build.yml`** — same idea for the Android debug `.apk`.
- **`release.yml`** — builds *both* and publishes a GitHub Release with the
  `.exe` and `.apk` attached, whenever you push a version tag:
  ```
  git tag v1.0.0
  git push origin v1.0.0
  ```
  After that finishes (a few minutes), check the "Releases" section of your
  repo — both files will be attached and downloadable by anyone.

No local setup is required for this — GitHub runs the builds for you on its
own servers. You only need this section if you want automatic builds; for
building on your own machine, see "Building" above.

**Note on Gradle:** this repository does not commit a Gradle Wrapper
(`gradlew` / `gradle-wrapper.jar`) — Android Studio manages its own Gradle
version automatically, so it isn't needed for local development. The Android
CI workflow instead installs a matching Gradle version directly via
`gradle/actions/setup-gradle` and calls plain `gradle` instead of `./gradlew`.
If you'd prefer to use the command line without Android Studio and want a
`gradlew` script for convenience, you can generate one yourself once you have
Gradle installed locally: `gradle wrapper --gradle-version 8.7` from inside
`Android/`.

## Network protocol reference

All protocol messages are single-line JSON (`\n`-terminated), keys in
`camelCase` (kept consistent between the C# and Kotlin implementations):

```
UDP hello:        {"t":"hello","id":"...","name":"...","platform":"windows|android","port":47600}
TCP offer:        {"kind":"offer","transferId":"...","senderName":"...","items":[{"relativePath":"...","size":123}],"totalSize":123}
TCP offer reply:  {"accept":true,"parallel":3}
TCP data handshake:{"kind":"data","transferId":"..."}
TCP file header:  {"path":"...","size":123}   → followed immediately by `size` raw bytes of file content
```

## Ideas for future improvements

- **Resumable transfers** — currently, an interrupted transfer must be
  restarted from scratch; this could be added by tracking byte offsets.
- **Optional compression** (e.g. LZ4) for already-uncompressed file types —
  would need to be adaptive, since it could slow down transfers of files
  that are already compressed (video, archives, photos).
- **Pairing confirmation (PIN/QR code)** — currently any device on the same
  network can see your device in the discovery list; this is fine for a home
  network but may be worth hardening for shared/public networks.
- **Drag-and-drop** on Windows directly onto a device card.
- **Transfer history** and a system tray / notification-shade presence even
  when the window is minimized.

## License

MIT — see [LICENSE](LICENSE).
