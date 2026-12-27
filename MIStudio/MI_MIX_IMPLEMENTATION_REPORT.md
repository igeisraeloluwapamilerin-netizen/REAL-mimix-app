# MI MIX development pass — 8 November 2026

## Changes made in this pass

- Made the H.264 NAL-unit parser accept Annex-B start-code data, AVCC length-prefixed data, and single raw NAL units. The encoder and MP4 muxer use this parser; this addresses a path where some device encoders could produce packets that were discarded, leaving audio-only recordings.
- Normalized H.264 video samples to MP4 length-prefixed NAL units before writing them to `MediaMuxer`.
- Closed `MediaCodec` input `Image` objects after filling the YUV planes, preventing the flexible-YUV input queue from becoming exhausted during recording.
- Corrected imported-video presentation pacing to wait against the source presentation timestamps rather than sleeping once for at most 12 ms.
- Moved still-image decoding and video file copying off the Compose UI thread. A failed copy no longer produces a file URI for a nonexistent/empty file; the original selected URI is retained as a fallback.

## Files changed in this pass

- `app/src/main/java/com/mediaisrael/mistudio/Stream.kt`
- `app/src/main/java/com/mediaisrael/mistudio/Wireless.kt`
- `app/src/main/java/com/mediaisrael/mistudio/Projects.kt`
- `app/src/main/java/com/mediaisrael/mistudio/MainActivity.kt`

## Verification and limitations

- Source edits and archive integrity were checked in this environment.
- This environment does not have the Android SDK, Gradle installation/wrapper, Android dependency cache, emulator, or a connected Android device. Therefore a Gradle build, APK installation, actual Gallery save, playback, and recording test have **not** been performed here.
- Device-specific codec behavior, decoder compatibility with the selected media, audio/video synchronization, and the final MP4 output still require testing on the target phone. This report does not claim that those device tests passed.


## Follow-up: recording stability and media seeking

- Recording now starts the existing foreground service in recording mode so Android is less likely to reclaim the process while the screen is off or the app is backgrounded.
- Recording is capped at 24 fps and 2.5 Mbps to reduce sustained encoder and thermal load on mid-range phones.
- Transient scene-render exceptions are retried; the recorder only treats 30 consecutive render failures as fatal instead of stopping after the first transient exception.
- Added 10-second backward and forward seek controls for the selected program video. Both video and audio decoders receive the same seek request.
- Device-specific crash verification is still required. The environment does not include Android SDK/Gradle or a connected phone, so no APK build, logcat inspection, or 30-second stability test was possible.

## Follow-up update: recording watchdog and media seeking (2026-11-08)

- Added foreground-service mode for local recording to reduce Android process reclamation when MI MIX is backgrounded or the screen turns off.
- Reduced the local recorder's sustained workload to 24 fps and a maximum 2.5 Mbps video bitrate.
- Render errors are retried; the recorder now requires 30 consecutive render failures before treating rendering as fatal, instead of stopping on the first transient render error.
- Added 10-second backward/forward seek commands to both video and audio decoder workers. The selected media is sought in both video and audio paths to keep them aligned.
- Added a standalone audio-file import path and includes imported audio sources in the mixer while recording, monitoring or live. Audio sources are not rendered as visual layers.
- Project restore now reopens saved audio sources.
- Verification limitation: ZIP integrity checked. No Android SDK/Gradle installation or physical device is available here; no APK build, Logcat crash capture, or long-duration device test has been performed. The reported 30-second app exit therefore remains a device-level issue to confirm against a crash trace.


## 2026-11-08 RTMP/RTMPS connection repair pass
- Changed the default YouTube ingest preset from legacy plain RTMP to YouTube RTMPS on port 443 (`rtmps://a.rtmps.youtube.com:443/live2`). YouTube's current RTMPS guidance specifies RTMPS and port 443; see https://developers.google.com/youtube/data/live/guides/rtmps-ingestion.
- Added an explicit TLS handshake before the RTMP handshake, with socket timeouts configured before TLS negotiation.
- Added stage-specific connection errors for TCP connection, TLS handshake, RTMP handshake, connect response, stream allocation, and publish authorization.
- Added `objectEncoding=0` to the AMF0 connect command for explicit RTMP command encoding.
- Facebook preset remains `rtmps://live-api-s.facebook.com:443/rtmp/`; the stream key remains a separate field.
- This is a source-level repair and diagnostic improvement only. It has not been built with Android Gradle or tested against live YouTube/Facebook endpoints on a phone in this environment. The new stage-specific error will identify what still fails if the first connection attempt does not succeed.


## RTMPS compile repair (2026-11-08)
- Cast the TLS socket returned by SSLSocketFactory.createSocket to SSLSocket before calling startHandshake().
- Added the missing asynchronous socket-failure callback and connected it to StreamEngine reconnect state/error reporting.
- This environment does not contain Gradle/Android SDK, so assembleDebug and live YouTube/Facebook publishing could not be run here.
