package com.kraat.lostfilmnewtv

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class TranslationKeysTest {
    @Test
    fun englishTranslationTracksRussianResources() {
        val source = keys("src/main/res/values/strings.xml")
        assertEquals(source, keys("translations/values-en/strings.xml"))
    }

    private fun keys(path: String): List<String> {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val nodes = factory.newDocumentBuilder().parse(File(path)).documentElement.childNodes
        return (0 until nodes.length).mapNotNull { index ->
            val item = nodes.item(index) as? Element ?: return@mapNotNull null
            item.tagName + "/" + item.getAttribute("name")
        }.sorted()
    }
}
