# Engineering and verification · 0.3.1

## Data flow

* The four views in `app/src/main/assets` edit one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app reads long JSON documents in 65,536-character SQLite segments to avoid transferring an entire large row through one CursorWindow. Old takes are retained for undo.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. Live edits coalesce on a worker that prepares a new renderer. At the next block boundary playback ramps into its output over up to 96 frames. Delay tails can reset. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. The Tonus port controls retune time and tolerance and can relax correction on sustained notes. Captured files are not overwritten by tuning.
* The PitchNet-derived resampler uses 147 precomputed Kaiser-windowed kernels for the 48,000 to 22,050 Hz ratio. Offline inference uses Google LiteRT 1.4.1 and the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction uses model predictions to identify notes and refine the choice of local spectral peaks, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Offline operation

The editor uses `https://rhit.invalid/` as an isolated origin. The Android request handler resolves an allowlisted local path inside the APK or returns an empty response. WebView network loads are blocked. File and content URL access are disabled in the renderer. The APK requests only microphone permission. The model, interpreter, native rack, typefaces and notices are inside the signed package. Android's picker receives `EXTRA_LOCAL_ONLY` on import, restore and export. Use files already available on the device. Whether another file manager later synchronizes a chosen folder depends on the user's device settings. The app has no account service, analytics or cloud sync.

The local capture and mixing path never opens a desktop connection automatically. Optional JACK and PipeWire routing uses an explicitly selected Android local socket to a separate USB-connected host. This feature requires the companion and was excluded from the airplane-mode tests.

`tests/offline.sh` checks that a disposable emulator reports airplane mode on, Wi-Fi and mobile data off, no default network and no adb reverse mappings. It repeats these checks after instrumentation. The suite also checks that Android denies the Internet permission to the app and that the editor blocks network loads. Separately, `tests/ui.py` runs five fresh offline Chromium contexts. It reads resources directly from the signed archive, fails on requests outside the APK, checks that the browser reports offline and tests project reloads.

**Android 11** · The full instrumented run passed in airplane mode, including on-device pitch inference and correction, history, seven document types, archive restoration and a second microphone take made with Quick recorder. See the [offline Android log](verification/android-11.txt) and [offline Chromium log](verification/offline-ui.txt). A [cold restart of the full editor](images/offline-android11.png) loaded the new take, and choosing Quick recorder in the menu reopened that session. This emulator had two earlier system timeout dialogs from before the run. Its Android event log identified System UI and system, with no entry for R.Hit. Audio buffer underruns are listed below.

**Android 15 recovery** · The AOSP API 35 x86_64 image with 4 KiB pages ran Android System WebView 124.0.6367.219 under CPU emulation. Both the full editor and a separate one-page HTML test app encountered a renderer SIGTRAP in libwebviewchromium.so. This image did not pass the full studio suite. The activity handled the renderer exit and launched [Quick recorder](images/quick-android15.png) using Android views. Running `RHIT_RECOVERY=yes tests/offline.sh` confirmed capture of 31,744 emulator microphone frames, SQLite persistence, 120,000 frames of playback through the end of the first bar, stereo WAV rendering and ZIP serialization. [Recovery test log](verification/android-15-recovery.txt).

A cold start in airplane mode showed the saved recording again. A separate UI check used the system file picker to save the WAV to Downloads. Python's `wave` reader verified a 480,044-byte file with 120,000 frames of 16-bit stereo PCM at 48 kHz. The recording ends before the end of the bar and the export includes the remaining silence. These checks verify structure and routing. Emulated microphone input cannot establish fidelity.

## Evidence

[Clean rebuild and repeat](verification/clean-build.txt) · [Host validation log](verification/host.txt) · [Android 11 instrumentation log](verification/android-11.txt)

The installed package pulled from the test emulator matched [the checked-in APK](../dist/R.Hit.apk) byte for byte. Its SHA-256 was `497004660c02cadc30e6a23f81a30e224c32364a7306e0b7f383e72cb72b7f78`. The signer matched the earlier 0.3.0 build. The test certificate SHA-256 was `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`.

| Check | Observed result |
| --- | --- |
| Build comparison | Rebuilt from a clean source tree with empty dependency caches using platform 35 with build-tools 35.0.0 and NDK r28c. All 53 uncompressed APK entries matched the distribution package. ZIP timestamps and signature blocks are outside this comparison. |
| Package audit | SHA-256, v2 and v3 signature checks, alignment, launch activity, exact asset copies, model digest, microphone-only permission and 24 shared-library headers passed. The API 26 NDK name check resolved strong imports for all four ABIs. All 64-bit ELF load segments passed 16 KiB alignment checks. A separate Android ART test executed the packaged DSP and model with 16 KiB pages. |
| Host tests | Passed DSP checks including prepared playback against WAV export, cancellation, project archive recovery, passband and alias rejection, held-note retuning, deterministic stereo output, loop frame counts, 4-channel WAV, four zipped mono stems, MIDI parsed by Java Sound, PCM import, trim, placement, mute and envelope interpolation. The test writes an audition file in build/tests/demo.wav. |
| Long-session and render tests | A five-minute synthetic recording with 14,400,000 input frames produced a 57,600,044-byte WAV. Archive restoration, a loop export and 300 signal checks passed with a 32 MiB JVM heap. Three 10-second demo exports took 0.324 s in one host run. |
| Headless UI | Chromium read the UI directly from the APK at 393 and 852 px in English and 320, 390 and 800 px in Arabic. Grid, lyrics, tick-level note entry, clip splitting, pattern, plug-in controls, routing, automation, gain suggestions, history, credits, reload and slice selection passed. Simulated callbacks covered rapid play-to-record changes, denied access, a recording error and a lost desktop connection. The screenshots in this repository come from this test. |
| Android 11 x86_64 software emulator | Installed APK and passed instrumentation for WebView startup, note editing, SQLite undo/redo, PDF header, AudioTrack progress, AudioRecord capture, and on-device inference. The emulator supplied 264,192 frames of microphone input during capture. Denied microphone permission and cancelled import and export callbacks returned to idle. The synthetic 446 + 659 Hz test detected MIDI 69 and 76 and returned 96,000 bytes for a one-second corrected mono take. The spectrum measured 440.016 and 659.245 Hz. |
| Android 11 playback | With CPU emulation and no KVM, the live run submitted 480,000 frames and recorded 729 AudioTrack underruns. The same mix in prepared mode reached the end of playback with one underrun. Both modes therefore had timing failures on this machine. The prepared output buffer was 24,000 frames compared with 4,264 frames live. These are software-emulator observations only. |
| Android documents | On API 30 the six media exports and the project archive were written to distinct pending MediaStore entries, read back, checked for format signatures and removed. Stereo and loop WAV each had 192,044 bytes, four-channel WAV 384,068, ZIP 273,263, MIDI 383 and PDF 190,439. The separate editable project archive had 88,441 bytes. WAV import returned 48,000 frames. Spectral cleanup and ARA2 rearrangement preserved the length and the edited project reloaded from SQLite. |
| Desktop audio | In a separate linked run before the native recorder addition, the Android emulator sent a fixed signal through the adb bridge and received the expected samples through JACK. Standalone Linux tests passed with the JACK dummy backend and PipeWire JACK compatibility library. The bridge reported zero overflow blocks on these short runs. |
| Hardware-dependent checks outstanding | The emulator ran without KVM or a real audio input. Its logs showed audio underruns and inserted silence. No physical microphone fidelity, wired or USB monitoring, Bluetooth latency, uninterrupted overdub, thermal load, or ARM device compatibility has been verified. The test supplied Android document URIs at the picker callback. Manual picker checks so far cover local WAV creation only. Android store certification remains open. |

### Android 15 with 16 KiB pages

A second API 35 emulator used the Google APIs 16 KiB x86_64 image. `getconf PAGE_SIZE` returned 16384. Its system services repeatedly failed during boot under software emulation, including a system watchdog timeout and a network-stack process failure. These incidents preceded any R.Hit installation. The emulator eventually finished booting. The first clean installation in airplane mode succeeded. The installed APK matched the published file byte for byte. The [startup log](verification/android-15-16k-startup.txt) preserves both failures. Android classified the first exit as LOW_MEMORY. On retry, Google WebView 124.0.6367.219 raised SIGTRAP in CrRendererMain, and Quick recorder took over. The full editor test failed on this image.

The [separate offline recovery run](verification/android-15-16k-recovery.txt) passed on the same installation. It captured 16,384 microphone frames, reopened the SQLite document, played 120,000 frames and serialized a 480,044-byte stereo WAV and an 823-byte project archive. These checks used the emulator's synthetic input. The full editor and native recorder are different test paths.

The [stand-alone audio test](../tests/runtime.sh) starts Android's ART runtime with the distributed APK on the class path, a separate test-only DEX and the six x86_64 libraries extracted from that APK. It runs as the emulator shell, so the result covers the engine independently of Activity startup, Android permission prompts or AudioTrack. It exercises LV2, CLAP, VST3 and the combined rack twice, including partial audio blocks. The ARA2 renderer correctly reordered four known regions twice. LiteRT loaded the model from the APK, detected MIDI 69 and 76 and produced 96,000 corrected PCM bytes. The two measured peaks were 440.016 and 659.245 Hz. [Android runtime log](verification/android-15-16k-runtime.txt).

After building the APK with the SDK configured, set `ANDROID_SERIAL` to the disposable test emulator and run `tests/runtime.sh`. It cleans up its own temporary files. Use `tests/offline.sh` separately for Activity and airplane-mode checks.

## Pitch correction

The original two-tone test verified MIDI note identities and sample count. A frequency check exposed a defect in 0.3.0. With 446 Hz and 659 Hz as inputs, the stand-alone harness measured 433.09 Hz and 646.03 Hz after correction. The note model identified the right keys, but using the coarse contour bins directly as tuning offsets introduced a bias.

Version 0.3.1 uses the detected notes to find local peaks, estimates sub-bin frequency from the main lobe of the Hann window and rotates groups of harmonic bins using a smoothed frequency correction. The separate mono tuner now spaces its crossfading delay taps by whole periods of the tracked fundamental to reduce cancellation.

Run `tests/poly.sh` after `tests/verify.sh`. Java resamples the input and applies the shifter. Python LiteRT loads the actual TFLite file from the signed APK. This host run used ai-edge-litert 2.5.0 and NumPy 2.3.5. The instrumentation suite separately runs the complete Android signal path with the bundled interpreter. Each component in the host fixture must keep a peak amplitude above 0.1 and fall within 1 Hz of its target. See [measurements](verification/poly.txt).

| Simultaneous input (Hz) | Measured output (Hz) | Intended equal-tempered notes (Hz) |
| --- | --- | --- |
| 446, 659 | 440.02, 659.25 | 440.00, 659.26 |
| 214, 337, 444 | 219.98, 329.62, 440.02 | 220.00, 329.63, 440.00 |
| 259, 390 | 261.61, 391.98 | 261.63, 392.00 |
| 220, 440, 660 | 219.98, 440.02, 659.99 | 220.00, 440.00, 659.26 |

For the octave and fifth fixture the highest component stayed close to the third harmonic. The tests do not establish accuracy on unvoiced sounds, moving pitches, overlapping overtones, noisy takes or live singers. Old processed files are immutable. Apply the new correction to the original source.

## Load and error handling

The functional checks and audio deadline measurements are independent. A passing functional result allows underruns to be recorded and reviewed. Run `tests/load.sh` after setting up the build tools. Each 10-second case uses four synthesized demo tracks. Additional lanes use separate readers of the same cached PCM file, gain automation, two groups and sends. The Java heap limit is 64 MiB. The numbers below describe one run of the 0.3.1 engine on the cloud JVM with three software emulators running. Cases execute in order, so the later runs benefit from JIT warmup. No hardware audio driver or native rack is used in this test.

| Tracks | Total render time (s) | 99th percentile block (ms) | Slowest block (ms) |
| ---: | ---: | ---: | ---: |
| 4 | 0.260 | 1.05 | 27.45 |
| 16 | 0.230 | 1.62 | 17.18 |
| 32 | 0.160 | 0.36 | 2.54 |
| 64 | 0.268 | 0.51 | 7.07 |

The prior 0.2.0 build took 1.390–1.460 s in the same 64-track fixture. R.Hit now mixes a whole lane into reusable stereo and send buffers, skips neutral effect chains, avoids fade calculations away from the boundaries and reuses pan coefficients for static controls. The demo WAV matched the 0.2.0 export byte for byte. Invalid and truncated WAV inputs, an oversized WAV and a reversed loop range were rejected.

### Effects under load

`tests/native.sh` also runs `MixTest`. This creates 20 separate 10-second PCM files alongside four instrument tracks. It activates two pitch shifters, four full LV2/CLAP/VST3 racks, filtering, gating, compression, drive, automation, two buses and sends. The files may be cached by the OS. Each run rendered exactly 480,000 stereo frames with finite peak values and no samples above the limiter ceiling.

| Run | Total (s) | 99th percentile (ms) | Worst (ms) | Blocks over their audio duration |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 1.115 | 3.62 | 22.01 | 5 / 938 |
| 2 | 0.930 | 3.02 | 18.99 | 5 / 938 |
| 3 | 0.886 | 5.63 | 10.95 | 1 / 938 |

A separate spectral test measured the strongest output of the mono tuner for nine off-pitch sine tones from 112 to 873 Hz. Each output was within 0.35 Hz of its intended pitch and retained peak amplitude above 0.36 for a 0.4 input. The 446 Hz component moved to 440 Hz. These tones do not measure vocal quality.

Even with ample total rendering throughput, individual blocks exceeded 10.67 ms. These measurements cannot guarantee uninterrupted live processing.

### Listening and mastering

Live mode computes each block as it plays. In **Export → Prepare & listen** the stereo WAV renderer first writes the mix or loop to a temporary private file with no directory entry. Playback then uses a large sequential output queue. Leaving the activity or stopping closes the file. This mode excludes the click and uses local output. Its samples matched the stereo export. The Audio settings panel reports AudioTrack underruns, actual output buffer size and slowest render block. For prepared playback this time refers to the offline render.

The stereo loudness meter uses 48 kHz K-weighting, 400 ms blocks, 100 ms steps, an absolute gate of −70 LUFS and a relative gate 10 LU below the first average. A 0.01 LU histogram bounds memory. Three 24-tap interpolators add the between-sample phases for a 4× peak estimate. The analyzer measured −17.428 LUFS-I and −3.216 dBTP on the demo. FFmpeg reported −17.4 and −3.2 on the same WAV. The tests include silence, a stereo 1 kHz reference tone and a 12 kHz intersample peak. This is an estimate with no broadcast certification. The assistant suggests master gain constrained by estimated headroom. Recheck loudness after applying a change because limiting can affect the result.

```bash
ffmpeg -hide_banner -i build/tests/demo.wav -af ebur128=peak=true -f null -
```

### Five-minute project

`LongSessionTest` runs on the host JVM with a 32 MiB heap. It streams a synthetic 14,400,000-frame source through WAV import, rendering and loop preview, saves a project, deletes its own test source and restores a new copy. It compares checksums of the pre- and post-restore renders, verifies a 57,600,044-byte stereo WAV and checks a short span of every second for signal. This is a file and memory test. A five-minute microphone capture on a phone is still outstanding.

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
