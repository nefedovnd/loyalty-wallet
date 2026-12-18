package io.github.nefedovnd.loyaltywallet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WalletBrand() {
    val accent = if (LocalWalletPalette.current == ThemePalette.BLUE) MaterialTheme.colorScheme.primary else Color(0xFF644999)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { WalletMark(Modifier.size(21.dp), MaterialTheme.colorScheme.onPrimary, accent) }
        Spacer(Modifier.width(10.dp))
        Text("Карман", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun WalletMark(modifier: Modifier, color: Color, accent: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        rotate(-15f, Offset(w / 2, h / 2)) {
            drawRoundRect(color.copy(alpha = .7f), Offset(w * .12f, h * .12f), Size(w * .72f, h * .49f), CornerRadius(w * .10f))
        }
        drawRoundRect(color, Offset(w * .10f, h * .33f), Size(w * .82f, h * .55f), CornerRadius(w * .10f))
        drawRoundRect(accent, Offset(w * .24f, h * .53f), Size(w * .53f, h * .06f), CornerRadius(w * .02f))
        drawRoundRect(accent, Offset(w * .24f, h * .67f), Size(w * .30f, h * .06f), CornerRadius(w * .02f))
    }
}

@Composable
internal fun CardStackArtwork(modifier: Modifier) {
    val blue = LocalWalletPalette.current == ThemePalette.BLUE
    val backCard = if (blue) Color(0xFFD5E4FD) else Color(0xFFBDEDD8)
    val backAccent = if (blue) Color(0xFF83A4D7) else Color(0xFF79AF9A)
    val frontCard = if (blue) Color(0xFFD7E3FF) else Color(0xFFEFE5FF)
    val frontShadow = if (blue) Color(0xFF1F4175) else Color(0xFF51377D)
    val frontChip = if (blue) Color(0xFFA8C7FA) else Color(0xFFD4C2F3)
    val frontAccent = if (blue) Color(0xFF24599B) else Color(0xFF796399)
    val frontDetail = if (blue) Color(0xFF8DA8D3) else Color(0xFFB3A2D3)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val curve = CornerRadius(w * .07f)
        val center = Offset(w * .52f, h * .5f)
        drawCircle(Color(0x24FFFFFF), h * .32f, Offset(w * .76f, h * .36f))
        drawCircle(if (blue) backCard else Color(0xD5BFEDD9), w * .021f, Offset(w * .21f, h * .23f))
        drawCircle(if (blue) frontChip else Color(0xFFEACDFF), w * .019f, Offset(w * .82f, h * .72f))
        rotate(-15f, center) {
            drawRoundRect(backCard, Offset(w * .22f, h * .19f), Size(w * .51f, h * .45f), curve)
            drawRoundRect(backAccent, Offset(w * .28f, h * .29f), Size(w * .38f, h * .035f), CornerRadius(8f))
        }
        rotate(11f, center) {
            drawRoundRect(frontShadow, Offset(w * .27f, h * .31f), Size(w * .53f, h * .47f), curve)
            drawRoundRect(frontCard, Offset(w * .25f, h * .28f), Size(w * .53f, h * .47f), curve)
            drawRoundRect(frontChip, Offset(w * .30f, h * .38f), Size(w * .13f, h * .10f), CornerRadius(w * .025f))
            drawRoundRect(frontAccent, Offset(w * .31f, h * .56f), Size(w * .36f, h * .027f), CornerRadius(7f))
            drawRoundRect(frontDetail, Offset(w * .31f, h * .63f), Size(w * .20f, h * .021f), CornerRadius(7f))
        }
    }
}

@Composable
internal fun CardArt(card: WalletCard, store: WalletStore, modifier: Modifier, back: Boolean = false, thumbnail: Boolean = false) {
    val photo = if (back) card.back else card.front
    val shape = RoundedCornerShape(if (thumbnail) 16.dp else 25.dp)
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (photo != null) {
            FramedPhoto(store, photo, if (thumbnail) 850 else 1850, if (back) "Оборотная сторона" else "Лицевая сторона",
                card.photoFrame(back), Modifier.fillMaxSize())
        } else {
            val blue = LocalWalletPalette.current == ThemePalette.BLUE
            val colors = if (blue) listOf(Color(0xFF1F4175), Color(0xFF40536E), Color(0xFF405B7B), Color(0xFF24599B))
                else listOf(Color(0xFF523786), Color(0xFF28644F), Color(0xFF803F59), Color(0xFF325981))
            val base = colors[Math.floorMod(card.id.hashCode(), colors.size)]
            Canvas(Modifier.fillMaxSize()) {
                drawRect(base)
                drawCircle(Color.White.copy(alpha = .12f), size.width * .42f, Offset(size.width * .94f, size.height * .08f))
                drawCircle(Color.White.copy(alpha = .12f), size.width * .30f, Offset(size.width * .91f, size.height * .10f))
                drawCircle(Color.White.copy(alpha = .10f), size.width * .20f, Offset(size.width * .90f, size.height * .11f))
            }
            if (thumbnail) {
                Text(card.name.trim().firstOrNull()?.uppercase().orEmpty(), color = Color.White,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            } else {
                WalletMark(Modifier.align(Alignment.TopStart).padding(20.dp).size(28.dp),
                    if (blue) Color(0xFFD7E3FF) else Color(0xFFECE2FF), if (blue) base else Color(0xFF644999))
                Text(card.name, Modifier.align(Alignment.BottomStart).padding(20.dp), color = Color.White,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun StoreImage(store: WalletStore, file: String, size: Int, label: String, modifier: Modifier, scale: ContentScale) {
    val bitmap by storeImageBitmap(store, file, size)
    bitmap?.let { Image(it, label, modifier, contentScale = scale, filterQuality = FilterQuality.Medium) }
}

@Composable
internal fun storeImageBitmap(store: WalletStore, file: String, size: Int) =
    produceState<ImageBitmap?>(null, store, file, size) {
        value = null
        value = withContext(Dispatchers.IO) { store.bitmap(file, size)?.asImageBitmap() }
    }

@Composable
internal fun BarcodeImage(card: WalletCard, modifier: Modifier) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, card.value, card.type, card.charset) {
        value = null
        value = withContext(Dispatchers.Default) {
            if (card.hasBarcode) runCatching { card.barcodeBitmap().asImageBitmap() }.getOrNull() else null
        }
    }
    Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(it, card.type.label, Modifier.fillMaxSize().padding(8.dp),
                contentScale = if (card.type.square || card.type == CodeType.PDF_417) ContentScale.Fit else ContentScale.FillBounds,
                filterQuality = FilterQuality.None)
        }
    }
}
