package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

class PathHelpersSpec extends SdkmanEnvSpecification {

	def "should replace a PATH entry literally despite glob and ampersand characters"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('export PATH="/c/java/a[b]c/bin:/c/java/a[b]c:/c/java/abc/bin:$PATH"')

		when:
		bash.execute("__sdkman_replace_path_entry '/c/java/a[b]c' '/c/java/x&y'")
		bash.execute('echo "$PATH"')

		then:
		bash.output.contains('/c/java/x&y/bin:/c/java/x&y:/c/java/abc/bin:')
	}

	def "should keep empty, prefix-sharing and trailing PATH entries untouched"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute('(PATH="/c/java/17/bin::/c/java/17.0.1/bin:/x:"; __sdkman_replace_path_entry "/c/java/17" "/c/java/21"; echo "[$PATH]")')

		then:
		bash.output.contains('[/c/java/21/bin::/c/java/17.0.1/bin:/x:]')
	}
}
