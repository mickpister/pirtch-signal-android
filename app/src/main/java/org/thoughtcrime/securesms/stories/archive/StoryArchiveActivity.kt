package org.thoughtcrime.securesms.stories.archive

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity

class StoryArchiveActivity : PassphraseRequiredActivity() {

  companion object {
    fun createIntent(context: Context): Intent {
      return Intent(context, StoryArchiveActivity::class.java)
    }
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)

    setContent {
      PirtchTheme {
        StoryArchiveScreen(
          onNavigationClick = { onBackPressedDispatcher.onBackPressed() }
        )
      }
    }
  }
}
