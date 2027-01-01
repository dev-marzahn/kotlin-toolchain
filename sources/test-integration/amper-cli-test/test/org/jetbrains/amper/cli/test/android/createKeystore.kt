package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.pathString

internal suspend fun createKeystore(keystore: Path, password: String, alias: String, signer: String) {
    runProcess(
        command = [
            (Path(System.getProperty("java.home")) / "bin" / "keytool").pathString,
            "-genkeypair", "-keyalg", "RSA", "-dname", "CN=$signer",
            "-keystore", keystore.pathString, "-storepass", password, "-alias", alias, "-keypass", password,
        ],
        outputMode = ProcessOutputMode.capture(),
    ).checkExitCodeIsZero()
}
