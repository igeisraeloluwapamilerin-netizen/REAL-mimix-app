# MI MIX – Playback and Recording Corrective Pass

## Changes made in this pass

### Imported video playback
- Replaced per-frame `MediaMetadataRetriever` seeking with continuous `MediaExtractor` + hardware `MediaCodec` decoding into an `ImageReader`.
- Used `acquireLatestImage()` so old frames are discarded instead of building a playback backlog.
- Converted YUV frames directly to a reusable ARGB bitmap buffer, capped at 1280×720, avoiding JPEG compression/decompression and per-frame bitmap allocation.
- Applied the video's rotation metadata and limited UI/output frame delivery to approximately 24 fps.
- Synchronized bitmap writes with compositor bitmap reads to avoid drawing while a decoded frame is being updated.

### Local recording
- Added encoder shutdown/drain handling for video and audio before MP4 finalization. The previous implementation stopped encoder loops immediately and could finalize before queued encoded samples were drained.
- Added a short packet buffer so the MP4 muxer waits for both codec formats and a video keyframe before starting the MP4. Earlier non-key video frames are not used as the first video sample.
- Normalized timestamps to the first recorded keyframe and removed paused time from the saved timeline.
- Android 10+: saves the MP4 in `Movies/MI MIX` through MediaStore, where it is visible to Gallery apps.
- Android 8/9: requests legacy storage permission and saves to the public `Movies/MI MIX` folder, then scans the file into MediaStore/Gallery.
- Added an in-app **RECORDINGS** library with play/open and delete actions for saved MI MIX recordings.

### Files changed
- `app/src/main/java/com/mediaisrael/mistudio/Wireless.kt`
- `app/src/main/java/com/mediaisrael/mistudio/Stream.kt`
- `app/src/main/java/com/mediaisrael/mistudio/MainActivity.kt`
- `app/src/main/java/com/mediaisrael/mistudio/Projects.kt`
- `app/src/main/AndroidManifest.xml`

## Verification and limitations
- Source archive integrity and Kotlin syntax screening were performed.
- A full Android Gradle build was **not** possible in this environment: there is no Android SDK, Gradle installation/wrapper, or Android dependency cache available.
- No physical Android device or emulator was available. Therefore playback smoothness, Gallery indexing, MP4 audio/video compatibility, recording pause/resume, and simultaneous live+record operation still require device testing.
- No APK is included because a valid Android build could not be run.

This report distinguishes source changes from runtime verification. The changes are implemented in the project source, but device-level success is not claimed until the app is built and tested on an Android phone.

## 2026-11-08 follow-up
- Recording now starts the foreground service in recording mode.
- Recorder load reduced to 24 fps / max 2.5 Mbps; transient scene-render failures are retried before a fatal stop.
- Added ±10 second seek controls for imported video and audio files, and a standalone audio import path.
- Must still run a 2+ minute recording test on the user's affected phone and inspect Android Logcat if the process exits again.


## 2026-11-08 RTMP/RTMPS follow-up
- YouTube preset now uses the official RTMPS host on port 443. Official YouTube developer guidance warns that a cleartext RTMP connection to an RTMPS endpoint can time out and specifies port 443.
- Publisher now explicitly completes TLS before RTMP and reports the precise connection stage when an exception occurs.
- Live service/device/network testing is still required; no claim of successful platform connection is made.


## RTMPS compile repair (2026-11-08)
- Cast the TLS socket returned by SSLSocketFactory.createSocket to SSLSocket before calling startHandshake().
- Added the missing asynchronous socket-failure callback and connected it to StreamEngine reconnect state/error reporting.
- This environment does not contain Gradle/Android SDK, so assembleDebug and live YouTube/Facebook publishing could not be run here.
