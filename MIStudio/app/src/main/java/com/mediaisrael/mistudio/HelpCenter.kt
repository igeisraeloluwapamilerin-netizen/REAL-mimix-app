package com.mediaisrael.mistudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class HelpTopic(val title: String, val steps: List<String>)

private val TOPICS: List<HelpTopic> = listOf(
    HelpTopic("Getting started", listOf(
        "Open Studio on the home screen.",
        "Tap + INPUT and add a camera, a video, a picture or a graphic.",
        "Tap an input in the Inputs tab to put it in PREVIEW (green frame).",
        "Tap the CUT button under Preview, or FADE, MERGE or ZOOM, to send Preview to the OUTPUT (red frame). The output is what viewers see.",
        "Tap GO LIVE to stream, or REC to record."
    )),
    HelpTopic("Adding inputs", listOf(
        "Camera on this phone: + INPUT, then Camera. Use the small \u21C4 arrow on the tile, or ADJUST, to switch front and back.",
        "Camera from another phone: on the second phone open Camera from the home screen. In the studio choose + INPUT, then MI Camera, and pick the phone from the list. Both phones must be on the same Wi-Fi.",
        "Video: + INPUT, then Video, and pick a file from your phone. Drag the bar under the monitors to move through it.",
        "Picture: + INPUT, then Image.",
        "Title, Text and Ticker: + INPUT, then choose the graphic type and a style."
    )),
    HelpTopic("Preview and Output", listOf(
        "Tap an input tile to put it in Preview. Preview never changes the Output, so you can prepare the next shot safely.",
        "CUT swaps Preview and Output at once. FADE, MERGE and ZOOM change over smoothly.",
        "The small arrow on FADE, MERGE and ZOOM opens the list of styles. The style you pick is used every time you tap that button.",
        "The Duration slider sets how long a change takes. FTB fades the output to black and back."
    )),
    HelpTopic("Going live", listOf(
        "Tap GO LIVE.",
        "Choose YouTube, Facebook or Custom.",
        "Paste the stream address and the stream key from the platform.",
        "Pick the resolution and frame rate, then tap START.",
        "Tap END LIVE to stop. Viewers can take 10 to 20 seconds to see the picture."
    )),
    HelpTopic("Recording", listOf(
        "Tap REC to start and STOP REC to finish. PAUSE and RESUME appear while recording. A red timer next to GO LIVE shows how long you have recorded.",
        "REC \u2699 opens the recording settings: resolution, frame rate, video quality and audio quality.",
        "Open Recordings on the home screen to play, share or delete a recording. You can also find the file in your phone gallery or file manager, in Movies/MI MIX."
    )),
    HelpTopic("Overlays", listOf(
        "Open the Overlays tab under the monitors. Titles, text, tickers, pictures and videos can all be overlays.",
        "Tap + ADD OVERLAY to add another one. Tap an overlay in the list to select it.",
        "ON AIR shows it on the live output and OFF hides it. The stream is never interrupted. SWITCH TO THIS shows the selected overlay and hides the others. HIDE ALL clears them.",
        "EDIT CONTENT changes the text and style. The arrow buttons move it and RESET puts it back.",
        "\u25B2 LAYER and \u25BC LAYER change which overlay sits on top. REMOVE OVERLAY deletes it."
    )),
    HelpTopic("Scenes", listOf(
        "Open the Scenes tab. Put the shot you want on the Output, show the overlays you want, then tap + ADD SCENE to save it.",
        "Tap a scene to load its input into Preview. The live Output does not change.",
        "TAKE (CUT) or TAKE (FADE) sends it to the Output and sets its overlays at the same time. A red LIVE tag shows the scene that is on air.",
        "SAVE CURRENT STUDIO replaces the selected scene with what is on air now. REMOVE deletes it.",
        "Scenes are saved with each project.",
        "Sideways, the bar at the bottom shows Inputs, Overlays, Scenes and Tools in one line. MANAGE opens the full panel for the selected tab."
    )),
    HelpTopic("Titles, text and tickers", listOf(
        "+ INPUT, then Title, Text or Ticker.",
        "Pick a style, type your words, and change colours and size.",
        "Tap the graphic in the inputs row to show it on the output. Tap it again to hide it.",
        "Use the position buttons or the sliders to move it."
    )),
    HelpTopic("Picture and colour", listOf(
        "Open the Editing Tools tab, then PICTURE.",
        "Choose the input, then adjust brightness, contrast and saturation. Pro adds temperature, tint, hue, vignette, black and white and looks.",
        "MIRROR flips the picture sideways. The front camera starts mirrored, like a normal camera app.",
        "ADJUST resizes and moves the input shown in Preview."
    )),
    HelpTopic("Audio mixer", listOf(
        "Tap MIXER. Each channel has a level meter, a fader and a MUTE button. The MASTER channel controls everything.",
        "Tap a channel to open its settings: noise reduction, pan and the equalizer.",
        "Under Input source choose the phone mic or a USB sound card or mixer. For a USB device pick Channel 1, Channel 2 or both.",
        "Output sets stereo or mono and the limiter that stops harsh peaks.",
        "Headphone monitor lets you listen to the mix. Connect headphones first."
    )),
    HelpTopic("Projects", listOf(
        "Your work is saved automatically while you use the studio.",
        "Open Projects on the home screen to continue a saved session."
    )),
    HelpTopic("Free and Pro", listOf(
        "Free: live and recording stop after 10 minutes each time, one graphic, HD (720p) up to 30 fps, and the first 3 transition styles of each group.",
        "Pro removes the limits and unlocks every style, all colour tools, recording settings, the audio studio and USB audio.",
        "Open Go Pro on the home screen to subscribe. Each payment gives 30 days. Nothing is charged automatically.",
        "The \u2302 button at the top of the studio takes you back to the home screen. If a live or recording is running, it asks before stopping it."
    )),
    HelpTopic("iPhone as a camera", listOf(
        "Put the iPhone and the Android phone that runs MI MIX on the same Wi-Fi. With no Wi-Fi, turn on the hotspot of the Android phone with mobile data on, and connect the iPhone to it.",
        "On the Android phone tap MI MIX Web Camera on the home screen. The studio opens and shows a QR code and a 6 digit code.",
        "On the iPhone open the normal Camera app and point it at the QR code. Tap the link that appears. The MI MIX camera page opens in Safari.",
        "Tap Allow when Safari asks for the camera. The picture appears in the studio as an input called MI MIX Web Camera.",
        "No QR code? Open the camera page address on the iPhone, type the 6 digit code and tap Connect.",
        "Tap the MI MIX Web Camera input to put it in Preview, then CUT to send it live.",
        "On the remote camera page, Switch camera changes front and back, and the quality button changes 480p, 720p and 1080p.",
        "Keep the Safari page open and the iPhone screen on. The link carries video only, so use the MIXER for sound.",
        "Both phones need internet for the first few seconds to connect. After that the video goes straight between the two phones.",
        "Any phone or computer with a browser can be used the same way."
    )),
    HelpTopic("iRig and external mixers", listOf(
        "Plug the iRig or the mixer cable into the headphone jack, or a USB sound card into the charging port. MI MIX selects it automatically and switches off noise reduction for it.",
        "Open MIXER, then Input source, to see which device is active. Tap Phone Mic to go back to the built-in microphone.",
        "If the sound is quiet, raise Input gain to +6, +12 or +18 dB. Then set the level with the fader.",
        "For a USB sound card choose Channel 1, Channel 2 or both mixed. USB audio is a Pro feature.",
        "If nothing is detected, check the cable and the adapter. The phone needs a microphone connection (a 4-pole plug) for the headphone jack.",
        "Unplugging the device returns the input to the phone microphone."
    )),
    HelpTopic("Quality and performance", listOf(
        "Resolution: a higher resolution looks sharper but needs a stronger phone and a faster upload. 720p is the safe choice. 1080p and above need a high-end phone and fast internet.",
        "Frame rate: 30 fps suits most streams. 50 and 60 fps look smoother but use much more power and data.",
        "Facebook streams are limited to 720p, 30 fps and 4000 kbps.",
        "Camera Mode: 1440p and 4K need a high-end phone and a very fast Wi-Fi link. If the picture stutters, choose a lower quality.",
        "Recording: 1080p, 30 fps and high video quality use more storage. Roughly 20 to 40 MB a minute at 720p and 40 to 70 MB a minute at 1080p.",
        "High settings need a powerful phone. If a recording stops or the app closes, go back to 720p and 24 fps.",
        "Free plan: HD (720p), up to 30 fps, 10 minutes for each live and each recording."
    )),
    HelpTopic("Account and prices", listOf(
        "Create an account once. The app keeps you signed in on that phone until you sign out from the Go Pro screen.",
        "Prices come from our server and can change. When the phone is offline the last price it saw is shown, and the exact amount is confirmed before you pay.",
        "Pro is activated only after the payment is verified."
    )),
    HelpTopic("Troubleshooting", listOf(
        "Could not start the video encoder: close other apps, choose 720p, then restart MI MIX.",
        "Video looks jumpy: lower the resolution, close other apps, keep the phone charging and cool.",
        "No sound: open MIXER and check that the channel is not muted and the master is up.",
        "Wrong side on the camera: open ADJUST and switch MIRROR VIEW.",
        "Stream shows nothing on the platform: check the address and key, then wait up to 20 seconds."
    ))
)

@Composable
fun HelpCenterSheet(onDismiss: () -> Unit) {
    var open by remember { mutableStateOf(-1) }
    Sheet(onDismiss, "Help Center") {
        TOPICS.forEachIndexed { i, t ->
            val on = open == i
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF182234))) {
                Row(Modifier.fillMaxWidth().clickable { open = if (on) -1 else i }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (on) "\u25B4" else "\u25BE", color = Color(0xFF8B97A8), fontSize = 16.sp)
                }
                if (on) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.steps.forEachIndexed { n, s ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${n + 1}", color = Color(0xFF3B82F6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(s, color = Color(0xFFD5DCE8), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
