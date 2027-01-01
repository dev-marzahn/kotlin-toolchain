import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal fun Path.writeTextIfChanged(text: String) {
    val isUpToDate = exists() && readText() == text
    if (!isUpToDate) createParentDirectories().writeText(text)
}
