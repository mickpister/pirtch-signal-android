/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediasend.screens.edit.image

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.pirtch.core.ui.compose.FoldablePortraitDayPreview
import org.pirtch.core.ui.compose.FoldablePortraitNightPreview
import org.pirtch.core.ui.compose.IconButtons
import org.pirtch.core.ui.compose.IconButtons.iconToggleButtonColors
import org.pirtch.core.ui.compose.PhonePortraitDayPreview
import org.pirtch.core.ui.compose.PhonePortraitNightPreview
import org.pirtch.core.ui.compose.PirtchIcons
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.pirtch.core.util.next
import org.pirtch.imageeditor.core.model.EditorModel
import org.pirtch.mediasend.EditorState
import org.pirtch.mediasend.R
import org.pirtch.mediasend.screens.edit.ImageController
import org.pirtch.mediasend.screens.edit.MediaEditScreenDialogs
import org.pirtch.mediasend.screens.edit.MediaEditScreenEvents
import org.pirtch.mediasend.screens.edit.MediaEditState
import org.pirtch.mediasend.screens.edit.MediaEditorToolbar
import org.pirtch.mediasend.screens.edit.MediaEditorToolbarButton
import org.pirtch.mediasend.screens.edit.MediaEditorToolbarSharedButtons
import java.util.EnumMap

@Composable
internal fun ImageEditorToolbar(
  imageEditorController: ImageController,
  state: MediaEditState,
  editorState: EditorState.Image,
  onEvent: (MediaEditScreenEvents) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  when {
    imageEditorController.shouldDisplayTextColorBar -> {
      TextModeColorBar(
        imageEditorController = imageEditorController,
        modifier = modifier
      )
    }
    !imageEditorController.isUserInEdit -> {
      ImageEditorNoneStateToolbar(imageEditorController, state, editorState, onEvent, modifier, enabled)
    }
    imageEditorController.mode == ImageController.Mode.CROP -> {
      ImageEditorCropAndResizeToolbar(imageEditorController, modifier, enabled)
    }
    else -> {
      ImageEditorDrawStateToolbar(imageEditorController, onEvent, modifier, enabled)
    }
  }
}

/**
 * Allows user to perform actions while viewing an editable image.
 */
@Composable
private fun ImageEditorNoneStateToolbar(
  imageEditorController: ImageController,
  state: MediaEditState,
  editorState: EditorState.Image,
  onEvent: (MediaEditScreenEvents) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  MediaEditorToolbar(modifier) {
    MediaEditorToolbarButton(
      imageVector = PirtchIcons.CropRotate.imageVector,
      onClick = imageEditorController::beginCropAndRotateEdit,
      enabled = enabled
    )

    MediaEditorToolbarButton(
      imageVector = PirtchIcons.BrushPen.imageVector,
      onClick = imageEditorController::beginDrawEdit,
      enabled = enabled
    )

    MediaEditorToolbarSharedButtons(
      state = state,
      editorState = editorState,
      onEvent = onEvent,
      enabled = enabled
    )
  }
}

@Composable
private fun ImageEditorDrawStateToolbar(
  imageEditorController: ImageController,
  onEvent: (MediaEditScreenEvents) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  MediaEditorToolbar(
    modifier = modifier,
    leading = {
      DiscardButton(imageEditorController, enabled)
    },
    trailing = {
      CommitButton(imageEditorController, enabled)
    }
  ) {
    ImageEditorToggleButton(
      imageVector = PirtchIcons.Draw.imageVector,
      checked = imageEditorController.isUserDrawing,
      enabled = enabled,
      onCheckChanged = {
        if (!imageEditorController.isUserDrawing) {
          imageEditorController.enterDrawMode()
        }
      }
    )

    ImageEditorToggleButton(
      imageVector = PirtchIcons.Text.imageVector,
      checked = imageEditorController.isUserEnteringText,
      enabled = enabled,
      onCheckChanged = {
        if (!imageEditorController.isUserEnteringText) {
          imageEditorController.enterTextMode()
        }
      }
    )

    ImageEditorToggleButton(
      imageVector = PirtchIcons.Sticker.imageVector,
      checked = imageEditorController.isUserInsertingSticker,
      enabled = enabled,
      onCheckChanged = {
        // Unconditional: if a previous pick never delivered a result the mode is still INSERT_STICKER, and gating on it
        // would leave the button dead.
        imageEditorController.enterStickerMode()
        onEvent(MediaEditScreenEvents.StickerClick)
      }
    )

    ImageEditorToggleButton(
      imageVector = PirtchIcons.Blur.imageVector,
      checked = imageEditorController.isUserBlurring,
      enabled = enabled,
      onCheckChanged = {
        if (!imageEditorController.isUserBlurring) {
          imageEditorController.enterBlurMode()
        }
      }
    )
  }
}

@Composable
private fun ImageEditorCropAndResizeToolbar(
  imageEditorController: ImageController,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  MediaEditorToolbar(
    modifier = modifier,
    leading = {
      DiscardButton(imageEditorController, enabled)
    },
    trailing = {
      CommitButton(imageEditorController, enabled)
    }
  ) {
    MediaEditorToolbarButton(
      imageVector = PirtchIcons.CropRotate.imageVector,
      onClick = imageEditorController::rotate,
      enabled = enabled
    )

    MediaEditorToolbarButton(
      imageVector = PirtchIcons.Flip.imageVector,
      onClick = imageEditorController::flip,
      enabled = enabled
    )

    val cropLockImageVector = PirtchIcons.CropLock.imageVector
    val cropUnlockImageVector = PirtchIcons.CropUnlock.imageVector
    val cropLockContentDescription = stringResource(R.string.ImageEditorToolbar__aspect_ratio_locked)
    val cropUnlockContentDescription = stringResource(R.string.ImageEditorToolbar__aspect_ratio_unlocked)

    IconCrossfadeToggleButton(
      enabled = enabled,
      target = if (imageEditorController.isCropAspectRatioLocked) CropLock.LOCKED else CropLock.UNLOCKED,
      setTarget = { target ->
        when (target) {
          CropLock.LOCKED -> imageEditorController.lockCrop()
          CropLock.UNLOCKED -> imageEditorController.unlockCrop()
        }
      },
      targetToImageMap = remember(cropLockImageVector, cropUnlockImageVector) {
        EnumMap<CropLock, ImageVector>(
          CropLock::class.java
        ).apply {
          put(CropLock.LOCKED, cropLockImageVector)
          put(CropLock.UNLOCKED, cropUnlockImageVector)
        }
      },
      targetToContentDescriptionMap = remember(cropLockContentDescription, cropUnlockContentDescription) {
        EnumMap<CropLock, String>(
          CropLock::class.java
        ).apply {
          put(CropLock.LOCKED, cropLockContentDescription)
          put(CropLock.UNLOCKED, cropUnlockContentDescription)
        }
      }
    )
  }
}

@Composable
private fun CommitButton(imageEditorController: ImageController, enabled: Boolean) {
  MediaEditorToolbarButton(
    imageVector = PirtchIcons.Check.imageVector,
    onClick = imageEditorController::commitEdit,
    enabled = enabled,
    colors = IconButtons.iconButtonColors(
      containerColor = MaterialTheme.colorScheme.primaryContainer
    )
  )
}

@Composable
private fun DiscardButton(imageEditorController: ImageController, enabled: Boolean) {
  if (imageEditorController.showDiscardDialog) {
    MediaEditScreenDialogs.DiscardEditsConfirmationDialog(
      onDiscard = imageEditorController::confirmDiscardEdit,
      onDismiss = imageEditorController::dismissDiscardDialog
    )
  }

  MediaEditorToolbarButton(
    imageVector = PirtchIcons.X.imageVector,
    onClick = imageEditorController::requestCancelEdit,
    enabled = enabled,
    colors = IconButtons.iconButtonColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant
    )
  )
}

@Composable
private inline fun <reified E : Enum<E>> IconCrossfadeToggleButton(
  target: E,
  crossinline setTarget: (E) -> Unit,
  targetToImageMap: EnumMap<E, ImageVector>,
  targetToContentDescriptionMap: EnumMap<E, String>,
  enabled: Boolean = true
) {
  IconButtons.IconButton(
    onClick = { setTarget(target.next()) },
    enabled = enabled
  ) {
    Crossfade(target) { enumValue ->
      Icon(
        imageVector = targetToImageMap[enumValue]!!,
        contentDescription = targetToContentDescriptionMap[enumValue],
        modifier = Modifier.size(24.dp)
      )
    }
  }
}

@Composable
private fun ImageEditorToggleButton(
  imageVector: ImageVector,
  checked: Boolean,
  onCheckChanged: (Boolean) -> Unit,
  contentDescription: String? = null,
  enabled: Boolean = true
) {
  IconButtons.IconToggleButton(
    checked = checked,
    onCheckedChange = onCheckChanged,
    enabled = enabled,
    colors = iconToggleButtonColors(
      checkedContentColor = MaterialTheme.colorScheme.onSurface,
      checkedContainerColor = PirtchTheme.colors.colorTransparentInverse2
    )
  ) {
    Icon(imageVector = imageVector, contentDescription = contentDescription, modifier = Modifier.size(24.dp))
  }
}

@PhonePortraitDayPreview
@PhonePortraitNightPreview
@FoldablePortraitDayPreview
@FoldablePortraitNightPreview
@Composable
private fun ImageEditorNoneStateToolbarPreview() {
  Previews.Preview {
    Box(modifier = Modifier.fillMaxSize()) {
      ImageEditorNoneStateToolbar(
        imageEditorController = remember {
          ImageController(EditorModel.create(0))
        },
        state = remember { MediaEditState() },
        editorState = remember { EditorState.Image(EditorModel.create(0)) },
        onEvent = {}
      )
    }
  }
}

@PhonePortraitDayPreview
@PhonePortraitNightPreview
@FoldablePortraitDayPreview
@FoldablePortraitNightPreview
@Composable
private fun ImageEditorDrawStateToolbarPreview() {
  Previews.Preview {
    Box(modifier = Modifier.fillMaxSize()) {
      ImageEditorDrawStateToolbar(
        imageEditorController = remember {
          ImageController(EditorModel.create(0)).apply {
            enterDrawMode()
          }
        },
        onEvent = {}
      )
    }
  }
}

@PhonePortraitDayPreview
@PhonePortraitNightPreview
@FoldablePortraitDayPreview
@FoldablePortraitNightPreview
@Composable
private fun ImageEditorCropAndResizeToolbarPreview() {
  Previews.Preview {
    Box(modifier = Modifier.fillMaxSize()) {
      ImageEditorCropAndResizeToolbar(
        imageEditorController = remember {
          ImageController(EditorModel.create(0)).apply {
            enterCropMode()
          }
        }
      )
    }
  }
}

private enum class CropLock {
  LOCKED, UNLOCKED
}
