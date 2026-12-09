package org.thoughtcrime.securesms.messages

import org.pirtch.core.util.Base64
import org.thoughtcrime.securesms.database.model.databaseprotos.StoryTextPost
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.whispersystems.pirtchservice.api.messages.PirtchServicePreview
import org.whispersystems.pirtchservice.api.messages.PirtchServiceTextAttachment
import java.io.IOException
import java.util.Optional
import kotlin.math.roundToInt

object StorySendUtil {
  @JvmStatic
  @Throws(IOException::class)
  fun deserializeBodyToStoryTextAttachment(message: OutgoingMessage, getPreviewsFor: (OutgoingMessage) -> List<PirtchServicePreview>): PirtchServiceTextAttachment {
    val storyTextPost = StoryTextPost.ADAPTER.decode(Base64.decode(message.body))
    val preview = if (message.linkPreviews.isEmpty()) {
      Optional.empty()
    } else {
      Optional.of(getPreviewsFor(message)[0])
    }

    return if (storyTextPost.background!!.linearGradient != null) {
      PirtchServiceTextAttachment.forGradientBackground(
        Optional.ofNullable(storyTextPost.body),
        Optional.ofNullable(getStyle(storyTextPost.style)),
        Optional.of(storyTextPost.textForegroundColor),
        Optional.of(storyTextPost.textBackgroundColor),
        preview,
        PirtchServiceTextAttachment.Gradient(
          Optional.of(storyTextPost.background.linearGradient!!.rotation.roundToInt()),
          ArrayList(storyTextPost.background.linearGradient.colors),
          ArrayList(storyTextPost.background.linearGradient.positions)
        )
      )
    } else {
      PirtchServiceTextAttachment.forSolidBackground(
        Optional.ofNullable(storyTextPost.body),
        Optional.ofNullable(getStyle(storyTextPost.style)),
        Optional.of(storyTextPost.textForegroundColor),
        Optional.of(storyTextPost.textBackgroundColor),
        preview,
        storyTextPost.background.singleColor!!.color
      )
    }
  }

  private fun getStyle(style: StoryTextPost.Style): PirtchServiceTextAttachment.Style {
    return when (style) {
      StoryTextPost.Style.REGULAR -> PirtchServiceTextAttachment.Style.REGULAR
      StoryTextPost.Style.BOLD -> PirtchServiceTextAttachment.Style.BOLD
      StoryTextPost.Style.SERIF -> PirtchServiceTextAttachment.Style.SERIF
      StoryTextPost.Style.SCRIPT -> PirtchServiceTextAttachment.Style.SCRIPT
      StoryTextPost.Style.CONDENSED -> PirtchServiceTextAttachment.Style.CONDENSED
      else -> PirtchServiceTextAttachment.Style.DEFAULT
    }
  }
}
