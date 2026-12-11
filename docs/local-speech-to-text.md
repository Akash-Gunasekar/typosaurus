# Local speech-to-text (offline, no API key)

Typosaurus Voice turns speech into text in two steps:

1. **Speech-to-text (STT):** the recording becomes words. This guide is about this step.
2. **AI polish (optional):** your AI provider removes "um"s and fixes punctuation.

Step 1 can run on your own computer. Your voice never leaves it, there is nothing to pay, and no key is needed.

| Way | Effort | When to use it |
|---|---|---|
| [A. Built-in engine](#a-built-in-engine-windows-installer) | None, on by default | Windows installer 1.3.0 or later |
| [B. Your own local server](#b-your-own-local-server) | About 10 minutes | macOS or Linux, the jar, another model, or a GPU |
| [C. A cloud provider](#c-cloud-providers) | Paste a key | Best accuracy, any computer |

---

## A. Built-in engine (Windows installer)

From version 1.3.0, the Windows installer includes:
- [whisper.cpp](https://github.com/ggml-org/whisper.cpp)'s `whisper-server`, CPU build, MIT licence.
- The Whisper **base** model (`ggml-base.bin`, 141 MB, multilingual, MIT licence).

**To use it**
1. Install Typosaurus Voice and start it. It lives in the tray next to the clock.
2. Right-click the tray icon → **Settings… → General → Speech recognition**.
3. Make sure **Recognize speech on this computer** is on. It is on by default.
4. Click into any text box, hold **Ctrl + Win**, speak, and let go.

That's all: no provider, address or key is needed for this step.

**How it works**
- The app starts `whisper-server` in the background when it starts, so the model is loaded before your first dictation.
- The server listens only on this computer, at `http://127.0.0.1:8178`.
- If a server is already answering on that port, for example after the app was force-closed, the app reuses it.
- Quitting from the tray menu stops the server.
- Server output goes to `%APPDATA%\Typosaurus\whisper-server.log`.
- The files are in `%LOCALAPPDATA%\Typosaurus Voice\app\resources\whisper`.

**Speed:** on an Intel Core i5-13420H laptop (no graphics card), a 7.6-second sentence takes about **1.8 seconds**, plus about 1 second the first time while the model loads. The `small` model was 3 to 6 times slower on the same laptop, so the installer ships `base`.

**To switch it off,** turn off **Recognize speech on this computer**. The provider and model choices for options B and C then appear.

---

## B. Your own local server

Any server that answers like OpenAI's `POST /v1/audio/transcriptions` works. Typosaurus sends:
- multipart `file` (16 kHz mono WAV)
- `model=whisper-1`
- `response_format=json`
- `temperature=0`
- optionally `language` and `prompt`

It reads `text` from the JSON reply.

### B1. whisper.cpp on Windows (what the built-in engine uses)

1. Download `whisper-bin-x64.zip` from the [whisper.cpp releases](https://github.com/ggml-org/whisper.cpp/releases). Release `b5907` has SHA-256 `ecca07b2…db582b`.
2. Download a model from [huggingface.co/ggerganov/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp/tree/main):

   | Model | Size | Notes |
   |---|---|---|
   | `ggml-base.bin` | 141 MB | Fast; good with AI polish switched on |
   | `ggml-small-q5_1.bin` | 181 MB | More accurate, about 3 times slower on CPU |
   | `ggml-small.bin` | 465 MB | Accurate, slow without a GPU |
   | `ggml-*.en.bin` | | English only, slightly better for English |

3. Unzip, then start the server. The `--inference-path` part matters, because Typosaurus calls the OpenAI path:

   ```powershell
   .\Release\whisper-server.exe --host 127.0.0.1 --port 8080 --inference-path /v1/audio/transcriptions -m .\models\ggml-base.bin -l auto -t 4 -bs 1 -bo 1
   ```

   - `-t 4`: four threads. More threads were slower on laptops with efficiency cores.
   - `-bs 1 -bo 1`: greedy decoding, much faster for dictation.
   - `-l auto`: detect the language. Use `-l en` with an `.en` model.

4. Check it from another PowerShell window, using any short WAV recording:

   ```powershell
   curl.exe http://127.0.0.1:8080/v1/audio/transcriptions -F "file=@speech.wav" -F response_format=json
   ```

   You should get back `{"text":" ..."}`.

5. **Start it with Windows (optional).** Save this as `start-whisper-server.vbs` next to `Release\`. Then put a shortcut to it in `shell:startup` (press Win + R and type `shell:startup`).

   ```vb
   Dim dir, shell
   Set shell = CreateObject("WScript.Shell")
   dir = CreateObject("Scripting.FileSystemObject").GetParentFolderName(WScript.ScriptFullName)
   shell.CurrentDirectory = dir
   shell.Run """" & dir & "\Release\whisper-server.exe"" --host 127.0.0.1 --port 8080 " & _
             "--inference-path /v1/audio/transcriptions -m """ & dir & "\models\ggml-base.bin"" " & _
             "-l auto -t 4 -bs 1 -bo 1", 0, False
   ```

### B2. Other servers

- **[Speaches](https://github.com/speaches-ai/speaches)** (formerly faster-whisper-server). Python or Docker; NVIDIA GPUs supported. It may need a model registered under the name `whisper-1`.
- **[LocalAI](https://localai.io/)**. Name the Whisper model `whisper-1` in its config.
- **macOS and Linux:** build whisper.cpp (`cmake -B build && cmake --build build -j`) and run `build/bin/whisper-server` with the same flags.

### B3. Point Typosaurus at it

In **Settings… → General**:
1. **Speech recognition:** turn off **Recognize speech on this computer** (Windows installer only). Then set **Transcription provider** to **Custom (OpenAI-compatible)**.
2. **API keys → Custom (OpenAI-compatible):** set **Address** to `http://127.0.0.1:8080/v1` and click **Save address**. Leave the key empty.
   - Plain `http://` is only accepted for `localhost` and `127.0.0.1`.
   - **Test** says "Reachable. It has no model list…" for a speech-only server. That's expected; dictation still works.

---

## C. Cloud providers

Choose **OpenAI** (`gpt-4o-mini-transcribe`, `gpt-4o-transcribe`, `whisper-1`) or **Groq** (`whisper-large-v3-turbo`, `whisper-large-v3`, with a free tier). Then add the key under **API keys** and click **Save** and **Test**. Anthropic, OpenRouter and Ollama Cloud can polish text, but they can't transcribe speech.

---

## Fully offline

Speech-to-text runs locally with A or B, but **AI polish** still uses the provider under **Polish with**. To stay completely offline, either:
- switch off **Polish what I say** so your words are typed as spoken, or
- run [Ollama](https://ollama.com/) and choose **Custom (OpenAI-compatible)** with address `http://localhost:11434/v1` and a model you've pulled, such as `llama3.2`. This only works if you aren't also using Custom for speech: the two share one address.

---

## Troubleshooting

| What you see | Why | Fix |
|---|---|---|
| "Your microphone is silent…" | The recording was digital silence: the microphone is muted or switched off. | Press the mic-mute key (F4 on many Lenovo/HP laptops; its light goes off), or unmute it in **Settings → System → Sound → Input**. |
| "Didn't catch that — hold the hotkey and speak." | Sound was recorded, but no words were recognized. | Speak closer or longer, choose the right microphone under **Sound → Input**, or try a bigger model. |
| "Couldn't open the microphone" | Windows blocks desktop apps from the microphone. | **Settings → Privacy & security → Microphone →** turn on **Let desktop apps access your microphone**. |
| "Request rejected: File Not Found (/v1/models)" on **Test** (older versions) | Speech-only servers have no model list. | Ignore it, or update to 1.3.0, which explains it. |
| "The built-in speech engine stopped while starting" | Port 8178 is taken, or the files are damaged. | Read `%APPDATA%\Typosaurus\whisper-server.log`, close whatever uses port 8178, or reinstall. |
| The server replies `[BLANK_AUDIO]` | The WAV it received was silent. | Same as the first row. |

**To check the microphone without Typosaurus:** open **Settings → System → Sound → Input**. The volume bar under your microphone should move when you speak.

---

## For developers

- `bash desktop/scripts/fetch-whisper.sh` downloads the engine into `desktop/resources/windows/whisper/`. The files aren't in git, and the release and SHA-256s are pinned in the script. The Windows CI workflow runs it before packaging. Compose's `appResourcesRootDir` puts the folder inside the installed app.
- To use an engine folder from source: set `TYPOSAURUS_WHISPER_DIR=<folder>` and run `./gradlew -PdesktopOnly=true :desktop:run`.
- Code: `desktop/src/main/kotlin/.../LocalSpeech.kt` starts the server, waits until it is ready, reuses a running one, and stops it on quit. It's wired in `Main.kt` (the setting is `DesktopConfig.localSpeech`).
- Tests: `LocalSpeechTest`. The real-engine test runs only when `TYPOSAURUS_WHISPER_DIR` and `TYPOSAURUS_TEST_WAV` are set.
