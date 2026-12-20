package com.mediawidget.app.widget

import android.content.res.ColorStateList
import android.os.Build
import android.widget.RemoteViews
import com.mediawidget.app.R
import com.mediawidget.app.appearance.WidgetPalette
import com.mediawidget.app.appearance.alphaOf
import com.mediawidget.app.appearance.opaqueTintColor

/**
 * Applies the resolved widget palette to a [RemoteViews] using only stable update actions.
 *
 * Colored surfaces are white shape drawables behind ImageViews. On every API level (24+) they are
 * tinted with an **opaque** `setColorFilter` (alpha 0xFF) plus `setImageAlpha` for transparency:
 * `setColorFilter(int)` uses `PorterDuff SRC_ATOP`, where a transparent filter color is a no-op that
 * leaves the white shape unchanged, while an opaque filter color replaces it exactly and
 * `setImageAlpha` then applies the card/control alpha. This gives exact color + alpha without
 * needing API 31 color-list APIs. Text colors use `setTextColor` with full ARGB. Progress tint APIs
 * run on API 31+; older APIs use the bitmap-backed `progress_img` fallback applied by
 * [MediaWidgetRenderer].
 */
internal object RemoteViewsPalette {
  /** 12% of 255: prev/next circle background alpha. */
  const val CONTROL_BG_ALPHA = 31
  /** 16% of 255: progress track alpha. */
  const val PROGRESS_TRACK_ALPHA = 41

  fun apply(rv: RemoteViews, palette: WidgetPalette, sdkInt: Int) {
    // setColorFilter uses SRC_ATOP, so tint colors must carry an opaque alpha (alpha 0 is a no-op
    // that leaves white shapes white). Opacity is applied afterwards via setImageAlpha.
    val titleRgb = opaqueTintColor(palette.titleArgb)
    val secondaryRgb = opaqueTintColor(palette.secondaryArgb)
    val accentRgb = opaqueTintColor(palette.accentArgb)
    val onAccentRgb = opaqueTintColor(palette.onAccentArgb)
    val artRgb = opaqueTintColor(palette.artPlaceholderArgb)
    val cardRgb = opaqueTintColor(palette.cardArgb)
    val cardAlpha = alphaOf(palette.cardArgb)

    // Card background (color + opacity) on the white rounded card shape.
    rv.setInt(R.id.card_bg, "setColorFilter", cardRgb)
    rv.setInt(R.id.card_bg, "setImageAlpha", cardAlpha)

    // Text colors: title, artist, clock, placeholder copy.
    setTextColor(rv, R.id.track_title, palette.titleArgb)
    setTextColor(rv, R.id.track_artist, palette.secondaryArgb)
    setTextColor(rv, R.id.clock_elapsed, palette.secondaryArgb)
    setTextColor(rv, R.id.clock_total, palette.secondaryArgb)
    setTextColor(rv, R.id.placeholder_title, palette.titleArgb)
    setTextColor(rv, R.id.placeholder_body, palette.secondaryArgb)

    // Placeholder art tile fill and music-note icons.
    rv.setInt(R.id.art_bg, "setColorFilter", artRgb)
    rv.setInt(R.id.art_bg, "setImageAlpha", 255)
    rv.setInt(R.id.placeholder_art_bg, "setColorFilter", artRgb)
    rv.setInt(R.id.placeholder_art_bg, "setImageAlpha", 255)
    rv.setInt(R.id.art_placeholder, "setColorFilter", secondaryRgb)
    rv.setInt(R.id.placeholder_icon, "setColorFilter", secondaryRgb)

    // Prev/next buttons: circle background title at 12% alpha, glyph follows the text color.
    rv.setInt(R.id.prev_bg, "setColorFilter", titleRgb)
    rv.setInt(R.id.prev_bg, "setImageAlpha", CONTROL_BG_ALPHA)
    rv.setInt(R.id.next_bg, "setColorFilter", titleRgb)
    rv.setInt(R.id.next_bg, "setImageAlpha", CONTROL_BG_ALPHA)
    rv.setInt(R.id.prev_icon, "setColorFilter", titleRgb)
    rv.setInt(R.id.next_icon, "setColorFilter", titleRgb)

    // Play/pause: one solid opaque accent circle with no ring/halo; glyph uses auto ink.
    rv.setInt(R.id.play_bg, "setColorFilter", accentRgb)
    rv.setInt(R.id.play_bg, "setImageAlpha", 255)
    rv.setInt(R.id.play_icon, "setColorFilter", onAccentRgb)

    // Progress bar tinting on API 31+. API 24-30 uses the progress_img bitmap fallback.
    if (sdkInt >= Build.VERSION_CODES.S) {
      rv.setColorStateList(
        R.id.progress_bar,
        "setProgressTintList",
        ColorStateList.valueOf(palette.accentArgb),
      )
      rv.setColorStateList(
        R.id.progress_bar,
        "setProgressBackgroundTintList",
        ColorStateList.valueOf(palette.trackArgb),
      )
    }
  }

  private fun setTextColor(rv: RemoteViews, viewId: Int, argb: Int) {
    rv.setInt(viewId, "setTextColor", argb)
  }
}
