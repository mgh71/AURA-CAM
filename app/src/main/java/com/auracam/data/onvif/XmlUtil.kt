package com.auracam.data.onvif

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** Minimal, dependency-free XML helpers. Works identically on Android and on the plain JVM (unit tests). */
internal object XmlUtil {

    fun escape(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (c in value) {
            when {
                c == '&' -> out.append("&amp;")
                c == '<' -> out.append("&lt;")
                c == '>' -> out.append("&gt;")
                c == '"' -> out.append("&quot;")
                c == '\'' -> out.append("&apos;")
                // Characters that are illegal in XML 1.0 would make the camera reject the request.
                c < ' ' && c != '\t' && c != '\n' && c != '\r' -> Unit
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    fun parse(xml: String): Element {
        val text = xml.trimStart('﻿', ' ', '\t', '\r', '\n')
        // Cameras never need a DTD. Refusing it removes the whole XXE / entity-expansion class of problems.
        require(!text.contains("<!DOCTYPE", ignoreCase = true) && !text.contains("<!ENTITY", ignoreCase = true)) {
            "XML documents with a DTD are not accepted"
        }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
        return document.documentElement
    }
}

internal val Element.localTag: String
    get() = localName ?: tagName.substringAfter(':')

internal fun Element.elements(): List<Element> {
    val out = ArrayList<Element>()
    var node: Node? = firstChild
    while (node != null) {
        if (node.nodeType == Node.ELEMENT_NODE) out.add(node as Element)
        node = node.nextSibling
    }
    return out
}

internal fun Element.children(name: String): List<Element> = elements().filter { it.localTag == name }

internal fun Element.child(name: String): Element? = elements().firstOrNull { it.localTag == name }

internal fun Element.descendants(name: String): List<Element> {
    val out = ArrayList<Element>()
    fun walk(e: Element) {
        for (c in e.elements()) {
            if (c.localTag == name) out.add(c)
            walk(c)
        }
    }
    walk(this)
    return out
}

internal fun Element.descendant(name: String): Element? = descendants(name).firstOrNull()

internal fun Element.text(): String = (textContent ?: "").trim()

/** Text of the first direct child with this name, or null. */
internal fun Element.childText(name: String): String? = child(name)?.text()?.takeIf { it.isNotEmpty() }

/** Attribute value, or null when absent/empty (DOM returns "" for missing attributes). */
internal fun Element.attr(name: String): String? = getAttribute(name).takeIf { it.isNotEmpty() }
