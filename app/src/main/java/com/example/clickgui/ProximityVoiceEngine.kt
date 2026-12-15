package com.example.clickgui

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

data class SpatialPeerNode(
    val peerId: String,
    val displayName: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val isSpeaking: Boolean,
    val lastSeenMs: Long
)

data class ProximityVoiceState(
    val isConnected: Boolean = false,
    val hasMicPermission: Boolean = false,
    val isMuted: Boolean = false,
    val isDeafened: Boolean = false,
    val isSpeakingNow: Boolean = false,
    val currentDb: Float = -60f,
    val localLoopbackTest: Boolean = false,
    val testSourceAngleDeg: Float = 45f,
    val testSourceDistanceMeters: Float = 8f,
    val computedLeftGain: Float = 0.7f,
    val computedRightGain: Float = 0.7f,
    val lanPeers: List<SpatialPeerNode> = emptyList(),
    val statusMessage: String = "Voice Engine Standby"
)

class ProximityVoiceEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val localPeerId = UUID.randomUUID().toString().take(8)
    private var captureJob: Job? = null
    private var receiveJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var multicastSocket: MulticastSocket? = null

    private var maxRadiusMeters = 32f
    private var thresholdDb = -42f

    private val _state = MutableStateFlow(ProximityVoiceState())
    val state: StateFlow<ProximityVoiceState> = _state.asStateFlow()

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 320 // 20ms frame
        private const val VOICE_GROUP = "239.255.77.88"
        private const val VOICE_PORT = 19135
    }

    fun updatePermission(granted: Boolean) {
        _state.update { it.copy(hasMicPermission = granted) }
    }

    fun updateSpatialParams(maxRadius: Float, gateDb: Float) {
        maxRadiusMeters = maxRadius.coerceIn(8f, 64f)
        thresholdDb = gateDb.coerceIn(-60f, -10f)
        recomputeTestGains()
    }

    fun setTestVector(angleDeg: Float, distanceMeters: Float) {
        _state.update {
            it.copy(
                testSourceAngleDeg = angleDeg,
                testSourceDistanceMeters = distanceMeters.coerceIn(0f, maxRadiusMeters)
            )
        }
        recomputeTestGains()
    }

    fun toggleMuted() {
        _state.update { it.copy(isMuted = !it.isMuted) }
    }

    fun toggleDeafened() {
        _state.update { it.copy(isDeafened = !it.isDeafened) }
    }

    fun toggleLoopbackTest() {
        _state.update { it.copy(localLoopbackTest = !it.localLoopbackTest) }
    }

    private fun recomputeTestGains() {
        val current = _state.value
        val (left, right) = computeStereoSpatialGains(
            dx = current.testSourceDistanceMeters * sin(Math.toRadians(current.testSourceAngleDeg.toDouble())).toFloat(),
            dz = current.testSourceDistanceMeters * cos(Math.toRadians(current.testSourceAngleDeg.toDouble())).toFloat(),
            maxRadius = maxRadiusMeters
        )
        _state.update { it.copy(computedLeftGain = left, computedRightGain = right) }
    }

    @SuppressLint("MissingPermission")
    fun startVoiceSession(playerName: String = "VelocityPlayer") {
        if (!_state.value.hasMicPermission) {
            _state.update { it.copy(statusMessage = "Microphone permission required for 3D Voice") }
            return
        }
        stopVoiceSession()

        recomputeTestGains()

        captureJob = scope.launch {
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(FRAME_SAMPLES * 4)

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                audioRecord = recorder

                val trackMinBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(FRAME_SAMPLES * 8)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(trackMinBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                audioTrack = track

                val socket = runCatching {
                    MulticastSocket(VOICE_PORT).apply {
                        reuseAddress = true
                        joinGroup(InetAddress.getByName(VOICE_GROUP))
                    }
                }.getOrNull()
                multicastSocket = socket

                recorder.startRecording()
                track.play()

                _state.update {
                    it.copy(
                        isConnected = true,
                        statusMessage = if (socket != null) "LAN 3D Mesh Active (UDP :$VOICE_PORT)" else "Local Spatial DSP Active"
                    )
                }

                // Receiver coroutine for LAN peers
                if (socket != null) {
                    receiveJob = launch {
                        val recvBuf = ByteArray(1024)
                        val packet = DatagramPacket(recvBuf, recvBuf.size)
                        val groupAddr = InetAddress.getByName(VOICE_GROUP)
                        while (isActive && !socket.isClosed) {
                            runCatching {
                                socket.receive(packet)
                                if (packet.length > 24) {
                                    val bb = ByteBuffer.wrap(recvBuf, 0, packet.length)
                                    val idBytes = ByteArray(8)
                                    bb.get(idBytes)
                                    val senderId = idBytes.decodeToString().trim()
                                    if (senderId != localPeerId) {
                                        val px = bb.float
                                        val py = bb.float
                                        val pz = bb.float
                                        val speaking = bb.get() == 1.toByte()
                                        val pcmByteCount = bb.remaining()
                                        val pcmBytes = ByteArray(pcmByteCount)
                                        bb.get(pcmBytes)

                                        _state.update { st ->
                                            val updatedPeers = st.lanPeers
                                                .filterNot { it.peerId == senderId }
                                                .plus(
                                                    SpatialPeerNode(
                                                        peerId = senderId,
                                                        displayName = "Peer-$senderId",
                                                        x = px,
                                                        y = py,
                                                        z = pz,
                                                        isSpeaking = speaking,
                                                        lastSeenMs = System.currentTimeMillis()
                                                    )
                                                )
                                                .filter { System.currentTimeMillis() - it.lastSeenMs < 5000L }
                                            st.copy(lanPeers = updatedPeers)
                                        }

                                        if (speaking && !_state.value.isDeafened && pcmBytes.size >= 2) {
                                            val (lGain, rGain) = computeStereoSpatialGains(px, pz, maxRadiusMeters)
                                            playMonoAsSpatialStereo(track, pcmBytes, lGain, rGain)
                                        }
                                    }
                                }
                            }
                            if (socket.isClosed) break
                        }
                        runCatching { socket.leaveGroup(groupAddr) }
                    }
                }

                val monoShorts = ShortArray(FRAME_SAMPLES)
                val groupInet = runCatching { InetAddress.getByName(VOICE_GROUP) }.getOrNull()

                while (isActive) {
                    val read = recorder.read(monoShorts, 0, FRAME_SAMPLES)
                    if (read > 0) {
                        val db = calculateRmsDb(monoShorts, read)
                        val muted = _state.value.isMuted
                        val speaking = !muted && db >= thresholdDb

                        _state.update {
                            it.copy(
                                currentDb = db,
                                isSpeakingNow = speaking
                            )
                        }

                        // Spatialized local loopback preview if enabled
                        if (speaking && _state.value.localLoopbackTest && !_state.value.isDeafened) {
                            val bytes = shortsToBytes(monoShorts, read)
                            playMonoAsSpatialStereo(
                                track,
                                bytes,
                                _state.value.computedLeftGain,
                                _state.value.computedRightGain
                            )
                        }

                        // Broadcast frame over LAN UDP multicast
                        if (socket != null && groupInet != null) {
                            val pcmBytes = if (speaking) shortsToBytes(monoShorts, read) else ByteArray(0)
                            val bb = ByteBuffer.allocate(8 + 12 + 1 + pcmBytes.size)
                            bb.put(localPeerId.padEnd(8, ' ').toByteArray().copyOf(8))
                            bb.putFloat(0f)
                            bb.putFloat(64f)
                            bb.putFloat(0f)
                            bb.put(if (speaking) 1.toByte() else 0.toByte())
                            bb.put(pcmBytes)
                            val payload = bb.array()
                            runCatching {
                                socket.send(DatagramPacket(payload, payload.size, groupInet, VOICE_PORT))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isConnected = false,
                        statusMessage = "Voice error: ${e.message ?: "Audio init failed"}"
                    )
                }
            }
        }
    }

    fun stopVoiceSession() {
        receiveJob?.cancel()
        captureJob?.cancel()
        runCatching { audioRecord?.stop(); audioRecord?.release() }
        runCatching { audioTrack?.stop(); audioTrack?.release() }
        runCatching { multicastSocket?.close() }
        audioRecord = null
        audioTrack = null
        multicastSocket = null
        _state.update {
            it.copy(
                isConnected = false,
                isSpeakingNow = false,
                currentDb = -60f,
                statusMessage = "Voice Engine Standby"
            )
        }
    }

    private fun computeStereoSpatialGains(dx: Float, dz: Float, maxRadius: Float): Pair<Float, Float> {
        val dist = hypot(dx.toDouble(), dz.toDouble()).toFloat()
        if (dist >= maxRadius) return 0f to 0f
        val attenuation = (1f - (dist / maxRadius)).coerceIn(0f, 1f).let { it * it }
        val angle = atan2(dx.toDouble(), dz.toDouble())
        val pan = sin(angle).toFloat().coerceIn(-1f, 1f) // -1 left, +1 right
        val left = attenuation * ((1f - pan) * 0.5f + 0.25f).coerceIn(0f, 1f)
        val right = attenuation * ((1f + pan) * 0.5f + 0.25f).coerceIn(0f, 1f)
        return left to right
    }

    private fun playMonoAsSpatialStereo(
        track: AudioTrack,
        monoPcmBytes: ByteArray,
        leftGain: Float,
        rightGain: Float
    ) {
        val sampleCount = monoPcmBytes.size / 2
        val stereoShorts = ShortArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val lo = monoPcmBytes[i * 2].toInt() and 0xFF
            val hi = monoPcmBytes[i * 2 + 1].toInt() shl 8
            val sample = (hi or lo).toShort().toFloat()
            stereoShorts[i * 2] = (sample * leftGain).toInt().coerceIn(-32768, 32767).toShort()
            stereoShorts[i * 2 + 1] = (sample * rightGain).toInt().coerceIn(-32768, 32767).toShort()
        }
        track.write(stereoShorts, 0, stereoShorts.size, AudioTrack.WRITE_NON_BLOCKING)
    }

    private fun shortsToBytes(shorts: ShortArray, count: Int): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            out[i * 2] = (shorts[i].toInt() and 0xFF).toByte()
            out[i * 2 + 1] = ((shorts[i].toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun calculateRmsDb(samples: ShortArray, count: Int): Float {
        if (count <= 0) return -60f
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble() / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / count).coerceAtLeast(1e-6)
        return (20.0 * log10(rms)).toFloat().coerceIn(-60f, 0f)
    }
}
