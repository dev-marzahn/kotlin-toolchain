import kotlin.test.Test
import kotlin.test.assertEquals

class JavaVersionTest {
    @Test
    fun `the tests run on Java 27`() {
        println("java.version=${System.getProperty("java.version")}")
        assertEquals(27, Runtime.version().feature())
    }
}
