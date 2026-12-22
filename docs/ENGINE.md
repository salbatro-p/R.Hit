# Engineering and verification · 0.1.0

## Data flow

* The four views in `app/src/main/assets` edit one project. The first launch creates an original four-bar demo at 96 BPM. A project contains transport and master settings, lyrics indexed by bar and ordered tracks. Notes use [sixteenth-note position, MIDI pitch, duration in sixteenths, velocity from zero to one]. PCM tracks reference immutable files by private identifier with trims and offsets in seconds.
* The Android activity mediates microphone permission, device routing and Storage Access Framework dialogs. Its WebView loads local APK assets. The manifest declares only RECORD_AUDIO. Project revisions live in a private SQLite database. A transaction advances the head and discards a superseded redo branch on new edits. The app does not compact old takes automatically.
* `Engine` is shared by playback and file rendering. At 48 kHz each 512-frame block covers 10.67 ms of audio. This figure describes block duration only. Capture, scheduling, buffering and converters add latency. DSP uses doubles, with a single conversion to signed 16-bit output. Active notes are scheduled by sorted start position. Sources use bounded reads with one open reader per active take. A mixer edit rebuilds the renderer at a block boundary and can reset delay tails. Disk reads, renderer swaps and meter updates can affect deadlines.
* Recording writes dry PCM to private storage on a worker. Headphone monitoring defaults off. Its separate nonblocking track can drop monitor frames under load. The detector uses decimated normalized autocorrelation and the x42-derived pitch-class decision, with two crossfaded delay taps. Captured files are not overwritten by tuning.
* Offline inference uses the original Basic Pitch model at 22,050 Hz on overlapping windows. Android uses two interpreter threads. R.Hit derives notes using confidence hysteresis. Optional correction estimates pitch displacement from the contour head, groups FFT bins by harmonic and rotates their phases before overlap-add. A new take of the selected range replaces the source in the audible mix by muting the original. This is a prototype and can misclassify harmonics.
* The loop range uses an inclusive first and exclusive last bar internally. The UI displays one-based inclusive endpoints. Stereo export uses audible tracks and master processing. Offline rendering ends at the selected boundary, including any tail only up to that point. Separate tracks start at the common session origin. No cloud service is involved.

## Evidence

| Check | Observed result |
| --- | --- |
| Clean cloud preparation and repeat | Verified pinned SDK and runtime downloads. Built using platform 35 and build-tools 35.0.0. apksigner verified v2 and v3. |
| Host tests | Passed DSP checks, deterministic stereo output, loop frame counts, 4-channel WAV, four zipped mono stems, MIDI parsed by Java Sound, PCM import, trim, placement, mute and envelope interpolation. The test writes an audition file in build/tests/demo.wav. |
| Host render smoke benchmark | Three 10-second demo exports in about 0.3 s on the cloud JVM. This does not measure phone latency. |
| Headless UI | English at 393 px and Arabic at 390 and 320 px. Passed grid, history, pattern, lyrics, node movement, automation, license loading, new project and reload flows. The screenshots in this repository come from this test. |
| Android 11 x86_64 software emulator | Installed APK and passed instrumentation for WebView startup, note editing, SQLite undo/redo, PDF header, AudioTrack progress, AudioRecord capture, and on-device inference. In one capture the app stored 302,080 frames. The synthetic 446 + 659 Hz test detected MIDI 69 and 76 and returned 96,000 bytes for a one-second corrected mono take. |
| Hardware-dependent checks outstanding | The emulator ran without KVM or a real audio input. Its logs showed audio underruns and inserted silence. No physical microphone fidelity, wired or USB monitoring, Bluetooth latency, uninterrupted overdub, thermal load, or ARM device compatibility has been verified. The selected WAV/MIDI writers were tested independently of Android's document picker. No Android store certification or 16 KiB page-size certification. |

## Suggested hardware acceptance run

Use a disposable project. Start with monitoring off, record a dry phrase and check the waveform, export, relaunch and undo. Compare a headphone loopback impulse with the original to measure round-trip time. Repeat with a backing track, dry monitoring and pitch correction separately. Test with and without multiple sends, then increase track count and record underruns, battery and temperature. Verify a five-minute capture, permission denial, app backgrounding and headphone disconnect. Compare the processed and original performances by ear before relying on the correction for a final mix.
