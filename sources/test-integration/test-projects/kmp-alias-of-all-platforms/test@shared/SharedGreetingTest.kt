import kotlin.test.Test
import kotlin.test.assertEquals

actual fun expectedGroup() = "shared"

class SharedGreetingTest {
    @Test
    fun greetsTheSharedGroup() = assertEquals(expectedGreeting(), sharedGreeting())
}
