package wseemann.media.jplaylistparser.parser.xml

/**
 * A small, forgiving reader for playlist XML (.asx, .xspf) that replaces jdom2.
 *
 * Safe by design: DOCTYPE, processing instructions and comments are skipped, never processed, so there are
 * no external entities and no entity expansion; only the five XML entities and numeric character references
 * are decoded. Input size, depth and element count are capped.
 *
 * Forgiving because real .asx files are often not well-formed: tag names match ignoring case, a stray "&"
 * stays as it is, an end tag without a start tag is ignored, an element left open is closed by its parent's
 * end tag or the end of the text.
 */
object MiniXml {

    const val MAX_CHARS = 1_000_000
    const val MAX_DEPTH = 64
    const val MAX_ELEMENTS = 20_000

    class Element(val name: String, val attributes: Map<String, String>) {
        val children = mutableListOf<Element>()
        private val parts = mutableListOf<Any>()

        internal fun addText(s: String) {
            if (s.isNotEmpty()) {
                parts.add(s)
            }
        }

        internal fun addChild(e: Element) {
            children.add(e)
            parts.add(e)
        }

        /**
         * All text inside, children included (as jdom's getValue()).
         */
        val value: String
            get() {
                val sb = StringBuilder()
                collect(sb)
                return sb.toString()
            }

        private fun collect(sb: StringBuilder) {
            for (p in parts) {
                if (p is Element) p.collect(sb) else sb.append(p as String)
            }
        }

        /**
         * The attribute [name], ignoring case.
         */
        fun attribute(name: String): String? =
            attributes.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        fun childrenNamed(name: String): List<Element> = children.filter { it.name.equals(name, ignoreCase = true) }

        override fun toString() = "<$name>"
    }

    /**
     * The root element of [xml], or null when there is none or the text is too large.
     */
    fun parse(xml: String): Element? {
        if (xml.length > MAX_CHARS) {
            return null
        }
        val doc = Element("#document", emptyMap())
        val stack = ArrayList<Element>().apply { add(doc) }
        var count = 0
        var i = 0
        val n = xml.length
        while (i < n) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) {
                stack.last().addText(decode(xml.substring(i)))
                break
            }
            if (lt > i) {
                stack.last().addText(decode(xml.substring(i, lt)))
            }
            when {
                xml.startsWith("<!--", lt) -> {
                    val end = xml.indexOf("-->", lt + 4)
                    i = if (end < 0) n else end + 3
                }

                xml.startsWith("<![CDATA[", lt) -> {
                    val end = xml.indexOf("]]>", lt + 9)
                    stack.last().addText(xml.substring(lt + 9, if (end < 0) n else end))
                    i = if (end < 0) n else end + 3
                }

                xml.startsWith("<!", lt) || xml.startsWith("<?", lt) -> {
                    // DOCTYPE (with an internal subset in brackets) or a processing instruction: skipped.
                    i = skipDeclaration(xml, lt)
                }

                xml.startsWith("</", lt) -> {
                    val end = xml.indexOf('>', lt)
                    if (end < 0) {
                        i = n
                    } else {
                        val name = xml.substring(lt + 2, end).trim()
                        // Close up to the nearest open element of that name; ignore it if none is open.
                        val at = stack.indexOfLast { it.name.equals(name, ignoreCase = true) }
                        if (at > 0) {
                            while (stack.size > at) {
                                stack.removeAt(stack.size - 1)
                            }
                        }
                        i = end + 1
                    }
                }

                else -> {
                    val end = findTagEnd(xml, lt + 1)
                    if (end < 0) {
                        // "<" that starts no tag: plain text.
                        stack.last().addText("<")
                        i = lt + 1
                        continue
                    }
                    var body = xml.substring(lt + 1, end)
                    val selfClosing = body.endsWith("/")
                    if (selfClosing) {
                        body = body.dropLast(1)
                    }
                    val nameEnd = body.indexOfFirst { it.isWhitespace() }.let { if (it < 0) body.length else it }
                    val name = body.substring(0, nameEnd)
                    if (name.isEmpty() || !isNameStart(name[0])) {
                        stack.last().addText(decode(xml.substring(lt, end + 1)))
                        i = end + 1
                        continue
                    }
                    if (++count > MAX_ELEMENTS || stack.size > MAX_DEPTH) {
                        return null
                    }
                    val element = Element(name, parseAttributes(body.substring(nameEnd)))
                    stack.last().addChild(element)
                    if (!selfClosing) {
                        stack.add(element)
                    }
                    i = end + 1
                }
            }
        }
        return doc.children.firstOrNull()
    }

    private fun isNameStart(c: Char) = c.isLetter() || c == '_' || c == ':'

    /**
     * The index of the ">" closing a start tag that begins at [from], quotes respected; -1 if none.
     * A quote opens only right after "=" (as in parseAttributes), so "it's" in an unquoted value is plain.
     * A "<" ends the search even inside quotes (it may not appear there): an unclosed quote then costs a scan
     * to the next "<", not to the end of the text, which kept parsing linear.
     */
    private fun findTagEnd(xml: String, from: Int): Int {
        var quote = 0.toChar()
        var prev = 0.toChar()
        var i = from
        while (i < xml.length) {
            val c = xml[i]
            when {
                c == '<' -> return -1
                quote != 0.toChar() -> if (c == quote) quote = 0.toChar()
                (c == '"' || c == '\'') && prev == '=' -> quote = c
                c == '>' -> return i
            }
            if (!c.isWhitespace()) {
                prev = c
            }
            i++
        }
        return -1
    }

    private fun skipDeclaration(xml: String, from: Int): Int {
        var depth = 0
        var i = from + 2
        while (i < xml.length) {
            when (xml[i]) {
                '[' -> depth++
                ']' -> depth--
                '>' -> if (depth <= 0) return i + 1
            }
            i++
        }
        return xml.length
    }

    private fun parseAttributes(s: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 0
        val n = s.length
        while (i < n) {
            while (i < n && s[i].isWhitespace()) i++
            val nameStart = i
            while (i < n && !s[i].isWhitespace() && s[i] != '=') i++
            val name = s.substring(nameStart, i)
            while (i < n && s[i].isWhitespace()) i++
            if (i < n && s[i] == '=') {
                i++
                while (i < n && s[i].isWhitespace()) i++
                val value: String
                if (i < n && (s[i] == '"' || s[i] == '\'')) {
                    val q = s[i]
                    val end = s.indexOf(q, i + 1).let { if (it < 0) n else it }
                    value = s.substring(i + 1, end)
                    i = end + 1
                } else {
                    val start = i
                    while (i < n && !s[i].isWhitespace()) i++
                    value = s.substring(start, i)
                }
                if (name.isNotEmpty()) {
                    result[name] = decode(value)
                }
            } else if (name.isNotEmpty()) {
                result[name] = ""
            }
        }
        return result
    }

    /**
     * Reads [stream] in the encoding its byte order mark or XML declaration names (UTF-8 if none or unknown),
     * or null when it is longer than [MAX_CHARS] bytes.
     */
    fun read(stream: java.io.InputStream): String? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) {
                break
            }
            out.write(buffer, 0, count)
            if (out.size() > MAX_CHARS) {
                return null
            }
        }
        return decodeBytes(out.toByteArray())
    }

    /**
     * [bytes] as text: a BOM wins, then encoding="..." of the XML declaration, then UTF-8.
     */
    fun decodeBytes(bytes: ByteArray): String {
        fun startsWith(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        when {
            startsWith(0xEF, 0xBB, 0xBF) -> return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            startsWith(0xFE, 0xFF) -> return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            startsWith(0xFF, 0xFE) -> return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val name = DECLARED_ENCODING.find(head.substringBefore("?>"))?.groupValues?.get(2)
        val charset = name?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }
        return String(bytes, charset ?: Charsets.UTF_8)
    }

    private val DECLARED_ENCODING = Regex("""^\s*<\?xml[^>]*?encoding\s*=\s*(["'])([A-Za-z0-9._:-]+)\1""")

    /**
     * Decodes the five XML entities and numeric references; anything else after "&" stays as it is.
     */
    fun decode(s: String): String {
        if (s.indexOf('&') < 0) {
            return s
        }
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '&') {
                sb.append(c)
                i++
                continue
            }
            val semi = s.indexOf(';', i + 1)
            val entity = if (semi in (i + 2)..(i + 10)) s.substring(i + 1, semi) else null
            val decoded = when {
                entity == null -> null
                entity == "amp" -> "&"
                entity == "lt" -> "<"
                entity == "gt" -> ">"
                entity == "quot" -> "\""
                entity == "apos" -> "'"
                entity.startsWith("#x") || entity.startsWith("#X") -> codePoint(entity.substring(2), 16)
                entity.startsWith("#") -> codePoint(entity.substring(1), 10)
                else -> null
            }
            if (decoded == null) {
                sb.append('&')
                i++
            } else {
                sb.append(decoded)
                i = semi + 1
            }
        }
        return sb.toString()
    }

    private fun codePoint(digits: String, radix: Int): String? {
        val cp = digits.toIntOrNull(radix) ?: return null
        if (cp !in 1..0x10FFFF || cp in 0xD800..0xDFFF) {
            return null
        }
        return String(Character.toChars(cp))
    }
}
