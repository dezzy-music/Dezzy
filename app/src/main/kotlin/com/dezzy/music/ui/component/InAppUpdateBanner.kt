/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dezzy.music.R
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.utils.InAppUpdateManager
import com.dezzy.music.utils.InAppUpdateState

/**
 * Banner flotante Material 3 (Propuesta D) para descargar e instalar actualizaciones
 * en segundo plano dentro de la propia aplicación sin salir al navegador.
 */
@Composable
fun FloatingUpdateProgressBanner(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by InAppUpdateManager.state.collectAsState()
    val visible = state !is InAppUpdateState.Idle

    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            val current = InAppUpdateManager.state.value
            if (event == Lifecycle.Event.ON_RESUME &&
                current is InAppUpdateState.ReadyToInstall &&
                current.needsInstallPermission &&
                InAppUpdateManager.canInstallPackages(context)
            ) {
                InAppUpdateManager.installApk(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        val current = state
        val isStyled = isCustomStyledTheme()
        val shape = RoundedCornerShape(22.dp)

        Surface(
            shape = shape,
            color = if (isStyled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = if (isStyled) 0.dp else 6.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isStyled) {
                        Modifier.dezzyStyledSurface(
                            shape = shape,
                            prominent = true,
                            useBackdrop = true,
                            enableShadow = false,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = painterResource(
                                when (current) {
                                    is InAppUpdateState.ReadyToInstall -> R.drawable.done
                                    is InAppUpdateState.Error -> R.drawable.error
                                    else -> R.drawable.download
                                },
                            ),
                            contentDescription = null,
                            tint = when (current) {
                                is InAppUpdateState.ReadyToInstall -> MaterialTheme.colorScheme.primary
                                is InAppUpdateState.Error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            val title = when (current) {
                                is InAppUpdateState.Downloading -> "Descargando Dezzy ${current.version}"
                                is InAppUpdateState.Verifying -> "Verificando paquete ${current.version}…"
                                is InAppUpdateState.ReadyToInstall ->
                                    if (current.needsInstallPermission) {
                                        "Permiso necesario para instalar"
                                    } else {
                                        "Dezzy ${current.version} listo para instalar"
                                    }
                                is InAppUpdateState.Error -> "Error al descargar (${current.version})"
                                InAppUpdateState.Idle -> ""
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val subtitle = when (current) {
                                is InAppUpdateState.Downloading -> buildString {
                                    append(InAppUpdateManager.formatMb(current.bytesRead))
                                    if (current.totalBytes > 0L) {
                                        append(" / ")
                                        append(InAppUpdateManager.formatMb(current.totalBytes))
                                    }
                                    val speed = InAppUpdateManager.formatSpeed(current.speedBytesPerSec)
                                    if (speed.isNotEmpty()) {
                                        append(" · ")
                                        append(speed)
                                    }
                                }
                                is InAppUpdateState.Verifying -> "Comprobando integridad del APK…"
                                is InAppUpdateState.ReadyToInstall ->
                                    if (current.needsInstallPermission) {
                                        "Activa 'Instalar apps desconocidas' para Dezzy y vuelve"
                                    } else {
                                        InAppUpdateManager.formatMb(current.apkFile.length()) + " · Toca para instalar"
                                    }
                                is InAppUpdateState.Error -> current.message
                                InAppUpdateState.Idle -> ""
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = if (current is InAppUpdateState.Downloading) FontFamily.Monospace else FontFamily.Default,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (current is InAppUpdateState.Downloading) {
                            val pctText = current.progress?.let { "${(it * 100).toInt()}%" } ?: "…"
                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(
                            onClick = { InAppUpdateManager.cancelDownload() },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = "Cancelar o cerrar",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                when (current) {
                    is InAppUpdateState.Downloading -> {
                        val rawProgress = current.progress
                        if (rawProgress != null) {
                            val animatedProgress by animateFloatAsState(
                                targetValue = rawProgress,
                                label = "inAppUpdateProgress",
                            )
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                            )
                        } else {
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                            )
                        }
                    }
                    is InAppUpdateState.Verifying -> {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                    }
                    is InAppUpdateState.ReadyToInstall -> {
                        Button(
                            onClick = { InAppUpdateManager.installApk(context) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.download),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (current.needsInstallPermission) {
                                    "Permitir orígenes e instalar"
                                } else {
                                    "Instalar ahora sin salir"
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    is InAppUpdateState.Error -> {
                        Button(
                            onClick = {
                                InAppUpdateManager.startDownload(
                                    context = context,
                                    version = current.version,
                                    downloadUrl = current.downloadUrl,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Reintentar descarga")
                        }
                    }
                    InAppUpdateState.Idle -> Unit
                }
            }
        }
    }
}
