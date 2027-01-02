package com.example.backupsync

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

object AppThemePalette {
    private data class Palette(val background: Int, val surface: Int, val accent: Int, val hero: Int, val text: Int, val secondary: Int)
    private val palettes = listOf(
        Palette(Color.rgb(241, 247, 255), Color.WHITE, Color.rgb(0, 119, 182), Color.rgb(0, 83, 145), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125)),
        Palette(Color.rgb(239, 249, 245), Color.WHITE, Color.rgb(0, 137, 105), Color.rgb(0, 92, 75), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125)),
        Palette(Color.rgb(247, 243, 255), Color.WHITE, Color.rgb(112, 72, 190), Color.rgb(73, 47, 135), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125)),
        Palette(Color.rgb(255, 246, 239), Color.WHITE, Color.rgb(214, 91, 48), Color.rgb(151, 59, 35), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125)),
        Palette(Color.rgb(239, 248, 249), Color.WHITE, Color.rgb(0, 137, 145), Color.rgb(0, 83, 104), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125)),
        Palette(Color.rgb(238, 241, 250), Color.WHITE, Color.rgb(49, 64, 112), Color.rgb(29, 42, 78), Color.rgb(20, 34, 56), Color.rgb(83, 101, 125))
    )

    fun apply(activity: Activity, root: View) {
        val prefs = activity.getSharedPreferences(SettingsActivity.STORAGE_PREFS, Activity.MODE_PRIVATE)
        val index = prefs.getInt(SettingsActivity.KEY_PALETTE, 0).coerceIn(palettes.indices)
        val isDark = (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val selectedPalette = palettes[index]
        val darkAccent = Color.rgb(
            (Color.red(selectedPalette.accent) + 255) / 2,
            (Color.green(selectedPalette.accent) + 255) / 2,
            (Color.blue(selectedPalette.accent) + 255) / 2
        )
        val palette = if (isDark) Palette(
            Color.rgb(13, 22, 38), Color.rgb(25, 37, 56), darkAccent,
            Color.rgb(20, 45, 78), Color.rgb(244, 248, 255), Color.rgb(177, 194, 215)
        ) else selectedPalette
        root.setBackgroundColor(palette.background)
        activity.window.statusBarColor = palette.hero
        activity.window.navigationBarColor = palette.background
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = if (isDark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        fun tint(view: View) {
            when (view) {
                is MaterialCardView -> if (view.tag != "palette_keep") view.setCardBackgroundColor(palette.surface)
                is MaterialButton -> {
                    view.iconTint = ColorStateList.valueOf(palette.accent)
                    view.setTextColor(palette.text)
                    view.backgroundTintList = ColorStateList.valueOf(palette.surface)
                    view.rippleColor = ColorStateList.valueOf(Color.argb(35, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent)))
                }
                is TextView -> if (view.tag != "palette_keep_text") view.setTextColor(if (view.textSize <= 13f) palette.secondary else palette.text)
                is ImageView -> if (view.tag == "palette_icon") view.imageTintList = ColorStateList.valueOf(palette.accent)
                is ScrollView -> view.setBackgroundColor(palette.background)
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) tint(view.getChildAt(i))
            }
        }
        tint(root)
        listOf(R.id.exportTile, R.id.photoTile, R.id.videoTile, R.id.audioTile, R.id.cloudTile, R.id.appsTile, R.id.filesTile).forEach { id ->
            activity.findViewById<View>(id)?.backgroundTintList =
                ColorStateList.valueOf(Color.argb(28, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent)))
        }
    }
}
