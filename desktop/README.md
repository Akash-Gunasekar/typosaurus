# Typosaurus Voice — desktop

Hold a hotkey, speak, let go: polished text is typed into whatever app has focus. Same engine as the Android
keyboard (`core/`): Whisper transcription (OpenAI / Groq / your own endpoint), AI polish with your provider,
personal dictionary, snippets, per-app tone, templates and voice edits. Bring your own keys; there is no server.

## What it looks like

A small pill appears at the bottom of the screen while you talk. Its waveform scrolls with your voice.
**Hover it** to see the words recognised so far, switch **Tone** (Auto / Casual / Natural / Formal / As spoken) and
**Format** (Dictation / Notes / Meeting notes / To-do / Email / Message / Summary) for this dictation only, and
**Cancel** or **Insert**.

## The dialog: tone, ask, modify

By default nothing needs choosing: hold, speak, let go. The tone is **Auto** (it follows the app you are in), the format
is **Dictation**, and the polished text is typed as soon as it is ready.

When you want more, **tap the hotkey twice quickly** (or just hover the pill while you talk). The card opens and,
after a double tap, stays open while you carry on speaking hands-free:

* **Mode**: Dictate, Formal, or **Edit selection** (select text anywhere, say what to change, and the selection is replaced).
* **Tone**: Auto, Casual, Natural, Formal, or As spoken (no AI at all).
* **Format**: Dictation, Notes, Meeting notes, To-do list, Email, Message, Summary, or **Ask AI**: what you say is treated
  as a question or request and the *answer* is typed ("how do I politely decline this invite?" types the reply).
* **Insert** or **Cancel** with the buttons, or press the hotkey once more to insert and Esc to cancel.

![The dialog opened with a double tap](../docs/screenshots/desktop-dialog.png)

## Sounds and animations

* **Sounds** (Settings › General, on by default): a short rising blip when listening starts, the same two notes
  falling when it ends, a soft "bubble pop" when the text is typed, a little sparkle when a word is learned and two
  low notes for an error. They are made up in code (no audio files), start and end in silence so they never click,
  and the microphone is muted for the length of the start blip so it is never mistaken for speech.
* **Animations**: the pill pops in from the bottom edge and shrinks away; it changes width and content smoothly
  between listening, transcribing, polishing, typed and error; the hover card slides open; every new word **pops in**
  (rising and growing a little, one after another) while you speak; when the text is typed it appears word by word
  and **bubbles rise** from the pill.

![Animation: typing and learning](../docs/screenshots/desktop-animation.gif)

## Learning from your corrections

If the recogniser writes "cloud" when you said "Claude", fix the word in the text box. A moment after you stop
editing, the pill says **Learning your correction**, then **Added to dictionary: cloud → Claude** with an **Undo**
button, and from then on "cloud" becomes "Claude" (and "Claude" is also passed to the speech model as a spelling
hint). Words you add yourself in Settings › Dictionary work the same way.

How it works, and what it will and won't do:

* After text is typed, the app watches the focused text box for up to a minute (macOS accessibility, the same
  permission that typing needs). It compares what it typed with what the box holds around it, in memory.
* It learns **replacements** of one to three words by one to three words that look like a better spelling of the
  old one ("cloud" → "Claude", "type a saurus" → "Typosaurus", "jon" → "John"). Case-only fixes ("claude" →
  "Claude") are kept as a spelling. It ignores rewording ("good" → "excellent"), deleted or added words and
  punctuation, and it waits until you pause for about a second so half-typed words are never learned.
* It never reads password boxes, stops as soon as you move to another field or app, and keeps nothing except the
  learned pair. Turn it off in Settings › General › Learn from my corrections.
* It only works in apps that share their text with the accessibility interface (most native Mac apps and many
  browsers' text fields). Some web and Electron apps don't; there nothing is learned and nothing is shown.
* The rule applies to every future dictation, so "cloud → Claude" would also change a genuine "cloud". Use **Undo**
  in the pop-up, or remove the entry in Settings › Dictionary, if that is not what you want.

## Colours and font

The default look is the **Android keyboard's light theme**: cream background, white cards, charcoal text and a slate-blue
accent (its dark version is charcoal with neon teal). The app starts in **Light** whatever the computer is set to;
Settings › General › **Appearance** switches to Dark or System.

There are ten palettes (Typosaurus, Neon Teal, Deep Emerald, Midnight Indigo, Ocean Cyan, Graphite & Amber, Violet Slate,
Coral on Charcoal, Soft Teal, Classic Blue). Every palette has a **dark** and a **light** version. Contrast is checked by
tests, so text, the accent and buttons stay readable in both modes. The Typosaurus palette uses the Android theme's
colours exactly, except that its light accent is one step deeper than the keyboard's slate blue (the keyboard's
`#4A90E2` is only 2.8:1 on the cream). The palettes live in `core/` and apply to the overlay and the settings window.

The desktop app's font is **DM Sans** (SIL Open Font License, bundled in `src/main/resources/fonts` with its licence),
so it looks the same on every computer. The Android keyboard keeps its own font (Inter) and theme.

## Hotkeys (change them in Settings › Hotkeys & modes)

The keys are shown the way your computer writes them: **⌃⌥⇧⌘** on a Mac, **Ctrl / Alt / Shift / Win** on Windows. The
defaults are different because Ctrl+Alt is AltGr on many Windows keyboards (it would fire while you type `@` or `€`):

| | Mac | Windows |
|---|---|---|
| Dictate | hold **⌃⌥** | hold **Ctrl+Win** |
| Formal | add **⇧** | add **Shift** |
| Edit selection | add **⌘** | add **Alt** |

**Changing the keys:** in Settings › Hotkeys & modes press **Change keys…** next to a mode, hold the keys you want
together and let go; or tick the modifier boxes. It refuses a single key, tells you if another mode already uses the
same keys, and warns about combinations the system uses (on Windows: Ctrl+Alt is AltGr, Ctrl+Shift and Alt+Shift switch
keyboard layouts). Written with the Mac names below:

| Keys | What it does |
|---|---|
| hold **⌃⌥** | Dictate. Release and the text is transcribed, polished by your AI and **typed automatically**. |
| hold **⌃⌥**, add **⇧** | Switch to **Formal** while still holding |
| hold **⌃⌥**, add **⌘** | **Edit selection**: select text anywhere, say what to change ("make it shorter"), release |
| quick **tap** of any of them | Hands-free: keeps listening until you press the keys again |
| quick **double tap** | Opens the **dialog** (the card you get by hovering the pill) and keeps listening hands-free: change the mode, tone or format, or pick **Ask AI**; press the keys once more to insert |
| **Esc** | Cancel; nothing is typed |

Keys must match exactly, and any other key pressed within 0.4 s cancels, so shortcuts like ⌃⌥⌘+arrow never type anything.
The tone follows the app you are in (casual in Messages / WhatsApp, formal in Mail, natural elsewhere).

Text appears live in the hover card as you pause: speech is cut at pauses and each piece is transcribed while you
are still talking, so only the last piece is left to wait for when you let go.

## API keys

**Everyone uses their own keys**; nothing is shared and there is no Typosaurus server. Settings › General › **API keys**
lists every provider (OpenAI, Anthropic (Claude), Groq, OpenRouter, Ollama Cloud, or your own OpenAI-compatible
address). Paste a key, **Save**, then **Test**, which asks the provider for its models and tells you whether the key
works. Speech recognition needs OpenAI, Groq or a custom Whisper endpoint; the AI polish can use any of them.

**No key needed for speech on Windows:** from 1.3.0 the installer includes a built-in Whisper engine
(Settings › General › **Recognize speech on this computer**, on by default): offline, free, and your voice never
leaves the computer. To run your own local server instead, or to use one on macOS/Linux, see
[Local speech-to-text](../docs/local-speech-to-text.md).

Keys are stored by the system, never in the settings file: in the **macOS Keychain**, or on **Windows** encrypted with
DPAPI for your Windows account (only that account can decrypt them). An environment variable such as
`ANTHROPIC_API_KEY`, `OPENAI_API_KEY` or `GROQ_API_KEY` always wins if you prefer that.

## Windows

* **Install:** Java 17 or newer (for example Temurin 17 from adoptium.net), then double-click
  `Typosaurus Voice.bat` (in `desktop/windows/`; keep it next to `typosaurus-voice.jar`), or open a **normal**
  PowerShell in the folder that holds the jar and run `java -jar .\typosaurus-voice.jar`. If the download is called
  `typosaurus-voice.jar.zip`, rename it to end in `.jar`.
* **Permissions:** none for the hotkeys. Allow desktop apps to use the microphone in Settings › Privacy & security ›
  Microphone. Typing into an app that runs as administrator only works if Typosaurus runs as administrator too.
* **Per-app tone:** the app in front is found by its process name and window title, so Slack, Teams, WhatsApp, Outlook
  and web mail (Gmail and others, by their window title in the browser) get the right tone.
* **Learning from corrections:** works in text boxes that Windows UI Automation can read (most native apps, Notepad,
  many browser fields); password boxes are never read.
* **Start when I sign in:** a switch in Settings › General adds a small launcher to your Startup folder.
* One long-lived PowerShell does the Windows-only work (encrypting keys, finding the app in front, reading text boxes),
  so it costs milliseconds, not a second, each time.

## Is the download safe? (the "dangerous file" warning)

Chrome and Windows SmartScreen warn about any `.exe`, `.msi`, `.jar` or `.bat` from a publisher they don't know, because the files are **not code-signed**. Typosaurus Voice is open source and built by GitHub Actions from this repository (`.github/workflows/desktop-windows.yml`), but a warning is expected until a signing certificate is added.

Check what you downloaded before you run it:

- **Checksum** – every build publishes `SHA256SUMS.txt` (on a release it is called `SHA256SUMS-windows.txt`). In PowerShell: `Get-FileHash .\Typosaurus-Voice-<version>.exe -Algorithm SHA256` and compare it with the line for that file. With Git Bash or WSL, in the folder you downloaded to: `sha256sum -c --ignore-missing SHA256SUMS-windows.txt`. (Release v1.1.4 and earlier list names with spaces, so only the PowerShell check works for them.)
- **Provenance** – each file has a signed GitHub attestation proving which commit and workflow built it: `gh attestation verify .\typosaurus-voice.jar --repo Akash-Gunasekar/typosaurus`.
- **Build it yourself** – `./gradlew -PdesktopOnly=true :desktop:packageUberJarForCurrentOS`.

If you trust it, in Chrome choose *Keep*, and in SmartScreen *More info › Run anyway*. The app only talks to the AI provider whose key you saved, and keeps keys encrypted with Windows DPAPI.

### Signing the Windows installer (SignPath Foundation, free for open source)

1. Apply at <https://signpath.org/foundation> (needs a public repository with an OSI licence, which this one has: MIT).
2. In SignPath create a project for this repository and an artifact configuration that signs the `.exe` and `.msi` in the zip; add a release signing policy.
3. In GitHub › Settings › Secrets and variables › Actions add the secret `SIGNPATH_API_TOKEN` and the variables `SIGNPATH_ORGANIZATION_ID`, `SIGNPATH_PROJECT_SLUG` and `SIGNPATH_SIGNING_POLICY_SLUG`.

From then on the workflow signs the installers automatically. The portable `.jar` and `.bat` are not signed.

## Run it

You need JDK 17 or newer (`brew install openjdk@17` on a Mac).

**From the repository** (builds and starts it):

```bash
./gradlew -PdesktopOnly=true :desktop:run
```

**As one jar** (any OS; build it once):

```bash
./gradlew -PdesktopOnly=true -PallPlatforms=true :desktop:packageUberJarForCurrentOS
java -jar "desktop/build/compose/jars/Typosaurus Voice-"*"-1.0.0.jar"
```

**As a Mac app** (run on a Mac):

```bash
./gradlew -PdesktopOnly=true :desktop:packageDmg
```

On first start the Settings window opens: accept the privacy notice, add a **Groq** (or OpenAI) key for speech
recognition, and a key and model for the polish step (for example Anthropic with `claude-haiku-5-5`). You can also
supply keys as environment variables such as `GROQ_API_KEY` or `ANTHROPIC_API_KEY`. Keys are stored in the macOS
Keychain (elsewhere in a file only you can read), never in the settings file.

### macOS permissions

macOS asks for these for the app that launches Java (Terminal, your IDE, or the packaged app):

1. **Input Monitoring**: to see the hotkey. Restart the app after allowing it.
2. **Accessibility**: to type (it pastes with ⌘V and puts your clipboard back).
3. **Microphone**.

Settings › General has buttons that open each pane. Without Input Monitoring the hotkeys do nothing; the Settings
window says so.

## How it is built

```
hotkey (JNativeHook) → ChordTracker (pure state machine) → DictationSession
   mic (javax.sound, 16 kHz) → Segmenter (cut at pauses) → Whisper-compatible API → live text
   at the end: dictionary · filler words · snippets → your AI provider (tone, template) → paste into the app
```

* `Hotkeys.kt`: hotkey modes and the tested `ChordTracker` (hold, tap-to-lock, upgrade, accident, Esc).
* `Session.kt`: one dictation; the overlay's state.
* `Overlay.kt`: the pill and hover card (Compose Desktop). `SettingsWindow.kt`: settings.
* `System.kt`: microphone, paste / copy-selection, frontmost app, macOS permission links.
* `Config.kt`: settings JSON and the key stores.
* `Sounds.kt`: the synthesized cues. `Learning.kt`: the correction watcher and the dictionary pop-up.
  The comparison itself (`Corrections`, `InsertedRegion`) is in `core/` and is unit-tested.
* Shared logic lives in `core/` (`Segmenter`, `DictationPipeline`, `SpokenText`, …) and is covered by its tests.

For demos on a machine without a microphone set `TYPOSAURUS_DEMO_MIC=1` (a synthetic voice).

## Not done yet

Re-shaping text after it has been typed (use ⌘Z, then dictate again with another Format), rebinding keys by pressing
them (choose modifiers in Settings instead), Windows/Linux frontmost-app detection (tone then follows "everything
else"), word-by-word streaming (text appears per phrase, at pauses), and signed/notarised Mac builds.
