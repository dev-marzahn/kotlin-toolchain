package org.jetbrains.amper.android.packaging

class AndroidPackagingException(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause)
