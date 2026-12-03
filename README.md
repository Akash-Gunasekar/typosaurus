<p align="center">
  <img src="branding/github_banner.jpg" alt="Typosaurus — the AI keyboard that eats typos" width="100%">
</p>

<p align="center">
  <img src="branding/logo-round.png" alt="Typosaurus icon" width="96"><br>
  <b>Typosaurus</b> — an AI keyboard for Android (and iOS) that fixes, rewrites, translates and replies in any app.<br>
  Bring your own key: <b>OpenAI · Anthropic · Groq · OpenRouter · Ollama Cloud</b> or any OpenAI-compatible endpoint.
</p>

<p align="center">
  <a href="https://github.com/Akash-Gunasekar/typosaurus/releases/latest/download/typosaurus.apk"><b>⬇ Download for Android</b></a>
  &nbsp;·&nbsp;
  <a href="downloads/ios/">iOS: build from source</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/Akash-Gunasekar/typosaurus/releases">All releases</a>
</p>

---

## See it in action

https://github.com/user-attachments/assets/b457e95f-9d35-4b12-b5b9-c597341e4275

## Screenshots

### Android keyboard

| | |
|---|---|
| <img src="docs/screenshots/keyboard.png" width="150" alt="Keyboard with the AI toolbar"> | **Keyboard**: the AI toolbar (✨ Fix, ↔ Rephrase, 📝 Detail, emoji, clipboard, ⋯, 🎤) sits right above the keys. |
| <img src="docs/screenshots/menu.png" width="150" alt="All AI shortcuts"> | **All shortcuts**: ⋯ opens every AI shortcut as a tile (Fix, Rephrase, Detail, Shorten, Tone, Translate, Reply, Ask). |
| <img src="docs/screenshots/emoji.png" width="150" alt="Emoji panel"> | **Emoji panel**: recents and categories, without leaving the keyboard. |
| <img src="docs/screenshots/voice.png" width="150" alt="Voice typing panel"> | **Voice typing**: tap 🎤 to listen; ■ inserts what you said and Cancel throws it away (the panel now also offers templates and shows which engine is listening). |
| <img src="docs/screenshots/home.png" width="150" alt="Home screen"> | **Home**: setup status at the top, then tiles for Providers, Shortcuts, Keyboard, Triggers, Defaults, Privacy and Diagnostics, and a "Try it" box. |
| <img src="docs/screenshots/providers.png" width="150" alt="AI providers"> | **Providers**: bring your own key for OpenAI, Anthropic, Groq, OpenRouter, Ollama Cloud or any custom endpoint. |
| <img src="docs/screenshots/shortcuts.png" width="150" alt="Shortcuts"> | **Shortcuts**: reorder, switch off, or add your own prompts, and import or export them as JSON. |
| <img src="docs/screenshots/keyboard-toolbar-voice.png" width="150" alt="Toolbar, voice typing and theme settings"> | **Keyboard settings**: choose the toolbar buttons (emoji, clipboard, voice typing), the theme and the microphone permission. |
| <img src="docs/screenshots/keyboard-look-sound.png" width="150" alt="Accent, sound, haptics and key size"> | **Look and feel**: accent colour, number row, haptics, key sound and key height. |

### Desktop: Typosaurus Voice

<p align="center"><img src="docs/screenshots/desktop-hover-card.png" width="520" alt="Desktop overlay: waveform pill with the hover card, light"></p>

**Hover card (the default, light)**: hold ⌃⌥ and talk; a pill with a live waveform appears, and hovering it shows the words heard so far with mode, tone and format choices. The text is typed automatically when you let go.

<p align="center"><img src="docs/screenshots/desktop-hover-card-dark.png" width="520" alt="Desktop overlay in dark mode"></p>

**Dark mode**: the same overlay in dark; every palette has a dark and a light version, and light is the default.

<p align="center"><img src="docs/screenshots/desktop-dialog.png" width="760" alt="The dialog opened with a double tap"></p>

**Double-tap dialog**: tap the hotkey twice quickly and the same card opens and stays open (it keeps listening hands-free): change the mode (Dictate, Formal, Edit selection), the tone, or the format, including **Ask AI**, which answers what you said instead of typing it.

<p align="center"><img src="docs/screenshots/desktop-pill-states.png" width="760" alt="The pill's states in dark and light"></p>

**Pill states**: listening, hands-free (🔒), transcribing, polishing, typed, and an error that links to Settings, in light (top, the default) and dark (bottom).

<p align="center"><img src="docs/screenshots/desktop-palettes.png" width="760" alt="Nine palettes in dark and light"></p>

**Palettes**: ten colour palettes (the first is the default, the Android keyboard's look), each shown in dark (left) and light (right), chosen in Settings.

<p align="center"><img src="docs/screenshots/desktop-settings.png" width="420" alt="Desktop settings with the palette picker"></p>

**Desktop settings**: Appearance (Light is the default; System and Dark are one tap away; ten palettes), then privacy, hotkeys and permissions, keys and models.

<p align="center"><img src="docs/screenshots/desktop-animation-typed.gif" width="460" alt="Animation: words pop in while you speak, then the text is typed with bubbles"></p>

**Typing animation**: words pop in one by one as you speak, and when the text is typed it lands with bubbles rising from the pill.

<p align="center"><img src="docs/screenshots/desktop-animation-learned.gif" width="520" alt="Animation: learning a correction"></p>

**Learning animation**: fix a word after it was typed and the pill says "Learning your correction", then "Added to dictionary" with bubbles and an Undo button.

<p align="center"><img src="docs/screenshots/desktop-learned.png" width="460" alt="The learning pop-up in dark and light"></p>

**Learns from your fixes**: change "cloud" to "Claude" after it was typed and `cloud → Claude` is added to your dictionary (dark above, light below).

<p align="center"><img src="docs/screenshots/desktop-settings-sounds.png" width="420" alt="Sounds and learning settings"></p>

**Sounds and learning**: switch the sounds (start, stop, typed, learned, error) and learning from corrections on or off.

<p align="center"><img src="docs/screenshots/desktop-settings-dictionary.png" width="420" alt="Dictionary settings"></p>

**Dictionary**: learned and hand-added words, each removable, with a form to add your own "heard as" spelling.

## What it does

| | |
|---|---|
| ✨ **One-tap AI** | Fix, Rephrase, Detail, Shorten, Tone, Translate, Reply, Ask — on the selection or the whole field |
| ⚡ **Inline triggers** | Type `pls send report tmrw /fix␣` or `good morning /tr:ta␣` and the text is rewritten in place |
| 🧩 **Your own shortcuts** | Custom prompts with their own emoji, keyword, provider, model and temperature; import/export as JSON |
| 👀 **Preview first** | Results stream into a preview: Accept, Retry, Copy or Cancel, then a 5-second Undo |
| 🔤 **Word suggestions** | English completions above the keys as you type, with a pop-up letter on every key press; ‹ brings back the AI buttons. Nothing you type is learned or saved |
| 🎙️ **AI dictation** | Tap or hold 🎤 and speak: Whisper transcription (OpenAI, Groq or your own endpoint), then your AI provider removes “um”s, keeps your self-corrections' final wording and writes it in the right style for the app (casual in chats, formal in email). Personal dictionary, voice snippets, templates (notes, meeting notes, to-do, email…) you can re-apply to the same words, and voice edits of selected text. Works without a key through the phone's recogniser. See [the research](docs/research-ai-dictation.md) |
| 😊 **Emoji, 📋 clipboard** | Emoji panel, in-memory clipboard history (API keys and passwords are masked, never kept) |
| 🔒 **Private by design** | Text leaves the phone only when you tap an action, straight to *your* provider over HTTPS. Never from password, PIN or incognito fields, or apps you block. No Typosaurus server, no logs |
| 🪶 **Small and fast** | 3.3 MB release APK, opens in ~0.4 s; Inter typeface bundled as a 100 KB variable font |

## Desktop (Mac, Windows, Linux)

**Typosaurus Voice**: hold ⌃⌥ anywhere, speak, release, and polished text is typed into the focused app. A small
pill with a live waveform shows while you talk; hover it to see the words so far and switch tone or format
(notes, email, to-do…) on the fly. Add ⇧ for Formal, ⌘ to edit selected text by voice. Same engine and keys as the
keyboard. It runs on **Mac, Windows and Linux** (keys shown as ⌃⌥⇧⌘ or Ctrl/Alt/Shift/Win; the hotkeys are yours to
change, and everyone enters their own API keys). By default it is automatic: hold, speak, let go, and the text is transcribed, polished by your AI and typed
for you (tone follows the app you are in). Tap the hotkey twice quickly to open a dialog where you can change the tone,
ask the AI a question, or edit by voice. It has soft sounds for start, stop and typed text, animated words and bubbles, and it **learns from your
corrections**: fix "cloud" to "Claude" after it was typed and the word goes into your dictionary. Pick one of nine
colour palettes (each with a dark and a light version) in its Settings; the default is the Android keyboard's light
theme, and the app uses the DM Sans font (the Android keyboard keeps Inter and its own theme).
See [desktop/](desktop/README.md).

### Downloads, signing and privacy (Windows)

Windows installers (`.exe`, `.msi`) are built by [GitHub Actions](.github/workflows/desktop-windows.yml) from this
repository, published with SHA-256 checksums and a signed build attestation
(`gh attestation verify <file> --repo Akash-Gunasekar/typosaurus`). **Code signing:** we have applied for free code
signing from [SignPath Foundation](https://signpath.org/foundation); until it is approved the installers are unsigned, so
Windows SmartScreen may warn about them ([how to check a download](desktop/README.md#is-the-download-safe-the-dangerous-file-warning)).
Privacy: see [PRIVACY.md](PRIVACY.md).

## Install (Android)

**Easiest:** download the signed APK from the [latest release](https://github.com/Akash-Gunasekar/typosaurus/releases/latest) — step-by-step in [downloads/android](downloads/android/).

To build it yourself instead:

Requires JDK 17+ and the Android SDK (compileSdk 35).

```bash
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk (~3.4 MB)
adb install -r app/build/outputs/apk/release/app-release.apk
```

Open **Typosaurus**: setup walks through enabling the keyboard, selecting it, the privacy notice and adding a key.
Without the Play upload key, local release builds are signed with the debug key — fine for testing, never upload them.



## iOS

The shared Kotlin core (prompts, provider adapters, retries, triggers) is compiled into a `TyposaurusCore`
framework and used by a SwiftUI app and keyboard extension in [`ios/`](ios). Building needs a Mac with Xcode 16+:

```bash
brew install xcodegen
cd ios && xcodegen && open Typosaurus.xcodeproj
```

Set your team under *Signing*, run the **Typosaurus** scheme, then on the iPhone: *Settings › General › Keyboard ›
Keyboards › Add New Keyboard › Typosaurus* and turn on **Allow Full Access** (needed to reach the AI provider).
The app stores keys in a shared Keychain group and settings in an App Group, in the same JSON format as Android.

iOS keyboards can't use the microphone or read other apps' text beyond the current field, so voice typing and
clipboard history are Android-only; iOS has the toolbar, all AI shortcuts, inline triggers, preview, Accept and Undo.

## Repository layout

```
typosaurus/
├── app/            Android keyboard and settings app (Jetpack Compose)
├── core/           Shared Kotlin (JVM + iOS): providers, ActionRunner, dictation pipeline, colour palettes
│   └── src/        commonMain · jvmMain (OkHttp) · iosMain (Darwin) · jvmTest
├── data/           Android storage: settings, Keystore-encrypted API keys, model cache, local metrics
├── desktop/        Typosaurus Voice for Mac / Windows / Linux (Compose Desktop)
├── ios/            SwiftUI app + keyboard extension (Shared · Typosaurus · TyposaurusKeyboard)
├── branding/       Logo, store icon, GitHub banner, app artwork, Inter font licence
├── docs/
│   ├── research-ai-dictation.md    Wispr Flow / Granola research and design notes
│   └── screenshots/                Images used in this README
├── downloads/      Install guides for Android and iOS (the APK is published on Releases, not committed)
├── promo/          Promo video sources (HTML + narration) and the rendered videos
├── gradle/         Version catalog and wrapper
└── .github/workflows/ci.yml        Build, test, sign and release
```

## How it works

```mermaid
flowchart TB
    app(["📱 Any app · text field"])
    kb["⌨️ Typosaurus keyboard<br/>Android · Compose<br/>iOS · SwiftUI"]
    prompts[/"📝 Prompt templates<br/>+ your shortcuts"/]
    trig[/"⚡ Trigger parser<br/>text /fix␣"/]
    keys[("🔐 Your API key<br/>Keystore · Keychain")]
    runner{{"🧠 ActionRunner<br/>shared Kotlin core"}}
    route{"Provider router"}
    oa[["OpenAI · Groq<br/>OpenRouter · Ollama"]]
    an[["Anthropic<br/>Claude"]]

    app -- "selection or field" --> kb
    kb -- "tap ✨ or type /fix␣" --> runner
    prompts --> runner
    trig --> runner
    keys -. "read only for the request" .-> runner
    runner -- "HTTPS · retry · fallback" --> route
    route --> oa
    route --> an
    oa -. "streamed result" .-> kb
    an -. "streamed result" .-> kb
    kb -- "Accept · Undo" --> app

    classDef ink fill:#2C3E50,stroke:#4A90E2,color:#F5F7FA,stroke-width:2px
    classDef blue fill:#4A90E2,stroke:#2C3E50,color:#FFFFFF,stroke-width:2px
    classDef soft fill:#E9EEF4,stroke:#4A90E2,color:#2C3E50
    class app,oa,an ink
    class kb,runner blue
    class prompts,trig,keys,route soft
```

| Module | What | Platforms |
|---|---|---|
| `:core` | Providers (OpenAI-compatible + Anthropic, SSE streaming, retry/fallback), prompt rendering, trigger parser, `ActionRunner` state machine, local metrics, `Assistant` facade for iOS | Kotlin Multiplatform: JVM/Android (OkHttp) and iOS (NSURLSession via Ktor Darwin) |
| `:data` | DataStore settings, Android Keystore-encrypted API keys, 24 h model cache, local usage metrics | Android |
| `:app` | Keyboard service, Compose keyboard (toolbar, emoji, clipboard, voice, preview), settings app, `PROCESS_TEXT` "Typosaurus Fix" menu | Android |
| `desktop/` | Typosaurus Voice: global hotkey, live waveform overlay, settings (Compose Desktop, reuses `:core`) | macOS, Windows, Linux (JVM 17+) |
| `ios/` | SwiftUI setup app + keyboard extension using `TyposaurusCore` | iOS 16+ |

## Development

```bash
./gradlew -PcoreOnly=true :core:jvmTest   # shared core only — no Android SDK needed
./gradlew lintDebug :core:jvmTest :data:testDebugUnitTest :app:testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest       # emulator/device: IME registration smoke test
```

CI (GitHub Actions) runs lint and all unit tests, a dependency vulnerability scan, an emulator test, and a macOS job
that compiles the shared core for iOS and builds the app and keyboard extension for the simulator.

### Design decisions

- **Prompt-injection hardening:** user text is wrapped in `<text>…</text>` and prompts say to treat it as data.
- **Retries never happen after text has streamed** (no duplicated output): one retry (429 honours `Retry-After` up to 5 s, 5xx after 1 s), then the optional fallback provider.
- **Auto-apply falls back to preview** when a result is over 2× the input or was cut off by the token limit.
- **Per-model parameters:** Claude models never get `temperature`; OpenAI reasoning models (`o*`, `gpt-5`, `gpt-6`) get `max_completion_tokens` and no temperature. Override per model in *Settings › Providers › Advanced*.
- **Inline triggers** only fire when the token starts the text or follows whitespace, so `example.com/fix ` is safe.
- Plain `http://` is allowed only for `localhost`, `127.0.0.1` and `10.0.2.2` (local Ollama).

## License

[MIT](LICENSE) © 2026 Akash Gunasekar. The bundled Inter typeface is under the [SIL Open Font License](branding/Inter-OFL.txt).

---

<p align="center">Made with ❤️ by <b>Akash Gunasekar</b></p>
