package org.jetbrains.amper.jdk.provisioning

import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.schema.JdkSelectionMode
import org.jetbrains.amper.frontend.schema.JvmDistribution
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.test.TempDirExtension
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.extension.RegisterExtension
import uk.org.webcompere.systemstubs.environment.EnvironmentVariables
import uk.org.webcompere.systemstubs.jupiter.SystemStubsExtension
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.minutes

@ExtendWith(SystemStubsExtension::class)
class JavaHomeDistributionTest {

    @RegisterExtension
    private val tempDirExtension = TempDirExtension()

    private val oracleGraalVmRelease = readReleaseFile("oracle-graalvm-25.0.4")
    private val graalVmCommunityRelease = readReleaseFile("graalvm-community-25.0.2")

    private val graalVmCommunityReleaseWithoutImplementor = readReleaseFile("graalvm-community-20.3.0")

    private val graalVmEnterpriseReleaseWithoutImplementor = """
        JAVA_VERSION="11.0.9"
        GRAALVM_VERSION="20.3.0"
        SOURCE="compiler:16055f1ffaf7 substratevm-enterprise:fcc1292a05e8 vm-enterprise:fcc1292a05e8 graal-enterprise:fcc1292a05e8"
    """.trimIndent()

    private val oracleOpenJdkRelease = """
        IMPLEMENTOR="Oracle Corporation"
        JAVA_VERSION="25.0.1"
        SOURCE=".:git:78770bfaefd2"
    """.trimIndent()

    private val oraclePaidJdkRelease = """
        IMPLEMENTOR="Oracle Corporation"
        JAVA_VERSION="25.0.1"
        SOURCE=".:git:862c85bc42b7 open:git:78770bfaefd2"
    """.trimIndent()

    @Test
    fun `Oracle GraalVM is used when requested with its license acknowledged`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(oracleGraalVmRelease)
            assertJavaHomeUsedAs(
                expectedDistribution = JvmDistribution.OracleGraalVM,
                distributions = [JvmDistribution.OracleGraalVM],
                acknowledgedLicenses = [JvmDistribution.OracleGraalVM],
            )
        }

    @Test
    fun `GraalVM Community Edition is used when requested`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(graalVmCommunityRelease)
            assertJavaHomeUsedAs(
                expectedDistribution = JvmDistribution.GraalVMCommunityEdition,
                distributions = [JvmDistribution.GraalVMCommunityEdition],
            )
        }

    @Test
    fun `Oracle GraalVM is used for any distribution once its license is acknowledged`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(oracleGraalVmRelease)
            assertJavaHomeUsedAs(
                expectedDistribution = JvmDistribution.OracleGraalVM,
                acknowledgedLicenses = [JvmDistribution.OracleGraalVM],
            )
        }

    @Test
    fun `Oracle GraalVM without acknowledged license is refused in javaHome mode`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(oracleGraalVmRelease)
            assertEquals(
                JdkResult.Failure(
                    "JDK selection mode is set to `javaHome` but the JDK in `JAVA_HOME` does not match the selection " +
                            "criteria: license non acknowledged for distribution `oracleGraalVM`. If you accept its " +
                            "license terms, add `oracleGraalVM` to `settings.jvm.jdk.acknowledgedLicenses`"
                ),
                getJdk(JdkSelectionMode.javaHome),
            )
        }

    @Test
    fun `another JDK is provisioned in auto mode in place of Oracle GraalVM without acknowledged license`(
        environment: EnvironmentVariables,
    ) = runTestWithMdc(timeout = 10.minutes) {
        environment.setJavaHome(oracleGraalVmRelease)
        val result = assertIs<JdkResult.Provisioned>(getJdk(JdkSelectionMode.auto))
        assertNotEquals(JvmDistribution.OracleGraalVM, result.jdk.distribution)
    }

    @Test
    fun `GraalVM Community Edition needs no license`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(graalVmCommunityRelease)
            assertJavaHomeUsedAs(expectedDistribution = JvmDistribution.GraalVMCommunityEdition)
        }

    @Test
    fun `GraalVM Community Edition from before it had an implementor is used when requested`(
        environment: EnvironmentVariables,
    ) = runTestWithMdc(timeout = 1.minutes) {
        environment.setJavaHome(graalVmCommunityReleaseWithoutImplementor)
        assertJavaHomeUsedAs(
            expectedDistribution = JvmDistribution.GraalVMCommunityEdition,
            majorVersion = 11,
            distributions = [JvmDistribution.GraalVMCommunityEdition],
        )
    }

    @Test
    fun `GraalVM Enterprise Edition from before it had an implementor needs its license acknowledged`(
        environment: EnvironmentVariables,
    ) = runTestWithMdc(timeout = 1.minutes) {
        environment.setJavaHome(graalVmEnterpriseReleaseWithoutImplementor)
        assertIs<JdkResult.Failure>(getJdk(JdkSelectionMode.javaHome, majorVersion = 11))
        assertJavaHomeUsedAs(
            expectedDistribution = JvmDistribution.OracleGraalVM,
            majorVersion = 11,
            acknowledgedLicenses = [JvmDistribution.OracleGraalVM],
        )
    }

    @Test
    fun `Oracle OpenJDK is not mistaken for Oracle GraalVM`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(oracleOpenJdkRelease)
            assertJavaHomeUsedAs(expectedDistribution = JvmDistribution.OracleOpenJdk)
        }

    @Test
    fun `an unrecognized JDK is used when any distribution is accepted`(environment: EnvironmentVariables) =
        runTestWithMdc(timeout = 1.minutes) {
            environment.setJavaHome(oraclePaidJdkRelease)
            assertJavaHomeUsedAs(expectedDistribution = null)
        }

    private fun readReleaseFile(name: String): String =
        checkNotNull(javaClass.getResource("/release-files/$name")) { "Missing test resource $name" }.readText()

    private fun EnvironmentVariables.setJavaHome(releaseFileContent: String) {
        val jdkHome = createFakeJavaHome(
            javaHome = tempDirExtension.path / "jdk",
            releaseFileContent = releaseFileContent,
            executables = ["java", "javac", "java.exe", "javac.exe"],
        )
        set("JAVA_HOME", jdkHome.pathString)
    }

    private suspend fun assertJavaHomeUsedAs(
        expectedDistribution: JvmDistribution?,
        majorVersion: Int = 25,
        distributions: List<JvmDistribution>? = null,
        acknowledgedLicenses: List<JvmDistribution> = [],
    ) {
        val result = getJdk(JdkSelectionMode.javaHome, majorVersion, distributions, acknowledgedLicenses)
        assertEquals(expectedDistribution, assertIs<JdkResult.FoundInJavaHome>(result).jdk.distribution)
    }

    private suspend fun getJdk(
        selectionMode: JdkSelectionMode,
        majorVersion: Int = 25,
        distributions: List<JvmDistribution>? = null,
        acknowledgedLicenses: List<JvmDistribution> = [],
    ): JdkResult {
        val criteria = JdkProvisioningCriteria(
            majorVersion = majorVersion,
            distributions = distributions,
            acknowledgedLicenses = acknowledgedLicenses,
        )
        return context(NoopProblemReporter, NoopEventSink) {
            createTestJdkProvider(tempDirExtension.path).getJdk(criteria, selectionMode)
        }
    }
}
