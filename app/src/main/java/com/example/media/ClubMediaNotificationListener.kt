package com.example.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ClubMediaListener"

data class ExternalMediaInfo(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val packageName: String = "",
    val isPlaying: Boolean = false,
)

/**
 * Shared bridge between ClubMediaNotificationListener (Android system service)
 * and the Compose UI / ViewModel / Phone-to-TV remote control.
 */
object MediaSessionBridge {
    private val _externalMedia = MutableStateFlow<ExternalMediaInfo?>(null)
    val externalMedia: StateFlow<ExternalMediaInfo?> = _externalMedia.asStateFlow()

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    @Volatile private var activeController: MediaController? = null
    @Volatile private var listenerInstance: ClubMediaNotificationListener? = null
    private val trackedControllers = mutableListOf<MediaController>()

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            listenerInstance?.refreshSessions()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            listenerInstance?.refreshSessions()
        }

        override fun onSessionDestroyed() {
            listenerInstance?.refreshSessions()
        }
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val pkg = context.packageName
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        val enabled = flat.split(":").any { entry ->
            ComponentName.unflattenFromString(entry)?.packageName == pkg
        }
        _hasAccess.value = enabled
        return enabled
    }

    fun openNotificationAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    internal fun attach(service: ClubMediaNotificationListener) {
        listenerInstance = service
        _hasAccess.value = true
        service.refreshSessions()
    }

    internal fun detach(service: ClubMediaNotificationListener) {
        if (listenerInstance === service) {
            clearControllers()
            listenerInstance = null
        }
    }

    fun refreshFromSystem(context: Context) {
        val enabled = isNotificationAccessEnabled(context)
        if (!enabled) {
            clearControllers()
            _externalMedia.value = null
            return
        }
        val service = listenerInstance
        if (service != null) {
            service.refreshSessions()
        } else {
            runCatching {
                val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
                val component = ComponentName(context, ClubMediaNotificationListener::class.java)
                val sessions = mgr.getActiveSessions(component)
                updateFromControllers(context.packageName, sessions, emptyArray())
            }
        }
    }

    internal fun updateFromControllers(
        ownPackage: String,
        controllers: List<MediaController>,
        notifications: Array<StatusBarNotification>,
    ) {
        // Filter out our own app
        val external = controllers.filter { it.packageName != ownPackage }
        replaceTrackedControllers(external)

        // Pick actively playing session first, else most recent session with metadata
        val best = external.firstOrNull { isControllerPlaying(it) }
            ?: external.firstOrNull { !extractTitle(it).isNullOrBlank() }
            ?: external.firstOrNull()

        if (best != null) {
            activeController = best
            val meta = best.metadata
            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: ""
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                ?: ""
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()

            if (title.isNotBlank()) {
                _externalMedia.value = ExternalMediaInfo(
                    title = title.trim(),
                    artist = artist.trim(),
                    album = album.trim(),
                    packageName = best.packageName,
                    isPlaying = isControllerPlaying(best),
                )
                return
            }
        }

        // Fallback: inspect active media notifications directly
        for (sbn in notifications) {
            if (sbn.packageName == ownPackage) continue
            val extras = sbn.notification?.extras ?: continue
            val token = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
            }
            if (token != null || sbn.notification.category == Notification.CATEGORY_TRANSPORT) {
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                if (title.isNotBlank()) {
                    _externalMedia.value = ExternalMediaInfo(
                        title = title,
                        artist = text,
                        packageName = sbn.packageName,
                        isPlaying = best?.let { isControllerPlaying(it) } ?: true,
                    )
                    return
                }
            }
        }

        if (external.isEmpty()) {
            activeController = null
            _externalMedia.value = null
        }
    }

    fun hasActiveExternalMedia(): Boolean = activeController != null || _externalMedia.value != null

    fun playPause(): Boolean {
        val ctrl = activeController ?: return false
        return runCatching {
            val playingNow = isControllerPlaying(ctrl)
            if (playingNow) ctrl.transportControls.pause()
            else ctrl.transportControls.play()
            _externalMedia.value = _externalMedia.value?.copy(isPlaying = !playingNow)
            true
        }.onFailure { Log.w(TAG, "playPause failed", it) }.getOrDefault(false)
    }

    fun skipNext(): Boolean {
        val ctrl = activeController ?: return false
        return runCatching {
            ctrl.transportControls.skipToNext()
            true
        }.onFailure { Log.w(TAG, "skipNext failed", it) }.getOrDefault(false)
    }

    fun skipPrevious(): Boolean {
        val ctrl = activeController ?: return false
        return runCatching {
            ctrl.transportControls.skipToPrevious()
            true
        }.onFailure { Log.w(TAG, "skipPrevious failed", it) }.getOrDefault(false)
    }

    private fun isControllerPlaying(controller: MediaController): Boolean {
        val state = controller.playbackState?.state ?: return false
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    private fun extractTitle(controller: MediaController): String? {
        val m = controller.metadata ?: return null
        return m.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
    }

    private fun replaceTrackedControllers(newList: List<MediaController>) {
        synchronized(trackedControllers) {
            trackedControllers.forEach { old ->
                runCatching { old.unregisterCallback(controllerCallback) }
            }
            trackedControllers.clear()
            newList.forEach { ctrl ->
                runCatching {
                    ctrl.registerCallback(controllerCallback)
                    trackedControllers.add(ctrl)
                }
            }
        }
    }

    private fun clearControllers() {
        synchronized(trackedControllers) {
            trackedControllers.forEach { old ->
                runCatching { old.unregisterCallback(controllerCallback) }
            }
            trackedControllers.clear()
        }
        activeController = null
    }
}

class ClubMediaNotificationListener : NotificationListenerService() {
    private var sessionManager: MediaSessionManager? = null
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        val safeNotifications = runCatching { activeNotifications }.getOrDefault(emptyArray())
        MediaSessionBridge.updateFromControllers(packageName, controllers.orEmpty(), safeNotifications)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaSessionBridge.attach(this)
        runCatching {
            val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            sessionManager = mgr
            val component = ComponentName(this, ClubMediaNotificationListener::class.java)
            mgr?.addOnActiveSessionsChangedListener(sessionsListener, component)
        }.onFailure { Log.w(TAG, "Unable to attach active sessions listener", it) }
        refreshSessions()
    }

    override fun onListenerDisconnected() {
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        sessionManager = null
        MediaSessionBridge.detach(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.packageName != packageName) {
            val extras = sbn.notification?.extras
            val isMedia = extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
                sbn.notification?.category == Notification.CATEGORY_TRANSPORT
            if (isMedia) refreshSessions()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.packageName != packageName) {
            refreshSessions()
        }
    }

    fun refreshSessions() {
        val mgr = sessionManager ?: getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val component = ComponentName(this, ClubMediaNotificationListener::class.java)
        val controllers = runCatching { mgr?.getActiveSessions(component).orEmpty() }.getOrDefault(emptyList())
        val notifications = runCatching { activeNotifications }.getOrDefault(emptyArray())
        MediaSessionBridge.updateFromControllers(packageName, controllers, notifications)
    }
}
