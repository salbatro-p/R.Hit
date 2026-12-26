# Engineering and verification · 0.3.0

## Data flow

* The four views in `app/src/main/assets` edit one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app reads long JSON documents in 65,536-character SQLite segments to avoid transferring an entire large row through one CursorWindow. Old takes are retained for undo.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. Live edits coalesce on a worker that prepares a new renderer. At the next block boundary playback ramps into its output over up to 96 frames. Delay tails can reset. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. The Tonus port controls retune time and tolerance and can relax correction on sustained notes. Captured files are not overwritten by tuning.
* The PitchNet-derived resampler uses 147 precomputed Kaiser-windowed kernels for the 48,000 to 22,050 Hz ratio. Offline inference uses Google LiteRT 1.4.1 and the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction estimates pitch displacement from the contour head, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Evidence

[Host validation log](verification/host.txt) · [Android 11 instrumentation log](verification/android-11.txt)

The installed package pulled from the test emulator matched [the checked-in APK](../dist/R.Hit.apk) byte for byte. Its SHA-256 was `bcea20c029c33d4b2c47dccd260eb4a028d0ec71d3892552b03a2fa782fa15c4`. The signer matched the 0.1.0 and 0.2.0 test builds. The test certificate SHA-256 was `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`.

| Check | Observed result |
| --- | --- |
| Clean cloud preparation and repeat | Built on platform 35 with build-tools 35.0.0 and NDK r28c. A fresh checkout of the staged sources with empty build and dependency caches produced identical contents for all 53 APK entries. Timestamps and signature blocks are outside this comparison. |
| Package audit | SHA-256, v2 and v3 signature checks, alignment, launch activity, exact asset copies, model digest, microphone-only permission and 24 shared-library headers passed. All 64-bit ELF load segments passed 16 KiB alignment checks. Runtime behavior on a 16 KiB device is untested. |
| Host tests | Passed DSP checks including prepared playback against WAV export, cancellation, project archive recovery, passband and alias rejection, held-note retuning, deterministic stereo output, loop frame counts, 4-channel WAV, four zipped mono stems, MIDI parsed by Java Sound, PCM import, trim, placement, mute and envelope interpolation. The test writes an audition file in build/tests/demo.wav. |
| Host render smoke benchmark | Three 10-second demo exports in 0.342 s on the cloud JVM in one run. This does not measure phone latency. |
| Headless UI | Chromium read the UI directly from the APK at 393 and 852 px in English and 320, 390 and 800 px in Arabic. Grid, lyrics, tick-level note entry, clip splitting, pattern, plug-in controls, routing, automation, gain suggestions, history, credits, reload and slice selection passed. Simulated callbacks covered rapid play-to-record changes, denied access, a recording error and a lost desktop connection. The screenshots in this repository come from this test. |
| Android 11 x86_64 software emulator | Installed APK and passed instrumentation for WebView startup, note editing, SQLite undo/redo, PDF header, AudioTrack progress, AudioRecord capture, and on-device inference. The emulator supplied 467,456 frames of microphone input during capture. Denied microphone permission and cancelled import and export callbacks returned to idle. The synthetic 446 + 659 Hz test detected MIDI 69 and 76 and returned 96,000 bytes for a one-second corrected mono take. |
| Android 11 playback | With CPU emulation and no KVM, the live run submitted 480,000 frames and recorded 761 AudioTrack underruns. The same mix in prepared mode reached the end of playback with one underrun. Both modes therefore had timing failures on this machine. The prepared output buffer was 24,000 frames compared with 4,264 frames live. These are software-emulator observations only. |
| Android documents | On API 30 the six media exports and the project archive were written to distinct pending MediaStore entries, read back, checked for format signatures and removed. Stereo and loop WAV each had 192,044 bytes, four-channel WAV 384,068, ZIP 273,263, MIDI 383 and PDF 190,439. The separate editable project archive had 88,441 bytes. WAV import returned 48,000 frames. Spectral cleanup and ARA2 rearrangement preserved the length and the edited project reloaded from SQLite. |
| Desktop audio | The Android emulator sent a fixed signal through the adb bridge and received the expected samples through JACK. Standalone Linux tests passed with the JACK dummy backend and PipeWire JACK compatibility library. The bridge reported zero overflow blocks on these short runs. |
| Hardware-dependent checks outstanding | The emulator ran without KVM or a real audio input. Its logs showed audio underruns and inserted silence. No physical microphone fidelity, wired or USB monitoring, Bluetooth latency, uninterrupted overdub, thermal load, or ARM device compatibility has been verified. The test supplied Android document URIs at the picker callback. Manual picker interaction and Android store certification remain open. |

## Load and error handling

The functional checks and audio deadline measurements are independent. A passing functional result allows underruns to be recorded and reviewed. Run `tests/load.sh` after setting up the build tools. Each 10-second case uses four synthesized demo tracks. Additional lanes use separate readers of the same cached PCM file, gain automation, two groups and sends. The Java heap limit is 64 MiB. The ranges below describe three runs of the engine on the cloud JVM while an emulator was running. Cases execute in order, so the later runs benefit from JIT warmup. No hardware audio driver or native rack is used in this test.

| Tracks | Total render time (s) | 99th percentile block (ms) | Slowest block (ms) |
| ---: | ---: | ---: | ---: |
| 4 | 0.160–0.213 | 0.69–0.92 | 2.83 |
| 16 | 0.151–0.177 | 0.35–1.24 | 2.27 |
| 32 | 0.149–0.155 | 0.28–0.39 | 3.22 |
| 64 | 0.225–0.237 | 0.35–0.44 | 1.28 |

The prior 0.2.0 build took 1.390–1.460 s in the same 64-track fixture. R.Hit now mixes a whole lane into reusable stereo and send buffers, skips neutral effect chains, avoids fade calculations away from the boundaries and reuses pan coefficients for static controls. The demo WAV matched the 0.2.0 export byte for byte. Invalid and truncated WAV inputs, an oversized WAV and a reversed loop range were rejected.

### Effects under load

`tests/native.sh` also runs `MixTest`. This creates 20 separate 10-second PCM files alongside four instrument tracks. It activates two pitch shifters, four full LV2/CLAP/VST3 racks, filtering, gating, compression, drive, automation, two buses and sends. The files may be cached by the OS. Each run rendered exactly 480,000 stereo frames with finite peak values and no samples above the limiter ceiling.

| Run | Total (s) | 99th percentile (ms) | Worst (ms) | Blocks over their audio duration |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 1.199 | 4.41 | 24.96 | 3 / 938 |
| 2 | 0.891 | 1.44 | 3.23 | 0 / 938 |
| 3 | 0.865 | 1.29 | 3.51 | 0 / 938 |

A separate spectral test measured the strongest output of the mono tuner for nine off-pitch sine tones from 112 to 873 Hz. Every peak moved closer to the intended equal-tempered note, within 1.3 Hz. For example, 446 Hz became 440.5 Hz. Amplitude varied and this test does not assess vocal quality.

A repeat using `tests/verify.sh` with two emulators running also showed occasional late blocks. The 16-track cached case had a 15.92 ms maximum. The first 24-track effects run had four late blocks and the two subsequent passes had zero.

### Listening and mastering

Live mode computes each block as it plays. In **Export → Prepare & listen** the stereo WAV renderer first writes the mix or loop to a temporary private file with no directory entry. Playback then uses a large sequential output queue. Leaving the activity or stopping closes the file. This mode excludes the click and uses local output. Its samples matched the stereo export. The Audio settings panel reports AudioTrack underruns, actual output buffer size and slowest render block. For prepared playback this time refers to the offline render.

The stereo loudness meter uses 48 kHz K-weighting, 400 ms blocks, 100 ms steps, an absolute gate of −70 LUFS and a relative gate 10 LU below the first average. A 0.01 LU histogram bounds memory. Three 24-tap interpolators add the between-sample phases for a 4× peak estimate. The analyzer measured −17.428 LUFS-I and −3.216 dBTP on the demo. FFmpeg reported −17.4 and −3.2 on the same WAV. The tests include silence, a stereo 1 kHz reference tone and a 12 kHz intersample peak. This is an estimate with no broadcast certification. The assistant suggests master gain constrained by estimated headroom. Recheck loudness after applying a change because limiting can affect the result.

```bash
ffmpeg -hide_banner -i build/tests/demo.wav -af ebur128=peak=true -f null -
```

### Editable project archive

Use **Projects → Save editable project**. The ZIP contains `RHit/session-v1.json`, numbered PCM16 mono sources at 48 kHz and a completion marker. It preserves the current arrangement, parameters, automation and lyrics. Different clips of one source share a single full recording. Trimmed and muted audio is included. Undo history, removed tracks and device settings stay on the original device. There is no encryption. Keep archives private.

Restore creates a new project ID, validates parameter ranges, uses generated private filenames, reads only the expected entry sequence and checks declared audio lengths. It recalculates waveform previews. A failed restore removes the files allocated for that attempt. Metadata is limited to 6 MiB and the reader reserves 32 MiB of free space. A desktop test compared rendered audio before and after restoration, then exercised interrupted reads and simulated database failure. The Android test restores an archive through scoped storage into a separate SQLite project.

## Suggested hardware acceptance run

Use a disposable project. Start with monitoring off, record a dry phrase and check the waveform, export, relaunch and undo. Compare a headphone loopback impulse with the original to measure round-trip time. Repeat with a backing track, dry monitoring and pitch correction separately. Test with and without multiple sends, then increase track count and record underruns, battery and temperature. Verify a five-minute capture, permission denial, app backgrounding and headphone disconnect. Compare the processed and original performances by ear before relying on the correction for a final mix.

## Native signal path

* Every lane starts in double precision. Its five built-in effect nodes can read the dry source or any preceding node. The blend control interpolates between the previous chain output and the new node. Moving a node removes edges that would form a cycle. The graph then goes into the optional native rack, followed by the automated track gain, group gain, sends and stereo placement.
* The rack activates only for non-neutral settings. Its host loads a fixed allowlist of three Android shared objects from the signed package. They use stereo float buffers fed by a duplicated mono input, folded back to mono for the lane. LV2 port controls drive 3BandEQ. CLAP parameter events set SoulForce Shape. MVerb is driven through its VST3 factory, processor and buses via travesty. Wet blends are applied by the host. This is a bounded host for known plug-ins with an app-owned editor. It does not scan arbitrary third-party binaries or implement their windowing APIs.
* ARA processing creates a one-shot document, audio source and modification. The user sequence is translated to playback regions and rendered through the Celemony ARA CLAP example using sample-position transport. Each slice has a 2 ms seam fade. Fewer than one sample per slice may be discarded to divide the selection evenly. The 30 s limit bounds the reference renderer's sample cache. The bundled example supplies rendering, not Melodyne or a pitch correction product.
* The noise reducer uses a quarter-second profile, 2048-point FFT, 50% overlap and smoothed spectral attenuation. Test input with nominal RMS 1100 noise and a 440 Hz tone of amplitude 8000 returned noise RMS 298.7 and tone amplitude 8005.9. These synthetic figures do not measure perceived quality.
* Linux JNI reference runs exercise all effects separately, the combined rack, partial blocks, object destruction and a repeated four-region 2,0,3,1 reorder with known samples. Android x86_64 instrumentation also exercised these plugins. Linux JACK dummy and PipeWire JACK loopbacks both returned the expected test signal. Physical USB and ARM listening tests remain open.
