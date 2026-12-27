package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

import java.nio.file.Files
import java.nio.file.LinkOption

class UseCommandSpec extends SdkmanEnvSpecification {

	def setup() {
		new File(sdkmanDotDirectory, 'x').mkdirs()
	}

	def "should reject a path-like version without changing the shell"() {
		given:
		installCandidate('java', '17.0.9-tem', true)

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		def stateBefore = shellState()

		when:
		bash.execute("sdk use java $version")

		then:
		bash.status == 1
		bash.output.contains("Stop! $version is not a valid java version.")
		shellState() == stateBefore

		where:
		version << ['../../x', '..', '.', '../../missing']
	}

	def "should not create a current link for a path-like version"() {
		given:
		installCandidate('java', '17.0.9-tem', false)

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/java/../../x" ]]')
		assert bash.status == 0
		def stateBefore = shellState()

		when:
		bash.execute("sdk use java ../../x")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../../x is not a valid java version.')
		shellState() == stateBefore
		!Files.exists(candidatesDirectory.toPath().resolve('java/current'), LinkOption.NOFOLLOW_LINKS)
	}

	def "should rewrite a PATH entry whose version contains glob characters"() {
		given:
		installCandidate('java', '17.0.9-tem', true)
		installCandidate('java', 'a[b]c', false)

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk use java 'a[b]c'")
		def stateWithGlobVersion = shellState()
		bash.execute("sdk use java 17.0.9-tem")
		def stateAfter = shellState()

		then:
		stateWithGlobVersion.contains('java/a[b]c/bin')
		stateAfter.contains('java/17.0.9-tem/bin')
		!stateAfter.contains('a[b]c')
	}

	def "should reject a path-like candidate passed directly to __sdk_use"() {
		given:
		new File(sdkmanDotDirectory, 'java/17.0.9-tem').mkdirs()

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/../java/17.0.9-tem" ]]')
		assert bash.status == 0
		def stateBefore = shellState()

		when:
		bash.execute("__sdk_use ../java 17.0.9-tem")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../java is not a valid candidate.')
		!Files.exists(sdkmanDotDirectory.toPath().resolve('java/current'), LinkOption.NOFOLLOW_LINKS)
		shellState() == stateBefore
	}
}
