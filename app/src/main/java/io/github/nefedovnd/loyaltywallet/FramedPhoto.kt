package io.github.nefedovnd.loyaltywallet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val frameSaver = listSaver<PhotoFrame, Float>(
    save = { listOf(it.zoom, it.offsetX, it.offsetY) },
    restore = { PhotoFrame(it[0], it[1], it[2]) },
)

@Composable
internal fun FramedPhoto(
    store: WalletStore, file: String, maxSide: Int, label: String, frame: PhotoFrame, modifier: Modifier,
) {
    val photo by storeImageBitmap(store, file, maxSide)
    photo?.let { FramedBitmap(it, label, frame, modifier) }
}

@Composable
internal fun PhotoFrameDialog(
    store: WalletStore, file: String, label: String, initial: PhotoFrame,
    dismiss: () -> Unit, replace: () -> Unit, apply: (PhotoFrame) -> Unit,
) {
    var frame by rememberSaveable(file, stateSaver = frameSaver) { mutableStateOf(initial) }
    val photo by storeImageBitmap(store, file, 1800)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(label) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(CardImageRatio).clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    photo?.let { bitmap ->
                        FramedBitmap(bitmap, "Предпросмотр кадра", frame,
                            Modifier.fillMaxSize().pointerInput(bitmap) {
                                detectTransformGestures { center, pan, zoom, _ ->
                                    val geometry = PhotoGeometry(bitmap.width, bitmap.height, size.width.toFloat(), size.height.toFloat())
                                    frame = geometry.transform(frame, frame.zoom * zoom, pan.x, pan.y, center.x, center.y)
                                }
                            },
                        )
                    }
                }
                photo?.let { bitmap ->
                    val geometry = PhotoGeometry(bitmap.width, bitmap.height, CardImageRatio, 1f)
                    val zoom = frame.zoom.coerceIn(geometry.minZoom, MaxPhotoZoom)
                    val slider = rememberSliderState(value = zoom, trackRange = geometry.minZoom..MaxPhotoZoom)
                    SideEffect { slider.value = zoom }
                    Text("Масштаб ${(zoom * 100).roundToInt()}%")
                    Slider(
                        state = slider,
                        onValueChange = { value ->
                            slider.value = value
                            frame = frame.copy(zoom = value)
                        },
                        modifier = Modifier.semantics { contentDescription = "Масштаб изображения" },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { frame = PhotoFrame() }) { Text("Заполнить") }
                        TextButton(onClick = { frame = PhotoFrame(zoom = geometry.fitZoom) }) { Text("Вписать") }
                    }
                }
                TextButton(onClick = replace) { Text("Заменить фото") }
            }
        },
        confirmButton = { Button(onClick = { apply(frame) }, enabled = photo != null) { Text("Применить") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun FramedBitmap(bitmap: ImageBitmap, label: String, frame: PhotoFrame, modifier: Modifier) {
    Canvas(modifier.clipToBounds().semantics { contentDescription = label }) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val placement = PhotoGeometry(bitmap.width, bitmap.height, size.width, size.height).place(frame)
        val x = placement.left.roundToInt()
        val y = placement.top.roundToInt()
        val width = (placement.left + placement.width).roundToInt() - x
        val height = (placement.top + placement.height).roundToInt() - y
        drawImage(
            bitmap, dstOffset = IntOffset(x, y), dstSize = IntSize(width.coerceAtLeast(1), height.coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
    }
}
