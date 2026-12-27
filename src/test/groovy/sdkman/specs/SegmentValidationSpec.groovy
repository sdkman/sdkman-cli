package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

class SegmentValidationSpec extends SdkmanEnvSpecification {

	def "should accept only a single path segment as a version"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_is_valid_segment '$segment'")

		then:
		bash.status == expectedStatus

		where:
		segment          | expectedStatus
		'17.0.9-tem'     | 0
		'21.0.1+12-open' | 0
		'my_jdk'         | 0
		'a..b'           | 0
		''               | 1
		'.'              | 1
		'..'             | 1
		'../x'           | 1
		'a/b'            | 1
	}

	def "should accept only a single path segment without '=' as a candidate"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_is_valid_candidate '$candidate'")

		then:
		bash.status == expectedStatus

		where:
		candidate  | expectedStatus
		'java'     | 0
		'path=foo' | 1
		'../java'  | 1
		'..'       | 1
	}

	def "should reject an invalid candidate with a stop message"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_check_candidate_valid '../java'")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../java is not a valid candidate.')
	}

	def "should reject an invalid version with a stop message"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_check_version_valid java '../x'")

		then:
		bash.status == 1
		bash.output.contains('Stop! ../x is not a valid java version.')
	}

	def "should accept a valid candidate and version silently"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_check_candidate_valid java")
		def candidateStatus = bash.status
		def candidateOutput = bash.output
		bash.execute("__sdkman_check_version_valid java 17.0.9-tem")

		then:
		candidateStatus == 0
		!candidateOutput.contains('Stop!')
		bash.status == 0
		!bash.output.contains('Stop!')
	}
}
