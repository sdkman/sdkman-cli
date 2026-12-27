package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

import java.nio.file.Files
import java.nio.file.LinkOption

class DefaultCommandSpec extends SdkmanEnvSpecification {

	def setup() {
		installCandidate('java', '17.0.9-tem', true)
		new File(sdkmanDotDirectory, 'x').mkdirs()
	}

	def "should reject a path-like version without changing the default"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/java/../../x" ]]')
		assert bash.status == 0
		def stateBefore = shellState()

		when:
		bash.execute("sdk default java ../../x")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../../x is not a valid java version.')
		shellState() == stateBefore
	}

	def "should reject a path-like candidate passed directly to __sdk_default"() {
		given:
		new File(sdkmanDotDirectory, 'java/17.0.9-tem').mkdirs()

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('SDKMAN_AVAILABLE=false')
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/../java/17.0.9-tem" ]]')
		assert bash.status == 0
		def stateBefore = shellState()

		when:
		bash.execute("__sdk_default ../java 17.0.9-tem")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../java is not a valid candidate.')
		!Files.exists(sdkmanDotDirectory.toPath().resolve('java/current'), LinkOption.NOFOLLOW_LINKS)
		shellState() == stateBefore
	}

	def "should set the resolved current version as default when no version is given"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk default java")

		then:
		bash.status == 0
		bash.output.contains('Default java version set to 17.0.9-tem')
	}

	def "should reject a path-like candidate before resolving its version in __sdk_default"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('SDKMAN_AVAILABLE=false')

		when:
		bash.execute("__sdk_default ../missing 1.0")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../missing is not a valid candidate.')
	}
}
