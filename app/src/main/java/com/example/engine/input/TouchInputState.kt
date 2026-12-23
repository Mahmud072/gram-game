package com.example.engine.input

/**
 * Lock-free mutable input snapshot written from Compose pointer handlers and consumed once per
 * rendered frame on the UI/Choreographer thread without triggering Compose recomposition.
 *
 * Look deltas are normalized to canonical dp units so swipe sensitivity feels identical across
 * low-DPI and flagship high-DPI displays.
 */
class TouchInputState {
    @Volatile
    var moveX: Float = 0f

    @Volatile
    var moveY: Float = 0f

    @Volatile
    var isRunToggled: Boolean = false

    @Volatile
    var sensitivity: Float = 1.0f

    @Volatile
    var invertCameraY: Boolean = false

    /** 0f = crisp direct response, 1f = silky high-inertia camera damping. */
    @Volatile
    var cameraSmoothing: Float = DEFAULT_CAMERA_SMOOTHING

    @Volatile
    var bikeThrottle: Float = 0f
        private set

    @Volatile
    var bikeBrake: Float = 0f
        private set

    @Volatile
    var bikeSteerButtons: Float = 0f
        private set

    private var pendingLookDx: Float = 0f
    private var pendingLookDy: Float = 0f
    private var pendingPinchZoomDelta: Float = 0f
    private var jumpRequested: Boolean = false
    private var interactRequested: Boolean = false
    private val lock = Any()

    fun setJoystick(x: Float, y: Float) {
        moveX = x.coerceIn(-1f, 1f)
        moveY = y.coerceIn(-1f, 1f)
    }

    fun clearJoystick() {
        moveX = 0f
        moveY = 0f
    }

    fun setBikeThrottle(value: Float) {
        bikeThrottle = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    }

    fun setBikeBrake(value: Float) {
        bikeBrake = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    }

    fun setBikeSteerButtons(value: Float) {
        bikeSteerButtons = if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
    }

    fun clearBikeInputs() {
        bikeThrottle = 0f
        bikeBrake = 0f
        bikeSteerButtons = 0f
    }

    /**
     * Adds a legacy look drag delta without DPI scaling.
     */
    fun addLookDelta(dxPixels: Float, dyPixels: Float) {
        if (!dxPixels.isFinite() || !dyPixels.isFinite()) return
        synchronized(lock) {
            pendingLookDx += dxPixels
            pendingLookDy += dyPixels
        }
    }

    /**
     * Adds a camera look drag delta normalized against [REFERENCE_DENSITY] so physical swipe
     * distance turns the camera by the exact same angle on mdpi, xhdpi, and xxxhdpi displays.
     */
    fun addLookDelta(dxPixels: Float, dyPixels: Float, density: Float) {
        if (!dxPixels.isFinite() || !dyPixels.isFinite()) return
        val safeDensity = if (density.isFinite() && density > 0.25f) density else 1f
        val scale = REFERENCE_DENSITY / safeDensity
        synchronized(lock) {
            pendingLookDx += dxPixels * scale
            pendingLookDy += dyPixels * scale
        }
    }

    fun consumeLookDelta(out: FloatArray) {
        val ySign = if (invertCameraY) -1f else 1f
        synchronized(lock) {
            out[0] = pendingLookDx * sensitivity
            out[1] = pendingLookDy * sensitivity * ySign
            pendingLookDx = 0f
            pendingLookDy = 0f
        }
    }

    /**
     * Positive delta moves the camera farther back (zoom out); negative delta zooms closer.
     */
    fun addPinchZoomDelta(deltaMeters: Float) {
        if (!deltaMeters.isFinite()) return
        synchronized(lock) {
            pendingPinchZoomDelta = (pendingPinchZoomDelta + deltaMeters).coerceIn(-12f, 12f)
        }
    }

    fun consumePinchZoomDelta(): Float = synchronized(lock) {
        val v = pendingPinchZoomDelta
        pendingPinchZoomDelta = 0f
        v
    }

    fun requestJump() {
        synchronized(lock) { jumpRequested = true }
    }

    fun consumeJump(): Boolean = synchronized(lock) {
        val v = jumpRequested
        jumpRequested = false
        v
    }

    fun requestInteract() {
        synchronized(lock) { interactRequested = true }
    }

    fun consumeInteract(): Boolean = synchronized(lock) {
        val v = interactRequested
        interactRequested = false
        v
    }

    fun toggleRun(): Boolean {
        val next = !isRunToggled
        isRunToggled = next
        return next
    }

    fun clearTransient() {
        clearJoystick()
        clearBikeInputs()
        synchronized(lock) {
            pendingLookDx = 0f
            pendingLookDy = 0f
            pendingPinchZoomDelta = 0f
            jumpRequested = false
            interactRequested = false
        }
    }

    companion object {
        const val DEFAULT_CAMERA_SMOOTHING = 0.65f
        /** Reference Android density (~xhdpi) so legacy pixel-based callers keep balanced feel. */
        const val REFERENCE_DENSITY = 2.0f
    }
}
