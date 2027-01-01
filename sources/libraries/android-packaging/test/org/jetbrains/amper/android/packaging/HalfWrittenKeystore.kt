package org.jetbrains.amper.android.packaging

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.Security
import java.security.cert.Certificate
import java.util.Date
import java.util.Enumeration

internal inline fun <T> pausingHalfwayThroughEachKeystore(noinline onHalfWritten: () -> Unit, block: () -> T): T {
    val provider = HalfwayPausingProvider(onHalfWritten)
    val _ = Security.insertProviderAt(provider, 1)
    try {
        return block()
    } finally {
        Security.removeProvider(provider.name)
    }
}

internal class HalfwayPausingProvider(onHalfWritten: () -> Unit) : Provider("HalfwayPausing", "1", "") {
    init {
        val type = KeyStore.getDefaultType()
        val original = KeyStore.getInstance(type).provider
        putService(object : Service(this, "KeyStore", type, HalfwayPausingKeystore::class.java.name, null, null) {
            override fun newInstance(constructorParameter: Any?): Any =
                HalfwayPausingKeystore(KeyStore.getInstance(type, original), onHalfWritten)
        })
    }
}

private class HalfwayPausingKeystore(
    private val keystore: KeyStore,
    private val onHalfWritten: () -> Unit,
) : KeyStoreSpi() {
    override fun engineStore(stream: OutputStream, password: CharArray) {
        val content = ByteArrayOutputStream().also { keystore.store(it, password) }.toByteArray()
        val half = content.size / 2
        stream.write(content, 0, half)
        stream.flush()
        onHalfWritten()
        stream.write(content, half, content.size - half)
    }

    override fun engineLoad(stream: InputStream?, password: CharArray?) = keystore.load(stream, password)
    override fun engineGetKey(alias: String, password: CharArray?): Key? = keystore.getKey(alias, password)
    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = keystore.getCertificateChain(alias)
    override fun engineGetCertificate(alias: String): Certificate? = keystore.getCertificate(alias)
    override fun engineGetCreationDate(alias: String): Date? = keystore.getCreationDate(alias)
    override fun engineGetCertificateAlias(certificate: Certificate): String? = keystore.getCertificateAlias(certificate)
    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) =
        keystore.setKeyEntry(alias, key, password, chain)
    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) =
        keystore.setKeyEntry(alias, key, chain)
    override fun engineSetCertificateEntry(alias: String, certificate: Certificate) =
        keystore.setCertificateEntry(alias, certificate)
    override fun engineDeleteEntry(alias: String) = keystore.deleteEntry(alias)
    override fun engineAliases(): Enumeration<String> = keystore.aliases()
    override fun engineContainsAlias(alias: String): Boolean = keystore.containsAlias(alias)
    override fun engineSize(): Int = keystore.size()
    override fun engineIsKeyEntry(alias: String): Boolean = keystore.isKeyEntry(alias)
    override fun engineIsCertificateEntry(alias: String): Boolean = keystore.isCertificateEntry(alias)
}
