/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.android.packaging.SigningKey
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.schema.KeystoreProperty
import org.jetbrains.amper.frontend.schema.storeFile
import org.jetbrains.amper.stdlib.properties.readProperties
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists

internal class AndroidAppSigning(private val signing: AndroidSigning, private val moduleDir: Path) {
    val inputFiles: List<Path>
        get() = when (signing) {
            AndroidSigning.DebugKey -> [debugKeystore]
            is AndroidSigning.Keystore -> listOfNotNull(signing.propertiesFile, declaredKeystore(signing.propertiesFile))
            AndroidSigning.Unsigned -> []
        }

    val cacheValues: Map<String, String>
        get() = mapOf("signing" to signing.toString())

    fun loadKey(): SigningKey? = when (signing) {
        AndroidSigning.DebugKey -> SigningKey.loadOrCreateDebugKey(debugKeystore)
        is AndroidSigning.Keystore -> loadKeystoreKey(signing.propertiesFile)
        AndroidSigning.Unsigned -> null
    }

    private fun declaredKeystore(propertiesFile: Path): Path? {
        if (!propertiesFile.exists()) return null
        return propertiesFile.readProperties().storeFile?.let(::resolveKeystore)
    }

    private fun resolveKeystore(storeFile: String): Path = moduleDir / storeFile

    private fun loadKeystoreKey(propertiesFile: Path): SigningKey? {
        if (!propertiesFile.exists()) {
            logger.warn("Signing properties file $propertiesFile not found. Signing will not be configured")
            return null
        }
        val properties = propertiesFile.readProperties()
        fun required(property: KeystoreProperty): String = properties.getProperty(property.key)
            ?: userReadableError("Signing properties file $propertiesFile has no value for '${property.key}'")
        return SigningKey.load(
            keystore = resolveKeystore(required(KeystoreProperty.StoreFile)),
            storePassword = required(KeystoreProperty.StorePassword),
            alias = required(KeystoreProperty.KeyAlias),
            keyPassword = required(KeystoreProperty.KeyPassword),
        )
    }

    private companion object {
        val logger = LoggerFactory.getLogger(AndroidAppSigning::class.java)

        val debugKeystore: Path
            get() = AndroidLocationsSingleton.prefsLocation / "debug.keystore"
    }
}
