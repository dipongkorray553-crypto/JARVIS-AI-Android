package com.jarvisai.assistant

import com.jarvisai.assistant.domain.vision.CameraAccessPolicy
import com.jarvisai.assistant.domain.vision.CameraButtonAction
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraAccessPolicyTest {

    @Test fun activeCameraAlwaysStopsRegardlessOfPermission() {
        assertEquals(
            CameraButtonAction.STOP,
            CameraAccessPolicy.nextAction(cameraActive = true, permissionGranted = true)
        )
        assertEquals(
            CameraButtonAction.STOP,
            CameraAccessPolicy.nextAction(cameraActive = true, permissionGranted = false)
        )
    }

    @Test fun inactiveCameraStartsOnlyWithPermission() {
        assertEquals(
            CameraButtonAction.START,
            CameraAccessPolicy.nextAction(cameraActive = false, permissionGranted = true)
        )
    }

    @Test fun revokedPermissionRequestsAccessInsteadOfRetryingCamera() {
        assertEquals(
            CameraButtonAction.REQUEST_PERMISSION,
            CameraAccessPolicy.nextAction(cameraActive = false, permissionGranted = false)
        )
    }

    @Test fun permissionLifecycleRecoversAfterRevokeAndRegrant() {
        var granted = true
        assertEquals(CameraButtonAction.START, CameraAccessPolicy.nextAction(false, granted))
        granted = false // revoked in Settings or one-time grant expired
        assertEquals(CameraButtonAction.REQUEST_PERMISSION, CameraAccessPolicy.nextAction(false, granted))
        granted = true // user grants again
        assertEquals(CameraButtonAction.START, CameraAccessPolicy.nextAction(false, granted))
    }
}
