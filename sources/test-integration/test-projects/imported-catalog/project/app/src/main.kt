import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

fun main() = runBlocking {
    println(greeting(day = LocalDate(2026, 12, 31).toString()) + " and server $SERVER_VERSION")
}
