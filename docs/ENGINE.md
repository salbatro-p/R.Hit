# Engineering and verification · 0.12.1 preview

## Data flow

* The four sections in each editor work on one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app reads long JSON documents in 65,536-character SQLite segments to avoid transferring an entire large row through one CursorWindow. Old takes are retained for undo.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. Live edits coalesce on a worker that prepares a new renderer. At the next block boundary playback ramps into its output over up to 96 frames. Delay tails can reset. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. The Tonus port controls retune time and tolerance and can relax correction on sustained notes. Captured files are not overwritten by tuning.
* The PitchNet-derived resampler uses 147 precomputed Kaiser-windowed kernels for the 48,000 to 22,050 Hz ratio. Offline inference uses Google LiteRT 1.4.1 and the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction uses model predictions to identify notes and refine the choice of local spectral peaks, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Offline operation

The WebView editor uses `https://rhit.invalid/` as an isolated origin. The Android request handler resolves an allowlisted local path inside the APK or returns an empty response. WebView network loads are blocked. File and content URL access are disabled in the renderer. The APK requests only microphone permission. The model, interpreter, native rack, typefaces and notices are inside the signed package. Android's picker receives `EXTRA_LOCAL_ONLY` on import, restore and export. Use files already available on the device. Whether another file manager later synchronizes a chosen folder depends on the user's device settings. The app has no account service, analytics or cloud sync.

The local capture and mixing path never opens a desktop connection automatically. Optional JACK and PipeWire routing uses an explicitly selected Android local socket to a separate USB-connected host. This feature requires the companion. The standalone suite disallows any adb reverse mapping. The [separate desktop input test](../bridge/README.md#verify-an-android-recording-through-the-desktop-graph) sets up one temporary mapping while the emulator stays in airplane mode, then removes it and rechecks connectivity.

`tests/offline.sh` checks that a disposable emulator reports airplane mode on, Wi-Fi and mobile data off, no default network and no adb reverse mappings. It repeats these checks after instrumentation. The suite also checks that Android denies the Internet permission to the app and that the editor blocks network loads. Separately, `tests/ui.py` runs five fresh offline Chromium contexts. It reads resources directly from the signed archive, fails on requests outside the APK, checks that the browser reports offline and tests project reloads.

### Editing without WebView

Choose **Android editor** in the WebView menu or **More → WebView editor** on Android. Both load the most recently opened version from the same SQLite library. They share the audio engine, PCM sources and export code. A successful WebView launch clears the recovery preference. If Android reports a renderer loss, the activity stops transport, disconnects the optional bridge, discards the WebView and starts the native editor. If that editor also fails to initialize, Quick recorder is available as a last resort. Unsaved controls and transient playback state are not restored.

Before opening a WebView, R.Hit checks the installed provider. If Android reports no package, the current provider crashed on this installation, or Android 15 x86_64 uses the affected AOSP WebView 124.0.6367.219, the project stays in the Android editor. The check runs before releasing native controls or disconnecting an active USB link. After a renderer crash the device stores the package name, version and installation timestamp locally. Switching providers or installing an update allows a new attempt through **More → WebView editor**. A process that Android terminated without a crash is eligible for manual retry. The version-specific exception does not affect ARM phones. A crash of the installed provider on any architecture still activates the local check.

The [native editor](images/native-android15.png) uses Android views. It supports recording, waveform navigation, clip editing, denoising, rhythm and pitch entry, local pitch analysis, lyrics, mixer controls, automation, bundled effects, level matching and all seven outputs. It locks edits during transport. The interactive staff, live mix override and custom slice ordering still use WebView. The native editor offers preset slice sequences. Both localized demo projects are generated from the same original patterns during the build.

## Recording recovery

Since 0.5.0 the recorder registers its new file, source project and revision, placement, timing compensation, language and start time in SQLite before the first captured sample. Each completed block is written to the OS before the reported frame count advances. A normal stop syncs the file. The new project revision and removal of the pending entry commit together. Only then does the editor load the saved revision. Recording does not depend on a WebView callback to save audio.

The next launch checks for pending recordings before opening the editor. A worker discards empty captures and trims an incomplete last PCM16 sample. It scans the surviving audio and opens a new project with a copy of the saved arrangement, the original start position and the new take. Solo flags are cleared on that copy to keep the new take audible. If the saved revision is unavailable, recovery saves the recording on its own. Unfinished files in use by another activity are skipped. A failed database transaction keeps the pending reference for retry.

Free space is checked at the start and approximately once per second of captured audio. The 16 MiB threshold leaves room for saving but cannot reserve space against other writers. A disconnect or storage warning triggers an attempt to save partial audio. Recovery covers complete samples already written by this version. It cannot restore a lost filesystem, a cleared app, samples in the input driver or earlier untracked files. A process stop and a power loss have different persistence guarantees.

### Input level and waveform

The meter counts signed PCM16 samples equal to −32768 or 32767 and reports the maximum absolute sample relative to 32768. This is a sample peak, distinct from the interpolated master peak. A full-scale sample can be a warning even when distortion is inaudible. The clip panel measures the whole source before trimming or effects.

The recording display reads a rolling history of 128 peak values, each covering 1,024 frames at 48 kHz. The two editors show about 2.73 seconds of input. A separate 8,192-entry array tracks the entire take and merges adjacent buckets by maximum when full. A completed take can be saved with a 128-column preview without a second full file scan. A peak close to a column boundary can appear in both neighboring columns. Imports, recovery and archive restores recalculate the peaks from PCM. The host meter test compares 13 lengths up to 14.4 million samples under a 24 MiB JVM heap with variable input block sizes. It checks the last 128 windows, full-scale counts, no missing source peaks and rejection of a truncated file.

## Prepared backing

When recording with backing enabled, both editors default to preparing a local mix. The user can switch off **Prepare backing first** for immediate live overdubbing. An active desktop link uses live routing. The separate **Always mix live** preference controls ordinary playback.

The renderer starts at the recording cursor rounded to a frame, honors mute, solo, automation and the optional click, and runs once to the end of the session. It initializes effects at that cursor, so it does not include delay tails from before the start. Preview and file export exclude the click. A host test compared every sample of live and prepared output starting at frame 18,377 with and without the click at 119 BPM. It also tested loop isolation, an interrupted render, partial queue writes and out-of-range seeks.

An anonymous scratch file holds four bytes per frame plus a WAV header. Preparation checks for the required space plus a 32 MiB margin. When the platform accepts a static AudioTrack and the duration is between 512 frames and 12 seconds, the app loads the whole mix into the output track. Otherwise it primes a streaming output and resumes at the first unqueued frame. A dedicated audio worker keeps that queue filled while the recorder writes the dry microphone input. Preparation can be cancelled. The microphone starts only after preparation, then playback starts. Capture can continue after the backing ends.

This avoids concurrent synthesis and mixing during a local overdub. It does not synchronize the clocks of the input and output devices. Use headphones to avoid acoustic bleed. Manual trim compensation corrects a fixed delay only. A phone loopback test is still needed to check timing.

## Recording delay and timing warnings

Both editors expose the same opt-in test. It opens the same microphone source and static stereo output format used for a short prepared backing at 48 kHz. The recording starts first. Four independent noise codes are spaced 33,600 frames apart. Each code is 2,048 frames long with tapered edges and a peak below −20 dBFS. No test audio is written to storage. A private input buffer is cleared after analysis. Leaving the activity cancels the measurement. A test that times out, clips, fails to finish playback or reports an output underrun cannot produce an estimate.

The [detector](../app/src/main/java/p/rhit/DelayProbe.java) computes normalized cross-correlation with a 32,768-point FFT for each response, with guard regions beyond the allowed 0–500 ms range. It accepts either polarity, requires a coefficient of at least 0.32, rejects ambiguity outside a 1 ms neighborhood and requires all four delay estimates to agree within 3 ms. The middle pair is averaged. The user can apply the rounded millisecond value, enter a different value or cancel. The setting is shared between editors for new local overdubs. It trims the audible start while retaining the original PCM. It does not change hardware latency or repair lost audio. The desktop link has its own manual control in the WebView editor.

[Host cases](../tests/TimingTest.java) cover exact sample positions, reversed polarity, gain changes, noise, secondary reflections and small timing variation. The rejection cases include silent input, clipping, a missing burst, excessive variation, ambiguous reflections, offsets outside the supported range and a short capture. The same test verifies the 24-band display and the warning logic.

A separate [channel simulation](verification/0.11.1/probe.txt) exercises 184 deterministic cases. Run `tests/probe.sh` with a JDK. In 80 cases the signal had variable gain, alternating polarity, a low-pass filter, Gaussian noise, a secondary reflection and clock variation of up to ±120 ppm. The largest absolute error was nine frames (0.1875 ms). All 80 weak responses and 24 near-equal reflections were rejected. These figures describe synthetic signals.

During prepared overdubs the recorder checks the playhead every 2,048 input frames for roughly the first second and every 8,192 frames after that. With fewer than three valid pairs the clip editor asks the user to check the alignment because measurements are insufficient. It ignores the interval before output starts and observations after playback ends. A counter reversal, a spread over 4,800 frames (100 ms) across at least three valid observations or a reported underrun flags the take for review. The output cursor is now sampled before stopping the microphone. The range describes counter variation during capture. It cannot give a calibrated offset. The absence of a warning cannot prove alignment, particularly for a short clip.

For unmonitored capture, the recorder requests at least 500 ms of input buffer capacity and continues to read 512 frames at a time. A wired live monitor uses the shorter buffer. Spectrum analysis runs on demand in the WebView bridge or on a background worker for the native master view. The audio worker publishes at most 512 frames at a time without waiting for the display. Meter peaks, raw PCM writes and the recovery journal remain independent of the spectrum.

## Stereo meters

The output level follows the highest absolute sample across both channels, with peak decay between blocks. The microphone path is mono. This display is a sample meter. Use the separate loudness analysis for integrated LUFS and estimated intersample peaks.

In both editors, the Export screen displays 24 frequency bands. The analyzer takes a 512-frame Hann-windowed snapshot at 48 kHz. Left and right feed the real and imaginary inputs of a single FFT. Conjugate pairs recover both spectra independently so a sound in one ear or two signals with opposite polarity remain visible. The height of each band follows the strongest channel and frequency in its range. The relative heights use −72 to 0 dBFS, with coherent gain compensation for a sinusoid centered on a bin. DC is omitted. The first bin is at 93.75 Hz. This short display window cannot distinguish separate deep bass pitches or catch every transient.

The reader copies the latest block before doing the transform. If the reader is busy, the writer skips the display update. The native view allows one outstanding calculation and discards results from a prior transport session. The audio thread never waits for a chart draw.

## Evidence

### 0.12.1 offline reliability

The [signed test APK](../dist/R.Hit.apk) has SHA-256 `3d6a4ef5a9c549dd622e686f637801376064f4eef9bd61139c0b778c886c7669`. It is 12,288,403 bytes, with version code 17. The [package and ABI checks](verification/0.12.1/package.txt) cover the signing certificate, microphone-only permission, packaged assets, native entry points and all four architectures.

The [editor policy](../app/src/main/java/p/rhit/EditorPolicy.java) prevents an unsafe handoff while keeping the current project open. A [host test](../tests/EditorPolicyTest.java) distinguishes a missing provider, the failing Android 15 combination, unaffected packages and architectures, crash memory and updates. This changes the app's behavior. Android System WebView is a separate installed component.

For adaptive local playback of up to 30 seconds without looping, [the playback budget](../app/src/main/java/p/rhit/PlaybackBudget.java) now prepares the audio when both initial blocks consume at least half a block period. It retains the previous protection against repeated starvation. A single slow render with a fast second block is insufficient. When rendering live, a sustained high cost can reserve additional space inside the existing AudioTrack. Recording and desktop routing keep their startup thresholds. Forced live playback can still miss deadlines on an overloaded device.

The [timing tests](../tests/TimingTest.java) check zero, one and two usable playhead pairs, stable readings, and a first observation after a short backing has already ended. The [signed UI tests](verification/0.12.1/ui.txt) distinguish insufficient timing information from measured variation in both languages. Neither message estimates acoustic latency.

The [host verification](verification/0.12.1/host.txt) compared all 55 entries with an independent build, checked 168 combinations of screen size, language and transport state, and exercised synthetic microphone input up to five minutes. [Sanitizer runs](verification/0.12.1/live-memory.txt) compared 1,771,228 native frames and 100,834 Java fallback frames with zero differing samples. Further checks covered [pitch correction](verification/0.12.1/poly.txt), [delay estimation](verification/0.12.1/probe.txt), [stereo displays](verification/0.12.1/stereo-compare.txt), a [Linux mixer comparison](verification/0.12.1/benchmark.txt) and [JACK and PipeWire loopback](verification/0.12.1/bridge.txt). These are host tests. They cannot establish Android microphone latency, playback stability or sustained thermal performance.

### Offline device checks in 0.12.1

The [Android 8 upgrade](verification/0.12.1/android-8-upgrade.txt) compared both installed APKs, retained all 48,000 audio frames and verified the Arabic project, trim, gain and undo history. With no provider installed, [two successive requests](verification/0.12.1/android-8-renderer.txt) to switch editors stayed in the same Android editor. The [take verification](verification/0.12.1/android-8-reopen.txt) checked the WebView construction count, editor identity, 46,592 byte-identical frames, lyrics, undo and redo. Both runs confirmed airplane mode, disabled Wi-Fi and mobile data and no default network before and after the test.

## Archived measurements for 0.12.0

### 0.12.0 stereo monitoring

The [signed preview](../dist/R.Hit.apk) is 12,288,403 bytes. SHA-256 `3807a3db86fddf8723e6dfc4c7d41f2525deb8b6887483b847be03245be94eed`. The [packaging checks](verification/0.12.0/package.txt) confirmed APK v2 and v3 signatures, the same test certificate as 0.11.2, and microphone-only permissions. All 55 uncompressed APK entries matched the rebuild in the [host run](verification/0.12.0/host.txt).

The [same 3 kHz tone](verification/0.12.0/stereo-compare.txt) on the right channel alone produced a zero-height bar in the previous implementation. With the [new analyzer](../app/src/main/java/p/rhit/DisplaySpectrum.java), the same half-scale signal reached 92% of the chart on the left, on the right and in both channels with reversed polarity. Run [the comparison](../tests/stereo-compare.sh) after the engine tests.

The [stereo meter test](../tests/StereoMeterTest.java) compared 432 band values with independent direct Fourier calculations and exercised right-only, inverted, full-scale, silent and Nyquist inputs. It offered 100,000 alternating mono and stereo buffers while a reader checked for mixed snapshots. The [offline browser tests](../tests/ui.py) checked actual APK assets in five sizes and languages, including Arabic at 320 pixels wide. Known display inputs checked bar order, scaling and silence. The transport test covered 168 layout and state combinations.

The [native stress suite](verification/0.12.0/live-memory.txt) reported zero differences across 1,771,228 native frames and 100,834 Java frames. Other checks covered [184 simulated delay responses](verification/0.12.0/probe.txt), [local pitch correction](verification/0.12.0/poly.txt), a [Linux mixer comparison](verification/0.12.0/benchmark.txt) and [JACK and PipeWire loopback](verification/0.12.0/bridge.txt). JACK could not lock the requested memory on this host. Both loopback checks passed. Linux timing results only describe this host.

### Offline emulator checks

On Android 8, the [update from 0.11.2](verification/0.12.0/android-8-upgrade.txt) preserved the Arabic project, all 48,000 test frames, trims, gain and revision history. The [native test](verification/0.12.0/android-8-native.txt) saved 45,568 frames and exercised noise reduction, the seven export writers, project restoration, prepared audio and Quick recorder. A right-only 3 kHz test signal went through the installed meter. The test checked the peak and band reported by the bridge, inspected pixels drawn by the Android view, checked an unrelated band remained empty, and checked that clearing the meter removed the signal. The prepared playback check independently confirmed that the real player supplied a spectrum block.

The [screen capture test](../tests/transport-device.sh) checked the installed APK bytes and played the bundled Arabic demo in the native editor. During the [Android screenshot](images/device-spectrum.png), the playback position advanced from frame 65,664 to 85,248. Pixels from 13 of 24 bars crossed the test line 30% above the chart bottom. The [completed offline run](verification/0.12.0/android-8-spectrum.txt) reached 480,000 frames with zero reported underruns. The first attempt was stopped before screenshot extraction and the final connectivity check. Only the repeat counts here. These measurements exercise Android's display and playback APIs with emulated audio. They do not measure speaker output.

The Android 8 image had [no installed WebView provider](verification/0.12.0/android-8-renderer.txt). The [handoff](verification/0.12.0/android-8-reopen.txt) reopened the native editor with 44,544 byte-identical audio frames and checked undo and redo. The WebView editor remained unavailable on this system image.

The [public checkout](verification/0.12.0/public-checkout.txt) passed package verification, navigation and layout checks with the same signed binary. The [Android 8 recovery run](verification/0.12.0/android-8-recovery.txt) passed after relaunch. The [interruption test](verification/0.12.0/android-8-interruption.txt) recovered 185,856 frames after force-stop and kept the take after a failed SQLite commit. The [desktop input test](verification/0.12.0/android-8-packets.txt) preserved 81,920 complete samples and discarded a partial packet on disconnect.

Android 8 reported [three live output underruns](verification/0.12.0/android-8-live.txt) both before and during the live edit test. Playback from the cursor used a prepared mix and reported zero underruns. The [longer overdub](verification/0.12.0/android-8-overdub.txt) raised a timing warning even with no reported underruns. This limits what the playback figures tell us about alignment during recording.

On Android 15 the [offline upgrade](verification/0.12.0/android-15-upgrade.txt) passed. An [initial native run](verification/0.12.0/android-15-native-incomplete.txt) reached Quick recorder after the spectrum and export checks. The cloud session ended before the final result and offline check, so this trace is incomplete. A [second interrupted run](verification/0.12.0/android-15-native-second-incomplete.txt) verified the displayed right-channel signal with a 39,936-frame recording saved earlier in the test. It also lacks the final result. A separate [16 KiB runtime test](verification/0.12.0/android-15-runtime16.txt) ran the APK code and libraries under ART, compared 96 audio blocks against the reference with zero PCM error and ran local pitch inference. It did not install or launch the interface.

### Android installations and editor checks

The [three installed copies](verification/0.12.0/installed.txt) matched the distribution byte for byte. The [Android 11 upgrade](verification/0.12.0/android-11-upgrade.txt) also preserved the 48,000 recorded frames and undo history. R.Hit 0.10.0 and Preview remained [installed side by side](verification/0.12.0/alongside.txt). The [editable archive transfer](verification/0.12.0/android-11-transfer.txt) produced a fresh project with the same Arabic lyrics and clip timing. All 48,000 input frames and 480,000 stereo mix frames matched.

* **Android 11.** The [WebView editor](verification/0.12.0/android-11.txt) captured 536,576 frames and passed the Arabic and English rotation, local pitch analysis, spectral cleanup, project restoration and seven export checks. The [native editor](verification/0.12.0/android-11-native.txt) saved 42,496 frames. [Switching editors](verification/0.12.0/android-11-switch.txt) preserved edits in both directions. A [reopened recording](verification/0.12.0/android-11-reopen.txt) retained 47,616 frames. [Deliberate renderer termination](verification/0.12.0/android-11-loss.txt) recovered the mute edit and all 43,520 original audio frames.
* **Android 11 touch input.** The [test](verification/0.12.0/android-11-touch.txt) confirmed the 50% peak and 92% band for a right-only signal, then tapped Play, Reset, Record and Stop. The demo finished 480,000 frames with zero reported underruns. The new recording held 347,648 frames. The [Arabic](images/device-ar.png) and [English](images/device-en.png) landscape screenshots came from Android's display. The test log contains their PNG hashes.
* **Android 15.** The [completed native run](verification/0.12.0/android-15-native.txt) saved 70,144 frames and exercised all seven exports. The [native relaunch](verification/0.12.0/android-15-recovery.txt) saved 41,984 more frames in a separate test. Both passed the prepared spectrum, plugin, denoise, Quick recorder and postflight connectivity checks. The two interrupted runs above do not count toward those results.
* **Interrupted sessions.** After force-stop, [Android 11](verification/0.12.0/android-11-interruption.txt) recovered 255,488 frames and [Android 15](verification/0.12.0/android-15-interruption.txt) recovered 199,680. On [Android 11](verification/0.12.0/android-11-packets.txt) and [Android 15](verification/0.12.0/android-15-packets.txt), disconnecting partway through a packet preserved 81,920 complete samples without switching to the microphone.
* **Desktop input.** The [JACK test](verification/0.12.0/android-11-jack.txt) and [two](verification/0.12.0/android-11-pipewire.txt) [PipeWire](verification/0.12.0/android-11-pipewire-repeat.txt) tests captured 106,496, 106,496 and 114,688 frames. No unexpected samples, missing packets, Android drops or companion overflow were reported. This used a test relay over adb. The [first resume test](verification/0.12.0/android-11-lifecycle-first.txt) saw only the Android system window when it tried to select the microphone. Home had already closed the idle connection. The test did not establish why the app controls were unavailable on resume.

### Playback and recording limits

Each row shows reported AudioTrack underruns while playing the same demo, without and with a live edit, followed by prepared audio from the cursor. The Android 11 and 15 emulators shared the host. Their clocks and load varied.

| Android | Forced live | Live edit | Prepared from cursor |
| --- | ---: | ---: | ---: |
| [8](verification/0.12.0/android-8-live.txt) | 3 | 3 | 0 |
| [11](verification/0.12.0/android-11-live.txt) | 54 | 33 | 0 |
| [15](verification/0.12.0/android-15-live.txt) | 6 | 2 | 0 |

The initial [Android 11 overdub](verification/0.12.0/android-11-overdub-first.txt) failed its timing observation check after saving a 74,752-frame take. The trace did not distinguish missing observations from a mismatch in saved metadata. The [Android 15 overdub](verification/0.12.0/android-15-overdub.txt) passed and flagged timing variation in the longer take. Zero reported output underruns do not guarantee microphone alignment.

### Isolated playback on Android 8

The [isolated comparison](../tests/live-upgrade.sh) played the same packaged ten-second demo twice in each version on one Android 8 emulator. No other emulator was running. The table gives the number of output underruns reported by AudioTrack. The last column started partway through the demo with a click track and automatically prepared the audio.

| Version and order | Live | Live with one edit | Prepared from cursor |
| --- | ---: | ---: | ---: |
| [0.11.0 first](verification/0.12.0/android-8-alone-previous-first.txt) | 12 | 6 | 0 |
| [0.11.0 repeat](verification/0.12.0/android-8-alone-previous-repeat.txt) | 6 | 3 | 0 |
| [0.12.0 first](verification/0.12.0/android-8-alone-current-first.txt) | 1 | 1 | 0 |
| [0.12.0 repeat](verification/0.12.0/android-8-alone-current-repeat.txt) | 3 | 5 | 0 |

Live playback still missed deadlines in both versions. The new run with five underruns after an edit also shows the variability between trials. The engine changed between these versions, including an optimization shipped in 0.11.1. Two trials cannot isolate the meter's cost or predict a phone's performance.

### Android 15 WebView and recovery

On a new read-only boot of the Android 15 x86_64 image, the emulator requested the Haswell-noTSX CPU profile instead of the earlier max profile. This was software emulation and several requested CPU features were unavailable. Both tests used Android System WebView 124.0.6367.219 in airplane mode, with Wi-Fi and mobile data off and no default route.

* The [independent page](verification/0.12.0/android-15-provider.txt) timed out after 120 seconds. This [control](../tests/provider/Page.java) loads static local HTML without JavaScript, app assets, or the R.Hit bridge. A timeout alone cannot identify a crash.
* The [app handoff](verification/0.12.0/android-15-reopen.txt) saved 43,520 microphone frames before opening WebView. The [renderer log](verification/0.12.0/android-15-renderer.txt) shows SIGTRAP in Chromium at the same library offset as [0.11.2](verification/0.11.2/android-15-renderer.txt). Changing the requested virtual CPU did not restore WebView. This result leaves the trigger undetermined.
* A separate boot using the default max CPU profile reproduced [the same crash](verification/0.12.0/android-15-renderer-repeat.txt) at offset `0x17971cc`. The [second handoff](verification/0.12.0/android-15-reopen-repeat.txt) recovered a different recording with 47,104 byte-identical frames.
* **WebView handoff failed. Native recovery passed.** R.Hit reopened the saved project in the Android editor. The test checked project identity, Arabic lyrics, byte-identical audio, undo and redo. For a device that repeatedly loses its renderer, continue in the Android editor. R.Hit remembers the failure locally.

These runs used emulated CPUs and synthetic microphone input. Physical microphone fidelity, acoustic round-trip latency, USB hardware, TalkBack, battery life and sustained ARM performance remain unverified.

## Archived measurements for 0.11.2

[Download Preview 0.11.2](https://raw.githubusercontent.com/salbatro-p/R.Hit/51824d76f586d17623d9e5e98c0f23bed9497545/dist/R.Hit.apk)

### 0.11.2 transport and accessibility

The signed [APK](https://raw.githubusercontent.com/salbatro-p/R.Hit/51824d76f586d17623d9e5e98c0f23bed9497545/dist/R.Hit.apk) is 12,284,307 bytes. SHA-256 `5010544bab5f7efe8bae1f5917e59b58db7c12b42b55818ee2fdd1faad12a486`. [Package checks](verification/0.11.2/package.txt) verified signatures, the Preview certificate, the microphone-only permission list and the assets against source. Of the 55 entries, only the CSS, studio JavaScript, manifest and three signing metadata files differ from 0.11.1. The rebuild matched all 55 uncompressed entries.

The [host suite](verification/0.11.2/host.txt) passed. A [fresh GitHub checkout](verification/0.11.2/public-checkout.txt) also passed signature, native symbol, offline navigation, transport and documentation checks without generated project fixtures. Chromium loaded the assets directly from the APK with networking disabled. The old layout clipped Play at 852 × 393. The updated [Arabic](images/landscape-ar.png) and [English](images/landscape-en.png) views leave the controls above the bottom navigation. The layout test exercised 14 viewport sizes in both languages at idle, during playback, recording, backing preparation, audio preparation and preview. It checked hit targets, labels and unavailable actions in 168 combinations. An additional 140 touch inputs verified both toggle directions for Loop and Metronome and a return to the start without scrolling. A [recording display test](verification/0.11.2/transport-long.txt) also supplied a 48-character project title, a 240:59.87 timer and a full-scale meter across all 28 size and language combinations. The four-hour value tests the layout only. Continuous recording at that duration is unverified. Labels were inspected programmatically. TalkBack has not been validated on a physical device.

[Restore tests](../tests/SessionTest.java) verified that two interrupted ZIPs, a missing recording, a recording short by one byte, a recording short by one frame and a missing completion marker all failed before saving. A separate failure at commit simulated a full disk. After each failure the directory still contained the same filenames and the original audio was unchanged. A subsequent complete archive restored an identical mix.

The [Android 8 update test](verification/0.11.2/android-8-upgrade.txt) installed Preview 0.11.2 over 0.11.1 in airplane mode with no default network. It recovered the Arabic project and compared 48,000 recorded PCM frames, gain, clip boundaries and both directions of the edit history.

The [installed Android 8 package](verification/0.11.2/installed.txt) was pulled back from the emulator and matched the GitHub download. The [native editor](verification/0.11.2/android-8-native.txt) saved a 44,032-frame take, denoised it while retaining the original, tested the plug-in rack and wrote seven outputs covering WAV, loop, multichannel, stem archive, MIDI, PDF and editable project. Quick Recorder captured 24,576 frames and produced WAV and ZIP files. The emulator microphone was synthetic. This run exercised the Android editor.

The [mixer stress suite](verification/0.11.2/live-memory.txt) compared 1,771,228 native frames and 100,834 Java fallback frames without a single differing sample. A separate [paired benchmark](verification/0.11.2/benchmark.txt) used 0.11.0 as its baseline. The [delay detector](verification/0.11.2/probe.txt) recovered 80 synthetic signals to within nine frames and rejected 104 weak or ambiguous returns. The [pitch analysis](verification/0.11.2/poly.txt) and [JACK and PipeWire loopbacks](verification/0.11.2/bridge.txt) were run locally on Linux. They do not measure acoustic latency or a physical USB cable.

The [Android 8 forced stop](verification/0.11.2/android-8-interruption.txt) left 169,472 frames. The recovered project included the verified prefix, clip position, trims, lyrics and the source revision. A second launch found no duplicate. In a separate simulated SQLite failure the original PCM survived rollback, and retrying saved one revision.

[Overdub testing](verification/0.11.2/android-8-overdub.txt) kept the microphone on a separate track and preserved trim, undo and redo. Both the short prepared backing and the longer streaming backing had zero output underruns. **Both takes also raised timing warnings.** The virtual input and output positions varied by 10,624 and 23,680 frames. These ranges describe the virtual device. Acoustic latency still requires a physical loopback test. The app rejected the inconsistent calibration signal and restored the original delay preference after testing.

On the Android 8 image, [WebView reported that no provider was installed](verification/0.11.2/android-8-renderer.txt). The editor handoff reopened the 50,688-frame take in the native editor. Project identity, Arabic lyrics, unmodified recording bytes, undo and redo survived. [A separate launch after the failure](verification/0.11.2/android-8-recovery.txt) tested the saved editor choice, recording, processing, exports and playback. The graphical WebView editor did not run on this image.

**Android 15 WebView failure.** The [provider log](verification/0.11.2/android-15-renderer.txt) shows SIGTRAP in the Chromium renderer while opening a saved 48,640-frame take. The native editor reopened the project. Its audio matched byte for byte, and the Arabic lyrics, undo and redo survived. [Recovery after relaunch](verification/0.11.2/android-15-recovery.txt) also passed. The WebView handoff failed. The [forced-stop test](verification/0.11.2/android-15-interruption.txt) recovered 227,328 frames. Long streamed backing produced a timing warning despite zero output underruns. The short backing test reported no timing warning.

A [separate 16 KiB page run](verification/0.11.2/android-15-runtime16.txt) used Android 15 x86_64 with the APK's code, libraries and model. It exercised the plug-in chain, ARA2 slice rendering, native PCM comparison and offline pitch inference. It did not install or launch the UI.

All three [installed copies](verification/0.11.2/installed.txt) matched the signed download. Each update from 0.11.1 preserved all 48,000 audio frames and the Arabic text, clip boundaries, gain and undo history. On Android 11, [switching between editors](verification/0.11.2/android-11-switch.txt) preserved the project and MIDI changes. A channel edit survived reloading, undo and redo. Chromium logged code −1 during the switch. Android [recorded exit code 0](verification/0.11.2/android-11-switch-process.txt) for that renderer process. The second WebView opened and showed the saved channel edit.

### Android 11 playback, recovery and desktop input

The [full editor run](verification/0.11.2/android-11.txt) checked five transport controls and the same project after rotation, in English and Arabic at 640 × 336 and 360 × 616. It recorded 286,208 frames and exercised the seven exports, plug-in rack, input denial, picker cancellation, pitch correction, clip editing and archive restore. The WebView demo logged **37 live output underruns** and zero with the prepared mix. The separate playback run below used the native editor. These are different runs under software emulation.

The separate [screen tap test](../tests/transport-device.sh) compared the installed APK byte for byte with the distribution. It waited for the landscape WebView to paint and captured Android's display in [English](images/device-en.png) and [Arabic](images/device-ar.png) at 960 × 540 pixels, with a 640 × 336 CSS viewport. An initial attempt stopped at the foreground check while Android system dialogs were active. Once the dialogs cleared, the [repeat run](verification/0.11.2/android-11-touch.txt) passed with airplane mode on and no default network before and after the test.

The test injected Android touchscreen events at the visible button centers in Arabic. With automatic preparation enabled, Play completed 480,000 frames with zero reported output underruns. Preparation took time on this emulator. The underrun count does not measure the wait before playback. The test tapped Return to start, checked the zero position, then tapped Record twice. A fifth track referenced a new 690,176-frame recording (14.38 seconds at 48 kHz). The test checked the track and frame count, not microphone fidelity. The separate browser test checks resetting from a nonzero position.

[Overdubbing](verification/0.11.2/android-11-overdub.txt) raised timing warnings on both backing lengths even with zero output underruns. [Interruption recovery](verification/0.11.2/android-11-interruption.txt) recovered 263,168 frames. [Deliberate renderer termination](verification/0.11.2/android-11-loss.txt) recovered the saved mute in revision 3.

| Offline desktop input | Captured frames | Complete markers |
| --- | ---: | ---: |
| [JACK](verification/0.11.2/android-11-jack.txt) | 131,584 | 936 |
| [PipeWire](verification/0.11.2/android-11-pipewire.txt) | 96,256 | 712 |
| [PipeWire repeat](verification/0.11.2/android-11-pipewire-repeat.txt) | 97,280 | 664 |

The three graph runs reported no unexpected samples, Android drops or companion overflows. [The visible controls test](verification/0.11.2/android-11-lifecycle.txt) switched from the microphone to Desktop, checked disconnection on Home, then returned to the microphone without reconnecting automatically. These runs used an ADB connection to a virtual device.

The [paired Android 11 render comparison](verification/0.11.2/android-11-compare.txt) timed 98,304 frames with exact PCM. Median time decreased from 603.0 to 391.2 ms and from 601.9 to 392.9 ms in the opposite run order, comparing 0.11.0 to 0.11.2. This engine change shipped in 0.11.1. The [separate original app](verification/0.11.2/alongside.txt) remained installed, and its [editable archive](verification/0.11.2/android-11-transfer.txt) transferred across package IDs.

### Offline Android tests for 0.11.2

The test devices used software CPU emulation. Android 11 and 15 used a system timeout multiplier of 5 during startup due to system service timeouts. ADB returned to the ordinary shell before the app tests. Microphone input is synthetic. Each linked run verified airplane mode, Wi-Fi and mobile data off, and no default network before and after testing. The three output underrun counts in each playback cell come from the demo, a live edit and the adaptive cursor start respectively. A completed run with nonzero underruns can have audible gaps.

| Check | Android 8 | Android 11 | Android 15 |
| --- | --- | --- | --- |
| Update from 0.11.1 | [Pass](verification/0.11.2/android-8-upgrade.txt) | [Pass](verification/0.11.2/android-11-upgrade.txt) | [Pass](verification/0.11.2/android-15-upgrade.txt) |
| Editor, recording and exports | [Pass](verification/0.11.2/android-8-native.txt) | [Pass](verification/0.11.2/android-11.txt) | [Pass](verification/0.11.2/android-15-native.txt) |
| Output underruns | [3 / 2 / 0](verification/0.11.2/android-8-live.txt) | [1 / 1 / 0](verification/0.11.2/android-11-live.txt) | [7 / 9 / 0](verification/0.11.2/android-15-live.txt) |
| Packet loss and disconnection | [Pass](verification/0.11.2/android-8-packets.txt) | [Pass](verification/0.11.2/android-11-packets.txt) | [Pass](verification/0.11.2/android-15-packets.txt) |
| Force-stop while recording | [Pass](verification/0.11.2/android-8-interruption.txt) | [Pass](verification/0.11.2/android-11-interruption.txt) | [Pass](verification/0.11.2/android-15-interruption.txt) |
| Recording with backing | [Pass](verification/0.11.2/android-8-overdub.txt) | [Pass](verification/0.11.2/android-11-overdub.txt) | [Pass](verification/0.11.2/android-15-overdub.txt) |
| Reopen the saved recording | [Native fallback](verification/0.11.2/android-8-reopen.txt) | [WebView](verification/0.11.2/android-11-reopen.txt) | [Native fallback](verification/0.11.2/android-15-reopen.txt) |

The Android 11 WebView rotation test passed in both languages and preserved the project revision.

### Isolated Android 8 playback

Only the Android 8 emulator was running during [this comparison](../tests/live-upgrade.sh). It played the same packaged demo twice per APK. First came 0.11.0 and then an in-place update to 0.11.2. Both passes on each build included a live edit and a cursor start with a click track. The emulated AudioTrack counted output underruns. A late processing block can still reach the output in time if there is enough sound queued.

| Build and run | Demo late blocks | Demo underruns | Edit late blocks | Edit underruns | Cursor mode / underruns |
| --- | ---: | ---: | ---: | ---: | --- |
| [0.11.0 first](verification/0.11.2/android-8-alone-previous-first.txt) | 177 | 7 | 19 | 4 | Prepared / 0 |
| [0.11.0 repeat](verification/0.11.2/android-8-alone-previous-repeat.txt) | 179 | 8 | 40 | 12 | Prepared / 0 |
| [0.11.2 first](verification/0.11.2/android-8-alone-current-first.txt) | 102 | 5 | 8 | 2 | Prepared / 0 |
| [0.11.2 repeat](verification/0.11.2/android-8-alone-current-repeat.txt) | 78 | 3 | 26 | 1 | Prepared / 0 |

These runs are separate from the results under load. Two attempts per version on one virtual device cannot establish a phone latency guarantee.

### Validation scope

The [consistency check](verification/0.11.2/reports.txt) matched the signed APK against the three installed copies and checked the recorded results. The [negative tests](verification/0.11.2/negative.txt) rejected all 34 altered records. These scripts validate evidence after the runs. They do not execute the APK.

No physical ARM phone, wired microphone or USB audio interface was available. Round-trip acoustic latency, battery use, device temperature, accessibility with TalkBack and long continuous recording remain unverified. See the [feature inventory](FEATURES.md) for the capabilities and limits of this build.

The results below belong to earlier builds.

## Archived measurements for 0.11.1

[Download R.Hit Preview 0.11.1](https://raw.githubusercontent.com/salbatro-p/R.Hit/f442be8d5d9776a70604aa4b6dc82647621e9ee7/dist/R.Hit.apk) · [Package checks](verification/0.11.1/package.txt) · [Rebuild and host checks](verification/0.11.1/host.txt) · [Feature coverage](FEATURES.md)

Version code 14 contains 12,284,307 bytes. All 55 entries matched a separate rebuild after decompression. The APK requests only microphone permission. Checks cover 24 libraries across four architectures, including 16 KiB segment alignment on both 64-bit targets. The package `p.rhit.preview` has the same v2 and v3 test signing certificate as Preview 0.11.0. This is independent of the original `p.rhit` package.

* APK SHA-256 `fd883aeeb8b601b8221ef333506e015b9e0bbbc825eb61fdbf6d46afa0f61302`
* Preview certificate SHA-256 `e3e3a11a5bb85aa8b4f135bd4f41dc1ac6a274a53a9cb913f47b300cd47fc0fa`

### Live rendering in 0.11.1

The [native mixer](../app/src/main/cpp/live.cpp) uses a sine and cosine recurrence to synthesize the three keyboard harmonics. A per-sample multiplier applies the decay. Bass voices advance along each straight segment of the triangle waveform. Both paths recalculate phase from the absolute frame at the start of every span. Very long holds, short segments, attacks, releases and higher pitches keep direct evaluation. Overlapping percussion hits preserve the original order of the shared noise generator. Fixed channel routes select the active sends once per block. Automation, audio clips, filters and plug-in processing remain active.

The [startup policy](../app/src/main/java/p/rhit/PlaybackBudget.java) uses the quicker of the first two full blocks to decide whether to queue more audio before starting local live playback. A single slow block does not trigger a longer queue. With a block period of 10.67 ms, the target is two blocks for costs below half a period, four blocks from half a period and six blocks from three quarters. The queue cannot exceed the available Android buffer or the remaining passage. Extra buffering can increase both startup time and how long it takes to hear an edit. Recording accompaniment still starts after one block and desktop output keeps its two-block target.

Automatic preparation still takes precedence on eligible passages with at most 30 seconds remaining. It needs enough free space for the rendered audio plus 40 MiB. Loops, forcing live playback, desktop routing and recording bypass this automatic decision.

### Linux comparison in 0.11.1

The [benchmark](../tests/live-benchmark.sh) uses the [0.11.0 source](https://github.com/salbatro-p/R.Hit/blob/ff62da6d08ec2b1dcd822a077a2ac0f33973ee28/app/src/main/cpp/live.cpp) and the current source with the same compiler options. Three warm-up runs precede 15 timed renders per mix. Each uses a fresh engine. Times include rendering and copying the output. The [full log](verification/0.11.1/benchmark.txt) includes the ranges. Software emulators were active on the host, so scheduling affects these results.

| Median milliseconds per 480,000 stereo frames | 0.11.0 first | 0.11.1 second | 0.11.1 first | 0.11.0 second |
| --- | ---: | ---: | ---: | ---: |
| Mix | 29.564 | 19.366 | 19.370 | 33.612 |
| Keys | 12.316 | 8.151 | 7.508 | 14.656 |
| Kit | 11.559 | 8.228 | 8.017 | 11.372 |
| Bass | 11.680 | 5.940 | 5.550 | 8.418 |
| Pad | 10.316 | 10.721 | 10.043 | 13.338 |

All 20 series matched the Java output sample for sample. The [host suite](verification/0.11.1/host.txt) checked 1,860,521 stereo frames over six projects. The live stress test missed one of 938 deadlines with 24 tracks and zero with 64 tracks. It also checked eight startup decisions, five offline Arabic and English layouts, stems, MIDI, project archives, recording recovery and mastering against FFmpeg.

[Sanitizer and allocation tests](verification/0.11.1/live-memory.txt) exercised 128 pitches and 6,533,120 samples per instrument for Keys and Bass, plus 5,336,064 pad samples. The largest absolute waveform error was below 3 × 10⁻¹⁰. All 125,150 overlapping drum samples matched the direct path. The tests also covered 36 randomized native mixes, two Java fallback sessions, 64-bit seeks and 1,024 simultaneous voices with zero C++ allocations during rendering. Additional checks covered [local pitch analysis](verification/0.11.1/poly.txt), [184 delay scenarios](verification/0.11.1/probe.txt) and [Linux desktop routing](verification/0.11.1/bridge.txt).

### Android comparison and project transfer

All three [installed copies](verification/0.11.1/installed.txt) matched the published APK byte for byte. For the [Android 11 upgrade](verification/0.11.1/android-11-upgrade.txt), the old Preview saved a one-second PCM file, Arabic text and two project revisions. Android installed 0.11.1 over 0.11.0. The same database, file, clip position and trims were available afterwards. Changing revisions restored the two different gain values. Undo and redo remained available.

The original 0.10.0 app [remained installed separately](verification/0.11.1/alongside.txt). The [archive test](verification/0.11.1/android-11-transfer.txt) runs its writer and the 0.11.1 reader in separate processes. Both edits of a shared clip, Arabic lyrics, 48,000 recorded frames and a 480,000-frame WAV matched. Archives carry the current revision only. This test exercises the file format directly and uses a test callback during import.

The [Android 11 comparison](verification/0.11.1/android-11-compare.txt) runs each APK in its own ART process. The median time covers 98,304 stereo frames in 192 blocks, including copying samples, with one warm-up followed by three timed passes. Every pass matched Java exactly. The test excludes AudioTrack and the screen.

| Run order | 0.11.0 | 0.11.1 | Reduction in render time |
| --- | ---: | ---: | ---: |
| 0.11.0 first | 1,354.0 ms | 1,018.0 ms | 24.8% |
| 0.11.1 first | 1,384.5 ms | 958.0 ms | 30.8% |

### Offline Android testing in 0.11.1

The offline wrapper verified airplane mode on, Wi-Fi and mobile data off, no default network and no ADB reverse mappings before and after each accepted run. Desktop checks temporarily created a local ADB mapping. These tests ran on software CPU emulators. The Android 11 and 15 images were configured with a system timeout multiplier of 5 during startup because system services timed out. ADB returned to the ordinary shell user before testing. Application timeouts and test limits were unchanged.

The first two playback runs forced live mixing. The first used the ten-second demo. The second started at 0.5 seconds and applied one edit. Queue counts are frames queued at play. Late blocks exceeded their render deadline. Underruns count times Android exhausted queued audio. They can occur even if mixing usually finishes on time. The last column gives the mode and underrun count for a separate adaptive playback from the cursor with the metronome.

| Emulator | Queue | Late / 938 | Underruns | Edited queue | Late / 891 | Edited underruns | Adaptive mode / underruns |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| [Android 8](verification/0.11.1/android-8-live.txt) | 3072 | 142 | 4 | 1024 | 48 | 2 | Prepared / 0 |
| [Android 11](verification/0.11.1/android-11-live.txt) | 1024 | 276 | 73 | 1024 | 190 | 22 | Prepared / 0 |
| [Android 15](verification/0.11.1/android-15-live.txt) | 3072 | 420 | 39 | 2048 | 331 | 23 | Prepared / 0 |

The separate [Android 11 editor run](verification/0.11.1/android-11.txt) reported 17 underruns during live playback and 0 with a prepared mix. Background load varies. A lower render time does not guarantee uninterrupted audio on a phone.

### Saving and reopening recordings

Each interruption run force-stopped the app during microphone capture, compared the surviving prefix, checked the next restart for duplicates and forced a database rollback before retrying the save. The handoff tests checked project identity, Arabic lyrics, the full saved PCM, undo and redo. The last two columns report the variation in the difference between the playhead and microphone counters and whether R.Hit displayed a timing warning. This variation is not a measurement of acoustic latency.

| Emulator | Recovered frames | Handoff frames | Short backing / warning | Streamed backing / warning |
| --- | ---: | ---: | ---: | ---: |
| [Android 8](verification/0.11.1/android-8-overdub.txt) | [107,520](verification/0.11.1/android-8-interruption.txt) | [57,856](verification/0.11.1/android-8-reopen.txt) | 202.7 ms / true | 77.3 ms / false |
| [Android 11](verification/0.11.1/android-11-overdub.txt) | [292,864](verification/0.11.1/android-11-interruption.txt) | [42,496](verification/0.11.1/android-11-reopen.txt) | 117.0 ms / false | 2,852.9 ms / true |
| [Android 15](verification/0.11.1/android-15-overdub.txt) | [202,752](verification/0.11.1/android-15-interruption.txt) | [45,056](verification/0.11.1/android-15-reopen.txt) | 202.7 ms / true | 493.3 ms / true |

The [Android 8 editor](verification/0.11.1/android-8-native.txt) and [Android 15 editor](verification/0.11.1/android-15-native.txt) exercised recording, denoising with the original preserved, LV2, CLAP, VST3, ARA2 and Quick recorder. All three Android versions exercised stereo WAV, loop WAV, multichannel WAV, stems, MIDI, score PDF and project ZIP export.

* Android 8 lacked a [WebView provider](verification/0.11.1/android-8-renderer.txt). The saved take remained accessible in the native editor [after relaunch](verification/0.11.1/android-8-recovery.txt).
* Android 11 exercised both editors. The [two-way handoff](verification/0.11.1/android-11-switch.txt) preserved MIDI and channel edits. After [deliberate renderer termination](verification/0.11.1/android-11-loss.txt), the native editor recovered revision 3 and the saved mute.
* The [Android 15 WebView renderer](verification/0.11.1/android-15-renderer.txt) crashed during handoff. The saved take reopened in the native editor. The [next launch](verification/0.11.1/android-15-recovery.txt) retained the fallback. WebView-specific tools were unavailable on this image.
* The [Android 15 runtime check with 16 KiB pages](verification/0.11.1/android-15-runtime16.txt) tested the APK libraries and local model separately. It excluded UI and microphone access.

### Desktop and USB input

All three disconnect tests saved 81,920 exact samples and excluded a partial packet. They preserved the original project and required a deliberate microphone selection to resume recording. See [Android 8](verification/0.11.1/android-8-packets.txt), [Android 11](verification/0.11.1/android-11-packets.txt) and [Android 15](verification/0.11.1/android-15-packets.txt). The [Android 11 button test](verification/0.11.1/android-11-lifecycle.txt) verified that going Home closed an idle connection without sending audio and resuming did not silently reconnect.

| Android 11 desktop input | Captured frames | Complete markers |
| --- | ---: | ---: |
| [JACK](verification/0.11.1/android-11-jack.txt) | 99,328 | 728 |
| [PipeWire](verification/0.11.1/android-11-pipewire.txt) | 135,168 | 656 |
| [PipeWire repeat](verification/0.11.1/android-11-pipewire-repeat.txt) | 96,256 | 800 |

No unexpected samples, Android drops, missing output blocks or companion overflows were observed. The recordings retained their 250 ms placement through undo and redo. JACK reported a memory-lock warning. These results use virtual ADB transport.

### Limits of the run

Phone latency, battery consumption, sustained heat, ARM performance, acoustic loopback and physical USB devices still need hardware testing. The [feature inventory](FEATURES.md) distinguishes supported workflows and remaining limitations.

### Isolated Android 8 playback

Only the Android 8 emulator was running during [this comparison](../tests/live-upgrade.sh). It played the same packaged demo twice per APK. First came 0.11.0 and then an in-place update to 0.11.1. Both passes on each build included a live edit and a cursor start with a click track. The emulated AudioTrack counted output underruns. A late processing block can still reach the output in time if there is enough sound queued.

| Build and run | Demo late blocks | Demo underruns | Edit late blocks | Edit underruns | Cursor mode / underruns |
| --- | ---: | ---: | ---: | ---: | --- |
| [0.11.0 first](verification/0.11.1/android-8-alone-previous-first.txt) | 68 | 7 | 81 | 4 | Prepared / 0 |
| [0.11.0 repeat](verification/0.11.1/android-8-alone-previous-repeat.txt) | 39 | 1 | 18 | 2 | Prepared / 0 |
| [0.11.1 first](verification/0.11.1/android-8-alone-current-first.txt) | 36 | 1 | 16 | 1 | Prepared / 0 |
| [0.11.1 repeat](verification/0.11.1/android-8-alone-current-repeat.txt) | 24 | 3 | 12 | 1 | Prepared / 0 |

These runs are separate from the results under load. Two attempts per version on one virtual device cannot establish a phone latency guarantee.

### Initial failures and interrupted runs

The [initial Android 11 launch](verification/0.11.1/android-11-full-initial.txt) opened the native editor with the saved failure preference. The subsequent editor switch explicitly retried WebView. The full run then passed. The [first visible USB connection test](verification/0.11.1/android-11-lifecycle-initial.txt) failed to find More while Android showed a launcher timeout dialog. After waiting for the system dialog on a fresh boot, [the repeat](verification/0.11.1/android-11-lifecycle.txt) selected Desktop, closed the idle connection on Home and required an explicit microphone selection after resume. The [record audit](verification/0.11.1/reports111.txt) checked the saved observations. The [negative test](verification/0.11.1/negative111.txt) rejected all 28 deliberately altered records.

The cloud environment stopped during [Android 11 overdub](verification/0.11.1/android-11-overdub-incomplete.txt), [Android 15 interruption](verification/0.11.1/android-15-interruption-incomplete.txt) and [Android 15 handoff](verification/0.11.1/android-15-reopen-incomplete.txt). The tests above use completed repeats. The original partial runs receive no credit.

On short landscape displays the fixed tabs can cover Play and Record in 0.11.1. Scroll the studio or use portrait. The [0.11.2 test build](https://github.com/salbatro-p/R.Hit/tree/preview-0.11.2) updates this layout.

## Archived measurements for 0.11.0

[Download R.Hit Preview 0.11.0](https://raw.githubusercontent.com/salbatro-p/R.Hit/ff62da6d08ec2b1dcd822a077a2ac0f33973ee28/dist/R.Hit.apk) · [Package checks](verification/0.11.0/package.txt) · [Clean rebuild and host checks](verification/0.11.0/host.txt) · [Feature coverage](FEATURES.md)

Version code 13 contains 12,276,115 bytes. All 55 uncompressed entries matched a clean rebuild with a fresh dependency cache. The APK declares only microphone permission. The library checks cover 24 native binaries across four architectures. This is a test build with v2 and v3 signatures.

* APK SHA-256 `dc35336ad383dd4603174f4b24d1d07ca95b22cfbd5de39b65d8855dce3ed302`
* Preview certificate SHA-256 `e3e3a11a5bb85aa8b4f135bd4f41dc1ac6a274a53a9cb913f47b300cd47fc0fa`

The previous local test key was lost when the cloud workspace was replaced. R.Hit Preview uses a different package, `p.rhit.preview`, to avoid replacing `p.rhit`. The two apps have separate private libraries. Keep the previous app installed. A project archive transfers the current revision and its recordings. The original undo history stays in the previous library.

### Changes in the live mixer

The [C++ mixer](../app/src/main/cpp/live.cpp) groups melodic voices between note starts and ends. Each boundary keeps the original note order, including overlapping releases. Sustained pad voices advance along straight segments of the combined waveform. Both oscillators recalculate phase from the absolute frame at each corner and block boundary. Envelopes, very short intervals, high pitches and unusually long holds retain direct evaluation.

The first drum kit initializes 640 KiB of shared transient data for the first 16,384 frames of a hit. Each voice advances the original noise sequence and computes longer tails directly. Filters, processing order, plug-ins, buses, automation, the master limiter and live edit behavior remain in the signal path. The Android output buffer policy and adaptive playback thresholds are unchanged.

### Linux measurements

[Repeat the comparison](../tests/live-benchmark.sh) after running `tests/engine.sh`. It uses the preview APK's ten-second demo with the current mixer and the [0.10.0 source](https://github.com/salbatro-p/R.Hit/blob/617c1c8b67807af1ea656d7d4f6525945f533cc5/app/src/main/cpp/live.cpp). The same compiler options and Java harness are used for both. Each JVM runs three warm-ups followed by 15 timed passes per mix with a fresh engine per pass. Only rendering and copying output are timed. Each output is checked against Java.

| Median milliseconds per 480,000 stereo frames | 0.10.0 first | Preview second | Preview first | 0.10.0 second |
| --- | ---: | ---: | ---: | ---: |
| Mix | 76.960 | 37.122 | 43.504 | 73.879 |
| Pad | 19.550 | 12.347 | 8.772 | 20.992 |
| Kit | 13.123 | 12.620 | 8.244 | 14.053 |
| Keys | 15.784 | 15.691 | 15.834 | 12.928 |
| Bass | 6.290 | 5.829 | 7.392 | 6.878 |

All 20 series in the [benchmark log](verification/0.11.0/benchmark.txt) had zero differing samples. Background load can affect timings. The nominal 512-frame block duration is 10.67 ms. The 24-track live stress run missed 23 of 938 deadlines. The 64-track run missed seven. These Linux measurements cannot determine the latency of a phone.

[Sanitizer checks](verification/0.11.0/live-memory.txt) covered 36 randomized native sessions, two Java fallback sessions, 1,024 simultaneous voices and 64-bit seeks. Across 5,336,064 pad samples and 128 MIDI pitches the largest deviation from direct evaluation was below 0.00001 of a 16-bit PCM step. All 67,584 drum samples, including the boundary between cached and computed audio, matched the direct path. The scheduler also matched the order of live notes over 93,456 samples.

The [host suite](verification/0.11.0/host.txt) compares 1,860,521 stereo frames over six mixes, checks all channels of a 168,175-frame export against their corresponding stems and tests five offline Arabic and English layouts. Additional tests cover [184 delay scenarios](verification/0.11.0/probe.txt), [local pitch inference](verification/0.11.0/poly.txt) and [Linux audio routing](verification/0.11.0/bridge.txt). JACK reported a memory locking warning. Both isolated loopbacks completed without an overflow.

### Android comparison and project transfer in 0.11.0

The [installed APKs](verification/0.11.0/installed.txt) on three disposable emulators matched the download byte for byte. Android 11 also had [both versions installed](verification/0.11.0/alongside.txt). The [comparison](verification/0.11.0/android-11-compare.txt) runs each APK's own mixer in its own ART process. Each process warms up once, then renders 98,304 stereo frames in 192 blocks three times. The median wall times below include rendering and copying the samples. They exclude the user interface, AudioTrack and physical audio devices.

| Order on Android 11 x86_64 | 0.10.0 | Preview | Reduction in render time |
| --- | ---: | ---: | ---: |
| 0.10.0 first | 1,185.5 ms | 548.3 ms | 53.7% |
| Preview first | 1,053.9 ms | 551.4 ms | 47.7% |

Every pass matched the Java reference sample for sample. In a separate [project transfer](verification/0.11.0/android-11-transfer.txt), 0.10.0 wrote an archive with six tracks and two clips sharing one test recording. Preview restored the project with a fresh identifier and preserved the Arabic lyrics, trim points, positions and shared file. The 48,000-frame take and 480,000-frame stereo WAV matched byte for byte. This checks both APKs' archive code. It bypasses the file picker and uses a test save callback in place of SQLite. The [Android 11 editor suite](verification/0.11.0/android-11.txt) separately checks the database, offline WebView editor, microphone, mastering, export and Quick recorder.

### Offline Android testing in 0.11.0

Each accepted device run below checked airplane mode on, Wi-Fi and mobile data off, no default network and no remaining ADB reverse mappings at both ends. The routing tests temporarily used a local ADB connection. The 16 KiB runtime check is separate.

| Emulator | Late blocks / 938 | Underruns | Edited late blocks / 891 | Edited underruns | Prepared cursor underruns | Frames recovered after force-stop | Frames retained across editor change |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Android 8](verification/0.11.0/android-8-live.txt) | 43 | 2 | 6 | 1 | 0 | [109,056](verification/0.11.0/android-8-interruption.txt) | [45,568](verification/0.11.0/android-8-reopen.txt) |
| [Android 11](verification/0.11.0/android-11-live.txt) | 244 | 28 | 131 | 4 | 0 | [228,864](verification/0.11.0/android-11-interruption.txt) | [43,520](verification/0.11.0/android-11-reopen.txt) |
| [Android 15](verification/0.11.0/android-15-live.txt) | 475 | 80 | 307 | 9 | 0 | [207,360](verification/0.11.0/android-15-interruption.txt) | [40,448](verification/0.11.0/android-15-reopen.txt) |

The [playback budget](../app/src/main/java/p/rhit/PlaybackBudget.java) checks the first two queued blocks before playback begins. Each measurement is capped at one block period. If they average at least 75% of the period, R.Hit prepares eligible passages. The same applies after a previous run of that project with at least 16 blocks, three underruns and 5% late blocks. This decision applies to local playback of up to 30 seconds from the cursor. It requires enough free space for the stereo PCM and 40 MiB of reserve. Loops, recording, desktop routing and forced live mixing skip this decision.

Late blocks exceeded the time available for rendering. An underrun means Android ran out of queued audio. The separate Android 11 WebView test measured 44 underruns during live playback and zero with a prepared mix. Each force-stop test verified the prefix of an interrupted recording and checked that the next restart created no duplicate. Each handoff compared the saved PCM, project identity, Arabic lyrics, undo and redo.

* Android 8 x86 passed the [native editor tests](verification/0.11.0/android-8-native.txt). The image had [no usable WebView provider](verification/0.11.0/android-8-renderer.txt). The [following launch](verification/0.11.0/android-8-recovery.txt) opened the native editor.
* Android 11 x86_64 opened the saved take in WebView. A [two-way handoff](verification/0.11.0/android-11-switch.txt) kept MIDI and channel edits. After [deliberate renderer termination](verification/0.11.0/android-11-loss.txt), the native editor reopened revision 3 with the saved mute and 40,448 unchanged frames.
* Android 15 x86_64 passed the [native editor tests](verification/0.11.0/android-15-native.txt). During handoff the [WebView 124.0.6367.219 renderer crashed](verification/0.11.0/android-15-renderer.txt) with SIGTRAP. The top frame is in `libwebviewchromium.so`. This trace does not establish what triggered the crash. The native editor recovered the saved project and [opened again on relaunch](verification/0.11.0/android-15-recovery.txt). This leaves WebView-specific tools unavailable on that image.
* A separate [Android 15 runtime with 16 KiB pages](verification/0.11.0/android-15-runtime16.txt) exercised the native libraries and compared 96 blocks with click and seek against Java. This run excluded the screen and microphone.

Each native editor run covered recording, denoising with retention of the original, LV2, CLAP, VST3, ARA2, Quick recorder and seven output types. The outputs were stereo WAV, loop, multichannel WAV, stems, MIDI, score PDF and project ZIP.

The overdub checks covered permission denial, cancellation, manual delay, both short and streamed backing, undo and redo. For streamed backing, the range below is the change in the difference between the playhead and microphone counters while both were active. A warning flags unstable timing. These numbers cannot measure acoustic latency.

| Streamed backing | Counter pairs | Range | Warning |
| --- | ---: | ---: | --- |
| [Android 8](verification/0.11.0/android-8-overdub.txt) | 17 | 37.3 ms | false |
| [Android 11](verification/0.11.0/android-11-overdub.txt) | 17 | 2,855.8 ms | true |
| [Android 15](verification/0.11.0/android-15-overdub.txt) | 18 | 1,045.3 ms | true |

### Desktop input

The [Android 8](verification/0.11.0/android-8-packets.txt), [Android 11](verification/0.11.0/android-11-packets.txt) and [Android 15](verification/0.11.0/android-15-packets.txt) packet tests saved 81,920 exact samples each. They excluded an unfinished packet, preserved the original project, and blocked recording until the user explicitly selected the microphone after disconnection. The [Android 11 controls test](verification/0.11.0/android-11-lifecycle.txt) selected Desktop, pressed Home and confirmed that the idle link closed without sending audio. Resuming required a manual switch back to microphone.

| Linux graph with Android 11 | Input frames | Complete markers |
| --- | ---: | ---: |
| [JACK](verification/0.11.0/android-11-jack.txt) | 98,304 | 576 |
| [PipeWire](verification/0.11.0/android-11-pipewire.txt) | 107,008 | 680 |
| [PipeWire repeat](verification/0.11.0/android-11-pipewire-repeat.txt) | 138,240 | 912 |

All three runs reported zero unexpected samples, Android drops, missing blocks and output drops. The recordings retained their 250 ms placement through undo and redo. This covers a virtual USB transport and Linux audio graphs.

### Excluded runs and limits

The [first Android 15 run](verification/0.11.0/android-15-native-first.txt) completed the native checks but returned `wifi_on=2` at the end, despite having no default network. We excluded it. The next six tests [stopped at the offline check](verification/0.11.0/android-15-preflight.txt). A [further Android 15 preflight](verification/0.11.0/android-15-boot-interruption.txt) stopped when the connectivity service died during startup. The Android 15 image ran under software CPU emulation. Its network stack repeatedly timed out during startup, which restarted Android services. We set the disposable emulator’s system property `ro.hw_timeout_multiplier` to 5, returned ADB to the normal shell user and waited for the system and network processes to remain available before retrying. The APK, instrumentation thresholds and offline checks were unchanged.

The [initial Android 11 controls test](verification/0.11.0/android-11-lifecycle-first.txt) could not locate the More button. On a fresh Android 11 boot, a System UI error dialog covered the app. After dismissing it, we reran the controls test. All results in the tables come from runs that completed both offline checks.

Phone latency, battery consumption, sustained heat, ARM performance, acoustic loopback and physical USB devices still need hardware tests. The emulator results do not establish glitch-free live playback. See the [feature inventory](FEATURES.md) for limits on formats and editing features.

## Archived measurements for 0.10.0

[Download the 0.10.0 test APK](https://github.com/salbatro-p/R.Hit/raw/617c1c8b67807af1ea656d7d4f6525945f533cc5/dist/R.Hit.apk) · [Package verification](verification/0.10.0/package.txt) · [Installed copies](verification/0.10.0/installed.txt) · [Host results](verification/0.10.0/host.txt)

Version 0.10.0 has version code 12 and contains 12,267,923 bytes. Its test signing certificate matches 0.9.0. All 55 uncompressed APK entries matched a clean rebuild from an empty dependency cache. The APK requests only microphone permission. Static checks cover 24 native libraries across four ABIs. The emulator checks below cover x86 and x86_64. All three installed applications matched the signed distribution byte for byte.

* APK SHA-256 `263c789ff71433e4959b7fe3a6eedfd13ecbffb4d69619d9fb19c800a763eb61`
* Test certificate SHA-256 `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`

### Desktop recording from the native editor

Desktop recording now works through native controls even if Android cannot start WebView. Connect from **More → USB · JACK / PipeWire**. The app explains which audio leaves the phone. Connecting keeps the microphone selected until the user chooses **Desktop**. Leaving the foreground stops routing. A connection that finishes opening after the user has left the app is discarded. After unexpected link loss with desktop input selected, recording stays blocked until the user chooses a source.

[PacketInput](../tests/PacketInput.java) opens and cancels the panel, connects, checks the default input, selects Desktop, switches back to Microphone, selects Desktop again and presses Record. The [fixture](../tests/usb_packets.py) sends silence until the first audio write, then 160 identifiable full packets and half a packet. It closes the connection. The test compares every stored sample and verifies that a second press of Record cannot start a microphone take before the user selects the microphone.

| Android | Silent prefix in frames | Verified test samples | Unfinished packet | Recovery |
| --- | ---: | ---: | --- | --- |
| [8](verification/0.10.0/android-8-packets.txt) | 1,024 | 81,920 | Excluded | Separate project, original revision unchanged |
| [11](verification/0.10.0/android-11-packets.txt) | 512 | 81,920 | Excluded | Separate project, original revision unchanged |
| [15](verification/0.10.0/android-15-packets.txt) | 1,024 | 81,920 | Excluded | Separate project, original revision unchanged |

The prefix length varies with scheduling. In each run the app saved the take in an Arabic recovery project at the start of the timeline. The journal was empty and the app reported zero lost blocks. The test uses Android view clicks and a loopback fixture through adb reverse. It does not exercise a physical USB cable.

A separate [Android 11 test](verification/0.10.0/android-11-lifecycle.txt) tapped the visible controls through [UI Automator](../tests/usb_lifecycle.py). The [first attempt](verification/0.10.0/android-11-lifecycle-first.txt) could not find More. [System UI was unresponsive](images/system-ui-dialog.png) and the XML dump to the terminal contained no hierarchy. We chose Wait in the system dialog and changed the test to use a temporary XML file. On the same installed APK, pressing Home closed the idle connection without sending audio. Returning to R.Hit required an explicit microphone choice. No reconnection occurred during the two-second observation.

### Routing through the Linux audio graph

[Standalone Linux loopbacks](verification/0.10.0/bridge.txt) and the [Android graph probes](../bridge/README.md#verify-an-android-recording-through-the-desktop-graph) run separately. The graph probes set the start position to 250 ms through the recording command. They check returned left-channel markers, silence between probes, duration, undo and redo. JACK issued a host memory locking warning.

| Graph on Android 11 | Saved frames | Markers | Peak queued packets | Android drops | Companion overflows |
| --- | ---: | ---: | ---: | ---: | ---: |
| [JACK](verification/0.10.0/android-11-jack.txt) | 97,280 | 712 | 32 | 0 | 0 |
| [PipeWire](verification/0.10.0/android-11-pipewire.txt) | 98,304 | 768 | 34 | 0 | 0 |
| [PipeWire repeat](verification/0.10.0/android-11-pipewire-repeat.txt) | 100,352 | 800 | 15 | 0 | 0 |

These are short routing checks with spaced probes. The separate host queue test verified all 90,974 packet slots across 96 takes. It deliberately filled the queue to produce 4,885 lost slots and verified silence at each missing position. The offline layout tests check both languages at five screen sizes with synthetic warning metadata. There is no compensation for independent device clocks or lost data upstream of the phone.

### Android recording and playback

These were software emulators without KVM. They used a virtual microphone and ran in airplane mode with mobile data and Wi-Fi disabled and no default network. Only the separate USB tests added a temporary reverse mapping. All three live mixer checks had zero sample error over 96 blocks with a click and a seek.

| Android | Demo underruns | Live edit underruns | Prepared passage underruns | Recovered microphone frames | Longer overdub warning |
| --- | ---: | ---: | ---: | ---: | --- |
| [8](verification/0.10.0/android-8-live.txt) | 16 | 4 | 0 | [92,672](verification/0.10.0/android-8-interruption.txt) | [true](verification/0.10.0/android-8-overdub.txt) |
| [11](verification/0.10.0/android-11-live.txt) | 207 | 60 | 0 | [275,456](verification/0.10.0/android-11-interruption.txt) | [true](verification/0.10.0/android-11-overdub.txt) |
| [15](verification/0.10.0/android-15-live.txt) | 436 | 149 | 0 | [164,864](verification/0.10.0/android-15-interruption.txt) | [true](verification/0.10.0/android-15-overdub.txt) |

Forced live playback missed deadlines. The prepared passage played the final 120,000 frames with the metronome. Each interruption test force-stopped the app during a microphone take, compared the recovered file prefix, checked the original project and tested a second launch for duplicate projects. The overdub checks cover delay settings, cancellation, prepared backing, streamed backing and alignment warnings. Each longer take showed unstable timing. The warning makes the variation visible. It does not align those recordings automatically.

[Android 8 native editor](verification/0.10.0/android-8-native.txt) passed recording, denoising, the four plug-in formats, all seven export writers and Quick recorder. On the [WebView handoff](verification/0.10.0/android-8-reopen.txt), the system renderer was unavailable. R.Hit restored 45,568 frames in the native editor with the same project, Arabic lyrics, byte-identical PCM, undo and redo. The [subsequent launch](verification/0.10.0/android-8-recovery.txt) exercised the persisted fallback.

[Android 15 native editor](verification/0.10.0/android-15-native.txt) passed recording, denoising, the four plug-in formats, all seven export writers and Quick recorder. On the [WebView handoff](verification/0.10.0/android-15-reopen.txt), the system renderer was unavailable. R.Hit restored 53,248 frames in the native editor with the same project, Arabic lyrics, byte-identical PCM, undo and redo. The [subsequent launch](verification/0.10.0/android-15-recovery.txt) exercised the persisted fallback.

On [Android 8](verification/0.10.0/android-8-renderer.txt), the WebView service reported a missing provider. On [Android 15](verification/0.10.0/android-15-renderer.txt), the WebView process crashed with SIGTRAP. The recorded pass in each handoff test refers to recovering the saved work in the Android editor. The WebView editor remained unavailable on those two images.

The [Android 11 WebView suite](verification/0.10.0/android-11.txt) captured 373,248 microphone frames. The forced live demo reported 206 underruns and the prepared demo reported zero. This was a separate run from the live editor measurements above. The suite exercised offline assets, recording, pitch correction, playback, diagnostics, editing, document callbacks for seven formats, WAV reimport, project restoration and mastering. [Editor changes](verification/0.10.0/android-11-switch.txt), [saved take reopening](verification/0.10.0/android-11-reopen.txt) and [deliberate renderer loss](verification/0.10.0/android-11-loss.txt) were checked separately.

The [16 KiB Android 15 test](verification/0.10.0/android-15-runtime16.txt) ran the packaged DEX, plug-in rack, mixer and pitch model in a separate ART process. It excludes the Activity, microphone and document UI. The [native stress run](verification/0.10.0/live-memory.txt) covers 36 randomized sessions, two Java fallback sessions and a 1,024-voice sanitizer run. The [delay tests](verification/0.10.0/probe.txt) cover 184 simulations.

The host compared six mixes covering 1,860,521 stereo frames and found zero differing samples. At 48 kHz the 24-track and 64-track tests each missed one of 938 block deadlines. These were measurements on the Linux host. See the [complete comparisons](verification/0.10.0/host.txt).

On the Android 8 emulator, the [connection panel](images/native-usb.png) fit above the playback controls on a 540 × 960 screen. Without a bridge, pressing Connect displayed [a retry message](images/native-usb-unavailable.png) and kept the connection controls available. The [negative tests](../tests/evidence_negative.py) use temporary copies of the saved reports to check that the validator rejects corrupted results.

These tests cannot measure acoustic quality, microphone latency, physical USB or Bluetooth behavior, sustained ARM performance or battery usage. The build is test-signed. The [feature comparison](FEATURES.md) lists remaining differences from the desktop applications.

## Archived measurements for 0.9.0

[Signed 0.9.0 test APK](https://github.com/salbatro-p/R.Hit/raw/5e95edf710825a3fbf2c680426d804b596e49a71/dist/R.Hit.apk) · [Build and package checks](verification/0.9.0/package.txt) · [Host verification](verification/0.9.0/host.txt) · [Earlier 0.8.0 report](https://github.com/salbatro-p/R.Hit/blob/b079c18/docs/ENGINE.md)

Version 0.9.0, version code 11, contains 12,267,923 bytes. The v2 and v3 signatures verify with the same local test certificate as 0.8.0. The package requests microphone permission only. A clean build with an empty dependency cache reproduced all 55 uncompressed entries. That comparison excludes ZIP timestamps and signature blocks. Checks of the 24 native libraries covered four architectures, symbol names against API 26 and 16 KiB alignment for 64-bit libraries.

* APK SHA-256 `e29d681afda8652ae0b2cd133af88ff29457ce9b99002f0ff1e23d15e1f4c0ef`
* Test certificate SHA-256 `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`

### Desktop recording in 0.9.0

The old receiver held 16 packets and cleared the queue on stop. [DesktopCapture](../app/src/main/java/p/rhit/DesktopCapture.java) now numbers complete 512-frame packets inside each take. It has 256 preallocated slots for mono PCM16, or 256 KiB of sample data. The writer can start with a single packet. A normal stop freezes the packet count and drains through the last accepted packet before committing. A disconnected link drains the same way and saves the take in a separate recovery project. Input and output have independent counters. The outbound pool grew from 8 to 32 packets.

On overflow the receiver keeps counting packets. The writer inserts silence at each missing sequence number, even at the end of a take. Both editors show the first gap and total substituted duration for the source file. Force-stopping the process can still lose queued audio that has yet to reach the file. The journal recovers complete samples already written. This queue does not detect losses upstream of Android or correct drift between devices.

[Host testing](../tests/DesktopCaptureTest.java) compared 8,388,608 samples across two threads with a 16 MiB heap. A separate forced overflow filled the queue, wrapped it, lost seven packets in the middle and one at the end, then verified each output sample and the first gap. A [randomized burst test](verification/0.9.0/desktop-bursts.txt) verified the contents of all 90,974 packet positions across 96 takes, including 4,885 deliberately lost packets. The offline UI checks use synthetic gap metadata to exercise Arabic and English warnings at five viewport sizes, including a 320-pixel width. The [archive test](../tests/SessionTest.java) checks that two clips sharing a take retain the warning after restoration.

### JACK and PipeWire measurements

The [two-client desktop test](../bridge/README.md#verify-an-android-recording-through-the-desktop-graph) sends probes every 16 ms through the signed APK. The recorded PCM must match the left-channel markers within one PCM unit or contain silence. The checker also verifies placement at 250 ms, the complete source length, undo and redo. All three 0.9.0 runs returned zero unexpected samples, zero discarded relay blocks and zero companion overflows. The separate [Linux loopbacks](verification/0.9.0/bridge.txt) also passed. JACK reported a host memory locking warning.

| Android 11 graph | Saved frames | Complete markers | Peak queued packets | Android drops in 0.9.0 | Android drops in 0.8.0 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [JACK](verification/0.9.0/android-11-jack.txt) | 96,256 | 744 | 50 | 0 | [51](verification/0.8.0/android-11-jack.txt) |
| [PipeWire](verification/0.9.0/android-11-pipewire.txt) | 97,280 | 768 | 37 | 0 | [4](verification/0.8.0/android-11-pipewire.txt) |
| [PipeWire repeat](verification/0.9.0/android-11-pipewire-repeat.txt) | 130,048 | 960 | 89 | 0 | [23](verification/0.8.0/android-11-pipewire-repeat.txt) |

The previous version reported a combined drop count. We cannot infer which direction lost packets in those earlier runs. Scheduling and duration varied. The figures above describe short emulator probes with expected silent intervals. They cannot establish continuous full-rate throughput, real USB latency or reliable monitoring on a phone.

### What happens if the USB cable is removed

The [interruption test](../tests/usb_packets.py) opens a local socket through a temporary adb reverse mapping on an offline emulator. A silence prefix ends when the app signals that it has written the first packet. The fixture then sends 160 numbered full packets and 512 bytes of one more packet. The [instrumentation](https://github.com/salbatro-p/R.Hit/blob/5e95edf710825a3fbf2c680426d804b596e49a71/tests/PacketInput.java) checks the file against the expected value of every sample. It also requires the recording to appear at 1.25 seconds in a separate Arabic recovery project, the original project to stay at revision 1, and the capture journal to be empty.

* [Android 8, x86](verification/0.9.0/android-8-packets.txt) preserved the 512 silent frames followed by all 81,920 test samples.
* [Android 11, x86_64](verification/0.9.0/android-11-packets.txt) preserved 1,024 silent frames followed by all 81,920 test samples.
* [Android 15, x86_64](verification/0.9.0/android-15-packets.txt) preserved 2,048 silent frames followed by all 81,920 test samples.

The test drives the recording commands directly. It checks the capture engine, file, project revision and recovery independently of the UI. In 0.9.0, starting desktop routing from the app required the WebView menu. A phone restricted to the native editor can open existing USB takes and view gap warnings.

### Minimum Android version

A fresh Android 8.0.0 API 26 x86 emulator [ran the native editor](verification/0.9.0/android-8-native.txt). It saved 44,032 microphone frames, checked the original file after denoising, exercised LV2, CLAP, VST3 and ARA2, and wrote all seven outputs to test streams. The [live mixer](verification/0.9.0/android-8-live.txt) produced identical samples for the 96-block comparison and applied a live change. Forced playback reported 62 underruns and the edited run reported 32. The prepared passage with click reported zero. [Force-stop recovery](verification/0.9.0/android-8-interruption.txt) retained 128,000 frames.

The [WebView run](verification/0.9.0/android-8.txt) failed. Android listed a WebView APK at version 58.0.3029.125, but its [WebView service](verification/0.9.0/android-8-provider.txt) reported a null current package and returned MissingWebViewPackageException. R.Hit opened its Android editor. The first setup attempt found Wi-Fi still active after airplane mode was enabled. We turned Wi-Fi off in Android Settings and verified the offline state before installing. The image lacks getconf, so the test reads the kernel page size from the shell's own memory map.

### Offline Android regression checks

[Android 11](verification/0.9.0/android-11.txt) loaded WebView offline, verified the language switch, licenses, permission denial and picker cancellation, recorded 348,160 frames and completed the seven document outputs. Coverage includes WAV reimport, spectral cleaning, ARA2, clip splitting, archive restoration, mastering, Quick recorder and local pitch inference. The ten-second forced live demo reported 351 underruns. The prepared version reported zero. A separate [live edit](verification/0.9.0/android-11-live.txt) applied one mix change and reported 206 underruns. After preparation the last 120,000 frames with a click played with zero reported underruns.

The [Android 11 interruption test](verification/0.9.0/android-11-interruption.txt) recovered 162,816 frames after force-stop. A second start found no duplicate take. Tests also covered incomplete samples, empty captures and a failed SQLite commit followed by a successful retry. The [editor switch](verification/0.9.0/android-11-switch.txt), [saved recording](verification/0.9.0/android-11-reopen.txt) and [deliberate WebView interruption](verification/0.9.0/android-11-loss.txt) checks preserved the project and edit history. The recording checks compared 43,008 and 40,448 frames respectively, including undo and redo. The longer [overdub](verification/0.9.0/android-11-overdub.txt) raised a timing warning. The virtual device did not maintain reliable alignment between capture and playback.

On the [Android 8 handoff](verification/0.9.0/android-8-reopen.txt), the native editor restored 42,496 frames and the Arabic lyrics after WebView failed. The [next launch](verification/0.9.0/android-8-recovery.txt) opened the native editor and passed the native recording and export suite. The [overdub test](verification/0.9.0/android-8-overdub.txt) observed a range of 4,096 frames during the longer take, below the 4,800-frame warning threshold.

The [first](verification/0.9.0/android-15-install-first.txt) and [second](verification/0.9.0/android-15-install-second.txt) streamed Android 15 installs ended with broken pipes when the package service stopped. We started another disposable emulator and used `RHIT_PUSH_INSTALL=yes` to stage the application before invoking the installer. The [initial native test](verification/0.9.0/android-15-native-initial.txt) exercised the microphone and all seven exports, but its log lacks the final connectivity check. We retained it separately. The [live test](verification/0.9.0/android-15-live.txt) reported 313 underruns with the unedited mix, 210 with a live edit and zero during the prepared passage. The [overdub](verification/0.9.0/android-15-overdub.txt) warned about inconsistent timing on both the short and long recordings.

The [repeat on Android 15](verification/0.9.0/android-15-native.txt) saved 51,200 microphone frames, exercised all seven exports and verified offline conditions before and after the run. During the [editor handoff](verification/0.9.0/android-15-reopen.txt), the [WebView renderer crashed with SIGTRAP](verification/0.9.0/android-15-renderer.txt). The Android editor restored 41,984 frames byte for byte, Arabic lyrics and undo history. The [next launch](verification/0.9.0/android-15-recovery.txt) used the saved preference for the native editor. The [force-stop test](verification/0.9.0/android-15-interruption.txt) recovered 198,144 frames exactly once. All [three installed packages](verification/0.9.0/installed.txt) matched the signed APK.

The [Android 15 runtime on 16 KiB pages](verification/0.9.0/android-15-runtime16.txt) ran the packaged DEX, plug-ins and model in a separate ART process. All 96 mixer blocks matched the reference. Pitch correction produced 440.016 and 659.245 Hz. This check excludes Activity startup, recording and the picker.

### Host audio regression checks

All six sample comparisons in the [host suite](verification/0.9.0/host.txt) matched across 1,860,521 stereo frames. The 24-track test missed 0 of 938 deadlines and the 64-track test missed 1 of 938. The [native stress test](verification/0.9.0/live-memory.txt) checked 36 randomized sessions and two Java fallback sessions. A separate sanitizer run used 1,024 simultaneous voices on 64 lanes and observed zero C++ new calls during rendering. The [local pitch model](verification/0.9.0/poly.txt) and [184 delay detector cases](verification/0.9.0/probe.txt) were also run separately.

## Archived measurements for 0.8.0

[0.8.0 test APK](https://github.com/salbatro-p/R.Hit/raw/b079c18/dist/R.Hit.apk) · [Clean rebuild and host tests](verification/0.8.0/host.txt) · [Earlier 0.7.0 report](https://github.com/salbatro-p/R.Hit/blob/f76bc6f/docs/ENGINE.md)

Version 0.8.0, version code 10, contains 12,263,827 bytes. The release uses the local test certificate. The APK pulled from each of [five emulator installations](verification/0.8.0/installed.txt) matched the distribution file byte for byte. The installations covered Android 11 and Android 15 with 4 KiB pages and Android 15 with 16 KiB pages.

* APK SHA-256 `87f0296e0425a998ddf64fcec963de756c7900e2b4b850fd413cb3265911a35c`
* Test certificate SHA-256 `21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0`

| Check | Observed result |
| --- | --- |
| [Build and package](verification/0.8.0/package.txt) | Clean source tree and empty dependency cache with SDK 35, build-tools 35.0.0 and NDK r28c. All 55 uncompressed package entries matched. This comparison excludes ZIP timestamps and signature blocks. APK v2/v3, asset contents, alignment, sole microphone permission, 24 library headers and API 26 import-name checks passed. The packaged manifest matches the version and SDK levels in source. Cloud backup and cleartext traffic are disabled. The test signing certificate matched 0.7.0. ARM libraries were inspected statically. |
| [Host audio and projects](verification/0.8.0/host.txt) | The English and Arabic native demos rendered the same PCM as the WebView demo. Tests covered capture peaks, quantization, split, trim, timing, lyrics, invalid inputs, gate, EQ, panning, preview cancellation, automation, native effects and the five-minute session below. Restored project audio matched the source mix byte for byte. Both clips sharing a source kept their individual positions, trim and timing warnings after ZIP export and import. |
| Export decoding | The JVM audio reader decoded four interleaved channels at 137 BPM. All 168,175 frames of each channel matched the corresponding mono WAV in the stems ZIP, including muted and non-solo tracks. MIDI readback validated pitch, channel, note boundaries, velocity and a multi-byte-length Arabic lyric at the start of bar two. |
| [Offline browser UI](verification/0.8.0/host.txt) | Chromium loaded signed assets at 393 and 852 px in English and 320, 390 and 800 px in Arabic. Tests covered recording controls, input level, committed revision reload, MIDI, patterns, history, effects, graph, mastering, editor handoff command and failure callbacks. The suite also checked timing warnings, trim and split controls, the desktop setting, live statistics in both languages and the removal of live measurements during prepared listening. Android callbacks were simulated. |
| [Android 15 native editor](verification/0.8.0/android-15-native.txt) | API 35 with 4 KiB pages. The suite launched the native editor explicitly while offline. It loaded the Arabic demo, edited notes and mute, checked undo, redo, navigation and the four bundled plug-in formats. Adaptive playback reached 48,000 frames. The subsequent preview also reached 48,000 frames. Both reported zero underruns. AudioRecord supplied 46,592 frames. Denoising preserved the original, all seven exports were generated in memory and project ZIP restoration passed. Quick recorder saved another 17,920 frames and played 120,000. |
| [Android 15 ART, 16 KiB](verification/0.8.0/android-15-runtime16.txt) | The separate Android runtime test with 16,384-byte pages passed with the packaged libraries and model. The plug-in rack, ARA2 rendering, live mixer and local pitch detection ran from the distributed APK. The live comparison also ran on this page size. This separate ART process ran while the system was starting. The system server restarted on this image. Two measured tones were 440.016 and 659.245 Hz after correction. This test excludes Activity startup, the microphone and document pickers. |
| [Linux desktop audio](verification/0.8.0/bridge.txt) | JACK dummy and PipeWire JACK compatibility returned the expected signal in both short graph loopbacks. Both reported zero overflow blocks. JACK ran without real-time scheduling and reported a memory lock warning. This check did not connect Android over USB. |

### Live mixer verification

[Arabic audio settings](images/ar-live.png) · [English audio settings](images/en-live.png). These layout checks ran in offline Chromium with the signed APK assets and the measured counters from the Android 11 WebView run below. The test replayed those counters through the UI bridge at a 412 × 1000 viewport. The instrumentation also checked the actual display of live statistics on Android.

Run `RHIT_LIVE=yes tests/offline.sh` on an offline disposable emulator. The test compares 96 blocks from the installed APK with the Java renderer, including a click, short blocks and a seek to frame 170,111. Both Android versions returned identical PCM. It then plays the whole four-instrument demo and plays again from 0.5 seconds, muting the keyboard and reducing master gain to 0.56 during playback. The test requires the replacement renderer to take effect once and both playheads to reach frame 480,000. Forced live mode keeps preparation off.

| Android | Blocks | Mean (ms) | Worst (ms) | Late blocks | Final buffer (frames) | Underruns | Applied edits |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [11 demo](verification/0.8.0/android-11-live.txt) | 938 | 24.91 | 152.65 | 728 | 12,288 | 454 | 0 |
| [11 edit](verification/0.8.0/android-11-live.txt) | 891 | 16.84 | 99.68 | 502 | 12,288 | 190 | 1 |
| [15 demo](verification/0.8.0/android-15-live.txt) | 938 | 26.62 | 159.56 | 754 | 12,288 | 316 | 0 |
| [15 edit](verification/0.8.0/android-15-live.txt) | 891 | 23.75 | 215.50 | 631 | 12,288 | 52 | 1 |

After these dropouts, each emulator replayed the last 2.5 seconds with the metronome and automatic preparation enabled. Each used a 120,000-frame static buffer and reached frame 480,000 with zero reported underruns. The extra render time precedes playback. Android output counters alone cannot establish audible continuity or physical latency.

[Six host comparisons](verification/0.8.0/host.txt) checked all samples across 1,860,521 stereo frames. The fixtures include irregular block sizes, backward seeks, loop boundaries, the built-in oscillators, kit, automation, a recorded lane, pitch, gate, fades, plug-ins, solo and limiting. All samples matched. Three paired timings for the ten-second demo gave median render times of 150.25 ms for Java and 83.21 ms for native mixing on this host. These measure block computation, excluding engine setup and device output.

[Additional load comparisons](verification/0.8.0/live-load.txt) used 938 synchronized blocks per project. Each live block was timed separately after rendering the reference. The 24-track project uses the effects fixture below. The 64-track project has four instruments and 60 automated readers of the same PCM file.

| Tracks | Render time (s) | p99 (ms) | Worst (ms) | Late blocks | Max PCM error |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 24 | 1.355 | 15.02 | 23.89 | 17 / 938 | 0 |
| 64 | 0.539 | 6.72 | 27.58 | 7 / 938 | 0 |

`tests/live-stress.sh` first tests the Java fallback without the native library. It then compiles the C++ mixer with GNU library assertions, undefined behavior and float-to-integer conversion checks. The JVM checks JNI usage. Across 36 seeded sessions spanning 30 to 288 BPM, MIDI notes 0 to 127, irregular blocks, automation, overlapping voices and seeks, 1,771,228 stereo frames matched exactly. The fallback added 100,834 matching frames. A [standalone memory test](verification/0.8.0/live-memory.txt) exercised the same native mix loop with AddressSanitizer and undefined behavior checks. It used 64 lanes with 1,024 overlapping voices, short and full blocks, 64-bit frame positions at and above 2³³ and rewinds. Output guards remained intact and the allocation counter recorded no C++ `new` calls inside the loop. The scope excludes the JVM, file readers, plug-ins, meter and output device.

The comparison tests allow at most one PCM16 step of difference for the native path. They cannot cover every possible mix.

### Android recording from JACK and PipeWire

The [desktop input test](../bridge/README.md#verify-an-android-recording-through-the-desktop-graph) used the installed Android 11 APK. Wi-Fi and mobile data remained off. A temporary local adb reverse mapping carried the audio through the emulator transport. The test removed the mapping and checked connectivity again after capture. The production companion, app socket, recording engine and SQLite library were exercised. The probe originates at AudioLink, bypassing the instrument renderer and the microphone. No physical USB device was attached.

In 0.6.0 a direct connection between the companion's own output and input failed on [PipeWire](verification/0.6.0/android-11-pipewire-direct.txt). It saved 97,280 silent frames and reported one Android drop. Another desktop-only check reproduced silence when the feedback connection was established before the handshake. A successful connection and a nonempty recording alone cannot verify audio. The direct feedback arrangement remains unreliable.

The following tests used two independent desktop clients connected by a bounded queue. One received the left channel. The other returned it to the companion. The right channel carried an inverted probe. The tests checked the recorded samples, frame count, placement at 250 ms, undo and redo. Neither the APK nor the production companion was modified for this test.

| Android 11 test | Recorded frames | Blocks offered | Markers found | Unexpected samples | Android drops | Companion overflows |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [JACK dummy](verification/0.8.0/android-11-jack.txt) | 96,768 | 125 | 744 | 0 | 51 | 0 |
| [PipeWire JACK](verification/0.8.0/android-11-pipewire.txt) | 99,328 | 103 | 688 | 0 | 4 | 0 |
| [PipeWire JACK repeat](verification/0.8.0/android-11-pipewire-repeat.txt) | 96,768 | 93 | 648 | 0 | 23 | 0 |

The probes were spaced by 16 ms. Silence between probes was expected. Capture ended once the input reached 96,000 frames, without waiting for every outbound probe. Each probe block contains eight markers. The Android counter combines outgoing and incoming drops, so the direction is unknown. These are signal integrity and storage checks. They cannot establish sustained throughput, end-to-end latency or long-session clock stability.

### Overdub measurements

The [first Android 11 attempt](verification/0.8.0/android-11-overdub-first.txt) failed the active timing observation assertion for the one-second backing. It had reached 48,000 output frames with 75,776 input frames and zero reported underruns. The assertion checks both the number of concurrent observations and their saved metadata. This log cannot distinguish those causes. That run did not reach the long case. We ran the same test twice more after the 16 KiB runtime test finished. The table shows completed runs.

Run `RHIT_OVERDUB=yes tests/offline.sh` on a disposable emulator. After the delay checks, cancellation before recording requires zero captured frames, no change to the active project revision and no pending journal entry. It then records against a one-second track and a 13-second project starting 250 ms into the session. The latter leaves 612,000 backing frames and includes a 30 ms input trim. A loop is selected to check that overdub playback still proceeds beyond the first bar. The test compares the saved mono file with input meter statistics, checks the cursor and trim and verifies undo and redo.

On each run the packaged estimator first recovered a known synthetic delay of 3,722 samples. We exercised the permission-denied callback, cancellation and an actual virtual microphone capture. No consistent return was present, and the detector rejected that calibration. We applied a manual 17 ms setting and verified it through the editor bridge and the trim in the saved project. The test restores the original delay preference synchronously.

Playhead and input counts below are taken before microphone shutdown. The active range is the change between the smallest and largest output-minus-input count observed while both transports were active, converted at 48 kHz. A one-second static guide has 48,000 frames. After it ends, microphone recording continues. A longer guide has 612,000 frames and is deliberately stopped early.

| Android test | Final playhead | Input frames | Underruns | Active pairs | Active range (ms) | Warning |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| [11 static](verification/0.8.0/android-11-overdub.txt) | 48,000 | 75,776 | 0 | 2 | 50.6 | false |
| [11 stream](verification/0.8.0/android-11-overdub.txt) | 273,014 | 153,088 | 0 | 18 | 2346.8 | true |
| [11 repeat static](verification/0.8.0/android-11-overdub-warm.txt) | 48,000 | 74,240 | 0 | 2 | 117.0 | false |
| [11 repeat stream](verification/0.8.0/android-11-overdub-warm.txt) | 259,204 | 152,064 | 0 | 18 | 2656.6 | true |
| [15 static](verification/0.8.0/android-15-overdub.txt) | 48,000 | 77,312 | 0 | 3 | 202.7 | true |
| [15 stream](verification/0.8.0/android-15-overdub.txt) | 177,344 | 158,208 | 0 | 19 | 529.3 | true |

These counters diverged during virtual recording. The spread measures variation over the observed interval. A fixed trim cannot remove changing drift. Hardware loopback and sustained input tests are still needed.

### Interrupted recordings

The [Android 11 offline interruption test](verification/0.8.0/android-11-interruption.txt) force-stopped 0.8.0 during capture. The app recovered 145,408 frames, preserving the saved prefix, timeline position, trim and lyrics. The source revision and project ZIP passed inspection. A second launch created no duplicate. An injected SQLite failure rolled back the edit and retained the audio. Retrying saved exactly one revision.

The [0.5.0 interruption tests](https://github.com/salbatro-p/R.Hit/blob/709ccc8/docs/ENGINE.md#forced-stop-during-capture) cover process loss, resume, duplicate prevention, truncated PCM and SQLite transaction recovery. A [screenshot from that run](images/recovered-android15.png) shows the three-frame boundary fixture.

### Android 11 audio and documents

The [editor handoff test](verification/0.8.0/android-11-switch.txt) switched from WebView to Android and back, checked track events and the saved revision, muted a channel in the Android editor and exercised undo and redo after reopening the WebView editor.

On the API 30 x86_64 emulator, [offline instrumentation](verification/0.8.0/android-11.txt) exercised WebView startup, language and licenses, the native rack and ARA2, microphone denial and cancelled picker callbacks, history, PDF, AudioRecord, live and prepared playback, local inference and tuning, editing, all seven document outputs, mastering and Quick recorder. The suite supplies Android MediaStore URIs to the picker callback, reads the results and removes the temporary documents. It reimports the WAV, cleans the selection, rearranges slices, splits the clip, reloads the session and restores the archive to a fresh SQLite ID.

The ten-second demo with a note edit reached 480,000 frames with 455 AudioTrack underruns in forced live mode. The same mix completed with a 480,000-frame static buffer and 0 reported underruns in prepared mode. The WebView showed live statistics after live playback and cleared them for prepared listening. AudioRecord captured 303,616 frames. The two-tone test measured 440.016 and 659.245 Hz after local correction. The [0.7.0 WebView run](verification/0.7.0/android-11.txt) reported 655 underruns. Emulator scheduling and load vary, so this is a historical comparison.

All Android results used CPU emulation without KVM and shared resources with other tests. Microphone input was synthetic. Live playback missed deadlines. No real microphone, monitoring latency, Bluetooth, USB clock drift, sustained ARM performance or power consumption was measured. The [Android 15 switch test](verification/0.8.0/android-15-switch.txt) failed. The system WebView renderer exited with SIGTRAP before loading the editor, as in [0.4.0](verification/0.4.0/android-15-webview.txt). R.Hit logged the loss and opened the native editor. The system renderer issue remains open, and WebView-only tools were unavailable in this test. These tests do not establish store readiness.

### WebView and project recovery

On another read-only boot of the Android 15 API 35 default x86_64 system image (revision 2), we reproduced the [switch failure](verification/0.8.0/android-15-switch-repeat.txt) and compared it with an independent [control application](../tests/provider/Page.java). The control app has no permissions and loads a local HTML title and paragraph with JavaScript disabled. It includes no R.Hit assets, native libraries or JavaScript bridge. The test checks the title after Android signals that the page is ready to display. Run `tests/provider.sh` on a disposable offline emulator. A renderer loss or timeout fails the control.

| System image | System WebView | Control page | R.Hit handoff |
| --- | --- | --- | --- |
| Android 11, 4 KiB | 83.0.4103.120 | [Visible](verification/0.8.0/provider-11.txt) | [Both directions passed](verification/0.8.0/android-11-switch.txt) |
| Android 15, 4 KiB | 124.0.6367.219 | [Renderer crashed](verification/0.8.0/provider-15.txt) | [Renderer crashed, native editor opened](verification/0.8.0/android-15-switch.txt) |
| Android 15, 16 KiB | Google 124.0.6367.219 | [Renderer crashed](verification/0.8.0/provider-15-16k.txt) | [Renderer crashed, native editor restored the take](verification/0.8.0/android-15-reopen16.txt) |

On the default Android 15 image, the [4 KiB event excerpt](verification/0.8.0/provider-15-events.txt) shows SIGTRAP at the same location in the WebView library for the control and R.Hit. This reproduces the failure without the recording application.

The 16 KiB test used the Google APIs x86_64 image (revision 5) with Google WebView. On the [first attempt](verification/0.8.0/provider-15-16k-startup.txt), Android lost its instrumentation and package services before the control could run. The offline preflight then stopped before installing R.Hit. After the system services restarted, we removed the temporary control APK, checked airplane mode and repeated both tests. Several Android services timed out on this software emulator, including the phone and input method. The [16 KiB event excerpt](verification/0.8.0/provider-15-16k-events.txt) shows both renderers stopped at the same location in Google's Trichrome library. The excerpt omits generated installation directory names.

On both Android 15 follow-up runs the emulator host process exited with signal 11 during requested shutdown, after instrumentation ended and we retrieved the APK. These results do not establish the cause of the WebView failures or the behavior on a physical Android 15 phone.

**Restart after a real renderer failure.** The [Android 15 recovery run](verification/0.8.0/android-15-recovery.txt) used ordinary app launch and checked the persisted renderer-failure flag. It then created an Arabic test project, reloaded it in the native editor, edited notes and mixer settings, checked undo and redo, and recorded 45,056 frames. All seven export writers, project restoration, denoising, the four plug-in formats and a second recording in Quick recorder passed. Both adaptive playback and prepared preview reported zero underruns in this one-second project.

The recording checks use a fresh session, Arabic lyrics and actual AudioRecord reads from a virtual microphone. They compare the stored file byte for byte and verify session identity, history and absence of an unfinished take.

* [Android 11 reopening](verification/0.8.0/android-11-reopen.txt) preserved 42,496 recorded frames through the switch to WebView, undo and redo.
* [Android 15 reopening, 4 KiB](verification/0.8.0/android-15-reopen.txt) saved 48,640 frames. The system renderer failed during the switch. The native editor loaded the same project and the complete recording matched after undo and redo. A subsequent [cold launch](images/native-cold-android15.png) showed the saved test project with one take. The emulator showed timeout dialogs for Quickstep and System UI during this check. We selected Wait and verified the project in the Android view hierarchy.
* [Android 15 reopening, 16 KiB](verification/0.8.0/android-15-reopen16.txt) preserved all 47,104 frames, the project ID and Arabic lyrics after the renderer exited, including an undo and redo. The APK updated an existing test installation that had already recorded a renderer failure. Instrumentation explicitly opened the native editor, recorded a new take and tried WebView again. The log shows the second transition back to the native editor after that new crash.
* [Android 11 renderer loss](verification/0.8.0/android-11-loss.txt) recorded 39,936 frames, reopened them in WebView and saved a mute edit. The test then used Android's renderer termination API. The native editor opened revision 3 and undo and redo of the mute both worked. This was a deliberate interruption after saving. It does not cover in-progress edits or a physical microphone.

## Pitch correction

The original two-tone test verified MIDI note identities and sample count. A frequency check exposed a defect in 0.3.0. With 446 Hz and 659 Hz as inputs, the stand-alone harness measured 433.09 Hz and 646.03 Hz after correction. The note model identified the right keys, but using the coarse contour bins directly as tuning offsets introduced a bias.

Version 0.3.1 uses the detected notes to find local peaks, estimates sub-bin frequency from the main lobe of the Hann window and rotates groups of harmonic bins using a smoothed frequency correction. The separate mono tuner now spaces its crossfading delay taps by whole periods of the tracked fundamental to reduce cancellation.

Run `tests/poly.sh` after `tests/verify.sh`. Java resamples the input and applies the shifter. Python LiteRT loads the actual TFLite file from the signed APK. This host run used ai-edge-litert 2.5.0 and NumPy 2.3.5. The instrumentation suite separately runs the complete Android signal path with the bundled interpreter. Each component in the host fixture must keep a peak amplitude above 0.1 and fall within 1 Hz of its target. See [measurements](verification/0.10.0/poly.txt).

| Simultaneous input (Hz) | Measured output (Hz) | Intended equal-tempered notes (Hz) |
| --- | --- | --- |
| 446, 659 | 440.02, 659.25 | 440.00, 659.26 |
| 214, 337, 444 | 219.98, 329.62, 440.02 | 220.00, 329.63, 440.00 |
| 259, 390 | 261.61, 391.98 | 261.63, 392.00 |
| 220, 440, 660 | 219.98, 440.02, 659.99 | 220.00, 440.00, 659.26 |

For the octave and fifth fixture the highest component stayed close to the third harmonic. The tests do not establish accuracy on unvoiced sounds, moving pitches, overlapping overtones, noisy takes or live singers. Old processed files are immutable. Apply the new correction to the original source.

## Load and error handling

The functional checks and audio deadline measurements are independent. A passing functional result allows underruns to be recorded and reviewed. Run `tests/load.sh` after setting up the build tools. Each 10-second case uses four synthesized demo tracks. Additional lanes use separate readers of the same cached PCM file, gain automation, two groups and sends. The Java heap limit is 64 MiB. The numbers below describe one run of the 0.8.0 engine on the cloud JVM. Cases execute in order, so the later runs benefit from JIT warmup. No hardware audio driver or native rack is used in this test.

| Tracks | Total render time (s) | 99th percentile block (ms) | Slowest block (ms) |
| ---: | ---: | ---: | ---: |
| 4 | 0.202 | 1.19 | 21.86 |
| 16 | 0.250 | 0.75 | 23.17 |
| 32 | 0.193 | 1.11 | 6.77 |
| 64 | 0.318 | 1.23 | 10.30 |

### Effects under load

`tests/native.sh` also runs `MixTest`. This creates 20 separate 10-second PCM files alongside four instrument tracks. It activates two pitch shifters, four full LV2/CLAP/VST3 racks, filtering, gating, compression, drive, automation, two buses and sends. The files may be cached by the OS. Each run rendered exactly 480,000 stereo frames with finite peak values and no samples above the limiter ceiling.

| Run | Total (s) | 99th percentile (ms) | Worst (ms) | Blocks over their audio duration |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 1.622 | 9.93 | 32.12 | 9 / 938 |
| 2 | 0.904 | 1.57 | 8.88 | 0 / 938 |
| 3 | 1.010 | 3.94 | 7.24 | 0 / 938 |

This run shared CPU time with software-emulated Android instances. The effects test includes the DSP rack. It does not use the microphone, Android output driver or recording journal.

A separate spectral test measured the strongest output of the mono tuner for nine off-pitch sine tones from 112 to 873 Hz. Each output was within 0.35 Hz of its intended pitch and retained peak amplitude above 0.36 for a 0.4 input. The 446 Hz component moved to 440 Hz. These tones do not measure vocal quality.

Even with ample total rendering throughput, individual blocks exceeded 10.67 ms. These measurements cannot guarantee uninterrupted live processing.

### Listening and mastering

Both editors can prepare up to 30 seconds of remaining local audio from the current cursor, preserving the click. This requires room for the PCM and a 40 MiB reserve. The decision is made before starting the speaker. The first two full blocks are timed, with each cost capped at 10.67 ms so a single stall has limited influence. If they use at least 75% of the combined budget, playback switches to preparation. The next eligible attempt in the same activity can also switch after live playback of that project reported at least three underruns and at least 5% late blocks over 16 or more blocks. This history is consumed once. Recording, loops, pending live edits, the desktop link and **Always mix live** bypass this decision. Later dropouts cannot restart playback.

Streaming starts with the larger of the platform minimum and 1,024 frames as requested buffer size. Following an underrun, the app requests 50% more space or at least 512 more frames, limited by the allocated capacity. A larger queue can absorb brief scheduling delays at the cost of more latency. A late block took longer to render than the audio duration it represents. An underrun is reported independently by Android when the output queue starves. The two counters can differ. WebView audio settings show the live mixer, mean render time, late block count and applied updates separately from prepared playback.

**Export → Prepare & listen** renders the stereo mix or loop to an unlinked private file before playback. A single pass of 512 frames to 12 seconds uses a static AudioTrack buffer when the device accepts it. The app loads up to 2,304,000 bytes of PCM into the track before playback. Longer previews, loops and the fallback use a sequential output queue. Stopping or leaving the activity closes the file. Preparation delays the start and locks editing. The explicit export preview excludes click and desktop output. Its PCM matched the stereo export. The WebView audio panel reports underruns, buffer size and slowest render block. In prepared mode this time measures the offline render.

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

[LiveMix](../app/src/main/java/p/rhit/LiveMix.java) builds a native renderer for streaming sound in both editors. [The mixer](../app/src/main/cpp/live.cpp) schedules notes, synthesizes built-in voices, applies simple low-pass filtering, mixes lanes and handles automation, panning, returns, metronome and limiting. Shared fourth-order lookup polynomials approximate the keyboard, sine and exponential envelopes. Note lists and working buffers are allocated before block processing. State belongs to one renderer and is released on close. Library or setup failure keeps the Java renderer available.

Recorded sources, advanced effect graphs, tuning and plug-in lanes use the Java lane renderer, then transfer the processed block for mixing. Gain is applied once. Each live edit builds a new renderer on a worker. Export, prepared audio and master analysis keep the Java reference path. PCM is 16-bit at input and output. The mixer works in double precision and the bundled plug-ins accept float samples.

* Every lane starts in double precision. Its five built-in effect nodes can read the dry source or any preceding node. The blend control interpolates between the previous chain output and the new node. Moving a node removes edges that would form a cycle. The graph then goes into the optional native rack, followed by the automated track gain, group gain, sends and stereo placement.
* The rack activates only for non-neutral settings. Its host loads a fixed allowlist of three Android shared objects from the signed package. They use stereo float buffers fed by a duplicated mono input, folded back to mono for the lane. LV2 port controls drive 3BandEQ. CLAP parameter events set SoulForce Shape. MVerb is driven through its VST3 factory, processor and buses via travesty. Wet blends are applied by the host. This is a bounded host for known plug-ins with an app-owned editor. It does not scan arbitrary third-party binaries or implement their windowing APIs.
* ARA processing creates a one-shot document, audio source and modification. The user sequence is translated to playback regions and rendered through the Celemony ARA CLAP example using sample-position transport. Each slice has a 2 ms seam fade. Fewer than one sample per slice may be discarded to divide the selection evenly. The 30 s limit bounds the reference renderer's sample cache. The bundled example supplies rendering, not Melodyne or a pitch correction product.
* The noise reducer uses a quarter-second profile, 2048-point FFT, 50% overlap and smoothed spectral attenuation. Test input with nominal RMS 1100 noise and a 440 Hz tone of amplitude 8000 returned noise RMS 298.7 and tone amplitude 8005.9. These synthetic figures do not measure perceived quality.
* Linux JNI reference runs exercise all effects separately, the combined rack, partial blocks, object destruction and a repeated four-region 2,0,3,1 reorder with known samples. Android x86_64 instrumentation also exercised these plugins. Linux JACK dummy and PipeWire JACK loopbacks both returned the expected test signal. Physical USB and ARM listening tests remain open.
