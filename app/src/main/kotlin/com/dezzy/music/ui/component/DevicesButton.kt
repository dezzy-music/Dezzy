/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.component

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.dezzy.music.LocalPlayerConnection
import com.dezzy.music.R
import com.dezzy.music.connect.ConnectState
import com.dezzy.music.connect.DezzyConnect
import com.dezzy.music.connect.DezzyConnectSession
import com.dezzy.music.connect.LinerConnectManager
import com.dezzy.music.playback.cast.CastOptionsProvider
import com.dezzy.music.ui.component.glass.DezzyIconButton
import com.google.android.gms.cast.CastMediaControlIntent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Estado unificado del dispositivo de reproducción activo en toda la app:
 * Google Cast, Dezzy Connect, Liner Connect (legado) o salida local.
 */
data class ActiveDeviceSummary(
    val label: String,
    val isRemoteActive: Boolean,
    val isCasting: Boolean,
    val isDezzyConnect: Boolean,
    val isLinerConnect: Boolean,
    val remotePeerPlaying: Boolean,
    val iconRes: Int,
)

private fun currentBluetoothOutputName(context: Context): String? {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == 26 || // TYPE_BLE_HEADSET
                it.type == 27 // TYPE_BLE_SPEAKER
        }
        ?.productName
        ?.toString()
        ?.takeIf { it.isNotBlank() }
}

@Composable
fun rememberActiveDeviceSummary(
    defaultPhoneLabel: String? = null,
    includeBluetoothLabel: Boolean = false,
    idleIcon: Int = R.drawable.devices,
): ActiveDeviceSummary {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val castName = rememberCastingRouteName()
    val wifiCastConnected by remember(playerConnection) {
        playerConnection?.wifiCastConnected ?: MutableStateFlow(false)
    }.collectAsState()
    val wifiCastLabel by remember(playerConnection) {
        playerConnection?.wifiCastLabel ?: MutableStateFlow<String?>(null)
    }.collectAsState()
    val dzRole by DezzyConnectSession.role.collectAsState()
    val dzMembers by DezzyConnectSession.members.collectAsState()
    val dzHub by DezzyConnectSession.hub.collectAsState()
    val dzDevices by DezzyConnect.devices.collectAsState()

    val linerManager = remember(context) { LinerConnectManager.getInstance(context) }
    val linerState by linerManager.connectionState.collectAsState()
    val linerName by linerManager.connectedDeviceName.collectAsState()
    val desktopName = linerName?.takeIf { linerState == ConnectState.CONNECTED && it.isNotBlank() }

    val phoneName = remember(context, defaultPhoneLabel) {
        defaultPhoneLabel ?: LinerConnectManager.getExactPhoneDeviceName(context)
    }

    var btOutputName by remember(context, includeBluetoothLabel) {
        mutableStateOf(if (includeBluetoothLabel) currentBluetoothOutputName(context) else null)
    }
    if (includeBluetoothLabel) {
        DisposableEffect(context) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    btOutputName = currentBluetoothOutputName(context)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    btOutputName = currentBluetoothOutputName(context)
                }
            }
            am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            btOutputName = currentBluetoothOutputName(context)
            onDispose { am.unregisterAudioDeviceCallback(cb) }
        }
    }

    val remotePeerPlaying = castName == null &&
        !wifiCastConnected &&
        dzRole == null &&
        desktopName == null &&
        dzDevices.any { it.available && it.now?.playing == true }

    return when {
        castName != null -> ActiveDeviceSummary(
            label = castName,
            isRemoteActive = true,
            isCasting = true,
            isDezzyConnect = false,
            isLinerConnect = false,
            remotePeerPlaying = false,
            iconRes = R.drawable.cast_connected,
        )

        wifiCastConnected -> ActiveDeviceSummary(
            label = wifiCastLabel ?: "Pantalla Wi-Fi",
            isRemoteActive = true,
            isCasting = true,
            isDezzyConnect = false,
            isLinerConnect = false,
            remotePeerPlaying = false,
            iconRes = R.drawable.cast_connected,
        )

        dzRole != null -> {
            val hostMember = dzMembers.firstOrNull { it.host } ?: dzMembers.firstOrNull()
            val dzLabel = when (dzRole) {
                DezzyConnectSession.Role.REMOTE -> hostMember?.name ?: "Otro dispositivo"
                DezzyConnectSession.Role.LEADER -> when (dzMembers.size) {
                    0 -> phoneName
                    1 -> "$phoneName + ${dzMembers.first().name}"
                    else -> "$phoneName + ${dzMembers.size}"
                }
                DezzyConnectSession.Role.FOLLOWER -> dzHub?.name?.let { "Con $it" } ?: "En grupo"
                DezzyConnectSession.Role.HOST -> dzHub?.name?.let { "Controla $it" } ?: phoneName
                null -> phoneName
            }
            val dzIcon = if (dzRole == DezzyConnectSession.Role.REMOTE && dzMembers.size <= 1) {
                if (hostMember?.kind == "phone") R.drawable.smartphone else R.drawable.desktop_windows
            } else {
                R.drawable.devices
            }
            ActiveDeviceSummary(
                label = dzLabel,
                isRemoteActive = true,
                isCasting = false,
                isDezzyConnect = true,
                isLinerConnect = false,
                remotePeerPlaying = false,
                iconRes = dzIcon,
            )
        }

        desktopName != null -> ActiveDeviceSummary(
            label = desktopName,
            isRemoteActive = true,
            isCasting = false,
            isDezzyConnect = false,
            isLinerConnect = true,
            remotePeerPlaying = false,
            iconRes = R.drawable.desktop_windows,
        )

        else -> ActiveDeviceSummary(
            label = btOutputName ?: phoneName,
            isRemoteActive = false,
            isCasting = false,
            isDezzyConnect = false,
            isLinerConnect = false,
            remotePeerPlaying = remotePeerPlaying,
            iconRes = if (btOutputName != null) R.drawable.bluetooth else idleIcon,
        )
    }
}

/**
 * Botón único de dispositivos de los reproductores: abre «Conectar a un dispositivo»,
 * donde están tus otros Dezzy, los Chromecast, Bluetooth y Escuchar juntos.
 * Refleja el estado activo de Cast, Dezzy Connect o Liner Connect con [activeTint]
 * y muestra un punto de aviso cuando otro Dezzy de tu red está reproduciendo.
 */
@Composable
fun DevicesButton(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    activeTint: Color = tint,
    iconSize: Dp = 24.dp,
    onOpenListenTogether: (() -> Unit)? = null,
    /** Icono en reposo (sin emitir); el estilo Mínimo pasa su versión de trazo fino. */
    idleIcon: Int = R.drawable.devices,
) {
    val summary = rememberActiveDeviceSummary(idleIcon = idleIcon)
    var showSheet by remember { mutableStateOf(false) }

    val resolvedTint = if (summary.isRemoteActive) activeTint else tint
    val iconToShow = if (summary.isCasting) R.drawable.cast_connected else idleIcon
    val dotColor = when {
        summary.isDezzyConnect || summary.isLinerConnect ->
            if (activeTint != tint) activeTint else MaterialTheme.colorScheme.primary
        summary.remotePeerPlaying -> MaterialTheme.colorScheme.primary
        else -> null
    }

    DezzyIconButton(onClick = { showSheet = true }, modifier = modifier) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconToShow),
                contentDescription = if (summary.isRemoteActive) {
                    "Conectar a un dispositivo · ${summary.label}"
                } else {
                    "Conectar a un dispositivo"
                },
                tint = resolvedTint,
                modifier = Modifier.size(iconSize),
            )
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }

    if (showSheet) {
        ConnectDeviceBottomSheet(
            onDismissRequest = { showSheet = false },
            onOpenListenTogether = onOpenListenTogether?.let { open ->
                {
                    showSheet = false
                    open()
                }
            },
        )
    }
}

/** true mientras hay una ruta de Google Cast seleccionada. */
@Composable
fun rememberIsCasting(): Boolean = rememberCastingRouteName() != null

/** Nombre del Chromecast al que se está transmitiendo, o null (sin búsqueda activa). */
@Composable
fun rememberCastingRouteName(): String? {
    val context = LocalContext.current
    val mediaRouter = remember { MediaRouter.getInstance(context.applicationContext) }
    val selector = remember {
        MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(CastOptionsProvider.APP_ID))
            .build()
    }
    var name by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        fun refresh() {
            val route = mediaRouter.selectedRoute
            name = route.takeIf { !it.isDefault && it.matchesSelector(selector) }?.name
        }
        val callback = object : MediaRouter.Callback() {
            override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
            override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        mediaRouter.addCallback(selector, callback)
        refresh()
        onDispose { mediaRouter.removeCallback(callback) }
    }
    return name
}
