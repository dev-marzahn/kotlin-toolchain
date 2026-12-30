package org.jetbrains.amper.desktop.packaging

class DesktopPackagingException(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause)
