package com.example.audio.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.example.model.DeviceCapabilities
import java.io.File
import kotlin.math.roundToInt

/**
 * Inspects real hardware RAM, CPU ABI, and ARMv8.2 dot-product (asimddp) support
 * to gate Tier 2 Heavy Noise (MossFormer2 INT8) safely on >= 3.5 GiB & arm64-v8a devices.
 */
class DeviceCapabilityChecker(private val context: Context) {

    companion object {
        const val MIN_TIER2_RAM_BYTES: Long = 3_758_096_384L // 3.5 GiB
        const val FOUR_GIB_BYTES: Long = 4_294_967_296L
    }

    fun inspect(): DeviceCapabilities {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRam = memInfo.totalMem.takeIf { it > 0L } ?: 2_147_483_648L
        val totalRamGb = (totalRam.toDouble() / (1024.0 * 1024.0 * 1024.0)).roundToInt().coerceAtLeast(1)

        val abis = Build.SUPPORTED_ABIS ?: emptyArray()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val hasAsimddp = detectAsimddpFlag()

        val isTier2Eligible = totalRam >= MIN_TIER2_RAM_BYTES && isArm64
        val recommendedWorkers = when {
            totalRam >= FOUR_GIB_BYTES && Runtime.getRuntime().availableProcessors() >= 6 -> 4
            totalRam >= MIN_TIER2_RAM_BYTES -> 2
            else -> 1
        }

        return DeviceCapabilities(
            totalRamBytes = totalRam,
            totalRamGb = totalRamGb,
            primaryAbi = primaryAbi,
            isArm64 = isArm64,
            hasAsimddp = hasAsimddp,
            isTier2Eligible = isTier2Eligible,
            recommendedWorkers = recommendedWorkers,
        )
    }

    private fun detectAsimddpFlag(): Boolean {
        return try {
            val cpuInfo = File("/proc/cpuinfo")
            if (!cpuInfo.exists() || !cpuInfo.canRead()) return false
            cpuInfo.useLines { lines ->
                lines.any { line ->
                    line.startsWith("Features", ignoreCase = true) &&
                        line.contains("asimddp", ignoreCase = true)
                }
            }
        } catch (_: Throwable) {
            false
        }
    }
}
