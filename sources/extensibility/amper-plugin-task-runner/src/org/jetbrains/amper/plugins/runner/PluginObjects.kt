/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.plugins.runner

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.javaMethod

internal fun createPluginObjects(values: List<PluginValue>, pluginClassLoader: ClassLoader): List<Any?> = buildList {
    for (value in values) {
        add(value.toPluginObject(children = this, pluginClassLoader))
    }
}

private fun PluginValue.toPluginObject(children: List<Any?>, pluginClassLoader: ClassLoader): Any? = when (this) {
    is PluginValue.NullValue -> null
    is PluginValue.BooleanValue -> value
    is PluginValue.IntValue -> value
    is PluginValue.StringValue -> value
    is PluginValue.PathValue -> value
    is PluginValue.EnumValue ->
        pluginClassLoader.loadClass(className).enumConstants.first { (it as Enum<*>).name == entryName }
    is PluginValue.ListValue -> items.map(children::get)
    is PluginValue.MapValue -> entries.mapValues { [_, index] -> children[index] }
    is PluginValue.ObjectValue -> createProxy(
        publicInterface = pluginClassLoader.loadClass(interfaceName),
        properties = properties.mapValues { [_, index] -> children[index] },
        stringRepresentation = stringRepresentation,
    )
}

private fun createProxy(
    publicInterface: Class<*>,
    properties: Map<String, Any?>,
    stringRepresentation: String,
): Any {
    val propertyNamesByGetter = publicInterface.kotlin.memberProperties.associate { it.getter.javaMethod to it.name }
    val handler = InvocationHandler { proxy: Any, method: Method, args: Array<out Any?>? ->
        when (method.name) {
            "toString" -> stringRepresentation
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> args?.get(0) === proxy
            else -> {
                val name = propertyNamesByGetter[method]
                    ?: error("Unhandled method $method: not a property getter")
                check(name in properties) { "Unhandled method $method: the property has no value" }
                properties[name]
            }
        }
    }
    return Proxy.newProxyInstance(publicInterface.classLoader, arrayOf(publicInterface), handler)
}
