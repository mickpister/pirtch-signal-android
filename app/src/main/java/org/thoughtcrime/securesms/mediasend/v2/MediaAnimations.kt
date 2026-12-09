package org.thoughtcrime.securesms.mediasend.v2

import android.view.animation.Interpolator
import org.pirtch.core.ui.view.createDefaultCubicBezierInterpolator

object MediaAnimations {
  /**
   * Fast-In-Extra-Slow-Out Interpolator
   */
  @JvmStatic
  val interpolator: Interpolator = createDefaultCubicBezierInterpolator()
}
