package org.jetbrains.amper.android.lint

import org.w3c.dom.Document
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.readBytes
import kotlin.io.path.readText

private val CHARACTERS_FORBIDDEN_IN_XML = Regex("""[^\t\n\r\x{20}-\x{D7FF}\x{E000}-\x{FFFD}\x{10000}-\x{10FFFF}]""")

internal class XmlElement(
    private val name: String,
    private val attributes: Map<String, String?>,
    private val children: List<XmlElement> = [],
) {
    fun render(): String = buildString { appendTo(this) }

    private fun appendTo(output: StringBuilder) {
        output.append('<').append(name)
        attributes.forEach { (key, value) ->
            if (value != null) output.append(' ').append(key).append("=\"").append(value.escapeXml()).append('"')
        }
        output.append('>')
        children.forEach { it.appendTo(output) }
        output.append("</").append(name).append(">\n")
    }
}

internal fun String.escapeXml(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

internal class UnreadableXmlException(file: Path, cause: Exception) :
    Exception("Can't read '$file': ${cause.message}", cause)

internal fun parseXml(file: Path): Document = parseXml(file) { readBytes().inputStream() }

internal fun parseXmlWrittenByLint(file: Path): Document =
    parseXml(file) { readText().replace(CHARACTERS_FORBIDDEN_IN_XML, "").byteInputStream() }

private fun parseXml(file: Path, content: Path.() -> InputStream): Document {
    val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
    builder.setErrorHandler(DefaultHandler())
    return try {
        builder.parse(file.content())
    } catch (e: SAXException) {
        throw UnreadableXmlException(file, e)
    } catch (e: IOException) {
        throw UnreadableXmlException(file, e)
    }
}
