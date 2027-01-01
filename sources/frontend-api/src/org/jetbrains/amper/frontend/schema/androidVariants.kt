package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.EnumMap
import org.jetbrains.amper.frontend.SchemaEnum
import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode
import org.jetbrains.amper.frontend.api.Shorthand

class AndroidVariantSettings : SchemaNode() {
    @SchemaDoc("The variant whose build type, signing and ending of the application ID this variant takes over. " +
            "Required for every variant except `debug` and `release`, which cannot have it. " +
            "Dependencies and forbidden dependencies are not taken over.")
    val basedOn by nullableValue<String>()

    @SchemaDoc("The ending that this variant adds to `settings.android.applicationId`, for example `.debug`, " +
            "so that a device can have it installed beside other variants. " +
            "Defaults to the ending of the variant in `basedOn`. " +
            "`\"\"` gives the variant the application ID of the module.")
    val applicationIdSuffix by nullableValue<String>()

    @SchemaDoc("How this variant is signed: `debug` for the debug key, or the same properties as " +
            "`settings.android.signing`. Defaults to the signing of the variant in `basedOn`. " +
            "`debug` uses the debug key by default, and `release` uses `settings.android.signing`.")
    val signing by nullableValue<AndroidVariantSigningSettings>()

    @SchemaDoc("The modules and libraries that only this variant depends on, in addition to those of the module.")
    val dependencies by nullableValue<List<Dependency>>()

    @SchemaDoc("The modules and libraries that must never be part of this variant.")
    val forbiddenDependencies by nullableValue<List<ScopedDependency>>()
}

class AndroidVariantSigningSettings : AndroidSigningSettings() {
    @Shorthand
    @SchemaDoc("Signs with a key that needs no keystore properties. " +
            "Cannot be combined with `enabled`, `propertiesFile` or `environment`.")
    val key by nullableValue<AndroidSigningKey>()
}

enum class AndroidSigningKey(
    override val schemaValue: String,
    override val outdated: Boolean = false,
) : SchemaEnum {
    @SchemaDoc("The debug key of this machine")
    DEBUG("debug");

    companion object : EnumMap<AndroidSigningKey, String>(AndroidSigningKey::values, AndroidSigningKey::schemaValue)
}
