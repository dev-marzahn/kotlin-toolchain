package org.jetbrains.amper.frontend.serialization

import org.jetbrains.amper.frontend.api.DefaultTrace
import org.jetbrains.amper.frontend.contexts.EmptyContexts
import org.jetbrains.amper.frontend.tree.PathNode
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertEquals

class YamlSerializerTest {

    @Test
    fun `an absolute path keeps its root`() {
        val root = Path("").absolute().root

        assertEquals(
            expected = "${root.pathString.replace('\\', '/')}keys/release.jks  # default",
            actual = serialize(root / "keys" / "release.jks"),
        )
    }

    @Test
    fun `a relative path stays relative`() {
        assertEquals("../keys/release.jks  # default", serialize(Path("..") / "keys" / "release.jks"))
    }

    private fun serialize(path: Path): String =
        YamlSerializer().serialize(PathNode(path, DefaultTrace, EmptyContexts))
}
