package app.farvater.vpn

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocaleResourcesTest {
    private val placeholders = Regex("%(\\d+)\$([sdf])")

    private fun entries(folder: String, file: String): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val doc = factory.newDocumentBuilder().parse(File("src/main/res/$folder/$file"))
        val children = doc.documentElement.childNodes
        return buildMap {
            for (i in 0 until children.length) {
                val node = children.item(i)
                val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
                assertFalse("Duplicate resource $name in $folder", containsKey(name))
                put(name, node.textContent)
            }
        }
    }

    private fun locales(): List<String> = File("src/main/res").listFiles { file ->
        file.isDirectory && file.name.startsWith("values-") && File(file, "strings.xml").isFile
    }?.map { it.name }?.sorted() ?: emptyList()

    @Test fun everyUiStringIsTranslatedInEveryLocale() {
        val russian = entries("values", "strings.xml")
        val folders = locales()
        assertTrue(folders.isNotEmpty())
        for (folder in folders) {
            val translated = entries(folder, "strings.xml")
            assertEquals(folder, russian.keys, translated.keys)
            russian.forEach { (name, text) ->
                val actual = translated.getValue(name)
                assertTrue("$folder/$name is empty", actual.isNotBlank())
                assertEquals("Arguments in $folder/$name", placeholders.findAll(text).map { it.value }.toSet(),
                    placeholders.findAll(actual).map { it.value }.toSet())
            }
        }
    }

    @Test fun pluralResourcesExistInEveryLanguage() {
        val russian = entries("values", "plurals.xml")
        for (folder in locales()) {
            assertEquals(folder, russian.keys, entries(folder, "plurals.xml").keys)
        }
    }
}
