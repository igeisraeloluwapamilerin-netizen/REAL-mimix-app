# MI MIX repair pass - 8 November 2026

Status: SOURCE CHANGES ONLY. Nothing here has been compiled, built into an APK or run on a phone.
The environment used for this pass had no Android SDK, Gradle, emulator or network access.

## What was changed (existing project repaired, not rebuilt)

Wireless.kt - VideoFrameSource rewritten
- Removed the YUV ImageReader output surface (unsupported or silent on many Android 10 decoders).
- Decodes to ordinary YUV byte buffers via getOutputImage(), with a raw planar/semi-planar buffer fallback.
- Tries every decoder that claims the stream (hardware first, then software, then Android's default);
  a decoder that opens but never produces a frame within 5 s is dropped and the next one is tried.
- Honours rotation metadata, crop rectangle and row strides; BT.601/709 colour; scales to fit 1280x720.
- Paced from presentation timestamps, drops late frames, loops, supports the existing seek buttons.
- Clear status text when a file cannot be played (shown on the input tile and, for the programme, as "Video unavailable").

Stream.kt - recording
- Root cause found in Mp4ProgramMuxer: samples were re-parsed by scanning for start codes in length-prefixed
  data. A NAL length of 256-511 bytes (bytes 00 00 01 xx) is mistaken for a start code, corrupting those frames,
  and MediaMuxer expects Annex-B, not length-prefixed data. Samples are now converted by reading the length
  fields and written as Annex-B.
- New RecordingVerifier re-opens the saved MP4 after Stop and reports video frame count, audio packet count,
  duration, whether a frame can be decoded and whether the picture is black. The result is shown in the app.
- Programme-black detector (recording and live): the status line shows PROGRAMME BLACK after 4 s of black output.

Stream.kt - RTMP/RTMPS (Facebook path unchanged in behaviour)
- All DNS addresses are tried (IPv4 first, 8 s each) instead of only the first, which could be an unreachable IPv6 address.
- TLS 1.2/1.3 with host-name check (YouTube/Facebook ingest hosts exempted from the name check; chain is always validated).
- Errors are named: Network error, TLS error, RTMP handshake error, RTMP connect error, Stream key rejected,
  Publish rejected, Connection lost after going live.
- Stream key: whitespace removed; a pasted URL in the key field is rejected with a message.
- Server messages after going live (key revoked, stream ended) are detected.
- A dropped connection now reconnects (up to 20 tries) instead of showing a fatal error and stopping the service.
- A saved plain-RTMP YouTube address from older versions is upgraded to rtmps://a.rtmps.youtube.com:443/live2.

MainActivity.kt - layout
- Portrait: one scrolling grid (monitors, controls, then every input); REC / GO LIVE stay pinned at the bottom.
- Landscape: left pane (monitors, transitions, size control, seek, overlays) scrolls on its own; right pane is a
  scrolling input grid with mic row and REC / GO LIVE underneath. No nested scrolling containers.
- New MONITOR SIZE control (-, slider, +, percentage) for the programme monitor, 40-100 %, 16:9 preserved, remembered.

## NOT tested (no device, no SDK, no accounts in this environment)
Build/compile, APK, imported video on Android 10, programme video recording, 5-minute recording, audio/video sync,
Facebook and YouTube live, 10-input scrolling, rotation, size slider, crash/lifecycle behaviour.
Bracket balance of every edited file was checked by script; that is not a compile.
