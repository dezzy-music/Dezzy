/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.playback.cast

import android.content.Context
import android.net.wifi.WifiManager
import com.dezzy.music.constants.CastDisplayMode
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.utils.highRes
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.send
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Servidor local de transmisión por Wi-Fi (sin depender de Google Cast ni servidores externos).
 *
 * 1. Abre un servidor HTTP + WebSocket en la red Wi-Fi del usuario (`http://<ip>:47840`).
 *    Cualquier Smart TV, navegador, consola o PC en la misma red abre la URL (o escanea el QR)
 *    y recibe el reproductor responsive con los 4 modos (Música, Letra, Canvas y Video real) + QR.
 * 2. Hace proxy HTTP con soporte de `Range` para audio y videoclips (`/media/{id}`), evitando
 *    errores de CORS, expiración o IP en la TV.
 * 3. Descubre Smart TVs compatibles con DLNA/UPnP (`MediaRenderer`) en la red Wi-Fi vía SSDP
 *    y les envía el stream de audio o video directamente.
 */
class WifiCastServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val resolveStream: suspend (mediaId: String, allowVideo: Boolean) -> CastSessionController.ResolvedStream?,
    private val resolveLyrics: suspend (mediaId: String) -> String?,
    private val resolveUiPrefs: suspend () -> String?,
    private val resolvePalette: suspend (thumbnailUrl: String?) -> String?,
) {
    data class DlnaTvDevice(
        val id: String,
        val name: String,
        val ip: String,
        val avTransportControlUrl: String,
        val renderingControlUrl: String?,
    )

    private data class StagedMedia(
        val mediaId: String,
        val streamUrl: String,
        val mimeType: String,
        val isVideo: Boolean,
        val title: String,
        val artist: String,
        val artUrl: String?,
        val durationSec: Double,
        val lyrics: String?,
        val paletteJson: String?,
        val canvasUrl: String?,
    )

    companion object {
        const val DEFAULT_PORT = 47840
        private const val SSDP_ADDR = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val AV_TRANSPORT_URN = "urn:schemas-upnp-org:service:AVTransport:1"
        private const val RENDERING_CONTROL_URN = "urn:schemas-upnp-org:service:RenderingControl:1"
    }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val serverMutex = Mutex()
    private var engine: EmbeddedServer<*, *>? = null
    private var activePort = DEFAULT_PORT

    private val wsClients = ConcurrentHashMap<String, WebSocketSession>()
    private val stagedStreams = ConcurrentHashMap<String, CastSessionController.ResolvedStream>()

    @Volatile
    private var currentStaged: StagedMedia? = null

    @Volatile
    private var currentPosSec = 0.0

    @Volatile
    private var currentPlaying = false

    @Volatile
    private var currentUpdatedAtMs = System.currentTimeMillis()

    @Volatile
    private var currentDisplayMode = CastDisplayMode.NOW_PLAYING

    @Volatile
    private var currentShowQr = true

    private var scanJob: Job? = null

    private val _serverRunning = MutableStateFlow(false)
    val serverRunning: StateFlow<Boolean> = _serverRunning.asStateFlow()

    private val _joinUrl = MutableStateFlow<String?>(null)
    val joinUrl: StateFlow<String?> = _joinUrl.asStateFlow()

    private val _clientCount = MutableStateFlow(0)
    val clientCount: StateFlow<Int> = _clientCount.asStateFlow()

    private val _dlnaDevices = MutableStateFlow<List<DlnaTvDevice>>(emptyList())
    val dlnaDevices: StateFlow<List<DlnaTvDevice>> = _dlnaDevices.asStateFlow()

    private val _scanningTvs = MutableStateFlow(false)
    val scanningTvs: StateFlow<Boolean> = _scanningTvs.asStateFlow()

    private val _activeDlnaTv = MutableStateFlow<DlnaTvDevice?>(null)
    val activeDlnaTv: StateFlow<DlnaTvDevice?> = _activeDlnaTv.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _connectedLabel = MutableStateFlow<String?>(null)
    val connectedLabel: StateFlow<String?> = _connectedLabel.asStateFlow()

    private val receiverHtml by lazy {
        runCatching {
            context.assets.open("wifi_cast_receiver.html").bufferedReader().use { it.readText() }
        }.getOrDefault("<!doctype html><html><body>Dezzy Wi-Fi Cast</body></html>")
    }

    fun startServer() {
        scope.launch(Dispatchers.IO) {
            serverMutex.withLock {
                if (engine != null) {
                    refreshJoinUrl()
                    return@withLock
                }
                val ports = listOf(DEFAULT_PORT, DEFAULT_PORT + 1, DEFAULT_PORT + 2, 0)
                for (candidate in ports) {
                    val started = runCatching {
                        val srv = embeddedServer(CIO, port = candidate, host = "0.0.0.0") {
                            install(WebSockets)
                            routing {
                                get("/") {
                                    call.respondText(receiverHtml, ContentType.Text.Html)
                                }
                                get("/qr.svg") {
                                    val data = call.request.queryParameters["data"] ?: _joinUrl.value.orEmpty()
                                    val svg = buildQrSvg(data)
                                    call.respondText(svg, ContentType.Image.SVG)
                                }
                                get("/media/{id}") {
                                    val id = call.parameters["id"].orEmpty()
                                    val allowVideo = call.request.queryParameters["v"] == "1"
                                    val stream = stagedStreams[id]
                                        ?: resolveStream(id, allowVideo)?.also { stagedStreams[id] = it }
                                    if (stream == null) {
                                        call.respondText("Not found", status = HttpStatusCode.NotFound)
                                        return@get
                                    }
                                    val rangeHeader = call.request.headers[HttpHeaders.Range]
                                    val reqBuilder = Request.Builder().url(stream.url)
                                    if (!rangeHeader.isNullOrBlank()) {
                                        reqBuilder.header("Range", rangeHeader)
                                    }
                                    val upstream = runCatching { okHttp.newCall(reqBuilder.build()).execute() }.getOrNull()
                                    if (upstream == null || !upstream.isSuccessful) {
                                        upstream?.close()
                                        call.respondText("Upstream error", status = HttpStatusCode.BadGateway)
                                        return@get
                                    }
                                    upstream.use { resp ->
                                        val code = HttpStatusCode.fromValue(resp.code)
                                        val body = resp.body
                                        val mimeStr = resp.header("Content-Type")
                                            ?: stream.mimeType
                                            ?: if (stream.isVideo) "video/mp4" else "audio/mp4"
                                        val contentType = runCatching { ContentType.parse(mimeStr) }
                                            .getOrDefault(ContentType.Application.OctetStream)
                                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                                        resp.header("Content-Range")?.let {
                                            call.response.header(HttpHeaders.ContentRange, it)
                                        }
                                        resp.header("Content-Length")?.let {
                                            call.response.header(HttpHeaders.ContentLength, it)
                                        }
                                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                                        call.respondOutputStream(contentType = contentType, status = code) {
                                            body.byteStream().use { input ->
                                                val buf = ByteArray(32 * 1024)
                                                while (true) {
                                                    val read = input.read(buf)
                                                    if (read <= 0) break
                                                    write(buf, 0, read)
                                                }
                                                flush()
                                            }
                                        }
                                    }
                                }
                                webSocket("/ws") {
                                    val clientId = UUID.randomUUID().toString()
                                    wsClients[clientId] = this
                                    updateConnectionState()
                                    runCatching { send(buildStatePayload()) }
                                    try {
                                        for (frame in incoming) {
                                            if (frame is Frame.Text) {
                                                // Reservado para futuros controles desde TV.
                                            }
                                        }
                                    } catch (_: Exception) {
                                    } finally {
                                        wsClients.remove(clientId)
                                        updateConnectionState()
                                    }
                                }
                            }
                        }.also { it.start(wait = false) }
                        activePort = if (candidate == 0) DEFAULT_PORT else candidate
                        engine = srv
                    }
                    if (started.isSuccess) break
                }
                _serverRunning.value = engine != null
                refreshJoinUrl()
            }
        }
    }

    fun refreshJoinUrl(): String? {
        val ip = findLocalWifiIpv4()
        val url = ip?.let { "http://$it:$activePort" }
        _joinUrl.value = url
        return url
    }

    private fun updateConnectionState() {
        val count = wsClients.size
        val dlna = _activeDlnaTv.value
        _clientCount.value = count
        _isConnected.value = count > 0 || dlna != null
        _connectedLabel.value = when {
            dlna != null && count > 0 -> "${dlna.name} + $count pantalla(s)"
            dlna != null -> dlna.name
            count == 1 -> "Pantalla Wi-Fi conectada"
            count > 1 -> "$count pantallas Wi-Fi"
            else -> null
        }
    }

    fun updateDisplaySettings(mode: CastDisplayMode, showQr: Boolean) {
        currentDisplayMode = mode
        currentShowQr = showQr
        if (wsClients.isEmpty()) return
        val msg = JSONObject().apply {
            put("t", "ui_mode")
            put("castMode", mode.wire)
            put("showQr", showQr)
            _joinUrl.value?.let { put("qrUrl", it) }
        }.toString()
        broadcastWs(msg)
    }

    fun onTrackOrStateChanged(
        metadata: MediaMetadata?,
        positionMs: Long,
        playWhenReady: Boolean,
        mode: CastDisplayMode,
        showQr: Boolean,
    ) {
        currentDisplayMode = mode
        currentShowQr = showQr
        currentPosSec = (positionMs.coerceAtLeast(0L)) / 1000.0
        currentPlaying = playWhenReady
        currentUpdatedAtMs = System.currentTimeMillis()

        if (!_isConnected.value) return
        if (metadata == null) {
            currentStaged = null
            broadcastState()
            return
        }

        val existing = currentStaged
        val wantVideo = mode == CastDisplayMode.VIDEO
        if (existing != null && existing.mediaId == metadata.id && existing.isVideo == wantVideo) {
            broadcastState()
            return
        }

        scope.launch(Dispatchers.IO) {
            val resolved = resolveStream(metadata.id, wantVideo) ?: return@launch
            stagedStreams[metadata.id] = resolved
            val lyrics = runCatching { resolveLyrics(metadata.id) }.getOrNull()
            val palette = runCatching { resolvePalette(metadata.thumbnailUrl) }.getOrNull()
            val canvasUrl = runCatching {
                com.dezzy.music.ui.player.CanvasArtworkPlaybackCache.get(metadata.id)
                    ?.let { it.videoUrlVertical ?: it.videoUrl }
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            }.getOrNull()

            currentStaged = StagedMedia(
                mediaId = metadata.id,
                streamUrl = resolved.url,
                mimeType = resolved.mimeType ?: if (resolved.isVideo) "video/mp4" else "audio/mp4",
                isVideo = resolved.isVideo,
                title = metadata.title,
                artist = metadata.artists.joinToString(", ") { it.name },
                artUrl = metadata.thumbnailUrl?.highRes(),
                durationSec = metadata.duration.takeIf { it > 0 }?.toDouble() ?: 0.0,
                lyrics = lyrics,
                paletteJson = palette,
                canvasUrl = canvasUrl,
            )
            broadcastWs(buildStatePayload())
            _activeDlnaTv.value?.let { tv ->
                pushToDlna(tv, currentStaged!!, playWhenReady)
            }
        }
    }

    fun syncPlaybackPosition(positionMs: Long, playWhenReady: Boolean) {
        currentPosSec = (positionMs.coerceAtLeast(0L)) / 1000.0
        currentPlaying = playWhenReady
        currentUpdatedAtMs = System.currentTimeMillis()
        if (wsClients.isNotEmpty()) {
            broadcastState()
        }
        _activeDlnaTv.value?.let { tv ->
            scope.launch(Dispatchers.IO) {
                soapAction(
                    tv.avTransportControlUrl,
                    AV_TRANSPORT_URN,
                    if (playWhenReady) "Play" else "Pause",
                    if (playWhenReady) "<InstanceID>0</InstanceID><Speed>1</Speed>" else "<InstanceID>0</InstanceID>",
                )
            }
        }
    }

    fun seek(positionMs: Long) {
        currentPosSec = (positionMs.coerceAtLeast(0L)) / 1000.0
        currentUpdatedAtMs = System.currentTimeMillis()
        if (wsClients.isNotEmpty()) {
            broadcastState()
        }
        _activeDlnaTv.value?.let { tv ->
            val sec = (positionMs / 1000L).coerceAtLeast(0L)
            val h = sec / 3600
            val m = (sec % 3600) / 60
            val s = sec % 60
            val target = "%02d:%02d:%02d".format(h, m, s)
            scope.launch(Dispatchers.IO) {
                soapAction(
                    tv.avTransportControlUrl,
                    AV_TRANSPORT_URN,
                    "Seek",
                    "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>",
                )
            }
        }
    }

    fun setVolume(volume: Float) {
        val tv = _activeDlnaTv.value ?: return
        val ctrlUrl = tv.renderingControlUrl ?: return
        val volInt = (volume.coerceIn(0f, 1f) * 100f).roundToInt()
        scope.launch(Dispatchers.IO) {
            soapAction(
                ctrlUrl,
                RENDERING_CONTROL_URN,
                "SetVolume",
                "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$volInt</DesiredVolume>",
            )
        }
    }

    fun disconnectAll() {
        val dlna = _activeDlnaTv.value
        _activeDlnaTv.value = null
        if (dlna != null) {
            scope.launch(Dispatchers.IO) {
                soapAction(dlna.avTransportControlUrl, AV_TRANSPORT_URN, "Stop", "<InstanceID>0</InstanceID>")
            }
        }
        wsClients.values.forEach { session ->
            scope.launch(Dispatchers.IO) {
                runCatching { session.close(CloseReason(CloseReason.Codes.NORMAL, "Stopped")) }
            }
        }
        wsClients.clear()
        updateConnectionState()
    }

    private fun broadcastState() {
        if (wsClients.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val payload = buildStatePayload()
            wsClients.entries.forEach { (id, session) ->
                runCatching { session.send(payload) }.onFailure {
                    wsClients.remove(id)
                    updateConnectionState()
                }
            }
        }
    }

    private fun broadcastWs(text: String) {
        if (wsClients.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            wsClients.entries.forEach { (id, session) ->
                runCatching { session.send(text) }.onFailure {
                    wsClients.remove(id)
                    updateConnectionState()
                }
            }
        }
    }

    private suspend fun buildStatePayload(): String {
        val staged = currentStaged
        val prefsRaw = runCatching { resolveUiPrefs() }.getOrNull()
        val prefsObj = runCatching { prefsRaw?.let { JSONObject(it) } }.getOrNull() ?: JSONObject()
        prefsObj.put("castMode", currentDisplayMode.wire)
        prefsObj.put("showQr", currentShowQr)
        _joinUrl.value?.let { prefsObj.put("qrUrl", it) }

        return JSONObject().apply {
            put("t", "state")
            put("castMode", currentDisplayMode.wire)
            put("showQr", currentShowQr)
            put("pos", currentPosSec)
            put("playing", currentPlaying)
            put("at", currentUpdatedAtMs)
            put("prefs", prefsObj)
            if (staged != null) {
                val baseUrl = refreshJoinUrl()
                put("title", staged.title)
                put("artist", staged.artist)
                put("art", staged.artUrl ?: "")
                put("dur", staged.durationSec)
                put("isVideo", staged.isVideo)
                put("lyrics", staged.lyrics ?: "")
                staged.canvasUrl?.let { put("canvasUrl", it) }
                staged.paletteJson?.let { pal ->
                    runCatching { put("palette", JSONArray(pal)) }
                }
                if (baseUrl != null) {
                    val vFlag = if (staged.isVideo) "1" else "0"
                    put("mediaUrl", "$baseUrl/media/${staged.mediaId}?v=$vFlag")
                }
            }
        }.toString()
    }

    // ── SSDP / DLNA Smart TV discovery ────────────────────────────────────────

    fun discoverTvs() {
        if (_scanningTvs.value) return
        _scanningTvs.value = true
        startServer()
        scanJob?.cancel()
        scanJob = scope.launch(Dispatchers.IO) {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = runCatching {
                wifi?.createMulticastLock("dezzy-wifi-cast")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
            val found = linkedMapOf<String, DlnaTvDevice>()
            _activeDlnaTv.value?.let { found[it.id] = it }
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket().apply { soTimeout = 900 }
                val query = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 3\r\n")
                    append("ST: $AV_TRANSPORT_URN\r\n\r\n")
                }.toByteArray()
                val addr = InetAddress.getByName(SSDP_ADDR)
                repeat(2) {
                    runCatching { sock.send(DatagramPacket(query, query.size, addr, SSDP_PORT)) }
                }
                val deadline = System.currentTimeMillis() + 3_500L
                val buf = ByteArray(2048)
                val seenLocations = hashSetOf<String>()
                while (isActive && System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val got = runCatching { sock.receive(pkt) }.isSuccess
                    if (!got) continue
                    val raw = String(pkt.data, 0, pkt.length)
                    val location = Regex("(?im)^LOCATION:\\s*(\\S+)").find(raw)?.groupValues?.get(1) ?: continue
                    if (!seenLocations.add(location)) continue
                    parseDlnaDevice(location)?.let { dev ->
                        found[dev.id] = dev
                        _dlnaDevices.value = found.values.toList()
                    }
                }
                _dlnaDevices.value = found.values.toList()
            } catch (e: Exception) {
                Timber.d(e, "[WifiCast] SSDP scan ended")
            } finally {
                runCatching { sock?.close() }
                runCatching { if (lock?.isHeld == true) lock.release() }
                _scanningTvs.value = false
            }
        }
    }

    fun connectDlnaTv(
        device: DlnaTvDevice,
        metadata: MediaMetadata?,
        positionMs: Long,
        playWhenReady: Boolean,
        mode: CastDisplayMode,
        showQr: Boolean,
    ) {
        startServer()
        _activeDlnaTv.value = device
        updateConnectionState()
        onTrackOrStateChanged(metadata, positionMs, playWhenReady, mode, showQr)
    }

    private fun pushToDlna(tv: DlnaTvDevice, staged: StagedMedia, playWhenReady: Boolean) {
        val baseUrl = refreshJoinUrl() ?: return
        val vFlag = if (staged.isVideo) "1" else "0"
        val streamUrl = "$baseUrl/media/${staged.mediaId}?v=$vFlag"
        val escapedUrl = xmlEscape(streamUrl)
        val didl = xmlEscape(
            "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
                "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
                "<item id=\"${xmlEscape(staged.mediaId)}\" parentID=\"0\" restricted=\"1\">" +
                "<dc:title>${xmlEscape(staged.title)}</dc:title>" +
                "<dc:creator>${xmlEscape(staged.artist)}</dc:creator>" +
                "<upnp:class>${if (staged.isVideo) "object.item.videoItem" else "object.item.audioItem.musicTrack"}</upnp:class>" +
                "<res protocolInfo=\"http-get:*:${staged.mimeType}:*\">$escapedUrl</res>" +
                "</item></DIDL-Lite>"
        )
        soapAction(
            tv.avTransportControlUrl,
            AV_TRANSPORT_URN,
            "SetAVTransportURI",
            "<InstanceID>0</InstanceID><CurrentURI>$escapedUrl</CurrentURI><CurrentURIMetaData>$didl</CurrentURIMetaData>",
        )
        if (playWhenReady) {
            soapAction(
                tv.avTransportControlUrl,
                AV_TRANSPORT_URN,
                "Play",
                "<InstanceID>0</InstanceID><Speed>1</Speed>",
            )
        }
    }

    private fun parseDlnaDevice(locationUrl: String): DlnaTvDevice? {
        return runCatching {
            val req = Request.Builder().url(locationUrl).get().build()
            val xml = okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body.string()
            }
            val friendlyName = Regex("<friendlyName>([^<]+)</friendlyName>").find(xml)?.groupValues?.get(1)?.trim()
                ?: return null
            val udn = Regex("<UDN>([^<]+)</UDN>").find(xml)?.groupValues?.get(1)?.trim() ?: locationUrl
            val avCtrl = extractServiceControlUrl(xml, locationUrl, AV_TRANSPORT_URN) ?: return null
            val rcCtrl = extractServiceControlUrl(xml, locationUrl, RENDERING_CONTROL_URN)
            val parsed = URL(locationUrl)
            DlnaTvDevice(
                id = udn,
                name = friendlyName,
                ip = parsed.host,
                avTransportControlUrl = avCtrl,
                renderingControlUrl = rcCtrl,
            )
        }.getOrNull()
    }

    private fun extractServiceControlUrl(xml: String, baseUrl: String, serviceType: String): String? {
        val blocks = Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
        for (b in blocks) {
            val chunk = b.groupValues[1]
            if (!chunk.contains(serviceType)) continue
            val path = Regex("<controlURL>([^<]+)</controlURL>").find(chunk)?.groupValues?.get(1)?.trim() ?: continue
            return URL(URL(baseUrl), path).toString()
        }
        return null
    }

    private fun soapAction(controlUrl: String, serviceUrn: String, action: String, innerBody: String) {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:$action xmlns:u="$serviceUrn">$innerBody</u:$action>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        runCatching {
            val req = Request.Builder()
                .url(controlUrl)
                .header("SOAPACTION", "\"$serviceUrn#$action\"")
                .post(envelope.toRequestBody("text/xml; charset=utf-8".toMediaType()))
                .build()
            okHttp.newCall(req).execute().close()
        }
    }

    private fun xmlEscape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }

    private fun buildQrSvg(data: String): String {
        val content = data.ifBlank { "https://dezzymusic.app" }
        val matrix = runCatching {
            QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN to 1,
                ),
            )
        }.getOrNull() ?: return "<svg xmlns=\"http://www.w3.org/2000/svg\"/>"

        val w = matrix.width
        val h = matrix.height
        return buildString {
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $w $h\" shape-rendering=\"crispEdges\">")
            append("<rect width=\"$w\" height=\"$h\" fill=\"#ffffff\"/>")
            append("<path fill=\"#000000\" d=\"")
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (matrix.get(x, y)) append("M${x},${y}h1v1h-1z")
                }
            }
            append("\"/></svg>")
        }
    }

    private fun findLocalWifiIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        val preferred = interfaces.sortedByDescending { nif ->
            when {
                nif.name.startsWith("wlan") -> 3
                nif.name.startsWith("eth") -> 2
                else -> 1
            }
        }
        preferred.firstNotNullOfOrNull { nif ->
            nif.interfaceAddresses
                .mapNotNull { it.address as? Inet4Address }
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }
    }.getOrNull()

    fun release() {
        scanJob?.cancel()
        disconnectAll()
        scope.launch(Dispatchers.IO) {
            runCatching { engine?.stop(500, 1000) }
            engine = null
            _serverRunning.value = false
        }
    }
}
