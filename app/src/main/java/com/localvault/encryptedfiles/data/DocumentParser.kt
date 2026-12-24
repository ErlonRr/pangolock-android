package com.localvault.encryptedfiles.data

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

enum class DocumentKind {
    PDF,
    TEXT,
    DOCX,
    XLSX,
    UNSUPPORTED
}

sealed class WordBlock {
    data class Paragraph(
        val text: String,
        val headingLevel: Int = 0,
        val isBullet: Boolean = false,
        val isBold: Boolean = false
    ) : WordBlock()

    data class Table(
        val rows: List<List<String>>
    ) : WordBlock()
}

sealed class ParsedDocument {
    data class TextDoc(
        val lines: List<String>,
        val truncated: Boolean,
        val extensionLabel: String,
        val isMonospace: Boolean
    ) : ParsedDocument()

    data class WordDoc(
        val blocks: List<WordBlock>,
        val truncated: Boolean
    ) : ParsedDocument()

    data class SpreadsheetDoc(
        val sheets: List<Sheet>
    ) : ParsedDocument() {
        data class Sheet(
            val name: String,
            val columnCount: Int,
            val rows: List<List<String>>,
            val truncatedRows: Boolean = false
        )
    }
}

/**
 * 100% offline, pure-JVM document parser (zero third-party dependencies, zero disk writes).
 * Supports plain text/code formats, DOCX (OOXML WordprocessingML), and XLSX (OOXML SpreadsheetML)
 * with strict ZIP-bomb and XXE protections.
 */
object DocumentParser {
    private const val MAX_TEXT_BYTES = 4 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 2000
    private const val MAX_DOCX_XML_BYTES = 16 * 1024 * 1024
    private const val MAX_XLSX_TOTAL_XML_BYTES = 24 * 1024 * 1024
    private const val MAX_WORD_BLOCKS = 5000
    private const val MAX_SHEET_ROWS = 5000
    private const val MAX_SHEET_COLS = 100

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "log",
        "ini", "cfg", "conf", "yaml", "yml", "properties", "html", "htm",
        "kt", "java", "py", "js", "ts", "sh", "sql"
    )

    private val MONOSPACE_EXTENSIONS = setOf(
        "json", "xml", "csv", "tsv", "log", "yaml", "yml", "ini", "cfg",
        "conf", "properties", "kt", "java", "py", "js", "ts", "sh", "sql",
        "html", "htm"
    )

    fun detectKind(item: VaultItem): DocumentKind = detectKind(item.mimeType, item.name)

    fun detectKind(mimeType: String, fileName: String): DocumentKind {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeType.lowercase(Locale.ROOT).substringBefore(';').trim()
        return when {
            ext == "pdf" || mime == "application/pdf" -> DocumentKind.PDF
            ext == "docx" || mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                DocumentKind.DOCX
            ext == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ->
                DocumentKind.XLSX
            ext in TEXT_EXTENSIONS ||
                mime.startsWith("text/") ||
                mime == "application/json" ||
                mime == "application/xml" -> DocumentKind.TEXT
            else -> DocumentKind.UNSUPPORTED
        }
    }

    fun supportsPreview(item: VaultItem): Boolean = detectKind(item) != DocumentKind.UNSUPPORTED

    fun parse(bytes: ByteArray, mimeType: String, fileName: String): ParsedDocument {
        return when (detectKind(mimeType, fileName)) {
            DocumentKind.TEXT -> parseText(bytes, fileName)
            DocumentKind.DOCX -> parseDocx(bytes)
            DocumentKind.XLSX -> parseXlsx(bytes)
            DocumentKind.PDF -> throw IllegalArgumentException("PDF files are opened by the native renderer.")
            DocumentKind.UNSUPPORTED -> throw IllegalArgumentException("Unsupported format for internal reading.")
        }
    }

    fun parseText(bytes: ByteArray, fileName: String): ParsedDocument.TextDoc {
        val truncated = bytes.size > MAX_TEXT_BYTES
        val sliceLen = minOf(bytes.size, MAX_TEXT_BYTES)
        val (charset, offset) = detectCharsetAndBomOffset(bytes, sliceLen)
        val text = String(bytes, offset, (sliceLen - offset).coerceAtLeast(0), charset)
        val lines = if (text.isEmpty()) emptyList() else text.split(Regex("\\r\\n|\\n|\\r"))
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val label = ext.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: "TXT"
        val isMonospace = ext in MONOSPACE_EXTENSIONS
        return ParsedDocument.TextDoc(
            lines = lines,
            truncated = truncated,
            extensionLabel = label,
            isMonospace = isMonospace
        )
    }

    fun parseDocx(bytes: ByteArray): ParsedDocument.WordDoc {
        var documentXml: ByteArray? = null
        var entries = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries += 1
                if (entries > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException("DOCX document is too complex (too many ZIP entries).")
                }
                val name = normalizeZipPath(entry.name)
                if (!entry.isDirectory && name.equals("word/document.xml", ignoreCase = true)) {
                    documentXml = readBoundedEntry(zis, MAX_DOCX_XML_BYTES)
                    zis.closeEntry()
                    break
                }
                zis.closeEntry()
            }
        }

        val xmlBytes = documentXml
            ?: throw IllegalArgumentException("Invalid DOCX file: missing word/document.xml.")

        val blocks = ArrayList<WordBlock>()
        var truncated = false

        val handler = object : DefaultHandler() {
            private val textBuf = StringBuilder()
            private var inText = false
            private var inParagraph = false
            private var inParagraphProps = false
            private var inRunProps = false
            private var currentHeadingLevel = 0
            private var currentIsBullet = false
            private var currentBold = false
            private var currentSawRunPropsBold = false
            private var runCountInParagraph = 0
            private var boldRunCountInParagraph = 0
            private var inTableDepth = 0
            private var currentTableRows: ArrayList<ArrayList<String>>? = null
            private var currentRow: ArrayList<String>? = null
            private var currentCellParagraphs: ArrayList<String>? = null

            override fun resolveEntity(publicId: String?, systemId: String?): InputSource {
                return InputSource(StringReader(""))
            }

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                if (truncated) return
                val tag = elementName(localName, qName)
                when (tag) {
                    "tbl" -> {
                        inTableDepth += 1
                        if (inTableDepth == 1) {
                            currentTableRows = ArrayList()
                        }
                    }
                    "tr" -> if (inTableDepth == 1) {
                        currentRow = ArrayList()
                    }
                    "tc" -> if (inTableDepth == 1) {
                        currentCellParagraphs = ArrayList()
                    }
                    "p" -> {
                        inParagraph = true
                        textBuf.setLength(0)
                        currentHeadingLevel = 0
                        currentIsBullet = false
                        runCountInParagraph = 0
                        boldRunCountInParagraph = 0
                    }
                    "pPr" -> if (inParagraph) inParagraphProps = true
                    "rPr" -> if (inParagraph) {
                        inRunProps = true
                        currentBold = false
                        currentSawRunPropsBold = false
                        runCountInParagraph += 1
                    }
                    "pStyle" -> if (inParagraphProps) {
                        val styleVal = attrValue(attributes, "val")?.lowercase(Locale.ROOT).orEmpty()
                        currentHeadingLevel = parseHeadingLevel(styleVal)
                    }
                    "numPr" -> if (inParagraphProps) {
                        currentIsBullet = true
                    }
                    "b" -> if (inRunProps) {
                        val valAttr = attrValue(attributes, "val")?.lowercase(Locale.ROOT)
                        currentSawRunPropsBold = true
                        currentBold = valAttr == null || (valAttr != "0" && valAttr != "false" && valAttr != "off")
                    }
                    "t" -> if (inParagraph) inText = true
                    "tab" -> if (inParagraph) textBuf.append('\t')
                    "br", "cr" -> if (inParagraph) textBuf.append('\n')
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inText && !truncated) {
                    textBuf.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                if (truncated) return
                val tag = elementName(localName, qName)
                when (tag) {
                    "t" -> inText = false
                    "rPr" -> {
                        if (inRunProps && currentSawRunPropsBold && currentBold) {
                            boldRunCountInParagraph += 1
                        }
                        inRunProps = false
                    }
                    "pPr" -> inParagraphProps = false
                    "p" -> {
                        val paragraphText = textBuf.toString()
                        if (inTableDepth >= 1) {
                            if (paragraphText.isNotBlank()) {
                                currentCellParagraphs?.add(paragraphText.trim())
                            }
                        } else if (paragraphText.isNotBlank() || currentHeadingLevel > 0) {
                            if (blocks.size >= MAX_WORD_BLOCKS) {
                                truncated = true
                            } else {
                                val isBold = runCountInParagraph > 0 &&
                                    boldRunCountInParagraph == runCountInParagraph
                                blocks.add(
                                    WordBlock.Paragraph(
                                        text = paragraphText.trimEnd(),
                                        headingLevel = currentHeadingLevel,
                                        isBullet = currentIsBullet,
                                        isBold = isBold
                                    )
                                )
                            }
                        }
                        inParagraph = false
                        textBuf.setLength(0)
                    }
                    "tc" -> if (inTableDepth == 1) {
                        val joined = currentCellParagraphs?.joinToString("\n").orEmpty()
                        currentRow?.add(joined)
                        currentCellParagraphs = null
                    }
                    "tr" -> if (inTableDepth == 1) {
                        currentRow?.let { row ->
                            if (row.any { it.isNotBlank() }) {
                                currentTableRows?.add(row)
                            }
                        }
                        currentRow = null
                    }
                    "tbl" -> {
                        if (inTableDepth == 1) {
                            val rows = currentTableRows.orEmpty()
                            if (rows.isNotEmpty()) {
                                if (blocks.size >= MAX_WORD_BLOCKS) {
                                    truncated = true
                                } else {
                                    blocks.add(WordBlock.Table(rows))
                                }
                            }
                            currentTableRows = null
                        }
                        if (inTableDepth > 0) inTableDepth -= 1
                    }
                }
            }
        }

        parseXmlSecurely(xmlBytes, handler)
        return ParsedDocument.WordDoc(blocks = blocks, truncated = truncated)
    }

    fun parseXlsx(bytes: ByteArray): ParsedDocument.SpreadsheetDoc {
        var workbookXml: ByteArray? = null
        var relsXml: ByteArray? = null
        var sharedStringsXml: ByteArray? = null
        val worksheetXmls = LinkedHashMap<String, ByteArray>()
        var entries = 0
        var totalBytesRead = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries += 1
                if (entries > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException("XLSX spreadsheet is too complex (too many ZIP entries).")
                }
                val name = normalizeZipPath(entry.name)
                val lower = name.lowercase(Locale.ROOT)
                val shouldRead = !entry.isDirectory && (
                    lower == "xl/workbook.xml" ||
                        lower == "xl/_rels/workbook.xml.rels" ||
                        lower == "xl/sharedstrings.xml" ||
                        (lower.startsWith("xl/worksheets/") && lower.endsWith(".xml"))
                    )
                if (shouldRead) {
                    val remaining = (MAX_XLSX_TOTAL_XML_BYTES - totalBytesRead).coerceAtLeast(0)
                    val data = readBoundedEntry(zis, remaining)
                    totalBytesRead += data.size
                    when {
                        lower == "xl/workbook.xml" -> workbookXml = data
                        lower == "xl/_rels/workbook.xml.rels" -> relsXml = data
                        lower == "xl/sharedstrings.xml" -> sharedStringsXml = data
                        else -> worksheetXmls[lower] = data
                    }
                }
                zis.closeEntry()
            }
        }

        if (worksheetXmls.isEmpty()) {
            throw IllegalArgumentException("Invalid XLSX file: no worksheets found.")
        }

        val sharedStrings = sharedStringsXml?.let(::parseSharedStrings) ?: emptyList()
        val relTargets = relsXml?.let(::parseWorkbookRels) ?: emptyMap()
        val sheetSpecs = workbookXml?.let { parseWorkbookSheets(it, relTargets) } ?: emptyList()

        val orderedSheets = if (sheetSpecs.isNotEmpty()) {
            sheetSpecs.mapNotNull { (name, path) ->
                val data = worksheetXmls[path.lowercase(Locale.ROOT)] ?: return@mapNotNull null
                name to data
            }
        } else {
            emptyList()
        }

        val sheetsToParse = if (orderedSheets.isNotEmpty()) {
            orderedSheets
        } else {
            worksheetXmls.entries
                .sortedBy { it.key }
                .mapIndexed { idx, entry -> "Foglio ${idx + 1}" to entry.value }
        }

        val parsedSheets = sheetsToParse.map { (name, xml) ->
            parseWorksheet(name, xml, sharedStrings)
        }
        return ParsedDocument.SpreadsheetDoc(sheets = parsedSheets)
    }

    fun columnIndexFromRef(cellRef: String): Int {
        var col = 0
        var foundLetter = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
                foundLetter = true
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
                foundLetter = true
            } else {
                break
            }
        }
        return if (foundLetter) (col - 1).coerceAtLeast(0) else -1
    }

    fun columnLetter(index: Int): String {
        if (index < 0) return ""
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = ArrayList<String>()
        val handler = object : DefaultHandler() {
            private var inSi = false
            private var inText = false
            private val buf = StringBuilder()

            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                when (elementName(localName, qName)) {
                    "si" -> {
                        inSi = true
                        buf.setLength(0)
                    }
                    "t" -> if (inSi) inText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inText) buf.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (elementName(localName, qName)) {
                    "t" -> inText = false
                    "si" -> {
                        result.add(buf.toString())
                        inSi = false
                        buf.setLength(0)
                    }
                }
            }
        }
        parseXmlSecurely(xmlBytes, handler)
        return result
    }

    private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                if (elementName(localName, qName) == "Relationship") {
                    val id = attrValue(attributes, "Id") ?: return
                    val rawTarget = attrValue(attributes, "Target") ?: return
                    val normalized = normalizeSheetTarget(rawTarget)
                    map[id] = normalized
                }
            }
        }
        parseXmlSecurely(xmlBytes, handler)
        return map
    }

    private fun parseWorkbookSheets(
        xmlBytes: ByteArray,
        relTargets: Map<String, String>
    ): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                if (elementName(localName, qName) == "sheet") {
                    val name = attrValue(attributes, "name") ?: "Foglio ${result.size + 1}"
                    val rId = attrValue(attributes, "id") ?: return
                    val target = relTargets[rId] ?: return
                    result.add(name to target)
                }
            }
        }
        parseXmlSecurely(xmlBytes, handler)
        return result
    }

    private fun parseWorksheet(
        sheetName: String,
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): ParsedDocument.SpreadsheetDoc.Sheet {
        val rows = ArrayList<List<String>>()
        var maxCols = 0
        var truncatedRows = false

        val handler = object : DefaultHandler() {
            private var inRow = false
            private var inCell = false
            private var inValue = false
            private var inInlineString = false
            private var inInlineText = false
            private var cellType = ""
            private var nextColIndex = 0
            private var currentColIndex = 0
            private val valBuf = StringBuilder()
            private var currentCells = HashMap<Int, String>()

            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                if (truncatedRows) return
                when (elementName(localName, qName)) {
                    "row" -> {
                        inRow = true
                        nextColIndex = 0
                        currentCells = HashMap()
                    }
                    "c" -> if (inRow) {
                        inCell = true
                        cellType = attrValue(attributes, "t").orEmpty()
                        val ref = attrValue(attributes, "r").orEmpty()
                        val parsedCol = if (ref.isNotEmpty()) columnIndexFromRef(ref) else -1
                        currentColIndex = if (parsedCol >= 0) parsedCol else nextColIndex
                        nextColIndex = currentColIndex + 1
                        valBuf.setLength(0)
                    }
                    "v" -> if (inCell) {
                        inValue = true
                        valBuf.setLength(0)
                    }
                    "is" -> if (inCell) {
                        inInlineString = true
                        valBuf.setLength(0)
                    }
                    "t" -> if (inInlineString) inInlineText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (!truncatedRows && (inValue || inInlineText)) {
                    valBuf.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                if (truncatedRows) return
                when (elementName(localName, qName)) {
                    "t" -> inInlineText = false
                    "is" -> inInlineString = false
                    "v" -> inValue = false
                    "c" -> if (inCell) {
                        if (currentColIndex in 0 until MAX_SHEET_COLS) {
                            val raw = valBuf.toString()
                            val resolved = when (cellType) {
                                "s" -> raw.trim().toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                "b" -> if (raw.trim() == "1" || raw.equals("true", ignoreCase = true)) "TRUE" else "FALSE"
                                else -> raw
                            }
                            if (resolved.isNotEmpty()) {
                                currentCells[currentColIndex] = resolved
                                if (currentColIndex + 1 > maxCols) {
                                    maxCols = currentColIndex + 1
                                }
                            }
                        }
                        inCell = false
                        valBuf.setLength(0)
                    }
                    "row" -> if (inRow) {
                        if (rows.size >= MAX_SHEET_ROWS) {
                            truncatedRows = true
                        } else {
                            val rowMax = currentCells.keys.maxOrNull() ?: -1
                            if (rowMax >= 0) {
                                val rowList = MutableList(rowMax + 1) { "" }
                                for ((idx, value) in currentCells) {
                                    rowList[idx] = value
                                }
                                rows.add(rowList)
                            } else {
                                rows.add(emptyList())
                            }
                        }
                        inRow = false
                    }
                }
            }
        }

        parseXmlSecurely(xmlBytes, handler)

        // Trim trailing empty rows.
        while (rows.isNotEmpty() && rows.last().all { it.isEmpty() }) {
            rows.removeAt(rows.lastIndex)
        }
        val finalCols = maxCols.coerceAtMost(MAX_SHEET_COLS)
        val normalizedRows = if (finalCols == 0) {
            emptyList()
        } else {
            rows.map { r ->
                if (r.size >= finalCols) r.take(finalCols)
                else r + List(finalCols - r.size) { "" }
            }
        }
        return ParsedDocument.SpreadsheetDoc.Sheet(
            name = sheetName,
            columnCount = finalCols,
            rows = normalizedRows,
            truncatedRows = truncatedRows
        )
    }

    private fun parseXmlSecurely(xmlBytes: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val parser = factory.newSAXParser()
        parser.parse(InputSource(ByteArrayInputStream(xmlBytes)), handler)
    }

    private fun readBoundedEntry(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Document is too large for safe in-RAM parsing.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun normalizeZipPath(path: String): String =
        path.replace('\\', '/').trimStart('/')

    private fun normalizeSheetTarget(rawTarget: String): String {
        val cleaned = rawTarget.replace('\\', '/')
        return when {
            cleaned.startsWith("/xl/", ignoreCase = true) -> cleaned.trimStart('/')
            cleaned.startsWith("xl/", ignoreCase = true) -> cleaned
            cleaned.startsWith("../") -> cleaned.removePrefix("../").let {
                if (it.startsWith("xl/", ignoreCase = true)) it else "xl/$it"
            }
            else -> "xl/${cleaned.trimStart('/')}"
        }
    }

    private fun elementName(localName: String?, qName: String?): String {
        if (!localName.isNullOrEmpty()) return localName
        return qName.orEmpty().substringAfter(':')
    }

    private fun attrValue(attributes: Attributes, targetLocalName: String): String? {
        for (i in 0 until attributes.length) {
            val ln = attributes.getLocalName(i)
            val qn = attributes.getQName(i)
            if (ln == targetLocalName || qn == targetLocalName || qn.substringAfter(':') == targetLocalName) {
                return attributes.getValue(i)
            }
        }
        return null
    }

    private fun parseHeadingLevel(styleLower: String): Int = when {
        styleLower == "title" || styleLower == "titolo" || styleLower.contains("heading1") || styleLower.contains("titolo1") -> 1
        styleLower == "subtitle" || styleLower == "sottotitolo" || styleLower.contains("heading2") || styleLower.contains("titolo2") -> 2
        styleLower.contains("heading") || styleLower.contains("titolo") -> 3
        else -> 0
    }

    private fun detectCharsetAndBomOffset(bytes: ByteArray, len: Int): Pair<Charset, Int> {
        if (len >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            return StandardCharsets.UTF_8 to 3
        }
        if (len >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xFE
        ) {
            return StandardCharsets.UTF_16LE to 2
        }
        if (len >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFE &&
            (bytes[1].toInt() and 0xFF) == 0xFF
        ) {
            return StandardCharsets.UTF_16BE to 2
        }
        return StandardCharsets.UTF_8 to 0
    }
}
