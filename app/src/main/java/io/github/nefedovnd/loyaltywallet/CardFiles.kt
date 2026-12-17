package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal data class ImportBatch(val cards: List<WalletCard>, val backup: Boolean = false)

internal class CardFiles(private val context: Context, private val store: WalletStore) {
    fun read(uri: Uri): ImportBatch {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        return store.open(uri).buffered().use { input ->
            input.mark(4)
            val isZip = input.read() == 'P'.code && input.read() == 'K'.code
            input.reset()
            if (isZip) readZip(input) else ImportBatch(readText(readLimited(input, 16 * MIB), name))
        }.also { require(it.cards.isNotEmpty()) { "В файле нет карт для импорта." } }
    }

    fun backup(uri: Uri, cards: List<WalletCard>) = backup(cards) { store.output(uri) }

    fun backup(cards: List<WalletCard>, openOutput: () -> OutputStream) {
        val manifest = JSONObject().put("schema", 1).put("cards", JSONArray(cards.map(WalletCard::json)))
            .toString().toByteArray()
        val photos = cards.flatMap { listOfNotNull(it.front, it.back) }.distinct()
        require(manifest.size <= 32 * MIB && photos.size < 4999 &&
            photos.sumOf(store::photoSize) + manifest.size < 252L * MIB
        ) { "Размер коллекции превышает предел одного ZIP-архива (252 МБ)." }
        ZipOutputStream(openOutput().buffered()).use { zip ->
            zip.writeEntry("wallet.json", manifest)
            for (file in photos) {
                zip.writeEntry("photos/" + file, store.photoBytes(file))
            }
        }
    }

    fun csv(uri: Uri, cards: List<WalletCard>) {
        store.output(uri).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFFname,number,format,note,charset,caption,category,karman_escape_v1\r\n")
            for (card in cards) {
                writer.write(listOf(card.name, card.value, card.type.name, card.note, card.charset, card.caption, card.category)
                    .joinToString(",") { field -> "\"" + csvSafe(field).replace("\"", "\"\"") + "\"" })
                writer.write(",1\r\n")
            }
        }
    }

    private fun readZip(input: InputStream): ImportBatch {
        val file = File.createTempFile("import-", ".zip", context.cacheDir)
        try {
            file.outputStream().use { copyLimited(input, it, 256L * MIB) }
            return ZipFile(file).use { zip ->
                require(zip.size() <= 5000) { "В архиве слишком много файлов." }
                val entries = zip.entries().asSequence().filterNot(ZipEntry::isDirectory).associateBy(ZipEntry::getName)
                val manifest = entries["wallet.json"]
                val pass = entries["pass.json"]
                val bundles = entries.values.filter { it.name.endsWith(".pkpass", ignoreCase = true) }
                when {
                    manifest != null -> ImportBatch(restore(zip, manifest, entries), backup = true)
                    pass != null -> ImportBatch(listOf(importPass(entries.keys) { name, limit ->
                        entries[name]?.let { zip.getInputStream(it).use { stream -> readLimited(stream, limit) } }
                    }))
                    bundles.isNotEmpty() -> {
                        require(bundles.size <= 100) { "В одном файле может быть до 100 пропусков." }
                        var expanded = 0L
                        ImportBatch(bundles.map { entry ->
                            val bytes = zip.getInputStream(entry).use { readLimited(it, 24 * MIB) }
                            expanded += bytes.size
                            require(expanded <= 256L * MIB) { "Архив с пропусками слишком большой." }
                            importNestedPass(bytes)
                        })
                    }
                    else -> error("В архиве нет резервной копии «Карман» или файла Apple Wallet.")
                }
            }
        } finally {
            file.delete()
        }
    }

    private fun restore(zip: ZipFile, manifest: ZipEntry, entries: Map<String, ZipEntry>): List<WalletCard> {
        val document = zip.getInputStream(manifest).use { JSONObject(readLimited(it, 32 * MIB).toString(Charsets.UTF_8)) }
        require(document.optInt("schema") == 1) { "Эта версия резервной копии не поддерживается." }
        val cards = cardsFromArray(document.getJSONArray("cards"))
        var expanded = 0L
        for (name in cards.flatMap { listOfNotNull(it.front, it.back) }.distinct()) {
            val entry = entries["photos/$name"] ?: error("В резервной копии отсутствует изображение карты.")
            val bytes = zip.getInputStream(entry).use { readLimited(it, 12 * MIB) }
            expanded += bytes.size
            require(expanded <= 320L * MIB) { "Изображения в резервной копии слишком большие." }
            store.restoreImage(name, bytes)
        }
        return cards
    }

    private fun importNestedPass(bytes: ByteArray): WalletCard {
        val entries = mutableMapOf<String, ByteArray>()
        var count = 0
        var expanded = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= 200) { "Слишком много файлов внутри пропуска." }
                val content = readLimited(zip, 12 * MIB)
                expanded += content.size
                require(expanded <= 36L * MIB) { "Пропуск слишком большой." }
                if (!entry.isDirectory) entries[entry.name] = content
            }
        }
        return importPass(entries.keys) { name, limit ->
            entries[name]?.also { require(it.size <= limit) { "Файл внутри пропуска слишком большой." } }
        }
    }

    private fun importPass(names: Set<String>, read: (String, Int) -> ByteArray?): WalletCard {
        val body = read("pass.json", MIB) ?: error("В файле Apple Wallet отсутствует pass.json.")
        val card = passCard(JSONObject(body.toString(Charsets.UTF_8)))
        val image = listOf("strip", "background", "thumbnail", "logo", "icon").firstNotNullOfOrNull { base ->
            val name = listOf("@3x", "@2x", "").map { "$base$it.png" }.firstOrNull { it in names }
                ?: return@firstNotNullOfOrNull null
            read(name, 12 * MIB)?.let { runCatching { store.storeImage(it) }.getOrNull() }
        }
        return card.copy(front = image)
    }

    private fun readText(bytes: ByteArray, name: String): List<WalletCard> {
        val source = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        require(source.isNotEmpty()) { "Выбранный файл пуст." }
        if (source.startsWith("{") || source.startsWith("[")) {
            val array = if (source.startsWith("[")) JSONArray(source) else JSONObject(source).let {
                it.optJSONArray("cards") ?: it.optJSONArray("loyaltyCards")
                    ?: error("В JSON ожидается список cards или loyaltyCards.")
            }
            require(array.length() <= 5000) { "В файле слишком много карт." }
            return List(array.length()) { index -> migrationCard(array.getJSONObject(index)) }
                .filterNotNull()
        }
        require(name.endsWith(".csv", true) || name.endsWith(".tsv", true) ||
            source.lineSequence().first().any { it in ",;\t" }
        ) { "Выберите PKPASS, ZIP-копию, CSV или JSON с картами." }
        return csvCards(source)
    }

    private fun ZipOutputStream.writeEntry(name: String, data: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(data)
        closeEntry()
    }
}

internal fun passCard(pass: JSONObject): WalletCard {
    val original = pass.optJSONObject("userInfo")?.optJSONObject("karman")
    if (original?.optInt("schema") == 1) {
        return migrationCard(JSONObject(original.toString()).put("name",
            pass.firstText("logoText", "organizationName", "description").ifBlank { "Карта Apple Wallet" }))
            ?: error("В файле Apple Wallet отсутствуют данные карты.")
    }
    val candidateList = pass.optJSONArray("barcodes")
    val allCodes = buildList {
        if (candidateList != null) {
            for (index in 0 until candidateList.length()) {
                candidateList.optJSONObject(index)?.let(::add)
            }
        }
        pass.optJSONObject("barcode")?.let(::add)
    }
    val barcode = allCodes.firstOrNull { item ->
        val type = CodeType.named(item.optString("format"))
        val value = item.firstText("message")
        val charset = item.firstText("messageEncoding").ifBlank { "UTF-8" }
        type?.format != null && runCatching { type.encode(value, charset) }.isSuccess
    } ?: allCodes.firstOrNull { it.firstText("message").isNotEmpty() }
    val name = pass.firstText("logoText", "organizationName", "description").ifBlank { "Карта Apple Wallet" }
    val note = buildList {
        pass.firstText("description").takeIf { it != name && it.isNotBlank() }?.let(::add)
        for (style in listOf("storeCard", "generic", "coupon", "eventTicket", "boardingPass")) {
            val fields = pass.optJSONObject(style) ?: continue
            for (key in listOf("headerFields", "primaryFields", "secondaryFields", "auxiliaryFields", "backFields")) {
                val array = fields.optJSONArray(key) ?: continue
                for (index in 0 until array.length()) {
                    val field = array.optJSONObject(index) ?: continue
                    val label = field.firstText("label")
                    val value = field.firstText("value")
                    if (value.isNotBlank()) add(if (label.isBlank()) value else "$label — $value")
                }
            }
        }
    }.distinct().joinToString("\n").take(8000)
    val value = barcode?.firstText("message").orEmpty().take(4096)
    val charset = barcode?.firstText("messageEncoding").orEmpty().ifBlank { "UTF-8" }.take(50)
    val type = barcode?.let { CodeType.named(it.optString("format")) } ?: CodeType.NUMBER
    return WalletCard(
        name = name.take(100), note = note, value = value, charset = charset,
        caption = barcode?.firstText("altText").orEmpty().take(500),
        type = renderableType(type, value, charset),
    )
}

private fun renderableType(type: CodeType, value: String, charset: String) = when {
    type.format == null || value.isEmpty() -> CodeType.NUMBER
    runCatching { type.encode(value, charset) }.isSuccess -> type
    else -> CodeType.NUMBER
}

internal fun migrationCard(json: JSONObject): WalletCard? {
    val nestedCode = json.optJSONObject("barcode")
    val value = json.firstText("value", "number", "barcode", "barcodeNumber", "cardNumber", "code", "customerNumber", "номер")
        .ifBlank { nestedCode?.firstText("message", "value", "number", "code").orEmpty() }.take(4096)
    val title = json.firstText("name", "title", "cardName", "displayName", "merchant", "retailer", "название")
    val format = json.firstText("type", "format", "barcodeType", "barcodeFormat", "формат")
        .ifBlank { nestedCode?.firstText("format", "type").orEmpty() }
    val charset = json.firstText("charset", "messageEncoding").ifBlank { "UTF-8" }.take(50)
    if (title.isBlank() && value.isBlank()) return null
    return WalletCard(
        name = title.ifBlank { "Импортированная карта" }.take(100),
        note = json.firstText("note", "notes", "description", "примечание").take(8000),
        value = value,
        type = renderableType(CodeType.named(format) ?: CodeType.NUMBER, value, charset),
        charset = charset,
        caption = json.firstText("caption", "altText").take(500),
        category = json.firstText("category", "категория").trim().take(50),
    )
}

internal fun csvCards(source: String): List<WalletCard> {
    val delimiter = listOf(',', ';', '\t').maxBy { candidate ->
        csvRows(source.lineSequence().first(), candidate).firstOrNull()?.size ?: 0
    }
    val rows = csvRows(source, delimiter)
    val header = rows.first().map { it.trim() }
    require(header.size > 1 && header.any {
        it in listOf("name", "title", "cardName", "merchant", "number", "barcode", "cardNumber", "название", "номер")
    }) { "В CSV нужна строка заголовков, например name,number,format,note." }
    return rows.drop(1).mapNotNull { row ->
        val fields = header.zip(row).toMap()
        val decoded = if (fields["karman_escape_v1"] == "1") fields.mapValues { (_, value) ->
            if (value.startsWith("'")) value.drop(1) else value
        } else fields
        migrationCard(JSONObject(decoded))
    }
}

internal fun csvSafe(field: String): String {
    val first = field.trimStart().firstOrNull()
    return if (field.startsWith("'") || field.firstOrNull() in listOf('\t', '\r', '\n') ||
        first in listOf('=', '+', '-', '@')
    ) "'$field" else field
}

private fun csvRows(source: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var index = 0
    while (index < source.length) {
        val char = source[index++]
        when {
            char == '"' && quoted && source.getOrNull(index) == '"' -> {
                field.append('"')
                index++
            }
            char == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
            !quoted && char == delimiter -> {
                row.add(field.toString())
                field.clear()
            }
            !quoted && (char == '\n' || char == '\r') -> {
                if (char == '\r' && source.getOrNull(index) == '\n') index++
                row.add(field.toString())
                rows.add(row.toList())
                row.clear()
                field.clear()
            }
            else -> field.append(char)
        }
    }
    require(!quoted) { "В CSV есть незакрытая кавычка." }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row.add(field.toString())
        rows.add(row)
    }
    return rows
}
