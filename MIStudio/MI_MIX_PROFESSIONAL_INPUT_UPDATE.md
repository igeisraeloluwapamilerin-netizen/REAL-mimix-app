# MI MIX – Input, Screen Capture and Demo Update

## Included in this update
- Android MediaProjection-based screen capture source, with the Android system sharing-consent prompt.
- Foreground service and notification required while screen capture is active.
- Captured display frames are added to the existing MI MIX source/preview/program pipeline as a `Screen` input.
- New-studio demo sources: one 5-second silent church-service sample video and two worship still-image sources.
- Add Input cards use a consistent dark broadcast-console treatment and monochrome glyphs.
- Audio input section distinguishes Microphone, Audio Device and Audio File. The existing Audio Mixer device discovery, USB/headset routing, gain and channel controls were intentionally left unchanged.
- Studio already requests sensor landscape orientation; this update retains that behavior and the scrollable landscape Add Input sheet.

## Demo media note
The five-second MP4 is an original sample motion clip assembled from a generated church-service demo still. The two sample stills use two different crops/framing of that same generated source image. They are clearly named as demo sources and can be removed or replaced by the operator.

## Build and device verification
This source archive was not built in this environment because a Gradle executable/wrapper and Android SDK are not available here. Screen capture must be tested on a real Android device. Android displays its own screen-sharing permission confirmation; the user must approve each capture session. Device/OS restrictions may affect capture behavior.
