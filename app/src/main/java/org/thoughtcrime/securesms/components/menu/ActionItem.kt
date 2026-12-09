package org.thoughtcrime.securesms.components.menu

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import org.pirtch.core.ui.R as CoreUiR

/**
 * Represents an action to be rendered via [PirtchContextMenu] or [PirtchBottomActionBar]
 */
data class ActionItem @JvmOverloads constructor(
  @DrawableRes val iconRes: Int,
  val title: CharSequence,
  @ColorRes val tintRes: Int = CoreUiR.color.pirtch_colorOnSurface,
  val action: Runnable
)
