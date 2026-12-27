package sdkman.support

import sdkman.env.SdkmanBashEnvBuilder
import sdkman.stubs.CurlStub
import sdkman.stubs.UnameStub

import java.nio.file.Paths

import static java.nio.file.Files.createSymbolicLink
import static sdkman.support.FilesystemUtils.prepareBaseDir
import static sdkman.support.FilesystemUtils.prepareCandidateWithVersionFolder

abstract class SdkmanEnvSpecification extends BashEnvSpecification {

	SdkmanBashEnvBuilder sdkmanBashEnvBuilder

	CurlStub curlStub
	UnameStub unameStub

	File sdkmanBaseDirectory
	File sdkmanDotDirectory
	File candidatesDirectory

	String bootstrapScript

	def setup() {
		sdkmanBaseDirectory = prepareBaseDir()
		curlStub = CurlStub.prepareIn(new File(sdkmanBaseDirectory, "bin"))
		unameStub = UnameStub.prepareIn(new File(sdkmanBaseDirectory, "bin"))
		sdkmanBashEnvBuilder = SdkmanBashEnvBuilder
				.create(sdkmanBaseDirectory)
				.withUnameStub(unameStub)
				.withCurlStub(curlStub)

		sdkmanDotDirectory = new File(sdkmanBaseDirectory, ".sdkman")
		candidatesDirectory = new File(sdkmanDotDirectory, "candidates")
		bootstrapScript = "${sdkmanDotDirectory}/bin/sdkman-init.sh"
	}

	String shellState() {
		def savedExitCode = bash.exitCode
		def savedCommandOutput = bash.commandOutput
		// bash.output interleaves stderr at random points, so the state goes through a file
		def stateFile = File.createTempFile("shell-state", ".txt")
		try {
			bash.execute('echo "JAVA_HOME=$JAVA_HOME GROOVY_HOME=$GROOVY_HOME PATH=$PATH SDKMAN_ENV=$SDKMAN_ENV" ' +
				'"$(for link in "' + candidatesDirectory + '"/*/current; do echo "$link -> $(readlink "$link" 2>/dev/null)"; done)"' +
				' >| "' + stateFile + '"')
			stateFile.text
		} finally {
			stateFile.delete()
			bash.exitCode = savedExitCode
			bash.commandOutput = savedCommandOutput
		}
	}

	void installCandidate(String candidate, String version, boolean makeDefault) {
		def versionDirectory = prepareCandidateWithVersionFolder(candidatesDirectory.path, candidate, version)
		if (makeDefault) {
			createSymbolicLink(Paths.get("$candidatesDirectory/$candidate/current"), versionDirectory)
		}
	}

	def cleanup() {
		assert sdkmanBaseDirectory.deleteDir()
	}
}
