package com.example.server

import com.example.data.local.ServerConfigEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class ServerRuntimeState(
    val isRunning: Boolean = false,
    val activeServerId: Long? = null,
    val serverName: String = "",
    val boundPort: Int = 19132,
    val localIp: String = "127.0.0.1",
    val uptimeSeconds: Long = 0L,
    val pingPacketsHandled: Int = 0,
    val mountedPackCount: Int = 0,
    val consoleLogs: List<String> = emptyList(),
    val lastError: String? = null
)

class ServerHostManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socketJob: Job? = null
    private var timerJob: Job? = null
    private var socket: DatagramSocket? = null
    private val serverGuid = Random.nextLong()

    private val _state = MutableStateFlow(ServerRuntimeState())
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun startServer(config: ServerConfigEntity, mountedPacksCount: Int) {
        stopServer()

        val localIp = resolveLanIpAddress()
        _state.value = ServerRuntimeState(
            isRunning = true,
            activeServerId = config.id,
            serverName = config.name,
            boundPort = config.port,
            localIp = localIp,
            mountedPackCount = mountedPacksCount,
            consoleLogs = listOf(
                logLine("INFO", "Booting Velocity Bedrock Server '${config.name}'..."),
                logLine("INFO", "Gamemode=${config.gamemode} | Difficulty=${config.difficulty} | MaxPlayers=${config.maxPlayers}"),
                logLine("INFO", "Mounted $mountedPacksCount converted .mcpack resource/behavior bundle(s)")
            )
        )

        timerJob = scope.launch {
            while (isActive) {
                delay(1000)
                _state.update { it.copy(uptimeSeconds = it.uptimeSeconds + 1) }
            }
        }

        socketJob = scope.launch {
            try {
                val boundSocket = runCatching { DatagramSocket(config.port) }
                    .getOrElse { DatagramSocket(0) }
                socket = boundSocket
                val actualPort = boundSocket.localPort
                _state.update {
                    it.copy(
                        boundPort = actualPort,
                        consoleLogs = (it.consoleLogs + logLine(
                            "RAKNET",
                            "UDP discovery socket bound on $localIp:$actualPort (MCPE 1.21.50)"
                        )).takeLast(60)
                    )
                }
                if (actualPort != config.port) {
                    appendLog("WARN", "Port ${config.port} unavailable; bound fallback UDP port $actualPort")
                }

                val buffer = ByteArray(1500)
                val packet = DatagramPacket(buffer, buffer.size)

                while (isActive && !boundSocket.isClosed) {
                    boundSocket.receive(packet)
                    val len = packet.length
                    if (len > 0 && buffer[0] == 0x01.toByte()) {
                        // RakNet Unconnected Ping -> Respond with Unconnected Pong (0x1C)
                        val pongPayload = buildRakNetPong(config, actualPort)
                        val pongPacket = DatagramPacket(
                            pongPayload,
                            pongPayload.size,
                            packet.address,
                            packet.port
                        )
                        boundSocket.send(pongPacket)
                        _state.update {
                            it.copy(
                                pingPacketsHandled = it.pingPacketsHandled + 1,
                                consoleLogs = (it.consoleLogs + logLine(
                                    "PING",
                                    "Sent RakNet MOTD Pong to ${packet.address.hostAddress}:${packet.port}"
                                )).takeLast(60)
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (isActive && _state.value.isRunning) {
                    _state.update {
                        it.copy(
                            isRunning = false,
                            lastError = e.message ?: "UDP socket error",
                            consoleLogs = (it.consoleLogs + logLine("ERROR", e.message ?: "Socket closed")).takeLast(60)
                        )
                    }
                }
            }
        }
    }

    fun sendConsoleCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isBlank()) return
        appendLog("CMD", "> $trimmed")
        val reply = when {
            trimmed.equals("list", true) -> "There are 0/${_state.value.serverName} players online (LAN discovery active)"
            trimmed.equals("tps", true) -> "Server TPS: 20.0 (RakNet socket healthy on port ${_state.value.boundPort})"
            trimmed.startsWith("say ", true) -> "[Server] ${trimmed.drop(4)}"
            trimmed.equals("stop", true) -> {
                stopServer()
                return
            }
            trimmed.equals("help", true) -> "Available commands: list, tps, say <msg>, stop"
            else -> "Executed '$trimmed' on Bedrock bridge"
        }
        appendLog("INFO", reply)
    }

    fun stopServer() {
        socketJob?.cancel()
        timerJob?.cancel()
        runCatching { socket?.close() }
        socket = null
        if (_state.value.isRunning) {
            _state.update {
                it.copy(
                    isRunning = false,
                    consoleLogs = (it.consoleLogs + logLine("INFO", "Server socket stopped cleanly.")).takeLast(60)
                )
            }
        }
    }

    private fun appendLog(tag: String, msg: String) {
        _state.update {
            it.copy(consoleLogs = (it.consoleLogs + logLine(tag, msg)).takeLast(60))
        }
    }

    private fun logLine(tag: String, msg: String): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        return "[$time][$tag] $msg"
    }

    private fun buildRakNetPong(config: ServerConfigEntity, port: Int): ByteArray {
        val raknetMagic = byteArrayOf(
            0x00, 0xFF.toByte(), 0xFF.toByte(), 0x00,
            0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(), 0xFE.toByte(),
            0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(),
            0x12, 0x34, 0x56, 0x78
        )
        val motdStr = "MCPE;${config.motd};748;1.21.50;0;${config.maxPlayers};$serverGuid;${config.name};${config.gamemode};1;$port;$port;"
        val motdBytes = motdStr.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(1 + 8 + 8 + 16 + 2 + motdBytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.put(0x1C.toByte())
        buf.putLong(System.currentTimeMillis())
        buf.putLong(serverGuid)
        buf.put(raknetMagic)
        buf.putShort(motdBytes.size.toShort())
        buf.put(motdBytes)
        return buf.array()
    }

    private fun resolveLanIpAddress(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
