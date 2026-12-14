package com.kinecalm.app

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

object Prefs {
    private const val NAME = "kinecalm_prefs"

    const val KEY_ENABLED = "enabled"
    const val KEY_MODE = "mode"
    const val KEY_OVERLAY_FAILED = "overlay_failed"
    const val KEY_TICK = "tick"
    const val KEY_SENS = "sensitivity"   // 0..100
    const val KEY_SHOCK = "shock"        // 0..100
    const val KEY_SIZE = "size"          // 0..6
    const val KEY_DENSITY = "density"    // 0..100

    const val MODE_AUTO = 0      // Appear on top, cadangan Aksesibilitas
    const val MODE_OVERLAY = 1   // hanya Appear on top
    const val MODE_A11Y = 2      // hanya Aksesibilitas

    const val DEFAULT_SENS = 33
    const val DEFAULT_SHOCK = 50
    const val DEFAULT_SIZE = 2
    const val DEFAULT_DENSITY = 50

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** Memicu semua listener (service) untuk menghitung ulang kondisi. */
    fun poke(ctx: Context) {
        of(ctx).edit().putLong(KEY_TICK, System.nanoTime()).apply()
    }

    fun enabled(sp: SharedPreferences) = sp.getBoolean(KEY_ENABLED, false)
    fun mode(sp: SharedPreferences) = sp.getInt(KEY_MODE, MODE_AUTO)
    fun overlayFailed(sp: SharedPreferences) = sp.getBoolean(KEY_OVERLAY_FAILED, false)

    /** Apakah OverlayService (Appear on top) seharusnya aktif sekarang. */
    fun wantOverlay(ctx: Context): Boolean {
        val p = of(ctx)
        val m = mode(p)
        if (!enabled(p) || m == MODE_A11Y) return false
        if (!Settings.canDrawOverlays(ctx)) return false
        return !(m == MODE_AUTO && overlayFailed(p))
    }

    /** Apakah layanan Aksesibilitas seharusnya menggambar sekarang (cadangan). */
    fun wantA11y(ctx: Context): Boolean {
        val p = of(ctx)
        if (!enabled(p)) return false
        return when (mode(p)) {
            MODE_A11Y -> true
            MODE_AUTO -> !Settings.canDrawOverlays(ctx) || overlayFailed(p)
            else -> false
        }
    }

    /** 0..100 -> 0.5x .. 2.0x */
    fun sensitivityFactor(sp: SharedPreferences): Float =
        0.5f + sp.getInt(KEY_SENS, DEFAULT_SENS) / 100f * 1.5f

    /** Ambang kejut (m/s²): makin peka makin kecil. 0..100 -> 2.5 .. 0.5 */
    fun shockThreshold(sp: SharedPreferences): Float =
        2.5f - sp.getInt(KEY_SHOCK, DEFAULT_SHOCK) / 100f * 2.0f

    /** 0..6 -> radius dasar 2..8 dp */
    fun dotRadiusDp(sp: SharedPreferences): Float =
        2f + sp.getInt(KEY_SIZE, DEFAULT_SIZE)

    /** 0..100 -> pengali jarak antar titik 1.4 (jarang) .. 0.6 (rapat) */
    fun spacingScale(sp: SharedPreferences): Float =
        1.4f - sp.getInt(KEY_DENSITY, DEFAULT_DENSITY) / 100f * 0.8f
}
