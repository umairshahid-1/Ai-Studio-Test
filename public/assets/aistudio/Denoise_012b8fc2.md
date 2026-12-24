# Offline Audio & Video Noise Removal — Engineering Handoff (`Denoise.md`)

> **Audience:** Coding agent (e.g., Claude Code) operating inside the Android Studio project workspace.
> **Companion Product Spec:** Also read [`Product.md`](./Product.md) for v1 UI/UX features and side tools (**Audio/Video Trim**, **Smart Volume Booster**, **Extract Audio from Video**, **Before/After A/B Playback**, **Voice Presets**) that hook directly into this pipeline via `ProcessAudioRequest`.
> **Goal:** Implement a 100% offline, commercial-safe (Apache-2.0) Android speech denoising pipeline for recorded or imported **audio and video** files containing heavy background noise (fans, wind, trains, traffic, ambient chaos).

---

## 0. Mandatory Agent Startup Gate (ASK USER FIRST)

> [!IMPORTANT]
> **Before writing code or adding dependencies, STOP and ask the user which implementation path to take:**

1. **Choose Architecture & Runtime (Pick ONE — never bundle both LiteRT and ONNX Runtime):**
   * **Option A — Single-Model App → Use LiteRT (`.tflite`)**
     * **Runtime:** Google **LiteRT** (`play-services-litert` for ~0 MB APK overhead, or standalone `com.google.ai.edge.litert:litert` ~3–4 MB) running on **XNNPACK CPU**.
     * **Model:** `dpdfnet2_48khz_hr.tflite` (11.6 MB, fast on all devices including 2 GB RAM). *(Do not use `dpdfnet8`.)*
     * **Why:** Smallest possible APK, first-party Android/Google support, 16 KB page-size ready, pure built-in TFLite ops (zero Flex ops).
   * **Option B — Two-Tier App (with MossFormer2 Pro Mode) → Use ONNX Runtime Android (`.onnx`)**
     * **Runtime:** **`com.microsoft.onnxruntime:onnxruntime-android`** (single runtime for both models; ~8–11 MB per ABI via Play Store `.aab` split; do **not** mix with LiteRT and do **not** attempt converting `MossFormer2_SE_48K INT8.onnx` to `.tflite`).
     * **Tier 1 (Bundled Default — all devices):** `dpdfnet2_48khz_hr.onnx` (10.0 MB).
     * **Tier 2 (On-Demand Pro Mode — ≥ 4 GB RAM & `arm64-v8a` only):** `MossFormer2_SE_48K` INT8 ONNX (~94.3 MB).
     * **Why:** Maximum heavy-noise quality on mid/flagship phones (Infinix Note 60, Pixel 8) without brittle PyTorch→TFLite conversion, while keeping 2 GB devices (Oppo A1k) fast and crash-free on Tier 1.
2. **Quick Project Confirmations (ask in the same prompt):**
   * Confirm `minSdk` (recommended `<= 28` for Android 9 devices like Oppo A1k).
   * Default audio export format (`M4A/AAC` vs `WAV`).
   * *(If Option B)* Where the ~94 MB Tier 2 model will be hosted (Play Asset Delivery, own CDN/R2, or Hugging Face).

Once the user chooses **Option A** or **Option B**, proceed directly with the matching path below.

---

## 1. Product Goal & Constraints

* **User Flow:** User records audio or imports an existing audio/video file → app removes background noise while keeping the speaker's real voice natural and crisp at **48 kHz** → exports clean audio (or original video with cleaned audio track).
* **100% Offline:** All neural inference and DSP run locally on-device. No cloud API required.
* **Commercial-Safe Licensing:** All shipped/downloaded models and runtimes must be permissive (Apache-2.0 / MIT).
* **Broad Android Hardware Support:** Must run reliably from ultra-budget **2 GB RAM** phones (e.g., Oppo A1k) up to mid-range (Infinix Note 60) and flagship phones (Pixel 8) without OOM crashes.

---

## 2. Research Summary & Architectural Decisions

### 2.1 Models Evaluated

| Model | ONNX Size | Sample Rate | Compute (MACs/s) | Peak RAM | Quality (Heavy Noise) | License | Verdict |
| :--- | :---: | :---: | :---: | :---: | :--- | :--- | :--- |
| **`dpdfnet2_48khz_hr.onnx`** *(Ceva-IP)* | **10.0 MB** | **48 kHz** | **2.42 G** | ~70–120 MB | Very Good (DNS4 OVL `3.104`, PRISM `0.90`) | **Apache-2.0** | **SELECTED (Tier 1 Default)** |
| **`MossFormer2_SE_48K` (INT8)** *(Alibaba ClearerVoice)* | **94.3 MB** | **48 kHz** | Med–High *(INT8 GEMM)* | ~300–450 MB | **Near-Studio SOTA** (`0.695` VIBE) | **Apache-2.0** | **SELECTED (Tier 2 On-Demand Pro)** |
| `dpdfnet8_48khz_hr.onnx` *(Ceva-IP)* | 14.2 MB | 48 kHz | 7.17 G | ~90–190 MB | Slightly better than `dpdfnet2` (`+0.018` OVL, `+0.03` PRISM) | Apache-2.0 | **Skip** (3× slower than `dpdfnet2` for small gain when MossFormer2 is Tier 2; good fallback if ever wanting a 1-model-only app) |
| `DeepFilterNet3` | ~14 MB | 48 kHz | Low | ~80–120 MB | Good (`0.510` VIBE, DNS4 OVL `2.958`) | MIT / Apache-2.0 | **Superseded** by `dpdfnet2_48khz_hr` |
| `FastEnhancer-L 48k` | 4.4 MB | 48 kHz | **32.4 G** *(240 fps hop)* | ~80–150 MB | Good (`0.589` VIBE) | MIT code / **weights at own risk** | **Rejected** (13× heavier compute than `dpdfnet2`, slow on low-end CPUs, non-commercial dataset risk in weights) |
| `ZipEnhancer 16k + FlashSR 48k` | ~25–35 MB + 0.5 MB | 16→48 kHz | ~31 G | ~180–280 MB | Excellent on heavy noise | ModelScope / fork-dependent | **Rejected** (slower than `MossFormer2` INT8 on ARMv8.2+ CPUs, 2-model complexity, licensing ambiguity) |
| `inworld/voice-isolator-v1.5` | ~68 MB INT8 / 256 MB FP32 | 48 kHz | Very High *(64M Transformer+Mamba)* | **~1.5–3.5 GB** | #1 Open-Source (`0.774` VIBE) | Apache-2.0 | **Rejected for offline mobile** (Mamba falls back to CPU, warns against FP16 due to NaNs, ~5–20+ min/min on phones, OOMs on 2 GB devices; reserve for future cloud mode only) |
| `GTCRN` | ~0.5 MB | 16 kHz | 0.04 G | <50 MB | Basic (light noise only) | MIT | **Optional only** for live mic preview; too weak for heavy train/wind |
| Generative Restoration (`NVIDIA RE-USE`, `VoiceFixer`, `Resemble Enhance`) | Heavy | 44.1–48 kHz | Very High | Very High | Strong dereverb/resynthesis | Mixed | **Rejected** (too slow for mobile CPU; risk of voice timbre change / hallucinating syllables on non-English accents) |

### 2.2 Denoising vs. Restoration Policy
* **Decision:** Both chosen models are **masking/filtering Denoisers**, NOT generative Restoration models.
* **Why:**
  * **Zero hallucinations & 100% accent/language fidelity:** Preserves the speaker's real voice, breaths, laughs, and non-English phonetics without vocoder artifacts.
  * **Natural room tone:** `dpdfnet2_48khz_hr` removes noise while leaving natural room acoustics intact; `MossFormer2_SE_48K` additionally tightens light-to-moderate room reverb.
  * **Closing the "Studio Polish" gap without heavy AI:** Use lightweight, zero-latency DSP (80 Hz pre-HPF + optional post-AI Voice Polish EQ/compressor/loudness normalization).

---

## 3. Runtime & Architecture Specification

### 3.1 Runtime Selection Rule (Strict)

| Path | Chosen When | Android Runtime Dependency | Models Used | APK Runtime Impact (`arm64-v8a`) |
| :--- | :--- | :--- | :--- | :---: |
| **Option A (Single-Model)** | Using DPDFNet2 only (no MossFormer2) | **LiteRT** (`play-services-litert` or `com.google.ai.edge.litert:litert`) + XNNPACK CPU | `dpdfnet2_48khz_hr.tflite` (11.6 MB) | **~0 MB** *(Play Services)* or **~3–4 MB** *(standalone)* |
| **Option B (Two-Tier)** | Offering Default + MossFormer2 Pro Mode | **ONNX Runtime Android** (`com.microsoft.onnxruntime:onnxruntime-android`) | Tier 1: `dpdfnet2_48khz_hr.onnx` (10.0 MB)<br>Tier 2: `MossFormer2_SE_48K` INT8 `.onnx` (~94.3 MB, on-demand) | **~8–11 MB** *(via `.aab` ABI split)* |

* **Never bundle both runtimes** in the same APK.
* **Never convert `MossFormer2_SE_48K INT8.onnx` → `.tflite`** (quantization op mismatch + high risk of `Select TF Ops` adding +30–40 MB to APK).
* Even under **LiteRT**, execute DPDFNet on **XNNPACK CPU** (not GPU/NPU)—10 ms frame-by-frame RNN calls incur driver dispatch overhead on mobile GPUs and run faster on XNNPACK CPU.

### 3.2 Model Technical Contracts

1. **DPDFNet 48 kHz HR (`dpdfnet2_48khz_hr.tflite` for Option A / `dpdfnet2_48khz_hr.onnx` for Option B)**
   * **Distribution:** Bundled in app assets — works immediately offline after install on **all devices**.
   * **Source:** [`Ceva-IP/DPDFNet`](https://huggingface.co/Ceva-IP/DPDFNet) (`*.tflite` at repo root; `onnx/dpdfnet2_48khz_hr.onnx` for ONNX).
   * **Technical Contract** (from `Ceva-IP/DPDFNet/tflite_model/infer_dpdfnet_tflite.py` & `onnx_model/export_dpdfnet_48khz_hr_to_onnx.py`):
     * Sample rate: `48000 Hz`, mono, float32 PCM (`[-1.0, 1.0]`).
     * STFT: `n_fft = 960`, `win_len = 960`, `hop = 480` (10 ms), `vorbis` window (`wnorm = 1 / (win_len^2 / (2 * hop))`), `freq_bins = 481`, center reflect padding.
     * Frame alignment compensation: shift output by `win_len * 2` samples (40 ms group delay) to preserve A/V sync on videos.
     * ONNX I/O: inputs `spec [1, 1, 481, 2]` + `state_in`; outputs `spec_e [1, 1, 481, 2]` + `state_out` (metadata inside `.onnx` includes `state_size`, `erb_norm_init`, `spec_norm_init`).
     * TFLite: pure built-in ops (zero Flex ops), frame-by-frame stateful interpreter with XNNPACK.
     * Supports noise-reduction strength control (wet/dry blend or `attn_limit_db` attenuation cap).

2. **MossFormer2_SE_48K INT8 ONNX (*Option B only — Tier 2 Pro Mode*)**
   * **Distribution:** **On-demand download** (~94.3 MB) stored in `context.filesDir/models/mossformer2_se_48k_int8.onnx` with SHA-256 checksum verification and resumable download (do **not** bundle in base APK).
   * **Source:** Alibaba [`ClearerVoice-Studio`](https://huggingface.co/alibabasglab/MossFormer2_SE_48K) quantized to INT8 ONNX (weight-only/dynamic INT8, preserving ~0.9998 cosine similarity to FP32).
   * **Technical Contract:**
     * Sample rate: `48000 Hz`, mono, float32 PCM.
     * Windowed inference: **4.0-second windows** (e.g., input feature tensor `[1, 496, 180]`, matching ClearerVoice-Studio's 48 kHz STFT/mel feature extractor & Phase-Sensitive Mask reconstruction).
     * Overlap-add (OLA): **0.5–1.0 s overlap** with Hann crossfade window across consecutive chunks to eliminate boundary clicks.
   * **Hardware Gating (`DeviceCapabilityChecker`):**
     * Enable Tier 2 download/selection **only** when:
       1. `ActivityManager.MemoryInfo.totalMem >= 3.5 GiB` (blocks 2–3 GB devices like Oppo A1k to prevent LMK OOM kills), AND
       2. ABI is `arm64-v8a` (64-bit).
     * Optional UI hint if CPU lacks ARMv8.2 `asimddp` (`sdot`) flag in `/proc/cpuinfo` (inform user that Pro Mode will run slower).

### 3.3 End-to-End Audio & Video Pipeline

```text
Input (Recorded PCM / Audio File / Video File)
  │
  ├─[Video only]─► Demux audio track only (MediaExtractor / Media3); keep video track untouched
  │
  ▼
Decode & Resample to 48 kHz Mono Float32 PCM (streaming chunk reader — never load full file into RAM)
  │
  ▼
[Pre-DSP] 80 Hz 2nd-Order Butterworth High-Pass Filter
  │         (Strips wind thump & train sub-bass rumble before AI inference)
  ▼
[AI Inference Engine] (Foreground WorkManager / Service with progress + cancel)
  ├─ Option A (LiteRT .tflite): dpdfnet2_48khz_hr.tflite
  │    • XNNPACK CPU delegate; for clips >15s, split into N overlapping segments
  │      (N = 4 on ≥4 GB RAM / big cores; N = 1–2 on 2 GB RAM) with 0.5s warm-up + crossfade
  └─ Option B (ONNX Runtime .onnx):
       • Tier 1 (Default): dpdfnet2_48khz_hr.onnx (same N-segment parallel strategy)
       • Tier 2 (Pro, ≥4 GB RAM): MossFormer2_SE_48K INT8 ONNX
         (Sequential 4.0s chunks, 0.5–1.0s Hann overlap-add, ONNX Runtime 4 intra-op threads)
  │
  ▼
[Optional Post-DSP: "Voice Polish" Toggle — 0 MB, <1 ms]
  ├─ Noise Reduction Strength / Wet-Dry Mix (0%–100%, default 100%)
  ├─ Gentle Presence EQ (+2 to +3 dB shelf/bell at 3–5 kHz)
  ├─ Soft Dynamics Compressor + True-Peak Limiter (-1 dBFS)
  └─ Loudness Normalization (~ -16 LUFS)
  │
  ▼
Output Encoder
  ├─[Audio]─► Encode WAV (PCM16/24) or AAC/M4A (48 kHz)
  └─[Video]─► Encode cleaned audio to AAC (48 kHz) + MediaMuxer copy original video stream
              (ZERO video re-encoding -> fast export & zero visual quality loss)
```

---

## 4. Performance, RAM & Quality Expectations

### 4.1 Target Benchmarks (Processing **1 Minute** of 48 kHz Audio Offline)

| Reference Device | Specs | Tier 1: `dpdfnet2_48khz_hr` *(4-thread parallel)* | Tier 2: `MossFormer2_SE_48K INT8` *(4 intra-op threads)* |
| :--- | :--- | :--- | :--- |
| **Pixel 8** | Tensor G3 (`X3+A715`, `SDOT`), 8 GB RAM | **~2.5–4 sec** · Peak RAM ~120 MB | **~18–30 sec** · Peak RAM ~380 MB |
| **Infinix Note 60** | Dimensity 7400 (`4×A78`, `SDOT`), 8 GB RAM | **~3.5–6 sec** · Peak RAM ~120 MB | **~28–48 sec** · Peak RAM ~380 MB |
| **Oppo A1k** | Helio P22 (`8×A53`, no `SDOT`), **2 GB RAM**, Android 9 | **~25–45 sec** *(1–2 threads)* · Peak RAM **~80–110 MB** | **DISABLED** *(blocked by `< 3.5 GB` RAM gate to prevent OOM)* |

### 4.2 Expected Output Quality & Known Limits
* **Expected to excel at:** Ceiling/table fans, AC hum, wind noise (especially with 80 Hz pre-HPF), passing trains, road traffic, static hiss, street/café ambience.
* **Audio quality parity across devices:** Output audio quality is **identical** across Pixel 8, Infinix Note 60, and Oppo A1k for the same model; only processing speed differs.
* **Known non-goals (set user expectations accordingly):**
  * Will **not** completely remove extreme cavernous room echo (bathroom/hallway reverb).
  * Will **not** reconstruct missing frequencies from severely low-bitrate 8 kHz phone calls.
  * For stereo inputs: downmix to mono for speech denoising (or optionally process L/R independently only if explicitly required, at 2× time).

---

## 5. Phased Implementation Plan for Coding Agent

Execute in order **after completing Section 0 (Startup Gate)**; verify each phase compiles and passes tests before moving to the next:

1. **Phase 1 — Core Audio Denoiser (DPDFNet 48 kHz HR)**
   * **If Option A:** Add LiteRT dependency (`play-services-litert` or `com.google.ai.edge.litert:litert`) with XNNPACK CPU delegate, bundle `dpdfnet2_48khz_hr.tflite`, and implement the 960-point Vorbis STFT/iSTFT + 40 ms group-delay compensation.
   * **If Option B:** Add `com.microsoft.onnxruntime:onnxruntime-android`, bundle `dpdfnet2_48khz_hr.onnx`, and implement the 960-point Vorbis STFT/iSTFT + stateful ONNX runner (single runtime shared with Tier 2).
   * Implement `AudioDenoiser` interface + `DpdfNetDenoiser` with streaming chunk I/O, progress callback (`0f..1f`), and coroutine cancellation (`ensureActive()`).
   * Add unit/instrumented test validating non-silent 48 kHz output and noise floor drop on a noisy test WAV.

2. **Phase 2 — Pre/Post DSP & Multi-Core Chunk Parallelism**
   * Implement 80 Hz 2nd-order Butterworth HPF (Kotlin or JNI/C++).
   * Implement `DeviceCapabilityChecker` (`totalMem`, ABI, `asimddp` detection) and segment-parallel execution for DPDFNet (overlapping warm-up + Hann/linear crossfade; capped to 1–2 workers on 2 GB RAM devices).
   * Implement optional "Voice Polish" DSP (wet/dry mix, presence EQ, soft limiter, `-16 LUFS` normalization).

3. **Phase 3 — Media I/O & Fast Video Remuxing**
   * Implement `MediaAudioExtractor` (decode MP3/M4A/WAV/MP4/MKV → 48 kHz mono float32 PCM chunks).
   * Implement `VideoAudioRemuxer` using `MediaExtractor` + `MediaCodec` (AAC encode) + `MediaMuxer` copying the original video track untouched (preserving rotation metadata, timestamps, and A/V sync).
   * Wrap long jobs in a foreground `WorkManager` worker with notification progress and cancel button.

4. **Phase 4 — Tier 2 Pro Mode (`MossFormer2_SE_48K` INT8) *(Option B only — skip if Option A)***
   * Implement `ModelDownloadManager` (on-demand download, progress, resume, SHA-256 verification, delete/clear cache).
   * Gate Tier 2 UI & download behind `DeviceCapabilityChecker` (`totalMem >= 3.5 GiB` & `arm64-v8a`).
   * Implement `MossFormer2Denoiser` via `onnxruntime-android` (4.0 s chunks, 0.5–1.0 s Hann OLA, exact ClearerVoice 48 kHz feature extraction & PSM iSTFT).

5. **Phase 5 — Profiling & Verification Checklist**
   * Verify **0 OOM crashes** on a 2 GB RAM device/emulator processing a 10-minute video with DPDFNet.
   * Verify **A/V sync** drift is < 20 ms on remuxed MP4 videos (confirm 40 ms group-delay compensation).
   * Verify **no clicks/pops** at chunk boundaries on parallel DPDFNet segments (and 4 s OLA windows if Option B).
   * Benchmark actual RTF and peak PSS memory on real hardware (Pixel 8 / Infinix Note 60 / Oppo A1k) and tune thread counts if thermal throttling occurs.

---

## 6. Key Upstream References

* **DPDFNet (Repo & ONNX Export):** https://github.com/Ceva-IP/DPDFNet
* **DPDFNet Pretrained Weights (HF):** https://huggingface.co/Ceva-IP/DPDFNet
* **DPDFNet Paper:** https://arxiv.org/abs/2512.16420
* **sherpa-onnx Speech Enhancement Releases:** https://github.com/k2-fsa/sherpa-onnx/releases/tag/speech-enhancement-models
* **ClearerVoice-Studio / MossFormer2_SE_48K:** https://huggingface.co/alibabasglab/MossFormer2_SE_48K
* **Inworld VIBE Benchmark (Reference):** https://github.com/inworld-ai/voice-isolator/blob/main/bench/README.md
