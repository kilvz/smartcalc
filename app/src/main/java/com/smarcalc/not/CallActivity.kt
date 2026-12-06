package com.smarcalc.not

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.smarcalc.not.databinding.ActivityCallBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.data.Store
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Notifier
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Panggilan video WebRTC (VP8/H264) dengan target kualitas 720p @30fps
 * dan bitrate adaptif hingga ~2,5 Mbps — setara panggilan video WhatsApp/Skype.
 */
class CallActivity : BaseActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_PHONE = "phone"
        const val EXTRA_NAME = "name"
        const val EXTRA_OFFER = "offer"
        const val EXTRA_AUDIO_ONLY = "audio_only"
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_GROUP_NAME = "group_name"
        const val EXTRA_MEMBERS = "members"

        private const val VIDEO_WIDTH = 1280
        private const val VIDEO_HEIGHT = 720
        private const val VIDEO_FPS = 30
        private const val MAX_BITRATE = 2_500_000
    }

    private lateinit var b: ActivityCallBinding
    private var mode = "outgoing"
    private var phone = ""
    private var contactName = ""
    private var incomingOffer = ""

    private var factory: PeerConnectionFactory? = null
    private var eglBase: EglBase? = null
    private var pc: PeerConnection? = null
    private var videoCapturer: VideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var surfaceHelper: SurfaceTextureHelper? = null

    private var started = false
    private var remoteDescriptionSet = false
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var micOn = true
    private var frontCamera = true
    private var callStartMs = 0L
    private var accepted = false
    private var logged = false
    private var audioOnly = false
    // ---- Panggilan grup (mesh): satu PeerConnection per peserta ----
    private var groupId = ""
    private var groupName = ""
    private val sessions = linkedMapOf<String, PeerSession>()
    private val knownMembers = mutableSetOf<String>()
    private val joinedPeers = mutableSetOf<String>()
    private val pendingOffers = mutableMapOf<String, JSONObject>()
    private val orphanCandidates = mutableMapOf<String, MutableList<IceCandidate>>()
    private var tilesContainer: LinearLayout? = null
    private var iceServersCache: List<PeerConnection.IceServer> = emptyList()
    private var legacyRemoteVideoTrack: VideoTrack? = null

    private class PeerSession(val phone: String) {
        var pc: PeerConnection? = null
        var remoteSet = false
        var connected = false
        var state = "Memanggil…"
        val pending = mutableListOf<IceCandidate>()
        var remoteTrack: VideoTrack? = null
        var tileRoot: FrameLayout? = null
        var surface: SurfaceViewRenderer? = null
        var centerLabel: TextView? = null
        var nameLabel: TextView? = null
        fun displayName(): String = try {
            Store.contactByPhone(phone)?.name?.ifBlank { phone } ?: phone
        } catch (_: Exception) {
            phone
        }
    }

    private var vibrator: android.os.Vibrator? = null
    private var speakerOn = false
    private var videoOn = true
    private var torchOn = false
    private var wasInPip = false
    private var pipClosed = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val ok = if (audioOnly) {
            result[Manifest.permission.RECORD_AUDIO] == true
        } else {
            result[Manifest.permission.CAMERA] == true &&
                result[Manifest.permission.RECORD_AUDIO] == true
        }
        if (!ok) {
            Toast.makeText(this, "Izin kamera dan mikrofon diperlukan untuk panggilan video", Toast.LENGTH_LONG).show()
            finish()
        } else {
            onPermissionsReady()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCallBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        mode = intent.getStringExtra(EXTRA_MODE) ?: "outgoing"
        phone = intent.getStringExtra(EXTRA_PHONE) ?: ""
        contactName = intent.getStringExtra(EXTRA_NAME) ?: phone
        incomingOffer = intent.getStringExtra(EXTRA_OFFER) ?: ""
        audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID) ?: ""
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME) ?: ""
        intent.getStringArrayListExtra(EXTRA_MEMBERS)?.let { knownMembers.addAll(it) }
        knownMembers.remove(Store.phone)
        if (groupId.isNotBlank()) {
            if (groupName.isNotBlank()) contactName = groupName
            if (mode == "incoming" && knownMembers.isEmpty()) {
                knownMembers.addAll(Store.groupMembersFor(groupId))
                knownMembers.remove(Store.phone)
            }
        }
        b.rootLayout.background = doodleBackground()
        if (audioOnly) {
            b.localView.visibility = View.GONE
            b.remoteView.visibility = View.GONE
            b.btnSwitch.visibility = View.GONE
            b.btnTorch.visibility = View.GONE
            b.btnExpand.visibility = View.GONE
            b.avatarCenter.visibility = View.VISIBLE
            b.tvStatus.text = "Panggilan suara masuk…"
            b.btnAccept.setImageResource(R.drawable.ic_call)
            b.btnVideo.visibility = View.GONE
            b.privacyCam.setColorFilter(0xFF8A8A8A.toInt())
        }
        if (mode == "incoming") startRingVibration()

        b.tvName.text = contactName
        b.tvStatus.text = if (mode == "incoming") "Panggilan video masuk…" else "Memanggil…"
        updateControlsVisibility()

        b.btnEnd.setOnClickListener { endCall(sendEvent = true) }
        b.btnDecline.setOnClickListener { endCall(sendEvent = true) }
        b.btnAccept.setOnClickListener { acceptIncoming() }
        b.btnMute.setOnClickListener { toggleMute() }
        b.btnSwitch.setOnClickListener { switchCamera() }
        b.btnSpeaker.setOnClickListener { toggleSpeaker() }
        b.btnVideo.setOnClickListener { toggleVideo() }
        b.btnTorch.setOnClickListener { toggleTorch() }
        b.btnAddPerson.setOnClickListener { showAddParticipant() }
        b.btnMore.setOnClickListener { showMoreMenu(b.btnMore) }
        if (!audioOnly) {
            setSpeakerphoneInternal(true)
            updateSpeakerUi()
        }
        b.localView.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: android.view.View, out: android.graphics.Outline) {
                out.setRoundRect(0, 0, v.width, v.height, 28f)
            }
        }
        b.localView.clipToOutline = true
        b.btnSpeakerA.setOnClickListener { toggleSpeaker() }
        b.btnVideoA.setOnClickListener { enableVideoFromAudio() }
        b.btnMuteA.setOnClickListener { toggleMute() }
        b.btnMoreA.setOnClickListener { showMoreMenu(b.btnMoreA) }
        b.btnShareA.setOnClickListener { shareApp() }
        b.btnEndA.setOnClickListener { endCall(sendEvent = true) }
        b.btnExpand.setOnClickListener { enterPip() }

        ChatClient.listener = ::onEvent

        if (mode == "incoming") return

        if (hasPermissions()) onPermissionsReady() else requestPermissions()
    }

    private fun hasPermissions(): Boolean {
        val audio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioOnly) return audio
        val camera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        return audio && camera
    }

    private fun requestPermissions() {
        if (audioOnly) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    private fun acceptIncoming() {
        accepted = true
        stopRingVibration()
        if (!hasPermissions()) {
            requestPermissions()
            return
        }
        updateControlsVisibility()
        b.tvStatus.text = "Menghubungkan…"
        onPermissionsReady()
    }

    private fun onPermissionsReady() {
        if (started) return
        started = true
        initWebRtc()
    }

    private fun initWebRtc() {
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            eglBase = EglBase.create()
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(
                    DefaultVideoEncoderFactory(eglBase!!.eglBaseContext, true, true)
                )
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase!!.eglBaseContext))
                .createPeerConnectionFactory()

            b.localView.init(eglBase!!.eglBaseContext, null)
            b.remoteView.init(eglBase!!.eglBaseContext, null)
            b.localView.setMirror(true)
            b.remoteView.setMirror(false)
            if (groupId.isNotBlank()) {
                buildTilesContainer()
                b.remoteView.visibility = View.GONE
            }

            ChatClient.fetchIceServers { servers ->
                val ice = mutableListOf(
                    PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                    PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
                )
                for (i in 0 until servers.length()) {
                    val o = servers.optJSONObject(i) ?: continue
                    val urls = o.opt("urls") ?: continue
                    val urlList = when (urls) {
                        is org.json.JSONArray -> (0 until urls.length()).map { urls.optString(it) }
                        else -> listOf(urls.toString())
                    }
                    val builder = PeerConnection.IceServer.builder(urlList)
                    if (o.has("username")) builder.setUsername(o.optString("username"))
                    if (o.has("credential")) builder.setPassword(o.optString("credential"))
                    ice.add(builder.createIceServer())
                }
                iceServersCache = ice
                if (groupId.isNotBlank()) initGroupCall() else createPeerConnection(ice)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal memulai WebRTC: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun createPeerConnection(iceServers: List<PeerConnection.IceServer>) {
        val f = factory ?: return
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        pc = f.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                runOnUiThread {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            if (callStartMs == 0L) callStartMs = System.currentTimeMillis()
                            b.tvStatus.text = "Terhubung"
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> b.tvStatus.text = "Koneksi terputus…"
                        PeerConnection.IceConnectionState.FAILED -> {
                            b.tvStatus.text = "Koneksi gagal"
                            endCall(sendEvent = true)
                        }
                        else -> {}
                    }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) {
                ChatClient.emitCall(
                    "ice-candidate",
                    JSONObject()
                        .put("to", phone)
                        .put("candidate", JSONObject().put("sdpMid", candidate.sdpMid).put("sdpMLineIndex", candidate.sdpMLineIndex).put("candidate", candidate.sdp))
                )
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {
                runOnUiThread {
                    stream.videoTracks.firstOrNull()?.addSink(b.remoteView)
                }
            }

            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, mediaStreams: Array<out MediaStream>) {
                val track = receiver.track()
                if (track is VideoTrack) runOnUiThread { track.addSink(b.remoteView) }
            }

            override fun onTrack(transceiver: RtpTransceiver) {
                val track = transceiver.receiver.track()
                if (track is VideoTrack) {
                    legacyRemoteVideoTrack = track
                    runOnUiThread { track.addSink(b.remoteView) }
                }
            }
        })

        addLocalMedia()

        if (mode == "incoming") {
            val desc = JSONObject(incomingOffer)
            val sdp = SessionDescription(
                SessionDescription.Type.OFFER, desc.optString("sdp")
            )
            pc?.setRemoteDescription(simpleSdpObserver(), sdp)
            remoteDescriptionSet = true
            drainCandidates()
            createAnswer()
        } else {
            createOffer()
        }
    }

    private fun ensureLocalTracks() {
        val f = factory ?: return
        if (audioTrack == null) {
            audioSource = f.createAudioSource(MediaConstraints())
            audioTrack = f.createAudioTrack("audio0", audioSource)
        }
        if (!audioOnly && videoTrack == null) {
            videoSource = f.createVideoSource(false)
            videoTrack = f.createVideoTrack("video0", videoSource)
            surfaceHelper = SurfaceTextureHelper.create("CaptureThread", eglBase!!.eglBaseContext)
            videoCapturer = createCameraCapturer(frontCamera)
            videoCapturer?.initialize(surfaceHelper, applicationContext, videoSource!!.capturerObserver)
            videoCapturer?.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
            videoTrack?.addSink(b.localView)
        }
    }

    private fun addTracksTo(p: PeerConnection) {
        ensureLocalTracks()
        audioTrack?.let { p.addTrack(it, listOf("stream0")) }
        if (!audioOnly) videoTrack?.let { p.addTrack(it, listOf("stream0")) }
        tuneVideoQuality(p)
    }

    private fun addLocalMedia() {
        val p = pc ?: return
        try {
            addTracksTo(p)
        } catch (e: Exception) {
            Toast.makeText(this, "Kamera tidak tersedia: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Bitrate tinggi + prioritas resolusi, seperti panggilan video WhatsApp. */
    private fun tuneVideoQuality(p: PeerConnection? = pc) {
        if (p == null) return
        try {
            val sender: RtpSender = p.senders.firstOrNull {
                it.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND
            } ?: return
            val params = sender.parameters
            params.degradationPreference = org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
            params.encodings.forEach { enc ->
                enc.maxBitrateBps = MAX_BITRATE
                enc.maxFramerate = VIDEO_FPS
                enc.minBitrateBps = 300_000
            }
            sender.setParameters(params)
        } catch (_: Exception) {
        }
    }

    private fun createCameraCapturer(front: Boolean): VideoCapturer? {
        val camera2 = Camera2Enumerator(this)
        pickCamera(camera2, front)?.let { return it }
        val camera1 = Camera1Enumerator(true)
        return pickCamera(camera1, front)
    }

    private fun pickCamera(enumerator: CameraEnumerator, front: Boolean): VideoCapturer? {
        for (name in enumerator.deviceNames) {
            val match = if (front) enumerator.isFrontFacing(name) else enumerator.isBackFacing(name)
            if (match) {
                return try {
                    enumerator.createCapturer(name, null)
                } catch (_: Exception) {
                    null
                }
            }
        }
        return null
    }

    private fun createOffer() {
        pc?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc?.setLocalDescription(simpleSdpObserver(), sdp)
                ChatClient.emitCall(
                    "call-offer",
                    JSONObject()
                        .put("to", phone)
                        .put("video", !audioOnly)
                        .put("offer", JSONObject().put("type", "offer").put("sdp", sdp.description))
                )
            }

            override fun onCreateFailure(error: String) {
                runOnUiThread { b.tvStatus.text = "Gagal memulai panggilan" }
            }

            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private fun createAnswer() {
        pc?.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc?.setLocalDescription(simpleSdpObserver(), sdp)
                ChatClient.emitCall(
                    "call-answer",
                    JSONObject()
                        .put("to", phone)
                        .put("answer", JSONObject().put("type", "answer").put("sdp", sdp.description))
                )
            }

            override fun onCreateFailure(error: String) {
                runOnUiThread { b.tvStatus.text = "Gagal menjawab panggilan" }
            }

            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private fun simpleSdpObserver() = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) {}
        override fun onCreateFailure(error: String) {}
        override fun onSetSuccess() {}
        override fun onSetFailure(error: String) {}
    }

    private fun drainCandidates() {
        val p = pc ?: return
        for (c in pendingCandidates) p.addIceCandidate(c)
        pendingCandidates.clear()
    }

    // ---------- Panggilan grup (mesh WebRTC) ----------

    private fun groupStatusText(): String {
        val connected = sessions.values.count { it.connected }
        return if (connected > 0) "Panggilan grup • ${connected + 1} peserta"
        else "Memanggil peserta…"
    }

    private fun updateGroupStatus() {
        if (groupId.isNotBlank()) b.tvStatus.text = groupStatusText()
    }

    private fun updateSessionLabel(sess: PeerSession) {
        sess.nameLabel?.text = sess.displayName() + " • " + sess.state
    }

    private fun buildTilesContainer() {
        if (tilesContainer != null) return
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        b.rootLayout.addView(c, 1)
        tilesContainer = c
    }

    private fun buildTile(sess: PeerSession) {
        if (sess.tileRoot != null) {
            relayoutTiles()
            return
        }
        val root = FrameLayout(this)
        val surf = SurfaceViewRenderer(this)
        eglBase?.let { surf.init(it.eglBaseContext, null) }
        surf.setMirror(false)
        root.addView(
            surf,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val center = TextView(this).apply {
            text = Fmt.initial(sess.displayName())
            textSize = 40f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setShadowLayer(8f, 0f, 2f, 0xFF000000.toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(center)
        val dens = resources.displayMetrics.density
        val pill = TextView(this).apply {
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding((10 * dens).toInt(), (4 * dens).toInt(), (10 * dens).toInt(), (4 * dens).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 20f * dens
                setColor(0x99000000.toInt())
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply { setMargins((12 * dens).toInt(), 0, 0, (12 * dens).toInt()) }
        }
        root.addView(pill)
        sess.tileRoot = root
        sess.surface = surf
        sess.centerLabel = center
        sess.nameLabel = pill
        if (sess.remoteTrack != null) {
            sess.remoteTrack?.addSink(surf)
            center.visibility = View.GONE
        }
        updateSessionLabel(sess)
        relayoutTiles()
    }

    private fun relayoutTiles() {
        val c = tilesContainer ?: return
        c.removeAllViews()
        val list = sessions.values.toList()
        if (list.isEmpty()) return
        val perRow = if (list.size <= 1) 1 else 2
        for (rowPeers in list.chunked(perRow)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            for (sess in rowPeers) {
                val tile = sess.tileRoot ?: continue
                (tile.parent as? ViewGroup)?.removeView(tile)
                tile.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                row.addView(tile)
            }
            c.addView(row)
        }
    }

    private fun removeSession(peerPhone: String) {
        val sess = sessions.remove(peerPhone) ?: return
        joinedPeers.remove(peerPhone)
        try { sess.pc?.close() } catch (_: Exception) {}
        sess.pc = null
        try { sess.surface?.release() } catch (_: Exception) {}
        sess.tileRoot?.let { (it.parent as? ViewGroup)?.removeView(it) }
        relayoutTiles()
    }

    private fun createSession(peerPhone: String): PeerSession {
        val sess = PeerSession(peerPhone)
        sessions[peerPhone] = sess
        orphanCandidates.remove(peerPhone)?.let { sess.pending.addAll(it) }
        val config = PeerConnection.RTCConfiguration(iceServersCache).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        sess.pc = factory?.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                runOnUiThread {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            sess.connected = true
                            if (callStartMs == 0L) callStartMs = System.currentTimeMillis()
                            sess.state = "Terhubung"
                            updateSessionLabel(sess)
                            updateGroupStatus()
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            sess.state = "Terputus…"
                            updateSessionLabel(sess)
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            sess.state = "Gagal terhubung"
                            updateSessionLabel(sess)
                        }
                        else -> {}
                    }
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) {
                ChatClient.emitCall(
                    "ice-candidate",
                    JSONObject()
                        .put("to", peerPhone)
                        .put("candidate", JSONObject().put("sdpMid", candidate.sdpMid).put("sdpMLineIndex", candidate.sdpMLineIndex).put("candidate", candidate.sdp))
                )
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {
                val t = stream.videoTracks.firstOrNull() ?: return
                sess.remoteTrack = t
                runOnUiThread {
                    sess.surface?.let { t.addSink(it) }
                    sess.centerLabel?.visibility = View.GONE
                }
            }
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, mediaStreams: Array<out MediaStream>) {
                val track = receiver.track()
                if (track is VideoTrack) {
                    sess.remoteTrack = track
                    runOnUiThread {
                        sess.surface?.let { track.addSink(it) }
                        sess.centerLabel?.visibility = View.GONE
                    }
                }
            }
            override fun onTrack(transceiver: RtpTransceiver) {
                val track = transceiver.receiver.track()
                if (track is VideoTrack) {
                    sess.remoteTrack = track
                    runOnUiThread {
                        sess.surface?.let { track.addSink(it) }
                        sess.centerLabel?.visibility = View.GONE
                    }
                }
            }
        })
        sess.pc?.let { addTracksTo(it) }
        runOnUiThread { buildTile(sess) }
        return sess
    }

    private fun drainSessionCandidates(sess: PeerSession) {
        val p = sess.pc ?: return
        for (c in sess.pending) p.addIceCandidate(c)
        sess.pending.clear()
    }

    private fun sendOfferTo(sess: PeerSession) {
        val p = sess.pc ?: return
        sess.state = "Memanggil…"
        updateSessionLabel(sess)
        p.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                p.setLocalDescription(simpleSdpObserver(), sdp)
                val membersArr = JSONArray()
                (knownMembers + sessions.keys).distinct().forEach {
                    if (it.isNotBlank() && it != Store.phone) membersArr.put(it)
                }
                ChatClient.emitCall(
                    "call-offer",
                    JSONObject()
                        .put("to", sess.phone)
                        .put("video", !audioOnly)
                        .put("groupId", groupId)
                        .put("members", membersArr)
                        .put("offer", JSONObject().put("type", "offer").put("sdp", sdp.description))
                )
            }
            override fun onCreateFailure(error: String) {
                sess.state = "Gagal memanggil"
                runOnUiThread { updateSessionLabel(sess) }
            }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private fun answerOffer(sess: PeerSession, offer: JSONObject) {
        val p = sess.pc ?: return
        val desc = SessionDescription(SessionDescription.Type.OFFER, offer.optString("sdp"))
        p.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
            override fun onSetSuccess() {
                sess.remoteSet = true
                drainSessionCandidates(sess)
                p.createAnswer(object : SdpObserver {
                    override fun onCreateSuccess(sdp: SessionDescription) {
                        p.setLocalDescription(simpleSdpObserver(), sdp)
                        ChatClient.emitCall(
                            "call-answer",
                            JSONObject()
                                .put("to", sess.phone)
                                .put("groupId", groupId)
                                .put("answer", JSONObject().put("type", "answer").put("sdp", sdp.description))
                        )
                    }
                    override fun onCreateFailure(error: String) {}
                    override fun onSetSuccess() {}
                    override fun onSetFailure(error: String) {}
                }, MediaConstraints())
            }
            override fun onSetFailure(error: String) {}
        }, desc)
    }

    private fun broadcastJoin() {
        val targets = JSONArray()
        knownMembers.filter { it.isNotBlank() && it != Store.phone }.forEach { targets.put(it) }
        ChatClient.emitCall("call-join", JSONObject().put("groupId", groupId).put("targets", targets))
    }

    private fun ensureSessionForJoined(peer: String) {
        if (peer.isBlank() || peer == Store.phone) return
        knownMembers.add(peer)
        if (sessions.containsKey(peer)) return
        val sess = createSession(peer)
        val offer = pendingOffers.remove(peer)
        if (offer != null) {
            answerOffer(sess, offer)
        } else if (Store.phone < peer) {
            sendOfferTo(sess)
        } else {
            sess.state = "Bergabung…"
            updateSessionLabel(sess)
        }
    }

    private fun initGroupCall() {
        ensureLocalTracks()
        if (mode == "incoming") {
            val sess = createSession(phone)
            joinedPeers.add(phone)
            knownMembers.add(phone)
            val offer = pendingOffers.remove(phone) ?: try {
                if (incomingOffer.isNotBlank()) JSONObject(incomingOffer) else null
            } catch (_: Exception) {
                null
            }
            if (offer != null) answerOffer(sess, offer) else sess.state = "Menghubungkan…"
            broadcastJoin()
            for (peer in joinedPeers.toList()) {
                if (peer != phone) ensureSessionForJoined(peer)
            }
            updateSessionLabel(sess)
        } else {
            val targets = knownMembers.toList()
            if (targets.isEmpty()) {
                Toast.makeText(this, "Grup belum punya anggota lain", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            for (peer in targets) {
                val sess = createSession(peer)
                sendOfferTo(sess)
            }
        }
        updateGroupStatus()
    }

    private fun onGroupEvent(type: String, data: JSONObject) {
        val from = data.optString("from")
        when (type) {
            "call-join" -> {
                if (from.isBlank() || from == Store.phone) return
                knownMembers.add(from)
                joinedPeers.add(from)
                if (started) {
                    ensureSessionForJoined(from)
                    updateGroupStatus()
                }
            }
            "call-offer" -> {
                if (from.isBlank()) return
                data.optJSONArray("members")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let { knownMembers.add(it) }
                    }
                }
                knownMembers.add(from)
                joinedPeers.add(from)
                val offer = data.optJSONObject("offer") ?: return
                if (!started) {
                    pendingOffers[from] = offer
                    return
                }
                val sess = sessions[from] ?: createSession(from)
                val signaling = try { sess.pc?.signalingState() } catch (_: Exception) { null }
                if (sess.remoteSet && signaling != PeerConnection.SignalingState.STABLE) {
                    pendingOffers[from] = offer
                    return
                }
                val myOfferWaiting = !sess.remoteSet && (try { sess.pc?.localDescription != null } catch (_: Exception) { false })
                if (myOfferWaiting) return // glare: tawaran saya yang lebih dulu berjalan
                answerOffer(sess, offer)
            }
            "call-answer" -> {
                val sess = sessions[from] ?: return
                val answer = data.optJSONObject("answer") ?: return
                sess.pc?.setRemoteDescription(
                    simpleSdpObserver(),
                    SessionDescription(SessionDescription.Type.ANSWER, answer.optString("sdp"))
                )
                sess.remoteSet = true
                drainSessionCandidates(sess)
                sess.state = "Menghubungkan…"
                updateSessionLabel(sess)
            }
            "ice-candidate" -> {
                val c = data.optJSONObject("candidate") ?: return
                if (from.isBlank()) return
                val cand = IceCandidate(c.optString("sdpMid"), c.optInt("sdpMLineIndex", 0), c.optString("candidate"))
                val sess = sessions[from]
                if (sess == null) {
                    orphanCandidates.getOrPut(from) { mutableListOf() }.add(cand)
                } else if (sess.remoteSet) {
                    sess.pc?.addIceCandidate(cand)
                } else {
                    sess.pending.add(cand)
                }
            }
            "call-end" -> {
                if (from.isBlank()) return
                removeSession(from)
                if (started && sessions.isEmpty()) {
                    Toast.makeText(this, "Panggilan berakhir", Toast.LENGTH_SHORT).show()
                    endCall(sendEvent = false)
                } else {
                    updateGroupStatus()
                }
            }
            "call-declined" -> {
                if (from.isBlank()) return
                val sess = sessions[from] ?: return
                sess.state = "Ditolak"
                updateSessionLabel(sess)
                removeSession(from)
                updateGroupStatus()
            }
            "call-unavailable" -> {
                val to = data.optString("to")
                val sess = sessions[to] ?: return
                sess.state = "Tidak online"
                updateSessionLabel(sess)
                if (sessions.values.isNotEmpty() && sessions.values.all {
                        it.state == "Tidak online" || it.state == "Ditolak"
                    }) {
                    Toast.makeText(this, "Kontak tidak online", Toast.LENGTH_SHORT).show()
                    endCall(sendEvent = false)
                }
            }
        }
    }

    private fun showAddParticipant() {
        if (isFinishing) return
        if (groupId.isNotBlank()) {
            val candidates = knownMembers.filter { it.isNotBlank() && it != Store.phone && !sessions.containsKey(it) }
            if (candidates.isEmpty()) {
                Toast.makeText(this, "Semua anggota sudah diundang", Toast.LENGTH_SHORT).show()
                return
            }
            val names = candidates.map { c -> Store.contactByPhone(c)?.name?.ifBlank { c } ?: c }.toTypedArray()
            Dialogs.builder(this)
                .setTitle("Undang anggota")
                .setItems(names) { _, which ->
                    val sess = createSession(candidates[which])
                    sendOfferTo(sess)
                    Toast.makeText(this, "Mengundang " + sess.displayName(), Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
            return
        }
        val contacts = Store.allContacts().filter {
            it.phone.isNotBlank() && it.phone != phone && it.phone != Store.phone && !Store.isGroup(it.id)
        }
        if (contacts.isEmpty()) {
            Toast.makeText(this, "Tidak ada kontak lain untuk ditambahkan", Toast.LENGTH_SHORT).show()
            return
        }
        val names = contacts.map { it.name.ifBlank { it.phone } }.toTypedArray()
        Dialogs.builder(this)
            .setTitle("Tambah peserta")
            .setItems(names) { _, which -> convertToGroupCall(contacts[which].phone) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun convertToGroupCall(picked: String) {
        if (groupId.isNotBlank() || isFinishing) return
        groupId = "gc_" + UUID.randomUUID().toString().take(8)
        groupName = "Panggilan grup"
        knownMembers.add(phone)
        knownMembers.add(picked)
        val legacy = PeerSession(phone)
        legacy.pc = pc
        legacy.remoteSet = remoteDescriptionSet
        legacy.connected = callStartMs > 0
        legacy.state = if (legacy.connected) "Terhubung" else "Menghubungkan…"
        legacy.pending.addAll(pendingCandidates)
        pendingCandidates.clear()
        legacy.remoteTrack = legacyRemoteVideoTrack
        sessions[phone] = legacy
        pc = null
        buildTilesContainer()
        b.remoteView.visibility = View.GONE
        b.tvName.text = "Panggilan grup"
        buildTile(legacy)
        val sess = createSession(picked)
        sendOfferTo(sess)
        updateGroupStatus()
        Toast.makeText(this, "Panggilan grup dimulai", Toast.LENGTH_SHORT).show()
    }

    private fun onEvent(type: String, data: JSONObject) {
        if (groupId.isNotBlank()) {
            onGroupEvent(type, data)
            return
        }
        when (type) {
            "call-answer" -> {
                val answer = data.optJSONObject("answer") ?: return
                pc?.setRemoteDescription(
                    simpleSdpObserver(),
                    SessionDescription(SessionDescription.Type.ANSWER, answer.optString("sdp"))
                )
                remoteDescriptionSet = true
                drainCandidates()
                b.tvStatus.text = "Menghubungkan…"
            }
            "ice-candidate" -> {
                val c = data.optJSONObject("candidate") ?: return
                val candidate = IceCandidate(
                    c.optString("sdpMid"),
                    c.optInt("sdpMLineIndex", 0),
                    c.optString("candidate")
                )
                val p = pc
                if (p != null && remoteDescriptionSet) p.addIceCandidate(candidate)
                else pendingCandidates.add(candidate)
            }
            "call-offer" -> {
                val offer = data.optJSONObject("offer") ?: return
                val desc = SessionDescription(SessionDescription.Type.OFFER, offer.optString("sdp"))
                pc?.setRemoteDescription(object : SdpObserver {
                    override fun onCreateSuccess(sdp: SessionDescription) {}
                    override fun onCreateFailure(error: String) {}
                    override fun onSetSuccess() { createAnswer() }
                    override fun onSetFailure(error: String) {}
                }, desc)
                if (audioOnly) {
                    audioOnly = false
                    videoOn = true
                    b.avatarCenter.visibility = View.GONE
                    b.remoteView.visibility = View.VISIBLE
                    b.localView.visibility = View.VISIBLE
                    b.utilityCol.visibility = View.VISIBLE
                    b.btnSwitch.visibility = View.VISIBLE
                    b.btnTorch.visibility = View.VISIBLE
                    b.btnExpand.visibility = View.VISIBLE
                    b.privacyCam.setColorFilter(0xFFFFFFFF.toInt())
                    updateControlsVisibility()
                }
            }
            "call-end", "call-declined" -> {
                Toast.makeText(this, "Panggilan berakhir", Toast.LENGTH_SHORT).show()
                endCall(sendEvent = false)
            }
            "call-unavailable" -> {
                Toast.makeText(this, "Kontak tidak online", Toast.LENGTH_SHORT).show()
                endCall(sendEvent = false)
            }
        }
    }

    private fun toggleMute() {
        micOn = !micOn
        audioTrack?.setEnabled(micOn)
        b.btnMute.setImageResource(if (micOn) R.drawable.ic_mic else R.drawable.ic_mic_off)
        b.btnMuteA.setImageResource(if (micOn) R.drawable.ic_mic else R.drawable.ic_mic_off)
        b.btnMute.setColorFilter(if (micOn) 0xFFFFFFFF.toInt() else 0xFFF48FB1.toInt())
    }

    private fun setSpeakerphoneInternal(on: Boolean) {
        speakerOn = on
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val type = if (on) android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                else android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                val dev = am.availableCommunicationDevices.firstOrNull { it.type == type }
                if (dev != null) am.setCommunicationDevice(dev)
            } else {
                @Suppress("DEPRECATION") am.isSpeakerphoneOn = on
            }
        } catch (_: Exception) {
        }
    }

    private fun updateSpeakerUi() {
        val bg = if (speakerOn) R.drawable.bg_call_btn_active else R.drawable.bg_call_btn_dark
        val tint = if (speakerOn) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        b.btnSpeaker.setBackgroundResource(bg)
        b.btnSpeaker.setColorFilter(tint)
        b.btnSpeakerA.setBackgroundResource(bg)
        b.btnSpeakerA.setColorFilter(tint)
    }

    private fun toggleSpeaker() {
        setSpeakerphoneInternal(!speakerOn)
        updateSpeakerUi()
    }

    private fun toggleVideo() {
        if (audioOnly) return
        videoOn = !videoOn
        videoTrack?.setEnabled(videoOn)
        b.localView.visibility = if (videoOn) View.VISIBLE else View.GONE
        val tint = if (videoOn) 0xFFFFFFFF.toInt() else 0xFF8A8A8A.toInt()
        b.btnVideo.setColorFilter(tint)
        b.privacyCam.setColorFilter(tint)
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cid ->
                val ch = cm.getCameraCharacteristics(cid)
                ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                    ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: run {
                Toast.makeText(this, "Senter tidak tersedia", Toast.LENGTH_SHORT).show()
                return
            }
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            b.btnTorch.setColorFilter(if (torchOn) 0xFFFFB340.toInt() else 0xFFFFFFFF.toInt())
        } catch (_: Exception) {
            torchOn = false
            Toast.makeText(this, "Senter tidak bisa dinyalakan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showMoreMenu(anchorView: android.view.View) {
        val popup = android.widget.PopupMenu(this, anchorView)
        popup.menu.add(0, 1, 0, if (speakerOn) "Speaker: Nyala" else "Speaker: Mati")
        if (!audioOnly) {
            popup.menu.add(0, 2, 1, if (videoOn) "Matikan kamera" else "Nyalakan kamera")
            popup.menu.add(0, 3, 2, "Ganti kamera")
        }
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> toggleSpeaker()
                2 -> toggleVideo()
                3 -> switchCamera()
            }
            true
        }
        popup.show()
    }

    private fun switchCamera() {
        frontCamera = !frontCamera
        val capturer = videoCapturer as? org.webrtc.CameraVideoCapturer ?: return
        capturer.switchCamera(null)
    }

    private fun updateControlsVisibility() {
        val incoming = mode == "incoming" && !accepted
        b.incomingControls.visibility = if (incoming) View.VISIBLE else View.GONE
        if (incoming) {
            b.controls.visibility = View.GONE
            b.audioPanel.visibility = View.GONE
        } else if (audioOnly) {
            b.controls.visibility = View.GONE
            b.audioPanel.visibility = View.VISIBLE
        } else {
            b.controls.visibility = View.VISIBLE
            b.audioPanel.visibility = View.GONE
        }
    }

    private fun doodleBackground(): android.graphics.drawable.Drawable {
        val bmp = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.chat_wallpaper)
        val tile = android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
            setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        }
        return android.graphics.drawable.LayerDrawable(
            arrayOf(android.graphics.drawable.ColorDrawable(0xFF0B141A.toInt()), tile)
        )
    }

    private fun enterPip() {
        if (audioOnly || android.os.Build.VERSION.SDK_INT < 26) return
        try {
            val params = android.app.PictureInPictureParams.Builder()
                .setAspectRatio(android.util.Rational(9, 16))
                .build()
            enterPictureInPictureMode(params)
        } catch (_: Exception) {
            Toast.makeText(this, "PiP tidak didukung perangkat ini", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareApp() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Ngobrol di SmartCalc: https://samrtcalc.alwaysdata.net/")
        }
        startActivity(Intent.createChooser(send, "Bagikan"))
    }

    private fun enableVideoFromAudio() {
        if (!audioOnly || videoOn) return
        if (groupId.isNotBlank()) {
            try {
                audioOnly = false
                videoOn = true
                ensureLocalTracks()
                for (sess in sessions.values.toList()) {
                    val p2 = sess.pc ?: continue
                    try {
                        videoTrack?.let { p2.addTrack(it, listOf("stream0")) }
                    } catch (_: Exception) {
                    }
                    tuneVideoQuality(p2)
                    sendOfferTo(sess)
                }
                b.avatarCenter.visibility = View.GONE
                b.localView.visibility = View.VISIBLE
                b.btnSwitch.visibility = View.VISIBLE
                b.btnTorch.visibility = View.VISIBLE
                b.btnExpand.visibility = View.VISIBLE
                b.privacyCam.setColorFilter(0xFFFFFFFF.toInt())
                updateControlsVisibility()
            } catch (_: Exception) {
                Toast.makeText(this, "Kamera tidak bisa dinyalakan", Toast.LENGTH_SHORT).show()
            }
            return
        }
        try {
            val f = factory ?: return
            val p = pc ?: return
            if (videoTrack == null) {
                videoSource = f.createVideoSource(false)
                videoTrack = f.createVideoTrack("video0", videoSource)
                surfaceHelper = SurfaceTextureHelper.create("CaptureThread", eglBase!!.eglBaseContext)
                videoCapturer = createCameraCapturer(frontCamera)
                videoCapturer?.initialize(surfaceHelper, applicationContext, videoSource!!.capturerObserver)
                videoCapturer?.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
                p.addTrack(videoTrack, listOf("stream0"))
            }
            audioOnly = false
            videoOn = true
            b.avatarCenter.visibility = View.GONE
            b.remoteView.visibility = View.VISIBLE
            b.localView.visibility = View.VISIBLE
            b.utilityCol.visibility = View.VISIBLE
            b.btnSwitch.visibility = View.VISIBLE
            b.btnTorch.visibility = View.VISIBLE
            b.btnExpand.visibility = View.VISIBLE
            b.privacyCam.setColorFilter(0xFFFFFFFF.toInt())
            videoTrack?.addSink(b.localView)
            tuneVideoQuality()
            updateControlsVisibility()
            createOffer()
        } catch (_: Exception) {
            Toast.makeText(this, "Kamera tidak bisa dinyalakan", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        if (inPip) {
            b.controls.visibility = View.GONE
            b.audioPanel.visibility = View.GONE
            b.incomingControls.visibility = View.GONE
            b.utilityCol.visibility = View.GONE
            b.btnExpand.visibility = View.GONE
            b.privacyPill.visibility = View.GONE
            b.nameBlock.visibility = View.GONE
            wasInPip = true
        } else {
            if (wasInPip) pipClosed = true
            wasInPip = false
            b.privacyPill.visibility = View.VISIBLE
            b.nameBlock.visibility = View.VISIBLE
            b.btnExpand.visibility = if (audioOnly) View.GONE else View.VISIBLE
            b.utilityCol.visibility = View.VISIBLE
            updateControlsVisibility()
        }
    }

    override fun onResume() {
        super.onResume()
        pipClosed = false
    }

    override fun onStop() {
        super.onStop()
        if (pipClosed) {
            pipClosed = false
            endCall(sendEvent = true)
        }
    }

    private fun startRingVibration() {
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator
            val pattern = longArrayOf(0, 450, 250, 450, 250)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                v.vibrate(android.os.VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION") v.vibrate(pattern, 0)
            }
            vibrator = v
        } catch (_: Exception) {
        }
    }

    private fun stopRingVibration() {
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun endCall(sendEvent: Boolean) {
        stopRingVibration()
        setSpeakerphoneInternal(false)
        if (sendEvent) {
            if (groupId.isNotBlank()) {
                val targets = (sessions.keys + joinedPeers + phone)
                    .filter { it.isNotBlank() && it != Store.phone }
                    .distinct()
                for (t in targets) {
                    ChatClient.emitCall("call-end", JSONObject().put("to", t))
                }
            } else {
                ChatClient.emitCall("call-end", JSONObject().put("to", phone))
            }
        }
        if (!logged) {
            logged = true
            val dur = if (callStartMs > 0) (System.currentTimeMillis() - callStartMs) / 1000 else 0
            val dir = when {
                mode != "incoming" -> "out"
                accepted -> "in"
                else -> "missed"
            }
            try {
                Store.init(this)
                if (groupId.isNotBlank()) {
                    if (phone.isNotBlank()) {
                        Store.addCallLog(phone, contactName.ifBlank { phone }, dir, System.currentTimeMillis(), dur, !audioOnly)
                    }
                    try {
                        val gcontact = Store.contactById(groupId)
                        if (gcontact != null) {
                            val label = if (!audioOnly) "Panggilan video grup" else "Panggilan suara grup"
                            val payload = JSONObject()
                                .put("video", !audioOnly)
                                .put("dur", dur)
                                .put("dir", dir)
                                .toString()
                            Store.addMessage(
                                gcontact.id, label, fromMe = dir == "out",
                                type = "call", mediaPath = payload
                            )
                        }
                    } catch (_: Exception) {
                    }
                } else {
                Store.addCallLog(phone, contactName.ifBlank { phone }, dir, System.currentTimeMillis(), dur, !audioOnly)
                // Bubble panggilan di chat (lokal; lawan juga mencatat bubble-nya sendiri saat panggilan berakhir)
                try {
                    val contact = Store.contactByPhone(phone) ?: Store.addContact(contactName.ifBlank { phone }, phone)
                    val label = if (!audioOnly) "Panggilan video" else "Panggilan suara"
                    val payload = JSONObject()
                        .put("video", !audioOnly)
                        .put("dur", dur)
                        .put("dir", dir)
                        .toString()
                    Store.addMessage(
                        contact.id, label, fromMe = dir == "out",
                        type = "call", mediaPath = payload
                    )
                } catch (_: Exception) {
                }
                if (dir == "missed") {
                    val nm = contactName.ifBlank { phone }
                    val cnt = Store.missedByPhone()[phone] ?: 1
                    Notifier.postCoded(this, "M. C. ${Fmt.initialsOf(nm)} = $cnt", phone, missed = true)
                }
                }
            } catch (_: Exception) {
            }
        }
        try {
            videoCapturer?.stopCapture()
        } catch (_: Exception) {
        }
        videoCapturer?.dispose()
        videoCapturer = null
        videoSource?.dispose()
        videoTrack?.dispose()
        audioSource?.dispose()
        audioTrack?.dispose()
        surfaceHelper?.dispose()
        for (sess in sessions.values.toList()) {
            try { sess.pc?.close() } catch (_: Exception) {}
            try { sess.surface?.release() } catch (_: Exception) {}
        }
        sessions.clear()
        pc?.close()
        pc = null
        factory?.dispose()
        factory = null
        try {
            b.localView.release()
            b.remoteView.release()
        } catch (_: Exception) {
        }
        eglBase?.release()
        eglBase = null
        finish()
    }

    override fun onBackPressed() {
        endCall(sendEvent = true)
    }

    override fun onDestroy() {
        stopRingVibration()
        ChatClient.listener = null
        super.onDestroy()
    }
}
