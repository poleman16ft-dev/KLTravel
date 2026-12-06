package com.kl.travel.ui

import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One block of the bundled privacy policy (assets/PRIVACY.md), already turned into plain text. */
sealed class DocBlock {
    data class Heading(val text: String, val level: Int) : DocBlock()
    data class Para(val text: String) : DocBlock()
    data class Bullet(val text: String) : DocBlock()
    /** A table row shown as "first cell" in bold with the other cells under it. */
    data class Row(val title: String, val lines: List<String>) : DocBlock()
}

/** A tiny Markdown reader for the policy: headings, paragraphs, "-" bullets and pipe tables (header row kept as labels). */
object SimpleDoc {
    fun parse(md: String): List<DocBlock> {
        val out = mutableListOf<DocBlock>()
        var header: List<String>? = null
        for (raw in md.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) { header = null; continue }
            when {
                line.startsWith("#") -> out += DocBlock.Heading(line.trimStart('#').trim(), line.takeWhile { it == '#' }.length)
                line.startsWith("- ") -> out += DocBlock.Bullet(line.removePrefix("- ").trim())
                line.startsWith("|") -> {
                    val cells = line.trim('|').split("|").map { it.trim() }
                    when {
                        cells.all { it.matches(Regex("-+")) } -> {}
                        header == null -> header = cells
                        else -> out += DocBlock.Row(cells.first(), cells.drop(1).mapIndexed { i, c -> "${header!!.getOrElse(i + 1) { "" }}: $c" })
                    }
                }
                else -> out += DocBlock.Para(line)
            }
        }
        return out
    }
}

/** 5.2.1: the privacy policy address on the Play listing (Play Console > App content > Privacy policy). Keep the two the same. */
const val PRIVACY_URL = "https://docs.google.com/document/d/1EozB3tt7Guf0vmt-UWbGubyLjYcoQooX7PCqRBbjSIw/view"

/** Settings > About > Privacy policy: the same policy that is published for the Play listing, readable offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(pad: PaddingValues, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val blocks = remember {
        SimpleDoc.parse(runCatching { ctx.assets.open("PRIVACY.md").bufferedReader().use { it.readText() } }.getOrDefault(""))
    }
    Column(Modifier.padding(pad).swipeBack(onBack = onClose)) {
        TopAppBar(
            title = { Text("Privacy policy") },
            navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { ctx.openUrl(PRIVACY_URL) }, modifier = Modifier.testTag("privacy_online")) { Text("Read it online (same as Google Play)") }
            blocks.forEach { b ->
                when (b) {
                    is DocBlock.Heading -> Text(b.text, style = if (b.level == 1) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    is DocBlock.Para -> Text(b.text, style = MaterialTheme.typography.bodyMedium)
                    is DocBlock.Bullet -> Text("•  ${b.text}", style = MaterialTheme.typography.bodyMedium)
                    is DocBlock.Row -> Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(b.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            b.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}
