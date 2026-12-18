package com.jarvisai.assistant.domain.vision

/** What the Vision screen camera button should do for the current permission state. */
enum class CameraButtonAction {
    STOP,
    START,
    REQUEST_PERMISSION
}

/**
 * Pure decision for the Vision camera button.
 *
 * The UI must pass a live permission check, never a cached "granted" flag: camera permission can
 * be revoked in system settings, and one-time permissions expire when the app goes to the
 * background. A stale flag would keep retrying the camera without ever asking for access again.
 */
object CameraAccessPolicy {

    fun nextAction(cameraActive: Boolean, permissionGranted: Boolean): CameraButtonAction = when {
        cameraActive -> CameraButtonAction.STOP
        permissionGranted -> CameraButtonAction.START
        else -> CameraButtonAction.REQUEST_PERMISSION
    }
}
