package com.nuvio.tv.ui.cinema

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Critically damped spring solved in closed form.
 *
 * Changing [target] mid-flight keeps [velocity], so every animation is interruptible, and the exact
 * solution makes motion independent of frame spacing: a late frame lands where it should have been
 * instead of slowing the animation down. Allocation free.
 */
internal class Spring(
    initial: Float,
    stiffness: Float,
    private val restDistance: Float
) {
    var value = initial
        private set
    var velocity = 0f
        private set
    var target = initial

    private val omega = sqrt(stiffness)

    val isAtRest: Boolean get() = value == target && velocity == 0f

    fun snapTo(position: Float) {
        value = position
        target = position
        velocity = 0f
    }

    /** Moves the whole motion, in flight or not, when the coordinate space underneath it changes. */
    fun shift(delta: Float) {
        value += delta
        target += delta
    }

    /** Advances by [dtSeconds]; returns true while still moving. */
    fun step(dtSeconds: Float): Boolean {
        if (isAtRest) return false
        val distance = value - target
        val b = velocity + omega * distance
        val decay = exp(-omega * dtSeconds)
        val nextDistance = (distance + b * dtSeconds) * decay
        val nextVelocity = (b - omega * (distance + b * dtSeconds)) * decay
        if (abs(nextDistance) < restDistance && abs(nextVelocity) < restDistance * omega) {
            snapTo(target)
            return false
        }
        value = target + nextDistance
        velocity = nextVelocity
        return true
    }
}
