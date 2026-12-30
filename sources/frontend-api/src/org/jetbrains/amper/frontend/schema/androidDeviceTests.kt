package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule

fun AndroidSettings.testApplicationId(testModule: AmperModule): String =
    applicationId ?: effectiveNamespace(testModule)
