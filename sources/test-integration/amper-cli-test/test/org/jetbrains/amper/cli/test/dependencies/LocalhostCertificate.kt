package org.jetbrains.amper.cli.test.dependencies

import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import java.nio.file.Path
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.pathString

private const val PASSWORD = "changeit"
private const val ALIAS = "localhost"

internal class LocalhostCertificate private constructor(
    val serverContext: SSLContext,
    val trustStore: Path,
) {

    companion object {
        suspend fun create(directory: Path): LocalhostCertificate {
            val javaHome = Path(System.getProperty("java.home"))
            val serverStore = createServerStore(javaHome, directory.createDirectories() / "server.p12")

            val trusted = KeyStore.getInstance((javaHome / "lib/security/cacerts").toFile(), PASSWORD.toCharArray())
            trusted.setCertificateEntry(ALIAS, serverStore.getCertificate(ALIAS))
            val trustStore = directory / "trusted.p12"
            trustStore.outputStream().use { trusted.store(it, PASSWORD.toCharArray()) }

            return LocalhostCertificate(serverStore.toServerContext(), trustStore)
        }
    }
}

private suspend fun createServerStore(javaHome: Path, file: Path): KeyStore {
    val _ = runProcess(
        command = [
            (javaHome / "bin/keytool").pathString,
            "-genkeypair", "-alias", ALIAS, "-keyalg", "EC", "-dname", "CN=localhost", "-ext", "san=ip:127.0.0.1",
            "-storetype", "PKCS12", "-keystore", file.pathString, "-storepass", PASSWORD,
        ],
        outputMode = ProcessOutputMode.capture(),
    ).checkExitCodeIsZero()
    return KeyStore.getInstance(file.toFile(), PASSWORD.toCharArray())
}

private fun KeyStore.toServerContext(): SSLContext {
    val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        .apply { init(this@toServerContext, PASSWORD.toCharArray()) }
        .keyManagers
    return SSLContext.getInstance("TLS").apply { init(keyManagers, null, null) }
}
