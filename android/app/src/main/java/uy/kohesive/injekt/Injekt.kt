@file:JvmName("InjektKt")

package uy.kohesive.injekt

import uy.kohesive.injekt.api.InjektScope

/** Global Injekt registry used by compiled Tachiyomi extensions. */
val Injekt: InjektScope = InjektScope()
