package com.cheng.punchreminder.alarm

import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.cheng.punchreminder.R

class AlarmPlayer(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var currentVolume = 1f

    /**
     * 开始响铃。
     * @param onAutoStop 仅在"响铃到最长时长自动停止"时回调(不会因外部调用 [stop] 触发),
     *                   供前台服务在声音结束后一并收尾,避免服务与常驻通知滞留。
     */
    fun start(strong: Boolean, onAutoStop: () -> Unit = {}) {
        if (mediaPlayer?.isPlaying == true) {
            return
        }
        handler.removeCallbacksAndMessages(null)
        if (!startFirstPlayableSound(strong)) {
            Log.w(TAG, "No playable alarm sound found; vibration will continue")
        }
        val autoStop = Runnable {
            stop()
            onAutoStop()
        }
        if (strong) {
            vibrator().vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 800L, 800L), 0))
            scheduleVolumeRamp()
            handler.postDelayed(autoStop, STRONG_MAX_DURATION_MILLIS)
        } else {
            vibrator().vibrate(VibrationEffect.createOneShot(500L, VibrationEffect.DEFAULT_AMPLITUDE))
            handler.postDelayed(autoStop, NORMAL_DURATION_MILLIS)
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            player.release()
        }
        mediaPlayer = null
        vibrator().cancel()
    }

    private fun startFirstPlayableSound(strong: Boolean): Boolean {
        val systemUris = AlarmSoundCandidateTypes.ordered()
            .mapNotNull { RingtoneManager.getDefaultUri(it) }
            .distinct()
        val uris = systemUris + bundledAlarmUri()
        for (uri in uris) {
            if (startSound(uri, strong)) {
                return true
            }
        }
        return false
    }

    private fun startSound(uri: Uri, strong: Boolean): Boolean {
        val player = MediaPlayer()
        return try {
            player.setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(context, uri)
            player.isLooping = true
            currentVolume = if (strong) INITIAL_STRONG_VOLUME else 1f
            player.setVolume(currentVolume, currentVolume)
            player.prepare()
            player.start()
            if (!player.isPlaying) {
                player.release()
                false
            } else {
                mediaPlayer = player
                true
            }
        } catch (error: Exception) {
            Log.w(TAG, "Failed to start alarm sound: $uri", error)
            player.release()
            false
        }
    }

    private fun bundledAlarmUri(): Uri {
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(context.packageName)
            .appendPath(R.raw.punch_alarm.toString())
            .build()
    }

    private fun vibrator(): Vibrator {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    private fun scheduleVolumeRamp() {
        handler.postDelayed(
            object : Runnable {
                override fun run() {
                    val activePlayer = mediaPlayer ?: return
                    currentVolume = (currentVolume + VOLUME_STEP).coerceAtMost(1f)
                    activePlayer.setVolume(currentVolume, currentVolume)
                    if (currentVolume < 1f) {
                        handler.postDelayed(this, VOLUME_STEP_MILLIS)
                    }
                }
            },
            VOLUME_STEP_MILLIS
        )
    }

    private companion object {
        const val TAG = "AlarmPlayer"
        const val INITIAL_STRONG_VOLUME = 0.5f
        const val VOLUME_STEP = 0.15f
        const val VOLUME_STEP_MILLIS = 4_000L
        const val NORMAL_DURATION_MILLIS = 8_000L
        const val STRONG_MAX_DURATION_MILLIS = 3 * 60 * 1000L
    }
}

object AlarmSoundCandidateTypes {
    fun ordered(): List<Int> {
        return listOf(
            RingtoneManager.TYPE_ALARM,
            RingtoneManager.TYPE_NOTIFICATION,
            RingtoneManager.TYPE_RINGTONE
        )
    }
}
