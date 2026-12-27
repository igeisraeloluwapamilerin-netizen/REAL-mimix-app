package com.mediaisrael.mistudio

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import kotlin.concurrent.thread

private open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(d: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(e: String?) {}
    override fun onSetFailure(e: String?) {}
}

/** Turns a WebRTC I420 frame into a Bitmap (BT.601), using all CPU cores. */
private object I420 {
    private var px = IntArray(0)
    fun toBitmap(b: VideoFrame.I420Buffer): Bitmap {
        val w = b.width; val h = b.height
        if (px.size < w * h) px = IntArray(w * h)
        val yb = b.dataY.duplicate(); val ub = b.dataU.duplicate(); val vb = b.dataV.duplicate()
        val yA = ByteArray(yb.remaining()); yb.get(yA)
        val uA = ByteArray(ub.remaining()); ub.get(uA)
        val vA = ByteArray(vb.remaining()); vb.get(vA)
        val ys = b.strideY; val us = b.strideU; val vs = b.strideV
        val out = px
        java.util.stream.IntStream.range(0, h / 2).parallel().forEach { r ->
            for (jj in 0..1) {
                val j = r * 2 + jj
                val yRow = j * ys; val uRow = (j shr 1) * us; val vRow = (j shr 1) * vs
                var o = j * w
                for (i in 0 until w) {
                    val y = (yA[yRow + i].toInt() and 0xFF) - 16
                    val u = (uA[uRow + (i shr 1)].toInt() and 0xFF) - 128
                    val v = (vA[vRow + (i shr 1)].toInt() and 0xFF) - 128
                    val yy = 1192 * (if (y < 0) 0 else y)
                    var rr = (yy + 1634 * v) shr 10
                    var gg = (yy - 833 * v - 400 * u) shr 10
                    var bb = (yy + 2066 * u) shr 10
                    if (rr < 0) rr = 0 else if (rr > 255) rr = 255
                    if (gg < 0) gg = 0 else if (gg > 255) gg = 255
                    if (bb < 0) bb = 0 else if (bb > 255) bb = 255
                    out[o++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }
}

/**
 * Receives the MI MIX Web Camera feed. The remote camera page (hosted on your website) and this class meet through a small Supabase message box,
 * then the video flows directly between the two phones with WebRTC.
 */
class WebRtcCam(private val ctx: Context, val code: String, private val onFrame: (Bitmap) -> Unit, private val onState: (String) -> Unit) {
    private val sig = CamSignal(code)
    @Volatile private var running = false
    @Volatile var lastFrameMs = 0L
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var remoteSet = false
    private val pending = ArrayList<IceCandidate>()
    private val lock = Any()
    private val sendExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var iceServers: List<PeerConnection.IceServer> = emptyList()
    private var shownError = ""

    /** Sends one message at a time, in order, so the answer always reaches the phone before its candidates. */
    private fun post(kind: String, o: JSONObject) {
        try { sendExec.execute { sig.send("studio", kind, o) } } catch (e: Throwable) { }
    }

    private fun buildIceServers(): List<PeerConnection.IceServer> {
        val list = ArrayList<PeerConnection.IceServer>()
        list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        try {
            val arr = CamLink.fetchIceServers()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val urls = ArrayList<String>()
                val u = o.opt("urls")
                if (u is org.json.JSONArray) { for (k in 0 until u.length()) urls.add(u.getString(k)) }
                else if (u is String) urls.add(u)
                if (urls.isEmpty()) continue
                val b = PeerConnection.IceServer.builder(urls)
                val un = o.optString("username"); val cr = o.optString("credential")
                if (un.isNotEmpty()) b.setUsername(un)
                if (cr.isNotEmpty()) b.setPassword(cr)
                list.add(b.createIceServer())
            }
        } catch (e: Throwable) { }
        return list
    }
    private var lastFrameTick = 0L

    private val sink = VideoSink { frame ->
        val now = System.currentTimeMillis()
        if (now - lastFrameTick < 30) return@VideoSink
        lastFrameTick = now
        val buf = frame.buffer.toI420() ?: return@VideoSink
        try {
            val bmp = I420.toBitmap(buf)
            lastFrameMs = now
            onFrame(if (frame.rotation != 0) rotateBmp(bmp, frame.rotation) else bmp)
        } finally { buf.release() }
    }

    fun start() {
        running = true
        thread(isDaemon = true, name = "webrtc-signal") {
            try {
                sig.cleanup()
                iceServers = buildIceServers()
                initFactory()
                var last = 0L
                while (running) {
                    val msgs = sig.fetch("phone", last)
                    val err = sig.lastError
                    if (err != shownError) { shownError = err; onState(if (err.isEmpty()) "Waiting for phone" else err) }
                    for ((id, kind, payload) in msgs) {
                        last = id
                        when (kind) {
                            "offer" -> handleOffer(payload)
                            "ice" -> handleIce(payload)
                        }
                    }
                    Thread.sleep(350)
                }
            } catch (t: Throwable) { onState("Camera link error: ${t.message ?: t.javaClass.simpleName}") }
        }
    }

    fun stop() {
        running = false
        try { pc?.close() } catch (e: Throwable) { }
        pc = null
        try { sendExec.shutdown() } catch (e: Throwable) { }
    }

    private fun initFactory() {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(ctx.applicationContext).createInitializationOptions())
        val e = EglBase.create()
        egl = e
        factory = PeerConnectionFactory.builder()
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(e.eglBaseContext))
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(e.eglBaseContext, true, true))
            .createPeerConnectionFactory()
    }

    private fun handleOffer(p: JSONObject) {
        val f = factory ?: return
        try { pc?.close() } catch (e: Throwable) { }
        synchronized(lock) { remoteSet = false; pending.clear() }
        onState("Connecting")
        val cfg = PeerConnection.RTCConfiguration(iceServers)
        cfg.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        val conn = f.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {
                when (s) {
                    PeerConnection.IceConnectionState.CHECKING -> onState("Connecting")
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> onState("Linked, waiting for picture")
                    PeerConnection.IceConnectionState.FAILED -> onState("Link failed. Check internet on both phones, then scan again")
                    PeerConnection.IceConnectionState.DISCONNECTED -> onState("Waiting for phone")
                    else -> {}
                }
            }
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(c: IceCandidate?) {
                if (c == null) return
                val o = JSONObject().put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex)
                post("ice", o)
            }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) {}
            override fun onAddStream(s: MediaStream?) {}
            override fun onRemoveStream(s: MediaStream?) {}
            override fun onDataChannel(d: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onTrack(t: RtpTransceiver?) {
                val track = t?.receiver?.track()
                if (track is VideoTrack) track.addSink(sink)
            }
        }) ?: return
        pc = conn
        conn.setRemoteDescription(object : SdpAdapter() {
            override fun onSetSuccess() {
                synchronized(lock) { remoteSet = true; pending.forEach { conn.addIceCandidate(it) }; pending.clear() }
                conn.createAnswer(object : SdpAdapter() {
                    override fun onCreateSuccess(d: SessionDescription?) {
                        if (d == null) return
                        val o = JSONObject().put("type", "answer").put("sdp", d.description)
                        post("answer", o)
                        conn.setLocalDescription(SdpAdapter(), d)
                    }
                }, MediaConstraints())
            }
        }, SessionDescription(SessionDescription.Type.OFFER, p.getString("sdp")))
    }

    private fun handleIce(p: JSONObject) {
        val c = IceCandidate(p.optString("sdpMid"), p.optInt("sdpMLineIndex"), p.optString("candidate"))
        val conn = pc ?: return
        synchronized(lock) { if (remoteSet) conn.addIceCandidate(c) else pending.add(c) }
    }
}
