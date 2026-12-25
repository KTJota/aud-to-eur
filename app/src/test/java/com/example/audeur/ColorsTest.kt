package com.example.audeur

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

class ColorsTest {
    private fun colors(folder: String): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/colors.xml")).getElementsByTagName("color")
        return (0 until nodes.length).associate {
            nodes.item(it).attributes.getNamedItem("name").nodeValue to nodes.item(it).textContent
        }
    }

    private fun light(hex: String): Double {
        val (r, g, b) = hex.removePrefix("#").chunked(2).map {
            val c = it.toInt(16) / 255.0
            if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(a: String, b: String): Double {
        val (dark, bright) = listOf(light(a), light(b)).sorted()
        return (bright + 0.05) / (dark + 0.05)
    }

    @Test fun `text reads well in light and dark`() {
        for (folder in listOf("values", "values-night")) {
            val c = colors(folder)
            for (ink in listOf("ink", "muted", "accent", "caution")) {
                val ratio = contrast(c.getValue(ink), c.getValue("surface"))
                assertTrue("$folder $ink: $ratio", ratio >= 4.5)
            }
            assertTrue(contrast(c.getValue("on_accent"), c.getValue("accent")) >= 4.5)
        }
    }
}
