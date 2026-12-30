/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.xcode.model.ext

import com.jetbrains.cidr.xcode.model.PBXGroup
import com.jetbrains.cidr.xcode.model.PBXObject
import com.jetbrains.cidr.xcode.model.PBXProjectFile
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

internal fun PBXProjectFile.addObject(entity: PBXObject) {
    val _ = packagePrivateAddObject.invokeWithArguments(this, entity, null)
}

private val packagePrivateAddObject: MethodHandle by lazy {
    MethodHandles.privateLookupIn(PBXProjectFile::class.java, MethodHandles.lookup()).findVirtual(
        PBXProjectFile::class.java,
        "addObject",
        MethodType.methodType(Void.TYPE, PBXObject::class.java, PBXGroup::class.java),
    )
}
