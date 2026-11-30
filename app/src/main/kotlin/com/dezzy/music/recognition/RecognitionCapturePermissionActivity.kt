/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.recognition

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Translucent single-frame helper Activity used when the floating recognition bubble needs:
 * 1) [MODE_MICROPHONE]: RECORD_AUDIO runtime grant or Android 14+ top-activity mic FGS eligibility, or
 * 2) [MODE_MEDIA_PROJECTION]: system AudioPlaybackCapture consent while the user remains in another app.
 */
class RecognitionCapturePermissionActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_MICROPHONE = "microphone"
        const val MODE_MEDIA_PROJECTION = "media_projection"

        fun launchForMicrophone(context: Context) {
            val intent = Intent(context, RecognitionCapturePermissionActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_MICROPHONE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }

        fun launchForMediaProjection(context: Context) {
            val intent = Intent(context, RecognitionCapturePermissionActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_MEDIA_PROJECTION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }
    }

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, RecognitionBubbleService::class.java).apply {
                        action = RecognitionBubbleService.ACTION_START_LISTEN
                    },
                )
            } else {
                startService(
                    Intent(this, RecognitionBubbleService::class.java).apply {
                        action = RecognitionBubbleService.ACTION_PERMISSION_DENIED
                    },
                )
            }
            finishWithoutAnimation()
        }

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, RecognitionBubbleService::class.java).apply {
                        action = RecognitionBubbleService.ACTION_PROJECTION_RESULT
                        putExtra(RecognitionBubbleService.EXTRA_RESULT_CODE, result.resultCode)
                        putExtra(RecognitionBubbleService.EXTRA_RESULT_DATA, data)
                    },
                )
            } else {
                startService(
                    Intent(this, RecognitionBubbleService::class.java).apply {
                        action = RecognitionBubbleService.ACTION_PROJECTION_CANCELLED
                    },
                )
            }
            finishWithoutAnimation()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleMode(intent?.getStringExtra(EXTRA_MODE) ?: MODE_MICROPHONE)
    }

    private fun handleMode(mode: String) {
        when (mode) {
            MODE_MEDIA_PROJECTION -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    finishWithoutAnimation()
                    return
                }
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (manager == null) {
                    finishWithoutAnimation()
                    return
                }
                mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
            }
            else -> {
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    // App is temporarily top-visible while user stays over their current app:
                    // Android 14+ now grants foreground microphone eligibility to the service.
                    ContextCompat.startForegroundService(
                        this,
                        Intent(this, RecognitionBubbleService::class.java).apply {
                            action = RecognitionBubbleService.ACTION_START_LISTEN
                        },
                    )
                    finishWithoutAnimation()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
