# Engineering and verification · 0.4.0

## Data flow

* The four sections in each editor work on one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app reads long JSON documents in 65,536-character SQLite segments to avoid transferring an entire large row through one CursorWindow. Old takes are retained for undo.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. Live edits coalesce on a worker that prepares a new renderer. At the next block boundary playback ramps into its output over up to 96 frames. Delay tails can reset. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. The Tonus port controls retune time and tolerance and can relax correction on sustained notes. Captured files are not overwritten by tuning.
* The PitchNet-derived resampler uses 147 precomputed Kaiser-windowed kernels for the 48,000 to 22,050 Hz ratio. Offline inference uses Google LiteRT 1.4.1 and the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction uses model predictions to identify notes and refine the choice of local spectral peaks, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Offline operation

The WebView editor uses `https://rhit.invalid/` as an isolated origin. The Android request handler resolves an allowlisted local path inside the APK or returns an empty response. WebView network loads are blocked. File and content URL access are disabled in the renderer. The APK requests only microphone permission. The model, interpreter, native rack, typefaces and notices are inside the signed package. Android's picker receives `EXTRA_LOCAL_ONLY` on import, restore and export. Use files already available on the device. Whether another file manager later synchronizes a chosen folder depends on the user's device settings. The app has no account service, analytics or cloud sync.

The local capture and mixing path never opens a desktop connection automatically. Optional JACK and PipeWire routing uses an explicitly selected Android local socket to a separate USB-connected host. This feature requires the companion and was excluded from the airplane-mode tests.

`tests/offline.sh` checks that a disposable emulator reports airplane mode on, Wi-Fi and mobile data off, no default network and no adb reverse mappings. It repeats these checks after instrumentation. The suite also checks that Android denies the Internet permission to the app and that the editor blocks network loads. Separately, `tests/ui.py` runs five fresh offline Chromium contexts. It reads resources directly from the signed archive, fails on requests outside the APK, checks that the browser reports offline and tests project reloads.

### Editing without WebView

Choose **Android editor** in the WebView menu or **More → WebView editor** on Android. Both load the most recently opened version from the same SQLite library. They share the audio engine, PCM sources and export code. A successful WebView launch clears the recovery preference. If Android reports a renderer loss, the activity stops transport, disconnects the optional bridge, discards the WebView and starts the native editor. If that editor also fails to initialize, Quick recorder is available as a last resort. Unsaved controls and transient playback state are not restored.

The [native editor](images/native-android15.png) uses Android views. It supports recording, waveform navigation, clip editing, denoising, rhythm and pitch entry, local pitch analysis, lyrics, mixer controls, automation, bundled effects, level matching and all seven outputs. It locks edits during transport. The interactive staff, live spectrum, desktop link, live mix override and custom slice ordering still use WebView. The native editor offers preset slice sequences. Both localized demo projects are generated from the same original patterns during the build.

## Evidence

[Signed test APK](../dist/R.Hit.apk) · [Host run](verification/0.4.0/host.txt) · [Clean rebuild](verification/0.4.0/clean-build.txt) · [Earlier 0.3.1 report](https://github.com/salbatro-p/R.Hit/blob/121bce7/docs/ENGINE.md)

Version 0.4.0, version code 6, contains 12,218,771 bytes. The installed packages pulled from the API 30 and API 35 (4 KiB) emulators matched the distribution file byte for byte.

* APK SHA-256 `8ba803f19dcbfdb01ab09709b664b39457b04049468becfc1a3a53498df6e2c5`
* Test certificate SHA-256 `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`

| Check | Observed result |
| --- | --- |
| Build and package | Clean source tree and empty dependency cache with SDK 35, build-tools 35.0.0 and NDK r28c. All 55 uncompressed entries matched. This comparison excludes ZIP timestamps and signature blocks. APK v2/v3, asset contents, alignment, sole microphone permission, 24 library headers and API 26 import-name checks passed. ARM libraries were inspected statically. |
| Host audio and projects | The English and Arabic native demos rendered the same PCM as the WebView demo. Tests covered quantization, split, trim, timing, lyrics, invalid inputs, gate, EQ, panning, preview cancellation, automation, native effects and the five-minute session below. Restored project audio matched the source mix byte for byte. |
| [Independent export decoding](verification/0.4.0/final-host.txt) | The JVM audio reader decoded four interleaved channels at 137 BPM. All 168,175 frames of each channel matched the corresponding mono WAV in the stems ZIP, including the muted and non-solo tracks. The MIDI reader validated the pitch, channel, note boundaries, velocity and a multi-byte-length Arabic lyric at the start of bar two. |
| Offline browser UI | Chromium loaded the signed assets in five isolated contexts. English widths were 393 and 852 px, Arabic widths 320, 390 and 800 px. Tests covered the editor, MIDI, patterns, history, offline reload, effects, graph, mastering, editor handoff command and failure callbacks. The host simulates Android callbacks. |
| [Android 11 editor switch](verification/0.4.0/android-11-switch.txt) | Airplane mode before and after. Edited the MIDI pattern in WebView, opened the same project in the Android editor, muted a channel, returned to WebView and verified the edit, undo and redo against the shared SQLite revisions. |
| [Android 11 native editor](verification/0.4.0/android-11-native.txt) | The explicit native launch loaded the Arabic project and passed step input, history, mute, navigation and the bundled plug-in checks. It saved 40,960 frames and retained the original after noise reduction. Adaptive playback reached 48,000 frames with zero reported underruns. |
| [Android 15 native editor](verification/0.4.0/android-15-native.txt) | API 35, 4 KiB pages, ordinary launch after a recorded renderer failure. In airplane mode the editor loaded an Arabic project, edited notes and mute state, exercised undo, redo, navigation and all four bundled plug-in formats. It saved 39,424 synthetic microphone frames, cleaned the take, kept the muted source, generated all seven outputs in memory and restored the ZIP under a new ID. Quick recorder separately captured 16,384 frames, played 120,000 frames and produced WAV and ZIP. |
| [Android 15 WebView failure](verification/0.4.0/android-15-webview.txt) | Retrying the WebView editor on the 4 KiB emulator failed. CrRendererMain raised SIGTRAP. The app returned to the [Android editor](images/native-recovery.png) and remembered that choice on restart. The original test message calls any non-WebView screen a recorder. Logcat and the screenshot identify the editor. The test now distinguishes both screens. |
| [Android 15 ART, 16 KiB](verification/0.4.0/android-15-runtime16.txt) | Stand-alone engine test passed on API 35 x86_64 with 16,384-byte pages. It exercised the six packaged libraries, including two rack and ARA runs and the local model. MIDI 69 and 76 were detected. Corrected peaks were 440.016 and 659.245 Hz. This run excluded installation, Activity startup, audio hardware and document pickers. |
| [Linux desktop audio](verification/0.4.0/bridge.txt) | A new helper build passed graph loopback using JACK dummy and PipeWire's JACK library. Both short runs reported zero overflow blocks. JACK ran without real-time scheduling and reported a memory lock warning. This check did not connect Android over USB. |

### Android 11 audio and documents

On the API 30 x86_64 emulator, [offline instrumentation](verification/0.4.0/android-11.txt) exercised WebView startup, language and licenses, the native rack and ARA2, microphone denial and cancelled picker callbacks, history, PDF, AudioRecord, live and prepared playback, local inference and tuning, editing, all seven document outputs, mastering and Quick recorder. Test microphone data is synthetic. For document tests the suite supplied Android MediaStore URIs to the picker callback, read the results and removed the temporary documents. It re-imported the WAV, cleaned the selection, rearranged slices, split the clip, reloaded the session and restored the archive to a fresh SQLite ID.

In the first ten-second demo run, forced live mixing completed 480,000 frames with 719 AudioTrack underruns and a 4,264-frame buffer. Prepared playback completed the same 480,000 frames in a static buffer with zero reported underruns. The [initial trace](verification/0.4.0/android-11-first.txt) includes an error in the shell wrapper after instrumentation returned PASS. The script was edited while that run was in progress, so the wrapper could not complete its final connectivity check. The independent repeat above used a stable script and rechecked connectivity. Forced live playback again missed deadlines with 759 underruns. The prepared run again reported zero. The repeat captured 345,600 frames and measured 440.016 and 659.245 Hz after tuning the two-tone fixture.

On Android 15 the one-second, 48,000-frame demo selected prepared mode automatically. Both adaptive playback and explicit preview used a static buffer and reported zero underruns. A first test take was too short for the half-second noise reducer requirement. The test now waits for at least 0.8 s of input before requesting cleanup.

All Android results used CPU emulation without KVM. The live path missed deadlines and cannot be called glitch-free. These runs cannot measure physical microphone quality, monitoring delay, Bluetooth, ARM execution, USB clock drift, battery drain, heat or sustained live overdubbing. The native Android 15 output checks do not exercise the system picker. Store release signing and certification remain open.

For a stand-alone ART check, set `ANDROID_SERIAL` to the disposable emulator and run `tests/runtime.sh`. It puts the distributed APK and a test DEX on the class path, loads the APK libraries and deletes the temporary copies. Run `tests/offline.sh` separately for the Activity.

## Pitch correction

The original two-tone test verified MIDI note identities and sample count. A frequency check exposed a defect in 0.3.0. With 446 Hz and 659 Hz as inputs, the stand-alone harness measured 433.09 Hz and 646.03 Hz after correction. The note model identified the right keys, but using the coarse contour bins directly as tuning offsets introduced a bias.

Version 0.3.1 uses the detected notes to find local peaks, estimates sub-bin frequency from the main lobe of the Hann window and rotates groups of harmonic bins using a smoothed frequency correction. The separate mono tuner now spaces its crossfading delay taps by whole periods of the tracked fundamental to reduce cancellation.

Run `tests/poly.sh` after `tests/verify.sh`. Java resamples the input and applies the shifter. Python LiteRT loads the actual TFLite file from the signed APK. This host run used ai-edge-litert 2.5.0 and NumPy 2.3.5. The instrumentation suite separately runs the complete Android signal path with the bundled interpreter. Each component in the host fixture must keep a peak amplitude above 0.1 and fall within 1 Hz of its target. See [measurements](verification/0.4.0/poly.txt).

| Simultaneous input (Hz) | Measured output (Hz) | Intended equal-tempered notes (Hz) |
| --- | --- | --- |
| 446, 659 | 440.02, 659.25 | 440.00, 659.26 |
| 214, 337, 444 | 219.98, 329.62, 440.02 | 220.00, 329.63, 440.00 |
| 259, 390 | 261.61, 391.98 | 261.63, 392.00 |
| 220, 440, 660 | 219.98, 440.02, 659.99 | 220.00, 440.00, 659.26 |

For the octave and fifth fixture the highest component stayed close to the third harmonic. The tests do not establish accuracy on unvoiced sounds, moving pitches, overlapping overtones, noisy takes or live singers. Old processed files are immutable. Apply the new correction to the original source.

## Load and error handling

The functional checks and audio deadline measurements are independent. A passing functional result allows underruns to be recorded and reviewed. Run `tests/load.sh` after setting up the build tools. Each 10-second case uses four synthesized demo tracks. Additional lanes use separate readers of the same cached PCM file, gain automation, two groups and sends. The Java heap limit is 64 MiB. The numbers below describe one run of the 0.4.0 engine on the cloud JVM. Cases execute in order, so the later runs benefit from JIT warmup. No hardware audio driver or native rack is used in this test.

| Tracks | Total render time (s) | 99th percentile block (ms) | Slowest block (ms) |
| ---: | ---: | ---: | ---: |
| 4 | 0.192 | 0.75 | 2.73 |
| 16 | 0.158 | 0.69 | 3.18 |
| 32 | 0.156 | 0.45 | 3.05 |
| 64 | 0.225 | 0.40 | 1.94 |

The prior 0.2.0 build took 1.390–1.460 s in the same 64-track fixture. R.Hit now mixes a whole lane into reusable stereo and send buffers, skips neutral effect chains, avoids fade calculations away from the boundaries and reuses pan coefficients for static controls. The demo WAV matched the 0.2.0 export byte for byte. Invalid and truncated WAV inputs, an oversized WAV and a reversed loop range were rejected.

### Effects under load

`tests/native.sh` also runs `MixTest`. This creates 20 separate 10-second PCM files alongside four instrument tracks. It activates two pitch shifters, four full LV2/CLAP/VST3 racks, filtering, gating, compression, drive, automation, two buses and sends. The files may be cached by the OS. Each run rendered exactly 480,000 stereo frames with finite peak values and no samples above the limiter ceiling.

| Run | Total (s) | 99th percentile (ms) | Worst (ms) | Blocks over their audio duration |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 1.035 | 3.14 | 11.22 | 1 / 938 |
| 2 | 0.825 | 1.22 | 1.47 | 0 / 938 |
| 3 | 0.805 | 1.16 | 2.77 | 0 / 938 |

In the clean rebuild run with additional emulators competing for CPU time, 6, 4 and 5 of the 938 blocks exceeded their duration in the three repetitions.

A separate spectral test measured the strongest output of the mono tuner for nine off-pitch sine tones from 112 to 873 Hz. Each output was within 0.35 Hz of its intended pitch and retained peak amplitude above 0.36 for a 0.4 input. The 446 Hz component moved to 440 Hz. These tones do not measure vocal quality.

Even with ample total rendering throughput, individual blocks exceeded 10.67 ms. These measurements cannot guarantee uninterrupted live processing.

### Listening and mastering

Live playback renders audio in blocks. Both editors normally time the first two full 512-frame blocks while queuing the initial output. When both take longer than 10.67 ms and playback has not started, the player can release the live output and prepare the whole mix. This applies to local projects up to 30 seconds playing from zero, with free cache space for stereo PCM plus 40 MiB. Backing playback, loops, a click, pending live edits and a connected desktop link disable this switch. The WebView setting **Audio → Always mix live** also disables it. Slowdowns later in a live session do not trigger a restart.

**Export → Prepare & listen** renders the stereo mix or loop to an unlinked private file before playback. A single pass of 512 frames to 12 seconds uses a static AudioTrack buffer when the device accepts it. The app loads up to 2,304,000 bytes of PCM into the track before playback. Longer previews, loops and the fallback use a sequential output queue. Stopping or leaving the activity closes the file. Preparation delays the start and locks editing. Prepared listening excludes click and desktop output. Its PCM matched the stereo export. The WebView audio panel reports underruns, buffer size and slowest render block. In prepared mode this time measures the offline render.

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
