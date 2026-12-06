package com.smarcalc.not

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.smarcalc.not.databinding.ActivityCallBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.data.Store
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Notifier
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import org.json.JSONObject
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
        b.btnAddPerson.setOnClickListener {
            Toast.makeText(this, "Panggilan grup segera hadir", Toast.LENGTH_SHORT).show()
        }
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
                createPeerConnection(ice)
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
                if (track is VideoTrack) runOnUiThread { track.addSink(b.remoteView) }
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

    private fun addLocalMedia() {
        val f = factory ?: return
        val p = pc ?: return
        try {
            audioSource = f.createAudioSource(MediaConstraints())
            audioTrack = f.createAudioTrack("audio0", audioSource)
            p.addTrack(audioTrack, listOf("stream0"))

            if (!audioOnly) {
                videoSource = f.createVideoSource(false)
                videoTrack = f.createVideoTrack("video0", videoSource)
                surfaceHelper = SurfaceTextureHelper.create("CaptureThread", eglBase!!.eglBaseContext)
                videoCapturer = createCameraCapturer(frontCamera)
                videoCapturer?.initialize(surfaceHelper, applicationContext, videoSource!!.capturerObserver)
                videoCapturer?.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
                videoTrack?.addSink(b.localView)
                p.addTrack(videoTrack, listOf("stream0"))
            }

            tuneVideoQuality()
        } catch (e: Exception) {
            Toast.makeText(this, "Kamera tidak tersedia: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Bitrate tinggi + prioritas resolusi, seperti panggilan video WhatsApp. */
    private fun tuneVideoQuality() {
        val p = pc ?: return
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

    private fun onEvent(type: String, data: JSONObject) {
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
            ChatClient.emitCall("call-end", JSONObject().put("to", phone))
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
