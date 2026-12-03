package com.paradoxplaza.prisonarchitect.patools.workshop

import android.text.TextUtils
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import java.net.URI

/** Steam descriptions use BBCode. Convert its text and links for Compose's HTML reader. */
internal fun workshopDescription(source: String): AnnotatedString {
    var html = TextUtils.htmlEncode(source).replace("\r\n", "\n").replace("\n", "<br>")
    fun safeLink(url: String): Boolean =
        runCatching { URI(url.replace("&amp;", "&")).scheme in setOf("https", "http") }.getOrDefault(false)
    html = Regex("""\[url=([^\]]+)](.*?)\[/url]""", RegexOption.IGNORE_CASE).replace(html) {
        val url = it.groupValues[1].removeSurrounding("&quot;")
        if (safeLink(url)) """<a href="$url">${it.groupValues[2]}</a>""" else it.groupValues[2]
    }
    html = Regex("""\[(url|img)](.*?)\[/\1]""", RegexOption.IGNORE_CASE).replace(html) {
        val url = it.groupValues[2]
        if (safeLink(url)) """<a href="$url">$url</a>""" else url
    }
    for (tag in listOf("b", "i", "u", "h1", "h2", "h3")) {
        html = html.replace("[$tag]", "<$tag>", ignoreCase = true).replace("[/$tag]", "</$tag>", ignoreCase = true)
    }
    html = html.replace("[list]", "<ul>", ignoreCase = true).replace("[olist]", "<ol>", ignoreCase = true)
        .replace("[/list]", "</ul>", ignoreCase = true).replace("[/olist]", "</ol>", ignoreCase = true)
        .replace("[*]", "<li>").replace("[hr]", "<br><br>", ignoreCase = true)
    return AnnotatedString.fromHtml(html)
}
