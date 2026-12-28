package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream

class ScreenShareService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var activeSessionId: String = ""
    private var activeHelperUid: String = ""
    private var lastUploadMillis: Long = 0L
    private var frameSeq: Long = 0L
    private var isUploading: Boolean = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_HELPER -> {
                activeHelperUid = intent.getStringExtra(EXTRA_HELPER_UID).orEmpty()
                return START_STICKY
            }
            ACTION_START -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val helperUid = intent.getStringExtra(EXTRA_HELPER_UID).orEmpty()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (sessionId.isBlank() || resultCode != Activity.RESULT_OK || resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                activeSessionId = sessionId
                activeHelperUid = helperUid
                startAsForeground(sessionId)
                beginProjection(resultCode, resultData)
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(sessionId: String) {
        ensureNotificationChannel()
        val notification = buildNotification(sessionId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_screen_share),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active consent-based screen sharing status with Stop control"
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(sessionId: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenShareService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ShareCall স্ক্রিন শেয়ার চালু আছে")
            .setContentText("সেশন $sessionId • বন্ধ করতে নিচে ট্যাপ করুন")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "বন্ধ করুন",
                stopPending
            )
            .build()
    }

    private fun beginProjection(resultCode: Int, resultData: Intent) {
        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager?.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                _lastError.value = "MediaProjection চালু করা যায়নি।"
                stopCaptureAndSelf()
                return
            }

            captureThread = HandlerThread("ShareCallCapture").apply { start() }
            captureHandler = Handler(captureThread!!.looper)
            projection.registerCallback(projectionCallback, captureHandler)
            mediaProjection = projection

            val captureWidth = 360
            val captureHeight = 640
            val densityDpi = resources.displayMetrics.densityDpi

            imageReader = ImageReader.newInstance(
                captureWidth,
                captureHeight,
                PixelFormat.RGBA_8888,
                2
            )
            imageReader?.setOnImageAvailableListener({ reader ->
                handleImageFrame(reader)
            }, captureHandler)

            virtualDisplay = projection.createVirtualDisplay(
                "ShareCallVirtualDisplay",
                captureWidth,
                captureHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                captureHandler
            )

            _isSharing.value = true
            _activeSessionFlow.value = activeSessionId
            _lastError.value = null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaProjection", e)
            _lastError.value = e.localizedMessage ?: "স্ক্রিন শেয়ার শুরু করা যায়নি।"
            stopCaptureAndSelf()
        }
    }

    private fun handleImageFrame(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            val now = System.currentTimeMillis()
            if (isUploading || _isPaused.value || now - lastUploadMillis < FRAME_INTERVAL_MS) {
                return
            }
            val uid = Firebase.auth.currentUser?.uid ?: return
            if (activeSessionId.isBlank()) return

            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val rawWidth = image.width + rowPadding / pixelStride
            val bitmap = Bitmap.createBitmap(rawWidth, image.height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(buffer)
            val cropped = if (rawWidth != image.width) {
                Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height).also {
                    bitmap.recycle()
                }
            } else {
                bitmap
            }

            val outputStream = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 42, outputStream)
            val width = cropped.width
            val height = cropped.height
            cropped.recycle()

            val base64 = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
            if (base64.length > MAX_BASE64_LENGTH) return

            lastUploadMillis = now
            isUploading = true
            frameSeq += 1L
            val seq = frameSeq
            val sessionId = activeSessionId
            val helperUid = activeHelperUid

            serviceScope.launch {
                val framePath = "shareSessions/$sessionId/frames/latest"
                try {
                    val db = FirebaseFirestore.getInstance(
                        applicationContext.getString(R.string.firestore_database_id)
                    )
                    db.collection("shareSessions").document(sessionId)
                        .collection("frames").document("latest")
                        .set(
                            mapOf(
                                "hostUid" to uid,
                                "helperUid" to helperUid,
                                "frameBase64" to base64,
                                "width" to width,
                                "height" to height,
                                "frameSeq" to seq,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.WRITE, framePath)
                } finally {
                    isUploading = false
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame capture skipped: ${e.message}")
        } finally {
            image.close()
        }
    }

    private fun stopCaptureAndSelf() {
        _isSharing.value = false
        _activeSessionFlow.value = ""
        _isPaused.value = false

        try {
            virtualDisplay?.release()
        } catch (_: Exception) { }
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) { }
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) { }
        mediaProjection = null

        try {
            captureThread?.quitSafely()
        } catch (_: Exception) { }
        captureThread = null
        captureHandler = null

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenShareService"
        private const val CHANNEL_ID = "sharecall_media_projection"
        private const val NOTIFICATION_ID = 4401
        private const val FRAME_INTERVAL_MS = 1100L
        private const val MAX_BASE64_LENGTH = 260_000

        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"
        const val ACTION_UPDATE_HELPER = "com.example.service.ACTION_UPDATE_HELPER"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_HELPER_UID = "extra_helper_uid"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isSharing = MutableStateFlow(false)
        val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()

        private val _isPaused = MutableStateFlow(false)
        val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

        private val _activeSessionFlow = MutableStateFlow("")
        val activeSessionFlow: StateFlow<String> = _activeSessionFlow.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun setPaused(paused: Boolean) {
            _isPaused.value = paused
        }

        fun updateHelperUid(context: Context, helperUid: String) {
            if (!_isSharing.value) return
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ACTION_UPDATE_HELPER
                putExtra(EXTRA_HELPER_UID, helperUid)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
