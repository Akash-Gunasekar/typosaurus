# AI dictation research: Wispr Flow and Granola → Typosaurus

Goal: make Typosaurus's 🎤 as good as Wispr Flow's dictation, and borrow the best of Granola's
"your words in, a structured note out" idea, without giving up Typosaurus's rules: bring your own key,
no Typosaurus server, nothing stored, off in password/incognito fields.

## What the two products do

### Wispr Flow (voice → polished text, in any app)

| Feature | What it does | Source |
|---|---|---|
| **Auto-edit** | Removes "um/uh", false starts and stutters; keeps only the final wording after a self-correction; adds punctuation and formatting | [Wispr features](https://wisprflow.ai/features), [docs](https://docs.wisprflow.ai/articles/2772472373-what-is-flow) |
| **Styles by context** | Different tone per kind of app: personal messages, work messages, email, everything else; formal → very casual | [Zapier review](https://zapier.com/blog/wispr-flow/) |
| **Personal dictionary** | Names and jargon spelled right; learns from corrections; shareable in teams | [Wispr features](https://wisprflow.ai/features) |
| **Snippets** | Say a cue, a pre-written block of text is pasted | [Wispr features](https://wisprflow.ai/features) |
| **Command Mode** | Edit text by voice ("make this shorter"), using the selected text. Documented for Mac/Windows | [How to use Command Mode](https://docs.wisprflow.ai/articles/4816967992-how-to-use-command-mode) |
| **Hands-free + push to talk** | Tap the bubble to lock hands-free, or hold and release. On Android it is a floating bubble over any keyboard | [Hands-free](https://docs.wisprflow.ai/articles/6391241694-use-flow-hands-free), [9to5Google](https://9to5google.com/2026/02/23/flow-dramatically-improves-android-voice-typing-without-replacing-gboard/) |
| **Whisper mode** | Works when you speak very quietly | [Wispr features](https://wisprflow.ai/features) |
| **100+ languages** | Automatic detection, mixed languages | [Wispr features](https://wisprflow.ai/features) |
| Privacy | Cloud transcription (no offline mode); "Privacy Mode" controls whether audio/transcripts are kept for training | [tl;dv review](https://tldv.io/blog/wisprflow/) |

How it is built, as far as is public: speech recognition followed by a fine-tuned language model that
rewrites the transcript using context (app, selected text). It is a pipeline, not one model.

### Granola (meeting notes you shape)

| Feature | What it does | Source |
|---|---|---|
| **Your notes + the transcript → enhanced notes** | You jot a few bullets; the AI merges them with the transcript | [Granola blog](https://www.granola.ai/blog/what-is-an-ai-notepad), [TechCrunch](https://techcrunch.com/2024/05/22/granola-debuts-an-ai-notepad-for-meetings) |
| **Templates** | 29+ structures (1-on-1, sales call, stand-up…) re-applied to the same transcript | [Zapier review](https://www.zapier.com/blog/granola-ai) |
| **Recipes** | Saved prompts: follow-up email, action items | [Granola docs](https://docs.granola.ai/llms-full.txt) |
| **Chat with your notes** | Ask questions across meetings | [Granola docs](https://docs.granola.ai/help-center/getting-more-from-your-notes/chatting-with-your-meetings.md) |
| **No bot, audio not kept** | Captures device audio; audio is deleted after transcription, only the transcript persists | [Granola privacy FAQ](https://docs.granola.ai/help-center/consent-security-privacy/security-privacy-data-faqs) |
| Folders, sharing, integrations | Team features | [Granola docs](https://docs.granola.ai/help-center/sharing/sharing-notes.md) |

## What fits a keyboard, and what does not

| Idea | Decision | Why |
|---|---|---|
| Auto-edit (fillers, self-corrections, punctuation) | **Built** | Core of what makes Flow feel good; works with any LLM the user already configured |
| Styles by app category | **Built** | Easy and valuable: the keyboard already knows the host app. Only the category is sent, never the app name |
| Personal dictionary | **Built** (manual) | Used three ways: transcription hint, exact replacements, spellings the AI must keep. Auto-learning from corrections is not possible: a keyboard cannot see edits made after the text is committed |
| Snippets | **Built** | Expanded on the phone. The AI only sees placeholders, so private text (addresses, links) never leaves the phone |
| Command Mode | **Built** as "Voice edit" | Select text, speak the change; runs through the existing shortcut runner, so preview / accept / retry / undo come for free |
| Push to talk + tap-to-toggle | **Built** | One mic button supports both; auto-stop on silence |
| Whisper mode | **Built** as "Quiet-voice boost" | Gain normalisation before upload |
| 100+ languages | **Built** via Whisper auto-detect, or a language hint | |
| Granola templates | **Built** as voice templates | Dictation, Notes, Meeting notes, To-do, Email, Message, Summary. Pick while recording, or re-shape the same transcript afterwards without speaking again |
| Granola "audio deleted after processing" | **Built** | Audio exists only in memory until transcribed; kept only if an upload fails, so Retry doesn't need re-speaking |
| Offline / free path | **Kept** | The phone's recogniser still works without any key; "As spoken" style needs no AI |
| Meeting capture (system audio, long recordings) | **Not built** | Android keyboards cannot capture other apps' audio; a different product |
| Chat over history, folders, sharing, team dictionary | **Not built** | Needs storage and accounts; conflicts with "no server, nothing stored" |
| Floating bubble over other keyboards | **Not built** | Typosaurus is the keyboard; the mic lives in its toolbar |
| Streaming (words appear while speaking) | **Later** | Needs a realtime API; adds cost and a second code path. The phone engine does show live words |

## How it works

```
 🎤 tap / hold ──► AudioRecorder (16 kHz mono, memory only)
                     │  stops on tap, silence (Endpointer) or time limit
                     ▼
            trim silence · quiet-voice boost · WAV
                     │
                     ▼  POST /audio/transcriptions  (OpenAI · Groq · custom Whisper endpoint)
                raw transcript   ◄── vocabulary hint from the personal dictionary
                     │
                     ▼  on the phone: dictionary fixes · filler/stutter removal · spoken "new line" · snippets → [[S1]]
                     │
                     ▼  your AI provider (optional): style for this kind of app + template
                polished text ──► snippets restored ──► typed into the field
                     │
                     ▼  bar above the keys: Undo · As spoken · other templates (re-shape, no re-recording)
```

Selected text + 🎤 → the speech becomes an instruction ("make it shorter") and the normal Preview panel appears.

### Failure behaviour

Dictated words are never lost. If the AI step fails, times out, drops a snippet placeholder or rambles, the
phone's own clean-up is typed instead, with a one-line notice and a **Retry AI** chip. If the upload fails,
the audio stays in memory so **Retry** sends it again.

### Privacy

* Audio goes only to the transcription provider the user chose, over HTTPS, and is dropped from memory after use.
* Text goes only to the AI provider the user chose; snippet contents never do.
* Off in password and incognito fields. In apps the user blocked, AI is off and only phone-side clean-up runs.
* The text before the cursor is sent only if the user turns on "Use text before the cursor".
* Metrics record provider, model, timing and error kind only, as for shortcuts.
* The privacy notice (onboarding and Settings › Privacy) now says that speech is sent when AI voice typing is used.

## Code map

| Piece | File |
|---|---|
| Audio helpers, WAV, silence detection | `core/.../dictation/Pcm.kt` |
| Speech-to-text client | `core/.../provider/Transcriber.kt` (+ multipart upload in `OkHttpEngine`) |
| Local clean-up (fillers, stutters, spoken commands) | `core/.../dictation/SpokenText.kt` |
| Dictionary, snippets | `core/.../dictation/PersonalDictionary.kt`, `Snippets.kt` |
| Styles, app categories, templates, prompts | `Styles.kt`, `VoiceTemplates.kt`, `DictationPrompts.kt` |
| Transcribe → polish pipeline | `core/.../dictation/DictationPipeline.kt` |
| Settings | `core/.../dictation/DictationSettings.kt` (inside `AppSettings.dictation`) |
| Recorder, controller (Android) | `app/.../ime/AudioRecorder.kt`, `DictationController.kt` |
| Voice panel, bar, push-to-talk mic | `ime/ui/Panels.kt`, `KeyboardScreen.kt` |
| Settings › Voice | `settings/screens/VoiceScreen.kt` |

Provider notes: OpenAI (`gpt-4o-mini-transcribe`, `gpt-4o-transcribe`, `whisper-1`) and Groq
(`whisper-large-v3-turbo`, `whisper-large-v3`) both expose `POST {base}/audio/transcriptions`. Anthropic,
OpenRouter and Ollama have no such endpoint and are used only for the polish step. Verify model names
against each provider's docs before a release.

## Follow-ups from first use

### Listening that doesn't stop on its own
* Android's `SpeechRecognizer` ends a session at the first pause. `VoiceInput` now restarts it through pauses,
  keeps everything said, and types it all only when the user taps ■. Cancel discards. A fatal error (network,
  permission) keeps and types what was already heard.
* AI dictation records continuously. Silence auto-stop is **off by default** (Settings › Voice › "Never");
  the user can still choose 3 / 5 / 10 s. The safety limit is 10 minutes.
* The phone recogniser may beep when a session restarts on some devices; AI dictation records in one go and does not.

### Accuracy
* With no transcription key (for example only an Anthropic key, which has no speech endpoint) Auto uses the phone's
  recogniser. The panel now says so and links to Settings › Voice.
* The language setting and the personal dictionary now also guide the phone's recogniser (language, recognition
  biasing strings on Android 13+, and picking the guess that contains the user's own terms).
* Best accuracy: Groq `whisper-large-v3` (or OpenAI `gpt-4o-transcribe`), the language set explicitly, names in the dictionary.

### Banking apps and "third-party keyboard" warnings
Banking apps warn when a non-system keyboard is the active one, because a keyboard can see what is typed. That
check is the bank's own security control; Typosaurus does not hide or work around it, and should not. The
right approach is to use the phone's own keyboard in those apps:
* **Hand-over** (Settings › Privacy › "Use my other keyboard in banking apps and password fields", on by default):
  in password fields and in blocked apps Typosaurus switches to the previously used keyboard. A starter list of
  banking/payment apps is blocked by default; add more under Privacy. If the user picks Typosaurus again in the
  same app within two minutes it stays.
* A ⌨ button next to the "AI is off" notice switches to the other keyboard (or opens the system picker).
* Because the warning appears when the app opens, the most reliable setup is to keep the phone's keyboard as the
  default and pick Typosaurus from the keyboard switcher only where wanted.

## Desktop hotkey app

Wispr Flow and Granola both live on the desktop around a global hotkey and a small floating indicator. The desktop
app (`desktop/`) brings the same ideas on top of the shared `core/`:

| Idea | In Typosaurus Voice |
|---|---|
| Hold to talk, tap to lock hands-free | `ChordTracker`: hold ⌃⌥; a quick tap locks; Esc cancels; accidental chords cancel |
| Live waveform | A pill at the bottom of the screen; the bars scroll with the voice |
| Hover to see what was heard | The pill expands into a card with the recognised text, updated at every pause |
| Different tone or feature per hotkey | Add ⇧ while holding for Formal, ⌘ for voice edit; or hover and pick Tone / Format |
| Context-aware style | The frontmost app's bundle id picks casual (Messages), formal (Mail), natural (elsewhere) |
| Edit selected text by voice (Command Mode) | ⌃⌥⌘: copies the selection, applies the spoken instruction, pastes the result |
| Templates (Granola) | Format chips: Notes, Meeting notes, To-do, Email, Message, Summary |
| Dictionary that learns | When you fix a word after it was typed (say "cloud" to "Claude") the app notices and adds `cloud => Claude` to the dictionary, with a pop-up and Undo. The desktop reads the focused text box through macOS accessibility; a keyboard could read its input connection the same way |
| Audio and motion feedback | Short synthesized blips for start / stop / typed / learned / error; words pop in one by one, bubbles rise when text is typed |

Live text without a streaming API: `Segmenter` cuts speech at pauses and each piece is transcribed immediately, with
the previous text passed as context. Short pieces that are one of Whisper's stock hallucinations
("Thanks for watching!") are dropped. At the end only the last piece is left to wait for.
