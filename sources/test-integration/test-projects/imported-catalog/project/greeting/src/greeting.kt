import kotlinx.coroutines.yield
import org.junit.platform.launcher.LauncherDiscoveryRequest

suspend fun greeting(day: String): String {
    yield()
    return "Hello on $day from ${LauncherDiscoveryRequest::class.simpleName}"
}
