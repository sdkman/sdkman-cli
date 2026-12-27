package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

class HomeCommandSpec extends SdkmanEnvSpecification {

	def setup() {
		new File(sdkmanDotDirectory, 'x').mkdirs()
		new File(sdkmanDotDirectory, 'java/17.0.9-tem').mkdirs()
	}

	def "should reject a path-like version"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/java/../../x" ]]')
		assert bash.status == 0

		when:
		bash.execute("sdk home java ../../x")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../../x is not a valid java version.')
		!bash.output.contains('candidates/java/../../x')
	}

	def "should reject a path-like version that has no target directory"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ ! -e "$SDKMAN_CANDIDATES_DIR/java/../../missing" ]]')
		assert bash.status == 0

		when:
		bash.execute("sdk home java ../../missing")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../../missing is not a valid java version.')
	}

	def "should reject a path-like candidate"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/../java/17.0.9-tem" ]]')
		assert bash.status == 0

		when:
		bash.execute("sdk home ../java 17.0.9-tem")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../java is not a valid candidate.')
		!bash.output.contains('candidates/../java/17.0.9-tem')
	}
}
