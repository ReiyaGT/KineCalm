package com.kinecalm.app

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val NAME = "kinecalm_prefs"
    const val KEY_ENABLED = "enabled"
    const val KEY_SENS = "sensitivity"   // 0..100
    const val KEY_SIZE = "size"          // 0..8

    const val DEFAULT_SENS = 33
    const val DEFAULT_SIZE = 2

    fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 0..100 -> faktor 0.5x .. 2.0x */
    fun sensitivityFactor(sp: SharedPreferences): Float =
        0.5f + sp.getInt(KEY_SENS, DEFAULT_SENS) / 100f * 1.5f

    /** 0..8 -> radius 3..11 dp */
    fun dotRadiusDp(sp: SharedPreferences): Float =
        3f + sp.getInt(KEY_SIZE, DEFAULT_SIZE)
}
