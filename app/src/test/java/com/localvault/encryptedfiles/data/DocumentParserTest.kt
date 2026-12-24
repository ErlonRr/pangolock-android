package com.localvault.encryptedfiles.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentParserTest {

    @Test
    fun detectKind_handlesExtensionsAndMimes() {
        assertEquals(DocumentKind.PDF, DocumentParser.detectKind("application/pdf", "contratto.pdf"))
        assertEquals(DocumentKind.PDF, DocumentParser.detectKind("application/octet-stream", "SCAN.PDF"))
        assertEquals(
            DocumentKind.DOCX,
            DocumentParser.detectKind(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "note.docx"
            )
        )
        assertEquals(DocumentKind.DOCX, DocumentParser.detectKind("", "relazione.docx"))
        assertEquals(
            DocumentKind.XLSX,
            DocumentParser.detectKind(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "spese.xlsx"
            )
        )
        assertEquals(DocumentKind.XLSX, DocumentParser.detectKind("", "budget.XLSX"))
        assertEquals(DocumentKind.TEXT, DocumentParser.detectKind("text/plain", "appunti.txt"))
        assertEquals(DocumentKind.TEXT, DocumentParser.detectKind("", "config.json"))
        assertEquals(DocumentKind.TEXT, DocumentParser.detectKind("", "data.csv"))
        assertEquals(DocumentKind.TEXT, DocumentParser.detectKind("text/markdown", "README.md"))
        assertEquals(DocumentKind.UNSUPPORTED, DocumentParser.detectKind("application/msword", "vecchio.doc"))
        assertEquals(DocumentKind.UNSUPPORTED, DocumentParser.detectKind("application/vnd.ms-excel", "vecchio.xls"))
        assertEquals(DocumentKind.UNSUPPORTED, DocumentParser.detectKind("application/zip", "archivio.zip"))
    }

    @Test
    fun parseText_handlesUtf8BomAndUtf16Le() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "Riga 1\r\nRiga 2\nRiga 3".toByteArray(StandardCharsets.UTF_8)
        val parsedUtf8 = DocumentParser.parseText(utf8Bom, "note.txt")
        assertEquals(listOf("Riga 1", "Riga 2", "Riga 3"), parsedUtf8.lines)
        assertEquals("TXT", parsedUtf8.extensionLabel)
        assertFalse(parsedUtf8.isMonospace)
        assertFalse(parsedUtf8.truncated)

        val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "Ciao\nMondo".toByteArray(StandardCharsets.UTF_16LE)
        val parsedUtf16 = DocumentParser.parseText(utf16LeBom, "data.json")
        assertEquals(listOf("Ciao", "Mondo"), parsedUtf16.lines)
        assertEquals("JSON", parsedUtf16.extensionLabel)
        assertTrue(parsedUtf16.isMonospace)
    }

    @Test
    fun parseDocx_extractsHeadingsBulletsBoldAndTables() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Titolo Principale</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>Testo in grassetto</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:t>Primo punto</w:t></w:r>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Col A</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Col B</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>100</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>OK</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val zipBytes = createZip(mapOf("word/document.xml" to docXml))
        val parsed = DocumentParser.parseDocx(zipBytes)

        assertFalse(parsed.truncated)
        assertEquals(4, parsed.blocks.size)

        val heading = parsed.blocks[0] as WordBlock.Paragraph
        assertEquals("Titolo Principale", heading.text)
        assertEquals(1, heading.headingLevel)

        val bold = parsed.blocks[1] as WordBlock.Paragraph
        assertEquals("Testo in grassetto", bold.text)
        assertTrue(bold.isBold)

        val bullet = parsed.blocks[2] as WordBlock.Paragraph
        assertEquals("Primo punto", bullet.text)
        assertTrue(bullet.isBullet)

        val table = parsed.blocks[3] as WordBlock.Table
        assertEquals(listOf(listOf("Col A", "Col B"), listOf("100", "OK")), table.rows)
    }

    @Test
    fun parseXlsx_extractsSharedInlineBooleanNumericAndSparseCells() {
        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="Spese" sheetId="1" r:id="rId1"/>
              </sheets>
            </workbook>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
            </Relationships>
        """.trimIndent()

        val sharedStringsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="2" uniqueCount="2">
              <si><t>Voce</t></si>
              <si><t>Affitto</t></si>
            </sst>
        """.trimIndent()

        val sheet1Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="C1" t="inlineStr"><is><t>Pagato</t></is></c>
                  <c r="AA1" t="str"><v>Extra</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>1</v></c>
                  <c r="B2"><v>850.5</v></c>
                  <c r="C2" t="b"><v>1</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val zipBytes = createZip(
            mapOf(
                "xl/workbook.xml" to workbookXml,
                "xl/_rels/workbook.xml.rels" to relsXml,
                "xl/sharedStrings.xml" to sharedStringsXml,
                "xl/worksheets/sheet1.xml" to sheet1Xml
            )
        )

        val parsed = DocumentParser.parseXlsx(zipBytes)
        assertEquals(1, parsed.sheets.size)
        val sheet = parsed.sheets[0]
        assertEquals("Spese", sheet.name)
        assertEquals(27, sheet.columnCount) // AA is index 26 -> 27 columns
        assertEquals(2, sheet.rows.size)
        assertEquals("Voce", sheet.rows[0][0])
        assertEquals("", sheet.rows[0][1])
        assertEquals("Pagato", sheet.rows[0][2])
        assertEquals("Extra", sheet.rows[0][26])
        assertEquals("Affitto", sheet.rows[1][0])
        assertEquals("850.5", sheet.rows[1][1])
        assertEquals("TRUE", sheet.rows[1][2])
    }

    @Test
    fun columnHelpers_convertBidirectionally() {
        val cases = listOf(
            0 to "A",
            25 to "Z",
            26 to "AA",
            51 to "AZ",
            52 to "BA"
        )
        for ((index, letter) in cases) {
            assertEquals(letter, DocumentParser.columnLetter(index))
            assertEquals(index, DocumentParser.columnIndexFromRef("${letter}12"))
        }
    }

    private fun createZip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
