package com.aaryan.odiachat.skills

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.aaryan.odiachat.providers.Skill
import com.aaryan.odiachat.providers.SkillResult
import com.aaryan.odiachat.settings.SettingsRepository
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * "What do you see?" Takes one photo with CameraX and hands it to the LLM, which describes it.
 *
 * Android only allows the camera while the app is visible, so this works when Aaryan is on
 * screen (the camera is opened just for the snapshot, then closed again). [onPhoto] lets the
 * app show the picture in the conversation.
 */
class CameraSkill(
  private val context: Context,
  private val settings: SettingsRepository,
  private val onPhoto: (jpeg: ByteArray) -> Unit,
) : Skill {
  override val name = "take_photo"
  override val description =
    "Your eyes: takes a photo with the device camera and shows it to you. ALWAYS call this " +
      "when the user asks what you see, what is in front of you, who is here, to look at / " +
      "read / identify something, or anything that needs vision. Never guess what is visible " +
      "without calling it."
  override val parameters = schema()

  override suspend fun run(args: JSONObject): String = runForResult(args).text

  override suspend fun runForResult(args: JSONObject): SkillResult {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
      return SkillResult("Error: camera permission not granted. Ask the user to allow the camera for this app.")
    }
    if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
      return SkillResult("Error: the camera only works while the app is on screen.")
    }
    val jpeg = withTimeout(15_000) { capture() }
    onPhoto(jpeg)
    return SkillResult("Here is the photo from the camera.", jpeg)
  }

  /** Open the camera, take one picture, close the camera again. */
  private suspend fun capture(): ByteArray = withContext(Dispatchers.Main) {
    val future = ProcessCameraProvider.getInstance(context)
    val provider = suspendCancellableCoroutine { cont -> // wait for CameraX to be ready
      future.addListener({ cont.resume(future.get()) }, ContextCompat.getMainExecutor(context))
    }
    val imageCapture = ImageCapture.Builder()
      .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
      .build()
    val selector = chooseCamera(provider)
    try {
      // Bound to the whole app's lifecycle, so it's only usable while the app is visible.
      provider.bindToLifecycle(ProcessLifecycleOwner.get(), selector, imageCapture)
      val image = suspendCancellableCoroutine { cont ->
        imageCapture.takePicture(
          ContextCompat.getMainExecutor(context),
          object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
            override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
          },
        )
      }
      withContext(Dispatchers.Default) { toSmallJpeg(image) }
    } finally {
      provider.unbind(imageCapture)
    }
  }

  /** Front or back camera as chosen in Settings, falling back to whichever exists. */
  private fun chooseCamera(provider: ProcessCameraProvider): CameraSelector {
    val wanted = if (settings.settings.value.camera == "Back") CameraSelector.DEFAULT_BACK_CAMERA
    else CameraSelector.DEFAULT_FRONT_CAMERA
    val other = if (wanted == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA
    else CameraSelector.DEFAULT_BACK_CAMERA
    return when {
      provider.hasCamera(wanted) -> wanted
      provider.hasCamera(other) -> other
      else -> error("No camera found on this device.")
    }
  }

  /** Upright JPEG, at most 1024 px on the long side (plenty for the LLM, small to upload). */
  private fun toSmallJpeg(image: ImageProxy): ByteArray {
    val rotation = image.imageInfo.rotationDegrees
    val full = image.use { it.toBitmap() }
    val scale = minOf(1f, 1024f / maxOf(full.width, full.height))
    val matrix = Matrix().apply {
      postScale(scale, scale)
      postRotate(rotation.toFloat())
    }
    val small = Bitmap.createBitmap(full, 0, 0, full.width, full.height, matrix, true)
    return ByteArrayOutputStream().use { out ->
      small.compress(Bitmap.CompressFormat.JPEG, 80, out)
      out.toByteArray()
    }
  }
}
