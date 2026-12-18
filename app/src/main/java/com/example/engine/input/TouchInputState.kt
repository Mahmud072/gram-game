package com.example.engine.input

/**
 * Lock-free mutable input snapshot written from Compose pointer handlers and consumed once per
 * rendered frame on the UI/Choreographer thread without triggering Compose recomposition.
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

    fun addLookDelta(dxPixels: Float, dyPixels: Float) {
        synchronized(lock) {
            pendingLookDx += dxPixels
            pendingLookDy += dyPixels
        }
    }

    fun consumeLookDelta(out: FloatArray) {
        synchronized(lock) {
            out[0] = pendingLookDx * sensitivity
            out[1] = pendingLookDy * sensitivity
            pendingLookDx = 0f
            pendingLookDy = 0f
        }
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
            jumpRequested = false
            interactRequested = false
        }
    }
}
