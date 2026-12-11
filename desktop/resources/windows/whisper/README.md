The Windows installer ships the built-in speech engine from this folder: whisper.cpp's `whisper-server` and the
Whisper `ggml-base.bin` model. They are not stored in git; `bash desktop/scripts/fetch-whisper.sh` downloads them
(checksums pinned). See [docs/local-speech-to-text.md](../../../../docs/local-speech-to-text.md).
