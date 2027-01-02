package com.example.backupsync

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

object AppThemePalette {
    private data class Palette(val background: Int, val surface: Int, val accent: Int, val hero: Int)
    private val palettes = listOf(
        Palette(Color.rgb(241, 247, 255), Color.WHITE, Color.rgb(0, 119, 182), Color.rgb(0, 83, 145)),
        Palette(Color.rgb(239, 249, 245), Color.WHITE, Color.rgb(0, 137, 105), Color.rgb(0, 92, 75)),
        Palette(Color.rgb(247, 243, 255), Color.WHITE, Color.rgb(112, 72, 190), Color.rgb(73, 47, 135)),
        Palette(Color.rgb(255, 246, 239), Color.WHITE, Color.rgb(214, 91, 48), Color.rgb(151, 59, 35)),
        Palette(Color.rgb(239, 248, 249), Color.WHITE, Color.rgb(0, 137, 145), Color.rgb(0, 83, 104)),
        Palette(Color.rgb(238, 241, 250), Color.WHITE, Color.rgb(49, 64, 112), Color.rgb(29, 42, 78))
    )

    fun apply(activity: Activity, root: View) {
        val prefs = activity.getSharedPreferences(SettingsActivity.STORAGE_PREFS, Activity.MODE_PRIVATE)
        val index = prefs.getInt(SettingsActivity.KEY_PALETTE, 0).coerceIn(palettes.indices)
        val palette = palettes[index]
        root.setBackgroundColor(palette.background)
        activity.window.statusBarColor = palette.hero
        activity.window.navigationBarColor = palette.background
        fun tint(view: View) {
            when (view) {
                is MaterialCardView -> if (view.tag != "palette_keep") view.setCardBackgroundColor(palette.surface)
                is MaterialButton -> view.iconTint = ColorStateList.valueOf(palette.accent)
                is ImageView -> if (view.tag == "palette_icon") view.imageTintList = ColorStateList.valueOf(palette.accent)
                is ScrollView -> view.setBackgroundColor(palette.background)
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) tint(view.getChildAt(i))
            }
        }
        tint(root)
        listOf(R.id.exportTile, R.id.photoTile, R.id.videoTile, R.id.audioTile, R.id.cloudTile, R.id.appsTile).forEach { id ->
            activity.findViewById<View>(id)?.backgroundTintList =
                ColorStateList.valueOf(Color.argb(28, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent)))
        }
    }
}
