/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.android.packaging.SigningKey
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.schema.KeystoreProperty
import org.jetbrains.amper.stdlib.properties.readProperties
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists

internal val SigningKey?.cacheValues: Map<String, String>
    get() = mapOf("signingKey" to this?.aliasAndCertificateFingerprint.orEmpty())

internal class AndroidAppSigning(private val signing: AndroidSigning, private val moduleDir: Path) {
    suspend fun loadKey(readEnvironment: (String) -> String?): SigningKey? = reportingPackagingErrors {
        when (signing) {
            AndroidSigning.DebugKey -> SigningKey.loadOrCreateDebugKey(debugKeystore)
            is AndroidSigning.Keystore -> loadKeystoreKey(signing.propertiesFile)
            is AndroidSigning.Environment -> loadEnvironmentKey(signing, readEnvironment)
            AndroidSigning.Unsigned -> null
        }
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

    private fun loadEnvironmentKey(
        names: AndroidSigning.Environment,
        readEnvironment: (String) -> String?,
    ): SigningKey? {
        val values = setOf(names.storeFile, names.storePassword, names.keyAlias, names.keyPassword)
            .associateWith { readEnvironment(it).orEmpty() }
        val missing = values.filterValues { it.isBlank() }.keys
        if (missing.size == values.size) {
            logger.warn(
                "The app is not signed, because none of the environment variables with its key is set: {}",
                missing.joinToString(),
            )
            return null
        }
        if (missing.isNotEmpty()) {
            userReadableError(
                "Cannot sign the app, because some of the environment variables with its key are not set: " +
                        missing.joinToString()
            )
        }
        return SigningKey.load(
            keystore = resolveKeystore(values.getValue(names.storeFile)),
            storePassword = values.getValue(names.storePassword),
            alias = values.getValue(names.keyAlias),
            keyPassword = values.getValue(names.keyPassword),
        )
    }

    private companion object {
        val logger = LoggerFactory.getLogger(AndroidAppSigning::class.java)

        val debugKeystore: Path
            get() = AndroidLocationsSingleton.prefsLocation / "debug.keystore"
    }
}
