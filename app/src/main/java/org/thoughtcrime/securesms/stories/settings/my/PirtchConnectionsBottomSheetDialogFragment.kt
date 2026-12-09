package org.thoughtcrime.securesms.stories.settings.my

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.pirtch.core.ui.FixedRoundedCornerBottomSheetDialogFragment
import org.pirtch.core.ui.util.SpanUtil
import org.thoughtcrime.securesms.R

class PirtchConnectionsBottomSheetDialogFragment : FixedRoundedCornerBottomSheetDialogFragment() {

  override val peekHeightPercentage: Float = 1f

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
    val view = inflater.inflate(R.layout.stories_pirtch_connection_bottom_sheet, container, false)
    view.findViewById<TextView>(R.id.text_1).text = SpanUtil.boldSubstring(getString(R.string.PirtchConnectionsBottomSheet__pirtch_connections_are_people), getString(R.string.PirtchConnectionsBottomSheet___pirtch_connections))
    return view
  }
}
