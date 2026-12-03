package com.example.voiceflow.ui.overlay

import kotlin.math.abs

/**
 * Tells "moving the sphere somewhere" from "throwing it away". Only a sustained, mostly straight
 * pull *down* counts: the run starts over when the finger wanders aside, turns back up or rests,
 * so the sphere can be put anywhere, lower included, in a curve or in short moves.
 *
 * A finished run arms the cancel (letting go cancels); staying armed for [holdMs] cancels by itself.
 * Steering aside or back up disarms. Distances in px, times in ms.
 */
class DownwardCancel(
    private val distance: Float,
    private val sideways: Float,
    private val retreat: Float,
    private val restSlop: Float,
    private val minMs: Long = 220,
    private val restMs: Long = 380,
    private val holdMs: Long = 900,
) {
    var armed = false
        private set

    /** Way down in the current run. */
    val pulled get() = y - startY

    /** Distance this gesture needs: shorter when it starts close to the bottom of the screen. */
    private var needed = distance
    private var x = 0f
    private var y = 0f
    private var startX = 0f
    private var startY = 0f
    private var startAt = 0L
    private var lowest = 0f
    private var progressY = 0f
    private var progressAt = 0L
    private var armedAt = 0L

    /** [room] is the way left between the finger and the bottom of the screen. */
    fun begin(now: Long, room: Float = Float.MAX_VALUE) {
        needed = (room * 0.6f).coerceIn(distance * 0.5f, distance)
        x = 0f
        y = 0f
        restart(now)
    }

    fun move(dx: Float, dy: Float, now: Long) {
        x += dx
        y += dy
        lowest = maxOf(lowest, y)
        if (y - progressY > restSlop) {
            progressY = y
            progressAt = now
        }
        val drift = abs(x - startX)
        val limit = if (armed) sideways else sideways + 0.4f * maxOf(0f, y - startY)
        if (drift > limit || lowest - y > retreat || y < startY) restart(now)
        tick(now)
    }

    /** Also called while the finger is still. True once the armed pull was held long enough. */
    fun tick(now: Long): Boolean {
        if (armed) return now - armedAt >= holdMs
        if (y - startY >= needed && now - startAt >= minMs) {
            armed = true
            armedAt = now
            startX = x
            lowest = y
        } else if (now - progressAt > restMs) {
            restart(now)
        }
        return false
    }

    private fun restart(now: Long) {
        armed = false
        startX = x
        startY = y
        startAt = now
        lowest = y
        progressY = y
        progressAt = now
    }
}
