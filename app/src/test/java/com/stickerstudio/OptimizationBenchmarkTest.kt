package com.stickerstudio

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class OptimizationBenchmarkTest {
    private fun makeCircleMask(size: Int, marginFraction: Float): IntArray {
        val out = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.5f
        val r = size * (0.5f - marginFraction)
        val r2 = r * r
        for (y in 0 until size) {
            val dy = y - cy
            val rowOff = y * size
            for (x in 0 until size) {
                val dx = x - cx
                val d2 = dx * dx + dy * dy
                if (d2 <= r2) {
                    out[rowOff + x] = 255
                }
            }
        }
        return out
    }

    private fun timeMs(warmup: Int = 5, runs: Int = 10, block: () -> Unit): Double {
        repeat(warmup) { block() }
        val samples = DoubleArray(runs)
        for (i in 0 until runs) {
            val start = System.nanoTime()
            block()
            samples[i] = (System.nanoTime() - start) / 1_000_000.0
        }
        samples.sort()
        return samples[runs / 2] // median avoids GC/JIT outliers
    }

    @Test
    fun benchmarkAndVerifyOutlineDilation() {
        val size = 512
        val cases =
            listOf(
                "sparse_subject_r8" to (makeCircleMask(size, 0.25f) to 8),
                "sparse_subject_r20" to (makeCircleMask(size, 0.25f) to 20),
                "normal_sticker_r8" to (makeCircleMask(size, 0.12f) to 8),
                "normal_sticker_r20" to (makeCircleMask(size, 0.12f) to 20),
            )

        println("=== ALPHA DILATION BENCHMARK (512x512, avg of 5 runs) ===")
        for ((name, pair) in cases) {
            val (mask, radius) = pair
            val baseOut = AlphaDilation.dilateBaseline(mask, size, radius)
            val optOut = AlphaDilation.dilate(mask, size, radius)
            assertArrayEquals("Output mismatch on $name", baseOut, optOut)

            val baseMs = timeMs { AlphaDilation.dilateBaseline(mask, size, radius) }
            val optMs = timeMs { AlphaDilation.dilate(mask, size, radius) }
            val speedup = baseMs / optMs
            println(
                "BENCH %-20s  baseline=%6.2f ms  optimized=%6.2f ms  speedup=%.2fx"
                    .format(name, baseMs, optMs, speedup)
            )
        }
    }
}
