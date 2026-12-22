package com.sky.wallapp

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.google.firebase.analytics.FirebaseAnalytics

/** Quick Settings tile "Next wallpaper": swipe down, tap, and the wallpaper changes. */
class NextWallpaperTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        // An action, not a switch: always tappable, never shown as "on"
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        AutoWallpaperManager.runNow(applicationContext)
        AnalyticsTracker(FirebaseAnalytics.getInstance(this)).logEvent("tile_next_wallpaper")
        Toast.makeText(applicationContext, R.string.auto_wallpaper_changing, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Android 13+ can add the tile for the visitor; before that they drag it in themselves. */
        val canRequest: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun request(context: Context, onAdded: () -> Unit) {
            context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                ComponentName(context, NextWallpaperTile::class.java),
                context.getString(R.string.tile_next_wallpaper),
                Icon.createWithResource(context, R.drawable.ic_wallpaper_white_24dp),
                context.mainExecutor
            ) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                    result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                ) onAdded()
            }
        }
    }
}
