# Engineering and verification · 0.2.0

## Data flow

* The four views in `app/src/main/assets` edit one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app does not compact old takes automatically.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. Live edits coalesce on a worker that prepares a new renderer. At the next block boundary playback ramps into its output over up to 96 frames. Delay tails can reset. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. The Tonus port controls retune time and tolerance and can relax correction on sustained notes. Captured files are not overwritten by tuning.
* The PitchNet-derived resampler uses 147 precomputed Kaiser-windowed kernels for the 48,000 to 22,050 Hz ratio. Offline inference uses Google LiteRT 1.4.1 and the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction estimates pitch displacement from the contour head, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Evidence

The installed package pulled from the test emulator matched [the checked-in APK](../dist/R.Hit.apk) byte for byte. Its SHA-256 was `44d9933513e226045194e2ef31179ac34022ac20f323bb351a6dda31d2fa5d55`. The signer matched the previous 0.1.0 test build. The test certificate SHA-256 was `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`.

| Check | Observed result |
| --- | --- |
| Clean cloud preparation and repeat | Built on platform 35 with build-tools 35.0.0 and NDK r28c. A fresh checkout of the staged sources with empty build and dependency caches produced identical contents for every APK entry. Timestamps and signature blocks are outside this comparison. |
| Package audit | SHA-256, v2 and v3 signature checks, alignment, launch activity, exact asset copies, model digest, microphone-only permission and 24 shared-library headers passed. All 64-bit ELF load segments passed 16 KiB alignment checks. Runtime behavior on a 16 KiB device is untested. |
| Host tests | Passed DSP checks including passband and alias rejection, held-note retuning, deterministic stereo output, loop frame counts, 4-channel WAV, four zipped mono stems, MIDI parsed by Java Sound, PCM import, trim, placement, mute and envelope interpolation. The test writes an audition file in build/tests/demo.wav. |
| Host render smoke benchmark | Three 10-second demo exports in 0.371 s on the cloud JVM in one run. This does not measure phone latency. |
| Headless UI | Chromium read the UI directly from the APK at 393 and 852 px in English and 320, 390 and 800 px in Arabic. Grid, lyrics, pattern, plug-in controls, routing, automation, history, credits, reload and slice selection passed. Simulated callbacks covered rapid play-to-record changes, denied access, a recording error and a lost desktop connection. The screenshots in this repository come from this test. |
| Android 11 x86_64 software emulator | Installed APK and passed instrumentation for WebView startup, note editing, SQLite undo/redo, PDF header, AudioTrack progress, AudioRecord capture, and on-device inference. One synthetic capture stored 514,560 frames. Denied microphone permission and cancelled import and export callbacks returned to idle. The synthetic 446 + 659 Hz test detected MIDI 69 and 76 and returned 96,000 bytes for a one-second corrected mono take. |
| Android documents | On API 30 the six exports were written to distinct pending MediaStore entries, read back, checked for format signatures and removed. Stereo and loop WAV each had 192,044 bytes, four-channel WAV 384,068, ZIP 273,263, MIDI 383 and PDF 190,439. WAV import returned 48,000 frames. Spectral cleanup and ARA2 rearrangement preserved the length and the edited project reloaded from SQLite. |
| Desktop audio | The Android emulator sent a fixed signal through the adb bridge and received the expected samples through JACK. Standalone Linux tests passed with the JACK dummy backend and PipeWire JACK compatibility library. The bridge reported zero overflow blocks on these short runs. |
| Hardware-dependent checks outstanding | The emulator ran without KVM or a real audio input. Its logs showed audio underruns and inserted silence. No physical microphone fidelity, wired or USB monitoring, Bluetooth latency, uninterrupted overdub, thermal load, or ARM device compatibility has been verified. The test supplied Android document URIs at the picker callback. Manual picker interaction and Android store certification remain open. |

## Load and error handling

Run `tests/load.sh` on the host. Each 10-second case uses four synthesized demo tracks. The additional lanes use separate readers of the same cached PCM file, gain automation, two groups and sends. The Java heap limit is 64 MiB. The table reports three runs on the cloud JVM with the Android emulator running. The timing describes offline software rendering without an audio driver or third-party rack effects.

| Tracks | Total render time (s) | 99th percentile block time (ms) | Slowest observed block (ms) |
| ---: | ---: | ---: | ---: |
| 4 | 0.191–0.227 | 0.69–0.84 | 3.54 |
| 16 | 0.410–0.486 | 1.03–3.34 | 10.29 |
| 32 | 0.696–0.773 | 1.10–3.38 | 6.46 |
| 64 | 1.390–1.460 | 1.95–3.51 | 43.24 |

All renders had 480,000 frames and respected the output limit. A 43.24 ms block exceeded the 10.67 ms represented by one buffer. Scheduling and buffering can affect audible dropouts. Do not treat these results as a real-time track guarantee. Invalid and truncated WAV inputs, a WAV above the file format size limit and a reversed loop range were rejected.

## Suggested hardware acceptance run

Use a disposable project. Start with monitoring off, record a dry phrase and check the waveform, export, relaunch and undo. Compare a headphone loopback impulse with the original to measure round-trip time. Repeat with a backing track, dry monitoring and pitch correction separately. Test with and without multiple sends, then increase track count and record underruns, battery and temperature. Verify a five-minute capture, permission denial, app backgrounding and headphone disconnect. Compare the processed and original performances by ear before relying on the correction for a final mix.

## Native signal path

* Every lane starts in double precision. Its five built-in effect nodes can read the dry source or any preceding node. The blend control interpolates between the previous chain output and the new node. Moving a node removes edges that would form a cycle. The graph then goes into the optional native rack, followed by the automated track gain, group gain, sends and stereo placement.
* The rack activates only for non-neutral settings. Its host loads a fixed allowlist of three Android shared objects from the signed package. They use stereo float buffers fed by a duplicated mono input, folded back to mono for the lane. LV2 port controls drive 3BandEQ. CLAP parameter events set SoulForce Shape. MVerb is driven through its VST3 factory, processor and buses via travesty. Wet blends are applied by the host. This is a bounded host for known plug-ins with an app-owned editor. It does not scan arbitrary third-party binaries or implement their windowing APIs.
* ARA processing creates a one-shot document, audio source and modification. The user sequence is translated to playback regions and rendered through the Celemony ARA CLAP example using sample-position transport. Each slice has a 2 ms seam fade. Fewer than one sample per slice may be discarded to divide the selection evenly. The 30 s limit bounds the reference renderer's sample cache. The bundled example supplies rendering, not Melodyne or a pitch correction product.
* The noise reducer uses a quarter-second profile, 2048-point FFT, 50% overlap and smoothed spectral attenuation. Test input with nominal RMS 1100 noise and a 440 Hz tone of amplitude 8000 returned noise RMS 298.7 and tone amplitude 8005.9. These synthetic figures do not measure perceived quality.
* Linux JNI reference runs exercise all effects separately, the combined rack, partial blocks, object destruction and a repeated four-region 2,0,3,1 reorder with known samples. Android x86_64 instrumentation also exercised these plugins. Linux JACK dummy and PipeWire JACK loopbacks both returned the expected test signal. Physical USB and ARM listening tests remain open.
