package org.jetbrains.amper.dependency.resolution.trust

@RequiresOptIn("A context checks no signature unless its trustCheck is set. Set it to the check of the project's trusted keys.")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CONSTRUCTOR)
annotation class MustSetTrustCheck
