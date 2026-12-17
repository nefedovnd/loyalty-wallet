package io.github.nefedovnd.loyaltywallet

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.core.net.toUri

private val noteHtml = Regex("""</?(?:a|br|p|div|span|b|strong|i|em|u|s|strike|ul|ol|li)(?=[\s/>])""", RegexOption.IGNORE_CASE)
private val htmlTagOrNewline = Regex("""<(?:"[^"]*"|'[^']*'|[^'"<>])*>|\r\n?|\n""")

@Composable
internal fun CardNoteText(note: String, onOpenError: () -> Unit) {
    val context = LocalContext.current
    val highlight = MaterialTheme.colorScheme.primary
    val text = remember(note, highlight, context, onOpenError) {
        if (!noteHtml.containsMatchIn(note)) {
            AnnotatedString(note)
        } else {
            val html = htmlTagOrNewline.replace(note) { match ->
                if (match.value.startsWith('<')) match.value else "<br>"
            }
            val styles = TextLinkStyles(style = SpanStyle(color = highlight, textDecoration = TextDecoration.Underline))
            val openLink = LinkInteractionListener { annotation ->
                val target = (annotation as? LinkAnnotation.Url)?.url?.let(::noteLinkUri)
                    ?: return@LinkInteractionListener
                val action = when (target.scheme) {
                    "tel" -> Intent.ACTION_DIAL
                    "mailto" -> Intent.ACTION_SENDTO
                    else -> Intent.ACTION_VIEW
                }
                runCatching { context.startActivity(Intent(action, target)) }.onFailure { onOpenError() }
            }
            AnnotatedString.fromHtml(html, styles, openLink).flatMapAnnotations { range ->
                val link = range.item as? LinkAnnotation.Url
                if (link != null && noteLinkUri(link.url) == null) emptyList() else listOf(range)
            }
        }
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

private fun noteLinkUri(url: String): Uri? {
    val value = url.trim()
    if (value.any(Char::isISOControl)) return null
    val uri = value.toUri().normalizeScheme()
    val valid = when (uri.scheme) {
        "https", "http" -> !uri.host.isNullOrBlank() && uri.userInfo == null
        "tel", "mailto", "geo" -> !uri.schemeSpecificPart.isNullOrBlank()
        else -> false
    }
    return uri.takeIf { valid }
}
