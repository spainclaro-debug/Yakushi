package uy.kohesive.injekt.api

import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.concurrent.ConcurrentHashMap

open class TypeReference<T> {
    open val type: Type
        get() = (javaClass.genericSuperclass as? ParameterizedType)
            ?.actualTypeArguments?.firstOrNull() ?: Any::class.java
}

/** Reified type reference used by compiled Tachiyomi extensions. */
open class FullTypeReference<T> : TypeReference<T>() {
    private val resolvedType: Type =
        (javaClass.genericSuperclass as? ParameterizedType)
            ?.actualTypeArguments?.firstOrNull() ?: Any::class.java

    override val type: Type
        get() = resolvedType
}

interface InjektFactory {
    fun <R> getInstance(type: Type): R
}

class InjektScope : InjektFactory {
    private val values = ConcurrentHashMap<Type, Any>()

    fun register(type: Type, value: Any) {
        values[type] = value
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R> getInstance(type: Type): R {
        val key: Type = when (type) {
            is Class<*> -> type
            is ParameterizedType -> type.rawType
            else -> type
        }
        val value = values[key]
            ?: values.entries.firstOrNull { (registered, _) ->
                registered is Class<*> && registered.name == key.typeName
            }?.value
            ?: error("No Tachiyomi runtime service registered for $type")
        return value as R
    }
}
