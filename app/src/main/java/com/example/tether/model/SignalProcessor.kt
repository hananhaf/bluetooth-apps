package com.example.tether.model

import kotlin.math.pow

/** Utilities for smoothing RSSI and estimating distance. */
object SignalProcessor {
    /** Simple Moving Average filter to avoid false alarms. */
    class SmaFilter(private val windowSize: Int = 5) {
        private val window = ArrayDeque<Int>()
        private var sum = 0

        fun push(value: Int): Int {
            window.addLast(value)
            sum += value
            if (window.size > windowSize) {
                sum -= window.removeFirst()
            }
            return sum / window.size
        }
    }

    /**
     * Log-distance path loss model.
     * distance = 10 ^ ((txPower - rssi) / (10 * n))
     * n (path loss exponent) defaults to 2 for free-space; indoor is often 2-3.
     */
    fun estimateDistance(rssi: Int, txPower: Int = -59, pathLossExponent: Double = 2.0): Double {
        return 10.0.pow((txPower - rssi) / (10 * pathLossExponent))
    }
}
