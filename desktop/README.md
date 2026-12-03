# Typosaurus Voice — desktop

Hold a hotkey, speak, let go: polished text is typed into whatever app has focus. Same engine as the Android
keyboard (`core/`): Whisper transcription (OpenAI / Groq / your own endpoint), AI polish with your provider,
personal dictionary, snippets, per-app tone, templates and voice edits. Bring your own keys; there is no server.

## What it looks like

A small pill appears at the bottom of the screen while you talk. Its waveform scrolls with your voice.
**Hover it** to see the words recognised so far, switch **Tone** (Auto / Casual / Natural / Formal / As spoken) and
**Format** (Dictation / Notes / Meeting notes / To-do / Email / Message / Summary) for this dictation only, and
**Cancel** or **Insert**.

## Colours

Settings › General › **Appearance** has nine palettes (Neon Teal, Deep Emerald, Midnight Indigo, Ocean Cyan,
Graphite & Amber, Violet Slate, Coral on Charcoal, Soft Teal, Classic Blue). Every palette has a **dark** and a
**light** version, and **System / Light / Dark** chooses between them (System follows the computer). Contrast is
checked by tests, so text, the accent and buttons stay readable in both modes. The palettes live in `core/` and
apply to the overlay and the settings window; the Android keyboard keeps its own theme.

![Desktop settings](../docs/screenshots/desktop-settings.png)

## Hotkeys (change them in Settings › Hotkeys & modes)

| Keys | What it does |
|---|---|
| hold **⌃⌥** | Dictate. Release to type. |
| hold **⌃⌥**, add **⇧** | Switch to **Formal** while still holding |
| hold **⌃⌥**, add **⌘** | **Edit selection**: select text anywhere, say what to change ("make it shorter"), release |
| quick **tap** of any of them | Hands-free: keeps listening until you press the keys again |
| **Esc** | Cancel; nothing is typed |

Keys must match exactly, and any other key pressed within 0.4 s cancels, so shortcuts like ⌃⌥⌘+arrow never type anything.
The tone follows the app you are in (casual in Messages / WhatsApp, formal in Mail, natural elsewhere).

Text appears live in the hover card as you pause: speech is cut at pauses and each piece is transcribed while you
are still talking, so only the last piece is left to wait for when you let go.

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
* Shared logic lives in `core/` (`Segmenter`, `DictationPipeline`, `SpokenText`, …) and is covered by its tests.

For demos on a machine without a microphone set `TYPOSAURUS_DEMO_MIC=1` (a synthetic voice).

## Not done yet

Re-shaping text after it has been typed (use ⌘Z, then dictate again with another Format), rebinding keys by pressing
them (choose modifiers in Settings instead), Windows/Linux frontmost-app detection (tone then follows "everything
else"), word-by-word streaming (text appears per phrase, at pauses), and signed/notarised Mac builds.
