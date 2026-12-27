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
}
