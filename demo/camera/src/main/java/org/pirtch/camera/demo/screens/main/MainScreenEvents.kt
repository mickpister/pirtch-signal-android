package org.pirtch.camera.demo.screens.main

import android.content.Context
import android.graphics.Bitmap

sealed interface MainScreenEvents {
  data class SavePhoto(val context: Context, val bitmap: Bitmap) : MainScreenEvents

  data class VideoSaved(val result: org.pirtch.camera.VideoCaptureResult) : MainScreenEvents

  data object ClearSaveStatus : MainScreenEvents
}
