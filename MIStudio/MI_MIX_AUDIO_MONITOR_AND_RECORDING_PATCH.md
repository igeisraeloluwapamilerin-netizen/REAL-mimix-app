# MI MIX — Audio monitor and recording stability patch

## Changes in this source pass

- Added a local headphone confidence monitor in the Audio Mixer. It selects a connected wired headset, USB headset, or Bluetooth audio output and does not intentionally route monitor audio to the phone's built-in loudspeaker. The monitor has an ON/OFF control and uses the existing channel/master gain and mute values.
- Routed microphone, camera audio, and imported-video audio PCM to the headphone monitor as well as the existing live and local-recording encoders.
- Starts the imported-video audio decoder when the headphone monitor is enabled, even when neither livestreaming nor recording.
- Changed local recording to a 1280x720 maximum (854x480 when 480p is selected), 30 fps, and up to 4 Mbps to reduce memory/encoder pressure on mid-range phones.
- Local recording now uses the MediaCodec surface-input/GPU frame path rather than the flexible-YUV input-image path that can return no input Image on some devices and result in black video.
- Avoided allocating large CPU YUV staging arrays when the GPU path is used.
- Changed GPU initialization failure and missing safe-input-image conditions from silent black-frame continuation into explicit encoder errors; added a recording watchdog to finalize/stop on encoder/render failures instead of leaving an audio-only file running.
- Wrapped recorder construction/start in a Throwable guard in the UI so codec/memory initialization failures are reported in the app instead of escaping directly from the record-button handler.

## Files changed

- `app/src/main/java/com/mediaisrael/mistudio/Stream.kt`
- `app/src/main/java/com/mediaisrael/mistudio/MainActivity.kt`

## Verification status

- Source archive structure and ZIP integrity checked.
- Kotlin syntax screening found no parser errors. The standalone Kotlin compiler cannot resolve Android/Jetpack symbols because this environment has no Android SDK/dependency classpath.
- No Android Gradle build, APK build, emulator test, or physical-device test was possible in this environment.
- Headphone routing depends on Android reporting the connected headset as an available output device. Device-specific audio routing and MediaCodec surface encoding must still be tested on the target phones.
- This patch is not represented as device-verified or guaranteed perfect. In particular, the GPU encoder path and MP4 muxer need a real-device recording test before release.
- Added a guarded frame-bitmap allocation path so a recording allocation failure is reported and the encoder is shut down cleanly rather than allowing an uncaught allocation failure on the render thread to terminate the app.
