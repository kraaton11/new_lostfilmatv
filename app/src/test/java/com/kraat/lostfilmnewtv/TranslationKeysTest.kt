package com.kraat.lostfilmnewtv

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class TranslationKeysTest {
    private val formatToken = Regex("""%%|%(?:[0-9]+[$])?[a-zA-Z]""")

    @Test
    fun englishTranslationTracksRussianKeysAndFormatArguments() {
        val source = signatures("src/main/res/values/strings.xml")
        assertEquals(source, signatures("translations/values-en/strings.xml"))
    }

    private fun signatures(path: String): List<String> {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val nodes = factory.newDocumentBuilder().parse(File(path)).documentElement.childNodes
        return (0 until nodes.length).mapNotNull { index ->
            val item = nodes.item(index) as? Element ?: return@mapNotNull null
            val key = item.tagName + "/" + item.getAttribute("name")
            val forms = item.getElementsByTagName("item")
            val signature = if (item.tagName == "plurals") {
                val variants = (0 until forms.length).map { tokens(forms.item(it).textContent) }
                check(variants.distinct().size == 1) { "Inconsistent arguments in $path: $key" }
                variants.first()
            } else {
                tokens(item.textContent)
            }
            "$key $signature"
        }.sorted()
    }

    private fun tokens(text: String): List<String> =
        formatToken.findAll(text).map { it.value }.sorted().toList()
}
