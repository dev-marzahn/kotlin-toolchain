import com.example.lib.Greeting
import kotlin.reflect.full.memberProperties

fun main() {
    println("The greeting has ${Greeting::class.memberProperties.single().name}")
}
