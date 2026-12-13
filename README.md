# Documentary Video Maker

A native Android documentary video editing application built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, **Media3 ExoPlayer**, **OpenGL ES 2.0**, **MediaCodec**, and **MediaMuxer**.

## Key Features

- **Home Dashboard**: Search, filter (`Recent`, `All Projects`, `Drafts`, `Exported`), sort, storage metrics, project rename/duplicate/delete (preserving exported MP4s), and crash/interrupted export recovery.
- **New Project Creation**: Configure aspect ratio (`16:9`, `9:16`, `1:1`), target resolution (`720p`, `1080p`, `1440p`, `4K UHD`), FPS (`24–60`), image fit mode, and Auto Transition defaults.
- **Image Manager**: Storage Access Framework & Photo Picker multi-import (JPG/JPEG/PNG/WEBP), bounded `LruCache` thumbnail/preview decoding, automatic numbering, sort & manual reordering, duplicate detection, rotate/flip/fit/fill, replace/relink, and full-screen preview.
- **Timestamp Script Manager**: Paste or import `.txt` scripts (`HH:MM:SS - HH:MM:SS | Image N`), microsecond-accurate parsing, full 10-rule validation report (missing images, duplicates, overlaps, gaps, zero-duration, reversed times, invalid syntax), and timeline sync without silently altering user input.
- **Audio Manager**: Import Voiceover & Background Music (MP3/WAV/M4A/AAC), real PCM waveform extraction, preview playback, trim, split at playhead, timeline offset, volume, fade-in/fade-out, mute, and voiceover-vs-video duration alerts.
- **Editing Studio & Timeline**: Real-time preview viewport, playback speed & loop controls, full-screen preview, multi-track timeline (`Images`, `Transitions`, `Voiceover`, `Music`, `Text`) with zoom, lock/unlock, and hide/show track toggles, plus 30-level undo/redo and autosave.
- **Automatic Smart Camera Zoom Engine & All Transitions Auto Engine**: Deterministic 16-image repeating zoom & focus-anchor sequence (`1.00x–1.25x`), single Auto Transition ON/OFF control cycling all 32 transitions via a non-repeating Shuffle Bag, and configurable duration (`0.1s–1.0s`, default `0.5s`).
- **Image Editing & Bilingual Text**: Crop, rotate, flip, brightness, contrast, saturation, warmth, blur, sharpness, opacity, border, shadow, and Hindi (Devanagari) + English Unicode text/title/subtitle overlays.
- **Native MP4 Export Pipeline**: OpenGL ES 2.0 surface rendering -> `MediaCodec` (H.264/H.265) + streaming `AudioMixerEngine` (AAC) -> `MediaMuxer` -> 8-step MP4 verification -> `MediaStore` publishing to `Movies/DocumentaryVideoMaker/`.

## Project Structure

- `app/src/main/java/com/example/data/` — Versioned `@Serializable` project/export models, Room DB/DAOs, DataStore preferences, and `ProjectRepository`.
- `app/src/main/java/com/example/engine/` — `TimestampScriptEngine`, `MediaAssetManager`, `AutomaticSmartCameraZoomEngine`, `AllTransitionsAutoEngine`, `RenderMath`, `EglFrameRenderer`, `AudioMixerEngine`, `EncoderCapabilityChecker`, `Mp4VerifierAndPublisher`, `NativeMp4Exporter`, `ExportForegroundService`, and `TimelineAudioSyncPlayer`.
- `app/src/main/java/com/example/ui/` — Theme/typography, Navigation Compose routes, Home, New Project, Studio (+ 7 workspace panels), Export, Exported Videos Library, and Settings.

## Building & Testing

1. Open in Android Studio or build via Gradle:
   - `./gradlew :app:assembleDebug`
   - `./gradlew :app:testDebugUnitTest`
2. Minimum SDK: Android 7.0 (`minSdk = 24` in Gradle for template compatibility; `MediaStore` `RELATIVE_PATH` and scoped storage target Android 10+ / API 29+).
3. Exported MP4 files are written to `Movies/DocumentaryVideoMaker/`.
