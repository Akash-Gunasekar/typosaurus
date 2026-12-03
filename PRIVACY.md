# Privacy

Typosaurus (the Android keyboard and the Typosaurus Voice desktop app) has **no server, no account, no analytics and no
tracking**. The developers receive nothing from your use of it.

## What leaves your device

Only what is needed for the AI features you switch on, and only to the provider you chose and entered your own API key for
(for example OpenAI, Anthropic, Groq, OpenRouter, Ollama Cloud or a custom endpoint):

- **Voice typing:** a short audio clip of your speech goes to the transcription provider you chose.
- **AI polish, ask and edit:** the transcript (and, for edit, the selected text) goes to the AI provider you chose. The
  name of the app you are typing in is never sent, only a general category such as "email" or "chat".

Each provider's own privacy policy applies to what they receive. Audio is dropped from memory once transcribed and is not
written to disk by Typosaurus.

## What is stored on your device

- Settings, your personal dictionary, snippets and learned corrections.
- Your API keys: encrypted with Windows DPAPI (Windows), the macOS Keychain (Mac), or a file only your user can read
  (Linux). Keys are sent only to the provider they belong to.

You can delete all of it by uninstalling the app and removing its settings folder.

## Questions

Open an issue at <https://github.com/Akash-Gunasekar/typosaurus/issues>.
