# R.Hit USB audio bridge

The optional companion exposes two playback channels and one recording channel on a Linux JACK or PipeWire graph. Android continues to run the session and play audio locally. The desktop provides routing. No IP network permission is needed on Android.

## Start

1. Use a computer you trust. Enable Android USB debugging, authorize this computer and check that only the intended device is selected by `adb devices`. For multiple devices set `ANDROID_SERIAL` explicitly.
2. Install a C++17 compiler, the JACK development package, adb and a running 48 kHz JACK server or PipeWire with JACK compatibility. On Debian the JACK headers come from `libjack-jackd2-dev` and `pw-jack` from `pipewire-jack`.
3. Run `bridge/run.sh` for JACK or `bridge/run.sh pipewire` for PipeWire. Wait for the ready message.
4. Choose **More → USB · JACK / PipeWire** in the native editor or **JACK / PipeWire** in the WebView menu. Review the sharing notice and connect. The current mix, including backing tracks, goes to `RHit:mix_L` and `RHit:mix_R`. Use your desktop patchbay to connect them. Do not route speakers into a live microphone.
5. To record from the desktop, route a single source to `RHit:record` and choose **Desktop** in the native recording source panel or enable the desktop input switch in WebView. Otherwise recording still uses the phone microphone. The bridge does not send the live microphone to the computer.
6. Disconnect in R.Hit or leave the foreground. The helper handles one connection and exits. Run it again to reconnect. If the terminal was killed abruptly, remove its mapping with `adb reverse --remove localabstract:rhit.audio`. Revoke USB debugging access when done.

## Transport and limitations

Android opens the abstract socket `rhit.audio` via adb reverse, requires the peer to be shell or root, then exchanges an eight-byte protocol/version marker. The desktop helper accepts one loopback TCP connection on port 39841. The marker checks compatibility and does not authenticate local desktop processes. Use a private machine and USB connection. Review the USB debugging prompt before authorizing a computer.

Packets are 512 frames of little-endian signed PCM16 at 48 kHz. Android sends interleaved L/R. Linux sends mono. The JACK callback only touches preallocated ring buffers. The companion reports the number of blocks lost when its buffers fill. Independent audio clocks can drift over long sessions. This setup does not provide sample-locked sync. Keep PipeWire at 48 kHz and its graph active. The app intentionally disconnects when it loses the foreground, including when the document picker opens.

## Tests

With a running test server and `build/rhit-jack` compiled as in run.sh, run `python tests/bridge.py` or `pw-jack python tests/bridge.py`. It connects the helper's own L port to the record port and checks a known sample across the graph. It does not capture a physical microphone. A direct connection from the helper to itself can stay silent on PipeWire even if the graph shows a link. Use separate sources and destinations for real sessions. The emulator test below uses two separate clients to avoid a feedback cycle.

### Saving a desktop take

R.Hit starts listening for the take when the recording file opens. A 256-packet queue holds up to 131,072 mono frames (2.73 s at 48 kHz). The writer reads each packet as soon as it is available. It does not wait for the queue to fill. Stop closes the queue to new input, then saves the accepted packets before committing the project revision. A lost connection ends the take in a separate recovery project. An incomplete packet cannot supply a full 512-frame block and is excluded.

The input queue counts overflows independently of the 32-packet stereo output pool. If the input queue fills, the recording keeps the missing block's position as 512 frames of silence. Check the clip details in either editor for the first gap measured from the start of the source file and the total inserted silence. These figures describe the original take, including portions hidden by trims or splits. The file cannot reconstruct audio that never reached the queue. Losses inside JACK, PipeWire, the host driver or the companion are outside this counter. Check the companion's overflow report as well.

### Verify an Android recording through the desktop graph

Use a disposable Android emulator and a dedicated 48 kHz test graph. Leave the graph disconnected from microphones and speakers. The probe generates synthetic samples on both channels. The left output goes to a receive client. A second client feeds those samples back to the record port through a bounded queue. The right channel carries an inverted signal. The test creates an editable recording in the emulator.

Build the application and test dependencies first as described in the [project README](../README.md). Use an APK signed by the same local test key as the instrumentation. Enable airplane mode on the emulator, disable Wi-Fi and mobile data, and make sure `adb reverse --list` is empty. The script verifies the selected emulator, installs the APKs and compares the installed application byte for byte with `dist/R.Hit.apk`. It starts and stops the helper and its temporary adb mapping automatically.

```bash
export ANDROID_SERIAL=emulator-5554  # choose the disposable emulator
g++ -O2 -std=c++17 -pthread bridge/jack.cpp -ljack -o build/rhit-jack
g++ -O2 -std=c++17 -pthread tests/patch.cpp -ljack -o build/rhit-patch
python3 tests/android_bridge.py         # with a JACK test server
pw-jack python3 tests/android_bridge.py # separately with PipeWire
```

The instrumentation offers 512-frame buffers through AudioLink at 16 ms intervals and inspects the mono PCM file saved by the recording engine. Each 64-sample marker must match the left signal within one PCM unit after the graph's float conversion. Silence between probes is expected. At least 64 whole markers must return with zero Android input and output drops, and the test checks the take's frame count, quarter-second placement, undo and redo. This is a routing and storage check. It does not measure timing, continuous full-rate throughput, or physical USB performance.


### Test an interrupted USB take

Run `python3 tests/usb_packets.py` with the same disposable emulator, without a running companion or an existing adb reverse route. The test opens the native connection panel, cancels and reopens it, connects, checks the default microphone source, switches inputs and presses **Record USB**. The local fixture sends silence until R.Hit has written the first block, then sends 160 deterministic packets followed by half a packet and closes the stream. The test checks every complete PCM sample, the length, placement, separate Arabic recovery project, original revision and pending journal. It also presses Record again after the disconnect to verify that the native editor keeps the microphone off until the user chooses it. It removes its temporary mapping and repeats the offline checks.

### Check what happens when the app leaves the foreground

On an unlocked disposable emulator with the current APK installed and no existing reverse mappings, run `python3 tests/usb_lifecycle.py`. The test restarts R.Hit, uses Android UI Automator to locate the on-screen controls, and taps Connect and Desktop. A local test source sends silence to keep the idle connection open. The test presses Home and checks for a closed socket and no outgoing mix data. It returns to the same activity, chooses the microphone explicitly, waits two seconds for unexpected connections and removes its mapping. This check covers an idle link. The packet test above covers interruption during a take.
