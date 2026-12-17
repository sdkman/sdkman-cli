package sdkman.specs

import spock.lang.Specification
import spock.lang.Unroll

import java.nio.file.Files

class NextVersionSpec extends Specification {

	static final File SCRIPT = new File("bin/next-version.sh").absoluteFile

	File repo

	void setup() {
		repo = Files.createTempDirectory("next-version").toFile()
		run(["git", "init", "-q"])
	}

	void cleanup() {
		repo.deleteDir()
	}

	@Unroll
	def "it should bump the newest tag at the #level level"() {
		given:
		tag("5.24.3", "2026-01-01T00:00:00Z")

		when:
		def result = nextVersion(level)

		then:
		result.exit == 0
		result.out == "$next\n"
		result.err == ""

		where:
		level   | next
		"patch" | "5.24.4"
		"minor" | "5.25.0"
		"major" | "6.0.0"
	}

	def "it should take the newest tag by creation date and not by version"() {
		given:
		tag("15.13.2", "2022-01-01T00:00:00Z")
		tag("5.24.0", "2026-01-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 0
		result.out == "5.24.1\n"
	}

	def "it should take the higher version when two tags share a creation date"() {
		given:
		tagOneCommit(["5.24.1", "5.25.0"], "2026-01-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 0
		result.out == "5.25.1\n"
	}

	def "it should date an annotated tag by its creation and not by its commit"() {
		given:
		tag("5.24.1", "2026-01-01T00:00:00Z")
		annotatedTag("5.24.2", "2026-02-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 0
		result.out == "5.24.3\n"
	}

	def "it should ignore the rolling latest tag"() {
		given:
		tag("5.24.0", "2026-01-01T00:00:00Z")
		tag("latest", "2026-02-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 0
		result.out == "5.24.1\n"
	}

	def "it should ignore tags that are not a bare X.Y.Z version"() {
		given:
		tag("5.24.0", "2026-01-01T00:00:00Z")
		tag("v5.25.0", "2026-02-01T00:00:00Z")
		tag("5.25.0-rc1", "2026-03-01T00:00:00Z")
		tag("05.1.0", "2026-04-01T00:00:00Z")
		tag("5.08.0", "2026-05-01T00:00:00Z")
		tag("5.8.01", "2026-06-01T00:00:00Z")

		when:
		def result = nextVersion("minor")

		then:
		result.exit == 0
		result.out == "5.25.0\n"
	}

	def "it should fail when the next tag already exists"() {
		given:
		tag("5.24.1", "2025-12-01T00:00:00Z")
		tag("5.24.0", "2026-01-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 1
		result.out == ""
		result.err.contains("5.24.1")
	}

	def "it should fail when no tag is a bare X.Y.Z version"() {
		given:
		tag("latest", "2026-01-01T00:00:00Z")

		when:
		def result = nextVersion("patch")

		then:
		result.exit == 1
		result.out == ""
		result.err.contains("X.Y.Z")
	}

	@Unroll
	def "it should fail for the unknown level '#level'"() {
		given:
		tag("5.24.0", "2026-01-01T00:00:00Z")

		when:
		def result = level == null ? nextVersion() : nextVersion(level)

		then:
		result.exit == 1
		result.out == ""
		result.err.contains("patch|minor|major")

		where:
		level << [null, "", "huge"]
	}

	private Map nextVersion(String... level) {
		run(["bash", SCRIPT.path] + level.toList())
	}

	private void tag(String name, String date) {
		tagOneCommit([name], date)
	}

	private void tagOneCommit(List<String> names, String date) {
		run(["git", "commit", "-q", "--allow-empty", "-m", "commit for ${names.join(' and ')}"], date)
		names.each { run(["git", "tag", it]) }
	}

	private void annotatedTag(String name, String date) {
		run(["git", "commit", "-q", "--allow-empty", "-m", "commit for ${name}"], date)
		run(["git", "tag", "-a", "-m", name, name], date)
	}

	private Map run(List<String> command, String date = "2026-01-01T00:00:00Z") {
		def builder = new ProcessBuilder(command*.toString()).directory(repo)
		builder.environment().putAll([
			GIT_AUTHOR_NAME     : "Test Author",
			GIT_AUTHOR_EMAIL    : "author@example.com",
			GIT_COMMITTER_NAME  : "Test Committer",
			GIT_COMMITTER_EMAIL : "committer@example.com",
			GIT_COMMITTER_DATE  : date,
			GIT_CONFIG_GLOBAL   : "/dev/null",
			GIT_CONFIG_SYSTEM   : "/dev/null"
		])
		def process = builder.start()
		process.outputStream.close()
		def out = new StringBuffer()
		def err = new StringBuffer()
		process.waitForProcessOutput(out, err)
		[exit: process.exitValue(), out: out.toString(), err: err.toString()]
	}
}
