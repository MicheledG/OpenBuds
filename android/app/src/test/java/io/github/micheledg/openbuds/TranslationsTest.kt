// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Every translatable string has an Italian one (see adr/0024-italian-and-per-app-language.md). */
class TranslationsTest {
    /** Name to text, for every string, plural and array that may be translated. */
    private fun strings(folder: String): Map<String, String> {
        // Unit tests run in the module directory.
        val file = File("src/main/res/$folder/strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        return (0 until root.childNodes.length)
            .mapNotNull { root.childNodes.item(it) as? Element }
            .filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    private fun placeholders(text: String) = placeholder.findAll(text).map { it.value }.toList().sorted()

    @Test
    fun italianHasEveryStringAndNoOther() {
        val english = strings("values")
        assertTrue(english.isNotEmpty())
        assertEquals(english.keys.sorted(), strings("values-it").keys.sorted())
    }

    @Test
    fun italianKeepsThePlaceholders() {
        val italian = strings("values-it")
        strings("values").forEach { (name, text) -> assertEquals(name, placeholders(text), placeholders(italian[name].orEmpty())) }
    }
}
