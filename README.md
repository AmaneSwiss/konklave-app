# Konklave app (Android)

[![Release](https://img.shields.io/github/v/release/AmaneSwiss/konklave-app?logo=github&style=for-the-badge)](https://github.com/AmaneSwiss/konklave-app/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/AmaneSwiss/konklave-app/build-and-release.yml?logo=github&style=for-the-badge)](https://github.com/AmaneSwiss/konklave-app/actions/workflows/build-and-release.yml)
[![License](https://img.shields.io/github/license/AmaneSwiss/konklave-app?logo=apache&style=for-the-badge)](LICENSE)

Your [Konklave](https://github.com/AmaneSwiss/konklave) rooms on the phone: read along in the chats, answer, approve, decide, and
change models and settings. It notifies you when something waits for you or when all models are at rest. Kotlin and Jetpack
Compose, Android 10 or newer, in English, German and Simplified Chinese.

The app talks directly to Konklave on your computer. There is no server in between and no account.

**You need both:** the app only shows what runs in [Konklave](https://github.com/AmaneSwiss/konklave) on your computer (Linux,
macOS or Windows). [Download the latest release of Konklave](https://github.com/AmaneSwiss/konklave/releases/latest) first.

## Setup

1. Download the APK from the [latest release](https://github.com/AmaneSwiss/konklave-app/releases/latest) and install it. Android asks whether you allow apps from this source.
2. At the computer, open Konklave and go to *Settings > App on your phone*. Switch sharing on and click *Pair a phone*.
3. In the app, tap *Scan QR code*. If the camera does not work, *Copy link* and *Paste link* do the same.
4. Allow notifications, and in the app settings the installation of updates. In the app settings, *Exclude from battery saving* keeps Android from delaying them. Some phones, such as
   those by Xiaomi, also need autostart.

The phone has to reach the computer: in the same network, or from elsewhere through a VPN. For a VPN, enter the address of the
computer there in Konklave before you pair, or later in the app under *Paired computers*. The app tries all addresses in order. A
firewall has to let the port through, 7483 unless you change it.

One pairing covers all rooms that run on this computer. A room that is not running has to be opened at the computer.

## What it can do

- **Chats:** the whole history, with running answers, tool calls and images. Send messages and images, to one model or to several at
  once, edit or withdraw what is still waiting, stop and continue.
- **Open questions:** approvals with the whole command, decisions with their options, and changes of sub-agents with their diff. You are
  only asked about changes if the model that gave the task leaves them open.
- **Settings:** model, effort, provider, permissions, roles, collaboration, stand-ins, adviser mode, languages and color of each
  model, the right to write and the decider of the room, and what applies to all rooms.
- **Notifications:** decisions, approvals, all models at rest, failures, used-up quotas and spent wake-ups. Each kind has a channel
  of its own in the Android settings. From Android 12 on, you can answer approvals and decisions right in the notification, once the
  phone is unlocked.

Only at the computer: entering API keys and MCP servers, writing your own roles, opening and deleting rooms, signing in to programs,
sharing itself, and quitting or updating Konklave.

## How it works

- **Connection:** one encrypted WebSocket for the list of rooms and one per room. The QR code contains the checksum of the
  certificate, and the app trusts exactly that one. Each phone has a token of its own, which you can take back at the computer.
- **In the background**, a service holds the connection, which is why Android shows a silent notification. Push through Google would need
  a server of somebody else. If you switch *Stay connected in the background* off, you only hear of news while the app is open.
- **Updates:** a few times a day the app asks GitHub for a newer release, downloads it and installs it once nobody has used the app for a
  minute. Android checks that it is signed with the same key. You have to allow the installation once, under *App settings*. Before
  Android 12, the system asks every time. You can switch this off there.
- **Data:** pairings are stored in the app and in no backup. Chats and images are only held in memory.

`Model.kt` turns the messages of Konklave into a room, `Links.kt` keeps the connections, `News.kt` decides what is news, `Updates.kt` keeps the app current, and `ui/`
shows it. Texts are in `res/values*/strings.xml`. The other side is in `crates/konklave/src/remote.rs` and `phone.rs` of Konklave.

## Build

Only Docker is needed, on any system:

```bash
docker compose run --rm build     # dist/konklave-<version>.apk and its SHA-256
docker compose run --rm verify    # builds twice from scratch and compares the files
docker compose run --rm test      # unit tests and lint
```

The same source and the same signing key always give the same bytes. The base image, the Android SDK, Gradle and every
dependency are pinned by checksum (`docker/Dockerfile`, `gradle/wrapper/gradle-wrapper.properties`,
`gradle/verification-metadata.xml`).

**The signing key** is created in `keystore/` by the first build and is not in Git. Back it up. Without it, Android refuses a new
version as an update of the installed app.

For a new version, raise `versionCode` and `versionName` in `app/build.gradle.kts`. After changing a dependency run
`docker compose run --rm pin` and commit the new checksums.

With the Android SDK installed, `./gradlew :app:installDebug` puts a separate debug version on a connected phone.

## Release

Pushing a tag such as `0.1.0` tests and builds the app on GitHub and publishes the APK as a release of that name. The tag has to
match `versionName`, and `versionCode` has to be higher than before, otherwise nothing is built.

GitHub needs the signing key for that, once, as two secrets of the repository:

```bash
base64 -w0 keystore/release.p12 | gh secret set KEYSTORE_BASE64 --repo AmaneSwiss/konklave-app
sed -n 's/^password=//p' keystore/keystore.properties | gh secret set KEYSTORE_PASSWORD --repo AmaneSwiss/konklave-app
```

Every release is signed with the certificate of this SHA-256. `apksigner verify --print-certs konklave-<version>.apk` shows it:

```text
06d3e411bac2f05d45eacada66e507f44df44bf92529ad47f54733f4e798cab9
```

## License

[Apache License 2.0](LICENSE). Libraries in the APK: [THIRD-PARTY.md](THIRD-PARTY.md).
