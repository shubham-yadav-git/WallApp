package com.sky.wallapp

import android.view.LayoutInflater
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.firebase.analytics.FirebaseAnalytics

/** Auto wallpaper settings: where wallpapers come from, which screens, and day & night. */
object AutoWallpaperSheet {

    fun show(activity: AppCompatActivity, onSaved: () -> Unit) {
        val dialog = BottomSheetDialog(activity)
        val view = LayoutInflater.from(activity).inflate(R.layout.sheet_auto_wallpaper, null)
        dialog.setContentView(view)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val wasEnabled = AutoWallpaperManager.isEnabled(activity)
        val saved = AutoWallpaperManager.settings(activity)
        val sources = view.findViewById<RadioGroup>(R.id.source_group)
        val targets = view.findViewById<RadioGroup>(R.id.target_group)
        val dayNight = view.findViewById<MaterialSwitch>(R.id.switch_day_night)
        val save = view.findViewById<MaterialButton>(R.id.btn_save)

        // Preselect a source that has something in it
        val source = AutoWallpaperPicker.effectiveSource(
            saved.source,
            hasFavorites = SavedRepository.state.value.favorites.isNotEmpty(),
            hasInterests = Interests.selected(activity).isNotEmpty()
        )
        sources.check(
            when (source) {
                AutoSource.FAVORITES -> R.id.source_favorites
                AutoSource.INTERESTS -> R.id.source_interests
                AutoSource.POPULAR -> R.id.source_popular
            }
        )
        targets.check(
            when (saved.target) {
                AutoWallpaperManager.Target.HOME -> R.id.target_home
                AutoWallpaperManager.Target.LOCK -> R.id.target_lock
                AutoWallpaperManager.Target.BOTH -> R.id.target_both
            }
        )
        dayNight.isChecked = saved.dayNight
        save.setText(if (wasEnabled) R.string.auto_wallpaper_save else R.string.auto_wallpaper_turn_on)

        save.setOnClickListener {
            val settings = AutoWallpaperManager.Settings(
                source = when (sources.checkedRadioButtonId) {
                    R.id.source_interests -> AutoSource.INTERESTS
                    R.id.source_popular -> AutoSource.POPULAR
                    else -> AutoSource.FAVORITES
                },
                target = when (targets.checkedRadioButtonId) {
                    R.id.target_lock -> AutoWallpaperManager.Target.LOCK
                    R.id.target_both -> AutoWallpaperManager.Target.BOTH
                    else -> AutoWallpaperManager.Target.HOME
                },
                dayNight = dayNight.isChecked
            )
            AutoWallpaperManager.enable(activity, settings)
            AnalyticsTracker(FirebaseAnalytics.getInstance(activity)).logEvent(
                if (wasEnabled) "auto_wallpaper_changed" else "auto_wallpaper_enabled",
                mapOf(
                    "source" to settings.source.name.lowercase(),
                    "target" to settings.target.name.lowercase(),
                    "day_night" to settings.dayNight.toString()
                )
            )
            dialog.dismiss()
            onSaved()
        }
        dialog.show()
    }
}
