# Product Specification — Offline AI Audio & Video Noise Remover (`Product.md`)

> **Companion Technical Spec:** See [`Denoise.md`](./Denoise.md) for the AI model selection, runtime startup gate (LiteRT vs. ONNX Runtime), DSP chain, and performance targets.
> **Audience:** Coding agent (e.g., Claude Code) + Android developer building v1.

---

## 1. Product Positioning

An **offline-first, privacy-friendly Android app** that removes heavy background noise (fans, wind, trains, traffic, street chaos) from recorded or imported **audio and video** files, bundled with fast, zero-bloat utility tools (Trim, Smart Volume Booster, Audio Extraction, Voice Presets) powered by the same local media pipeline.

* **Core Promise:** Works 100% offline (no uploads, no subscriptions required for local processing), fast on budget-to-flagship Android phones, and preserves the user's real voice without AI hallucinations.

---

## 2. Core Features (v1 Must-Have)

1. **AI Audio & Video Noise Removal**
   * Import any common audio (`WAV`, `MP3`, `M4A`, `AAC`, `OGG`, `OPUS` / WhatsApp voice notes) or video (`MP4`, `MOV`, `MKV`, `WEBM`).
   * Clean voice at native **48 kHz** using the engine defined in [`Denoise.md`](./Denoise.md).
   * For videos, keep original video stream untouched (zero re-encoding, fast export, original resolution/FPS/rotation preserved).
2. **Built-in 48 kHz Voice Recorder**
   * Record directly inside the app with live level meter / waveform → one-tap clean immediately after stopping.
3. **Instant Before / After (A/B) Comparison Player**
   * Synchronized playback toggle (**Original** vs. **Cleaned**) at the exact same timestamp so users can immediately hear the noise removal difference before exporting.
4. **Noise Reduction Strength Slider (`0%–100%`)**
   * Real-time or quick wet/dry blend between original (HPF-aligned) and denoised audio so users can dial back over-processing for natural room ambience.
5. **Android Share-Sheet & "Open With" Integration (`ACTION_SEND` / `ACTION_VIEW`)**
   * Users can share voice notes (WhatsApp, Telegram, Voice Recorder) or videos (Gallery, Camera) straight into the app to denoise.
6. **Background Processing with Progress & Cancel**
   * Foreground `WorkManager` / Service notification with accurate progress bar (`0–100%`), ETA, and safe cancellation so long videos don't get killed when the user switches apps.

---

## 3. Side Features (High-Value, ~0 MB Extra APK Cost)

All of these reuse the exact media & PCM DSP pipeline already built for denoising—no extra ML models or heavy third-party libraries required.

### 3.1 Audio & Video Trim
* **User Flow:** Interactive timeline / waveform trim handles (`startMs` to `endMs`) usable either **before** denoising (saves AI processing time by only cleaning the kept segment) or as a standalone quick tool.
* **Engineering Contract:**
  * Pass optional `trimRangeUs: LongRange?` into `MediaAudioExtractor` and `VideoAudioRemuxer`.
  * Audio: sample-accurate trim.
  * Video: keyframe-aligned start (`SEEK_TO_PREVIOUS_SYNC`) with zero video re-encoding (stream copy).

### 3.2 Smart Volume Booster (Anti-Clipping)
* **User Flow:** Gain boost slider (`100%` to `300%`, i.e., `0 dB` to `+15 dB`) usable both after denoising and as a standalone side tool for quiet recordings.
* **Engineering Contract:**
  * Runs in the existing 48 kHz float32 Post-DSP chain.
  * **Mandatory soft limiter / true-peak ceiling at `-1 dBFS`** so boosting quiet voices never produces harsh digital clipping/distortion.

### 3.3 Extract Clean Audio from Video (`MP4 → M4A / WAV`)
* **User Flow:** One-tap **"Export Audio Only"** option when importing a video (denoised or raw).
* **Engineering Contract:** Literally skips the `VideoAudioRemuxer` video-track copy step and writes only the encoded `M4A (AAC)` or `WAV` output.

### 3.4 One-Tap Voice Presets (Pure DSP, 0 MB)
Applied in the Post-DSP chain (toggleable during A/B preview or export):
* **Clean Natural (Default):** AI denoising + 80 Hz pre-HPF only.
* **Podcast / Studio:** Gentle presence boost (`+2.5 dB` around `3–5 kHz`) + soft dynamics compressor + `-16 LUFS` loudness normalization.
* **Warm Voice:** Mild low-mid warmth (`+2 dB` @ `200 Hz`) + gentle de-harshing.
* **Loud & Clear:** Smart volume boost + tighter compression + `-14 LUFS` target for noisy playback environments.

### 3.5 Export Formats & Quick Share
* **Audio formats:** `M4A (AAC, 128–192 kbps, 48 kHz)` for small WhatsApp/social sharing, or `WAV (PCM 16-bit, 48 kHz)` for lossless editing.
* **Video format:** `MP4` (original video stream untouched + 48 kHz AAC cleaned audio).
* Direct **Save to Device** (MediaStore `Music/` or `Movies/`) and **Share** button.

### 3.6 Batch Denoise Queue *(Phase 2 / Fast Follow)*
* Select multiple voice notes or short video clips and queue them sequentially in `WorkManager` with per-file status.

---

## 4. Pipeline Parameter Contract (Connects `Product.md` ↔ `Denoise.md`)

Pass a single immutable request object from UI into the processing engine so core & side features stay unified:

```kotlin
data class ProcessAudioRequest(
    val inputUri: Uri,
    val mediaType: MediaType,               // AUDIO or VIDEO
    val trimRangeUs: LongRange? = null,     // Side feature: Audio/Video Trim
    val denoiseEnabled: Boolean = true,     // False allows standalone Trim / Volume Boost
    val denoiseStrength: Float = 1.0f,      // 0.0f..1.0f wet/dry mix
    val modelTier: ModelTier = ModelTier.DEFAULT, // DEFAULT (DPDFNet2) or PRO (MossFormer2, Option B)
    val highPass80Hz: Boolean = true,       // Pre-DSP wind/train rumble cut
    val volumeBoostDb: Float = 0f,          // Side feature: 0f..15f dB (+ soft limiter @ -1 dBFS)
    val voicePreset: VoicePreset = VoicePreset.NATURAL,
    val exportMode: ExportMode,             // AUDIO_M4A, AUDIO_WAV, VIDEO_MP4_REMUX
)
```

---

## 5. Recommended App Navigation (Simple & Focused)

* **Home Screen:**
  * Primary CTA cards: **Record Audio**, **Import Audio**, **Import Video**.
  * Quick Tool pills (side features): **Trim**, **Volume Booster**, **Video to Audio**.
  * **Recent Cleaned Files** list with quick play/share.
* **Editor / Processing Screen:**
  * Waveform / Video preview + optional Trim handles.
  * Mode selector (if Option B: *Fast* vs *Heavy Noise Pro*) + Strength slider + Voice Preset chips + Volume Boost slider.
  * **Before / After** A/B toggle once processed + **Export / Share** button.
* **Settings:**
  * Offline Model Manager (if Option B: download/delete Pro model, shows device RAM eligibility), default export format, storage cleanup.

---

## 6. Explicit v1 Non-Goals (Do Not Build in v1)

* Multi-track video editing, visual filters, transitions, stickers, or merging videos.
* On-device speech-to-text / auto-captions (adds heavy Whisper/ASR model bloat).
* Live phone-call / VoIP interception (restricted on modern Android OS versions).
* Cloud accounts, login walls, or server-side audio uploads.
