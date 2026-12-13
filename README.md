> **Ocho Music** by [zenswiift](https://github.com/zenswiift) is an open-source Android music player licensed under GPL-3.0. Required upstream attribution and copyright notices are preserved in the project.

<!-- TODO: add your own Ocho banner, e.g. docs/screenshots/banner.png
<img width="1799" height="927" alt="Frame 420" src="https://github.com/user-attachments/assets/27c15815-ac02-4785-99b8-9dc9d7ffd4a2" />
-->

<div align="center">

  <sub>What is Ocho Music? its a sleek modern cool music player for android, open source, packed with features and doesn’t collect ur data >_< !!</sub>
  <br/>
<p align="center">

<br/>
<p align="center">

<a href="https://github.com/zenswiift/Ocho-Music/releases">
    <img src="https://shieldcn.dev/github/downloads/zenswiift/Ocho-Music.svg?mode=dark&radius=999&font=geist&split=true&height=28&fontSize=13&labelColor=1e1e2e&labelTextColor=ffffff&color=313244&valueColor=ffffff&logoColor=fab387" alt="Downloads">
</a>
  <a href="https://github.com/zenswiift/Ocho-Music/stargazers">
    <img src="https://shieldcn.dev/github/stars/zenswiift/Ocho-Music.svg?mode=dark&radius=999&font=geist&split=true&height=28&fontSize=13&labelColor=1e1e2e&labelTextColor=ffffff&color=313244&valueColor=ffffff&logoColor=f9e2af" alt="Stars">
  </a>
  <a href="https://github.com/zenswiift/Ocho-Music/network/members">
    <img src="https://shieldcn.dev/github/forks/zenswiift/Ocho-Music.svg?mode=dark&radius=999&font=geist&split=true&height=28&fontSize=13&labelColor=1e1e2e&labelTextColor=ffffff&color=313244&valueColor=ffffff&logoColor=89b4fa" alt="Forks">
      <a href="https://github.com/zenswiift/Ocho-Music/releases">
    <img src="https://shieldcn.dev/badge/Android-8.0%2B-313244.svg?mode=dark&radius=999&font=geist&split=true&height=28&fontSize=13&labelColor=1e1e2e&labelTextColor=ffffff&color=313244&valueColor=ffffff&logo=android&logoColor=94e2d5" alt="Android 8.0+">
  </a>
  <a href="https://github.com/zenswiift/Ocho-Music/releases/latest">
    <img src="https://shieldcn.dev/github/release/zenswiift/Ocho-Music.svg?mode=dark&radius=999&font=geist&split=true&height=28&fontSize=13&labelColor=1e1e2e&labelTextColor=ffffff&color=313244&valueColor=ffffff&logoColor=cba6f7" alt="Release">
  </a>

</a>
</p>
</div>



## Features

- **YouTube Music streaming** — home feed, search, albums, artists, playlists and radio, no account needed to start listening
- **Lyrics from 14 sources** — synced lyrics with multiple providers and fallbacks
- **Downloads & offline playback** — save songs and listen without internet
- **JioSaavn source built in** — an extra catalog alongside YouTube Music
- **Material 3 design** — dynamic color, blur, animated canvas backgrounds and cover art
- **Modules** — extend the app with community modules for covers, canvas, metadata and more
- **In-app updates** — Ocho tells you inside the app when a new version is out
- **No ads, no tracking** — free and open source under GPL-3.0

**Full documentation:** [zenswiift.github.io/Ocho-Music/wiki](https://zenswiift.github.io/Ocho-Music/wiki/),

---

## Hhhh-how to install? :3

1. On your phone, open the [latest release](https://github.com/zenswiift/Ocho-Music/releases/latest).
2. Download the `.apk` that matches your phone. If you are not sure, pick **arm64**, that is almost every phone from the last 8 years. The **universal** one works everywhere but is bigger.
3. Open the downloaded file. Android will ask you to allow installs from your browser or file manager, say yes (you can turn it off again after).
4. Open Ocho. It walks you through a username, importing (you can skip it) and a blur check. No account needed to start listening.

Updating works the same way: install the new apk over the old one and your library stays. Ocho also tells you inside the app when there is a new one.

| Build | Use it when |
|---|---|
| **arm64** | Almost every phone. Pick this one. |
| **Universal** | You are not sure, or you use an emulator. Bigger. |
| **F-Droid flavor** | You want no self-update permission and no Play Services. |

> [!TIP]
> Only download Ocho from the releases page of this repo. A random mediafire or telegram link could be a modified app, and then your logins would not be safe, pls avoid those.

> [!NOTE]
> Ocho officially supports Android 8.0 and newer. Android 7 works unofficially.

---

## Screenshots

<div align="center">

<img src="docs/assets/img/app-home.webp" width="180" alt="Home" />
<img src="docs/assets/img/app-player.webp" width="180" alt="Player" />
<img src="docs/assets/img/app-lyrics.webp" width="180" alt="Lyrics" />
<img src="docs/assets/img/app-search.webp" width="180" alt="Search" />

<img src="docs/assets/img/app-library.webp" width="180" alt="Library" />
<img src="docs/assets/img/app-modules.webp" width="180" alt="Modules" />
<img src="docs/assets/img/app-customisation.webp" width="180" alt="Customisation" />
<img src="docs/assets/img/app-profile.webp" width="180" alt="Profile" />

</div>



——-

# FAQ

**Q: Is it safe to log in? (read this before signing in)**

A: You never have to log in to use this thing btw. Search, play, lyrics and downloads work without an account. Signing in is only for syncing your YouTube Music library, importing playlists from Spotify / Apple Music / Tidal, and Discord status.

**How the sign-in works**
- Ocho opens the real login page of the service (for example accounts.google.com or open.spotify.com) inside the app. You type your password into **their** page, not into a Ocho form.
- After you log in, the app keeps the session token or cookie that the service gives out, so you stay signed in. Your password is not what gets saved.
- That session stays on your phone, in the app's private storage. Ocho has no account system of its own and does not run a server that collects logins.
- The tokens are meant to be used only to talk to the service you signed in to (for example Spotify's own site to read your playlists).
- The app is open source under GPL-3.0 so you do not have to take my word for it, you can always read exactly what it does with them :)

**Q: Pls add liquid glass**

A: Not in the app itself, but it is possible as a module. See the [Liquid Glass example](https://zenswiift.github.io/Ocho-Music/wiki/#modules-interface-example).

**Q: Monochrome/flac stream doesnt work**

A: The server is down, it's on their side, not ours. Use other available sources.

**Q: App too laggy, how to fix?**

A: Turning blur off, or setting it to low, helps a lot.

**Q: Animation is too slow, can you speed it up?**

A: You can speed it up on the customise page.

**Q: Can you add less spacing for the player?**

A: You can customise it yourself.

**Q: Official Desktop app?**

A: Later.

**Q: Can I contribute?**

A: Ofc! See [Contributing](#contributing).

**Q: I hate this app, I dont want to use it**

A: Nobody is forcing you to use this.

---

## How to build it yourself

You only need this if you want to change the code. If you just want to use the app, use the install steps above. The same guide with more detail is in the [wiki](https://zenswiift.github.io/Ocho-Music/wiki/#build).

### What you need

- A Mac, Linux or Windows computer with a screen
- [Android Studio](https://developer.android.com/studio) (latest stable). It brings JDK 21 and the Android SDK with it
- Android SDK 36 and NDK `27.0.12077973`. Android Studio offers to download both the first time you open the project
- About 10 GB free disk space, the first build downloads a lottt
- A phone with USB debugging on, or an emulator

### Steps

```bash
git clone https://github.com/zenswiift/Ocho-Music.git
cd ocho-music
```

1. Open the folder in Android Studio once and let it finish syncing. This also creates `local.properties` with your SDK path.
2. Build and install on your connected phone:
   ```bash
   ./build.sh --debug -i
   ```
   First build takes a while, the next ones are much faster.
3. Or build the apk only and install it by hand. The apk lands in `apk-generated/`:
   ```bash
   ./build.sh --debug
   adb install -r apk-generated/*-debug.apk
   ```

Handy options (see `./build.sh --help` for all of them):

| Command | What it does |
|---|---|
| `./build.sh --debug -i` | Debug build, installs and opens it on your phone |
| `./build.sh --release -cc` | Release build for arm64 and universal |
| `./build.sh -fd --release` | F-Droid flavor, without the self-update permission |
| `./build.sh -n 4 --release -cc` | A nightly build (`<version>.4`) |
| `./build.sh -k` | Stops stuck Gradle builds |

Use **debug** while you are playing around, it builds much much faster. A debug build installs next to the real app, so it will not touch your normal install, but it is also a bit slower to run. Judge smoothness on a release build.

### Optional keys

Ocho builds fine without these, only the matching feature is switched off. Put them in `local.properties` (it is never committed):

```properties
LASTFM_API_KEY=...
LASTFM_SECRET=...
DISCORD_CLIENT_ID=...
```

Never commit your keys. Libre.fm works without any key.

### Check your change

```bash
./gradlew :app:compileArm64FossDebugKotlin   # does it compile?
./gradlew testDebugUnitTest                  # unit tests
```

### If the build fails

- `Unresolved reference` or Hilt errors that make no sense: delete the `build/` folders and `.gradle/` and build again.
- Stuck or weird Gradle: `./build.sh -k`, then try again.
- Wrong Java: make sure Gradle uses JDK 21 (Android Studio → Settings → Build Tools → Gradle → Gradle JDK).
- Still stuck? Open an [issue](https://github.com/zenswiift/Ocho-Music/issues) with the error text.

---

## Contributing

Want to send a fix? Read [CONTRIBUTING](.github/CONTRIBUTING.md) first. The short version:

1. Fork, make a short branch, keep one fix or feature per pull request.
2. Match the code around you, and guard newer Android APIs with `SDK_INT` (Ocho supports Android 8+).
3. Don't trade a feature or animation for speed. Show before/after screenshots for UI changes.
4. Test it on a device, then open the pull request.

> [!NOTE]
> AI written code is fine, blind AI slop is not. Read it, run it and understand it before you send it.

Found a bug? Report it on [issues](https://github.com/zenswiift/Ocho-Music/issues) with your Ocho version, Android version, device, and what happened. Logs (`adb logcat`) and a screenshot help a lot.

---

## Disclaimer

Ocho is an independent, unofficial project made for personal and educational use. It is provided as is, without warranty of any kind.

- Ocho is a fully open source project that is created purely for educational and personal use. That's why we don't sell this software or monetize it. We do not have any intent to add commercial values in the future. Thanks!
- We deeply respect the hard work of artists, musicians and content creators. Without them there is also no Ocho: I strongly suggest that you, as a user, subscribe to Apple Music or YouTube Premium, to support the creators you listen to. I do not intend to hurt creators with this app.
- It is **not affiliated with, endorsed by, or sponsored by** YouTube, YouTube Music, Google, Spotify, Apple, Last.fm, Shazam, Discord or any other service it can connect to. All names, logos and brands belong to their respective owners.
- Ocho does not host, store or distribute any music. Everything is fetched from third-party services when you ask for it, and those services can change or stop working at any time.
- You are responsible for how you use the app, including the terms of service of the accounts and services you connect and the copyright laws where you live.
- Importing from other services (Spotify, etc.) uses your own account. Don't share your login data or tokens with anyone.
- Importing music MAY need your own account with its password. WE'RE NEVER see your password.

---

<!-- ocho-credit:start · f208ad37 -->
## Forking Ocho

Forks are welcome, that's what open source is for! Just two asks:

- **Keep the credit.** If you rename it, please keep credits of this app, the other project that helped ocho possible.
- **Keep it free.** Ocho is not monetized and never will be. Please don't put features behind a paywall. A donation page is fine.

- **Original project:** Ocho is built on top of [Mochy Music](https://github.com/realidkroo/Mochy-Music) by realidkroo, licensed under GPL-3.0. Their license and copyright notices are kept as-is.

<!-- ocho-credit:end -->

---

## These incredible project helped ocho a lot! check them out too :3

- **ViviMusic** by [vivizzz007Z](https://github.com/vivizzz007Z) )[Their repo](https://github.com/vivizzz007/vivi-music)) -- For the base app. This app is a fork from this project.
- **Metrolist** by [Mostafa Alagamy](https://github.com/mostafaalagamy) ([Repository](https://github.com/mostafaalagamy/Metrolist)) -- For the base framework.
- **SimpMusic** by [maxrave-dev](https://github.com/maxrave-dev) ([Repository](https://github.com/maxrave-dev/SimpMusic)) -- For the lyrics API provider.
- **Archivetune** by [Rukamori](https://github.com/rukamori) ([Repository](https://github.com/rukamori/ArchiveTune)) -- For design and architectural inspiration.
- **RiMusic / InnerTube** by [fast4x](https://github.com/fast4x) ([Repository](https://github.com/fast4x/RiMusic)) -- For YouTube Music InnerTube API service wrapper.
- **LRCLib** by [tranxuanthang](https://github.com/tranxuanthang) ([Repository](https://github.com/tranxuanthang/lrclib) / [Website](https://lrclib.net/)) -- For synchronized LRC lyrics provider integration.
- **Monochrome Music** by [monochrome-music](https://github.com/monochrome-music) ([Repository](https://github.com/monochrome-music/monochrome) / ([Website](https://monochrome.st)) -- Flac streams, visit their web, very cool one.
- **Auto Eq** ([Web](https://autoeq.app)) -- The equalizer database
- **lrc.red** ([Web](https://lrc.red)) -- Word-timed lyrics for millions of songs, free for everyone
- **InnertubeX** by [nyxiereal](https://github.com/nyxiereal) [Their repo](https://github.com/metrolistGroup/innertubex) For The Youtube stream extration lib
- **Kurl** by [John Shields](https://github.com/johnshields) [Their repo](https://github.com/johnshields/kurl) The default music link resolver for "Share to streaming apps", and it can be self-hosted (see [docs/notes/link-resolvers.md](docs/notes/link-resolvers.md))
- **Redomi** by [acszo](https://github.com/acszo) [Their repo](https://github.com/acszo/Redomi) Inspiration for finding a song across streaming services

---

## Open source APIs ocho talks to!!

These are the open source apis and server we get gets its lyrics, streams and data from. They r free for everyone because of these good people, so go give them a star!

- **LyricsPlus** by [Ibra Al Tabian](https://github.com/ibratabian17) ([repos](https://github.com/ibratabian17/LyricsPlus)) s
- **Better Lyrics API** by [Boidushya](https://github.com/boidushya) ([repos](https://github.com/better-lyrics/api)) 
- **LRCLIB** by [tranxuanthang](https://github.com/tranxuanthang) ([repos](https://github.com/tranxuanthang/lrclib) / [Website](https://lrclib.net/)) 
- **SimpMusic Lyrics** by [maxrave-dev](https://github.com/maxrave-dev) ([repos](https://github.com/maxrave-dev/SimpMusic))
- **Unison Lyrics** ([repos](https://github.com/better-lyrics/unison))

---
## Star History

<a href="https://www.star-history.com/?repos=zenswiift%2FOcho-Music&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=zenswiift/Ocho-Music&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=zenswiift/Ocho-Music&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=zenswiift/Ocho-Music&type=date&legend=top-left" />
 </picture>
</a>

<div align="center">
  <sub>star the repo plssss apreciate it!!!!!</sub>
</div>

