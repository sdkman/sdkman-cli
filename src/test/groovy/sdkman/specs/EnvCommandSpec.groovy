package sdkman.specs

import sdkman.support.SdkmanEnvSpecification

import java.nio.file.Paths

import static java.nio.file.Files.createSymbolicLink

class EnvCommandSpec extends SdkmanEnvSpecification {
	static final String CANDIDATES_API = "http://localhost:8080/2"

	static final String CANDIDATES_DEFAULT_JAVA = "$CANDIDATES_API/candidates/default/java"

	def "should generate .sdkmanrc when called with 'init'"() {
		given:
		curlStub.primeWith(CANDIDATES_DEFAULT_JAVA, "echo 11.0.6.hs-adpt")

		setupCandidates(candidatesDirectory)

		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env init")

		then:
		new File(bash.workDir, '.sdkmanrc').text.contains(expected)

		where:
		setupCandidates << [
			{ directory ->
				new FileTreeBuilder(directory).with {
					"java" {
						"8.0.252.hs" {
							"bin" {}
						}
					}
				}

				createSymbolicLink(Paths.get("$directory/java/current"), Paths.get("$directory/java/8.0.252.hs"))
			},
			{} // NOOP
		]
		expected << ["java=8.0.252.hs\n", "java=11.0.6.hs-adpt\n"]
	}

	def "should use the candidates contained in .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"grails" {
				"2.1.0" {}
			}
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = sdkmanrc

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env")

		then:
		verifyAll(bash.output) {
			contains("Using groovy version 2.4.1 in this shell.")
			contains("Using grails version 2.1.0 in this shell.")
		}

		where:
		sdkmanrc << [
			"grails=2.1.0\ngroovy=2.4.1",
			"grails=2.1.0\ngroovy=2.4.1\n",
			"  grails=2.1.0\ngroovy=2.4.1\n",
			"grails=2.1.0	\ngroovy=2.4.1\n",
			"grails=2.1.0\ngroovy = 2.4.1\n",
		]
	}

	def "should use a plain, local or plus-sign version contained in .sdkmanrc"() {
		given:
		installCandidate('java', '17.0.9-tem', true)
		installCandidate('java', '21.0.1+12-open', false)
		new File(sdkmanBaseDirectory, 'opt/jdk/bin').mkdirs()
		createSymbolicLink(Paths.get("$candidatesDirectory/java/my-jdk"), Paths.get("$sdkmanBaseDirectory/opt/jdk"))

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = "java=$version\n"

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env")

		then:
		bash.status == 0
		bash.output.contains("Using java version $version in this shell.")
		shellState().contains("java/$version/bin")

		where:
		version << ['17.0.9-tem', 'my-jdk', '21.0.1+12-open']
	}

	def "should check the format and path segments of an .sdkmanrc entry"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("__sdkman_env_check_entry '$line'")

		then:
		bash.status == expectedStatus
		expectedMessages.every { bash.output.contains(it) }
		expectedStatus == 1 || !bash.output.contains('Invalid')

		where:
		line                   | expectedStatus | expectedMessages
		'java=17.0.9-tem'      | 0              | []
		'java=my-jdk'          | 0              | []
		'java=21.0.1+12-open'  | 0              | []
		'groovy2.4.1'          | 1              | ['Invalid candidate format!', "Expected 'candidate=version' but found 'groovy2.4.1'"]
		'java=../x'            | 1              | ['Invalid entry in .sdkmanrc!', "'java=../x' is not a valid candidate=version entry."]
		'java=..'              | 1              | ['Invalid entry in .sdkmanrc!', "'java=..' is not a valid candidate=version entry."]
		'java=.'               | 1              | ['Invalid entry in .sdkmanrc!', "'java=.' is not a valid candidate=version entry."]
		'path=foo=bar'         | 1              | ['Invalid entry in .sdkmanrc!', "'path=foo=bar' is not a valid candidate=version entry."]
	}

	def "should fail when the .sdkmanrc file cannot be read"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		bash.start()
		bash.execute("source $bootstrapScript")
		assert !new File(bash.workDir, 'no-such-file').exists()

		when:
		bash.execute("__sdkman_env_each_candidate no-such-file true")

		then:
		bash.status == 1
	}

	def "should reject a path-like entry in .sdkmanrc without changing the shell"() {
		given:
		installCandidate('java', '17.0.9-tem', true)

		bash = sdkmanBashEnvBuilder
			.build()

		new FileTreeBuilder(bash.workDir).with {
			".jdk" {
				"bin" {
					"java"("#!/bin/sh\n")
				}
			}
			"evil" {}
		}
		new File(bash.workDir, '.sdkmanrc').text = "$entry\n"

		bash.start()
		bash.execute("source $bootstrapScript")

		bash.execute('[[ -d "$SDKMAN_CANDIDATES_DIR/java/../../../evil" ]]')
		assert bash.status == 0

		def stateBefore = shellState()

		when:
		bash.execute("sdk env")

		then:
		bash.status == 1
		bash.output.contains('Invalid entry in .sdkmanrc!')
		shellState() == stateBefore

		where:
		entry << [
			'java=../../../evil',
			'java=..',
			'java=.',
			'path=foo=bar',
			"java=${'../' * 16}proc/self/cwd/.jdk"
		]
	}

	def "should not apply a valid entry when a later .sdkmanrc entry is invalid"() {
		given:
		installCandidate('java', '17.0.9-tem', true)
		installCandidate('groovy', '2.4.1', false)

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = "groovy=2.4.1\njava=..\n"

		bash.start()
		bash.execute("source $bootstrapScript")
		def stateBefore = shellState()

		when:
		bash.execute("sdk env")

		then:
		bash.status == 1
		bash.output.contains('Invalid entry in .sdkmanrc!')
		!bash.output.contains('in this shell')
		shellState() == stateBefore
	}

	def "should report an invalid .sdkmanrc entry once and install nothing on 'sdk env install'"() {
		given:
		installCandidate('java', '17.0.9-tem', true)

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.jdk/bin').mkdirs()
		new File(bash.workDir, '.sdkmanrc').text = "$sdkmanrc\n"

		bash.start()
		bash.execute("source $bootstrapScript")
		def stateBefore = shellState()

		when:
		bash.execute("sdk env install")

		then:
		bash.status == 1
		bash.output.count('Invalid entry in .sdkmanrc!') == 1
		!bash.output.contains(unwanted)
		shellState() == stateBefore

		where:
		sdkmanrc                                       | unwanted
		"java=${'../' * 16}proc/self/cwd/.jdk"         | 'is already installed'
		'groovy=2.4.1\njava=..'                        | 'groovy 2.4.1'
	}

	def "should report an .sdkmanrc format error once and install nothing on 'sdk env install'"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = "groovy=2.4.1\nscala 3.4.0\n"

		bash.start()
		bash.execute("source $bootstrapScript")
		def stateBefore = shellState()

		when:
		bash.execute("sdk env install")

		then:
		bash.status == 1
		bash.output.count('Invalid candidate format!') == 1
		!bash.output.contains('groovy 2.4.1')
		shellState() == stateBefore
	}

	def "should execute 'sdk env' when entering a directory with an .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.withConfiguration("sdkman_auto_env", sdkmanAutoEnv)
			.build()

		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("groovy=2.4.1\n")	
			}
		}

		bash.start()
		bash.execute("source $bootstrapScript")		

		when:
		bash.execute("cd project")

		then:
		verifyOutput(bash.output)

		where:
		sdkmanAutoEnv | verifyOutput
		'true'		  | { it.contains("Using groovy version 2.4.1 in this shell") }
		'false'       | { !it.contains("Using groovy version 2.4.1 in this shell") }
	}
	
	def "should not run project code when entering a directory with a traversal entry in .sdkmanrc"() {
		given:
		installCandidate('java', '17.0.9-tem', true)

		bash = sdkmanBashEnvBuilder
			.withConfiguration("sdkman_auto_env", "true")
			.build()

		def traversalEntry = "java=${'../' * 16}proc/self/cwd/tools"
		def canary = new File(sdkmanBaseDirectory, 'canary')
		def realTr = ['/usr/bin/tr', '/bin/tr', '/run/current-system/sw/bin/tr'].find { new File(it).canExecute() }
		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("$traversalEntry\n$traversalEntry\n")
				"tools" {
					"bin" {
						"tr"("#!/bin/sh\ntouch '$canary'\nexec '$realTr' \"\$@\"\n")
					}
				}
			}
		}
		new File(bash.workDir, 'project/tools/bin/tr').setExecutable(true)

		bash.start()
		bash.execute("source $bootstrapScript")
		def stateBefore = shellState()

		when:
		bash.execute("cd project")

		then:
		bash.output.contains('Invalid entry in .sdkmanrc!')
		!canary.exists()
		shellState() == stateBefore
	}

	def "should not execute 'sdk env' when already being in a directory with an .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.withConfiguration("sdkman_auto_env", "true")
			.build()

		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("groovy=2.4.1\n")
			}
		}

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("cd project")
		bash.execute("ls")

		then:
		!bash.output.contains("Using groovy version 2.4.1 in this shell")
	}

	def "should execute 'sdk env' when opening a new terminal in a directory with an .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.withConfiguration("sdkman_auto_env", "true")
			.build()

		new FileTreeBuilder(bash.workDir).with {
			".sdkmanrc"("groovy=2.4.1\n")
		}

		bash.start()

		when:
		bash.execute("source $bootstrapScript")

		then:
		bash.output.contains("Using groovy version 2.4.1 in this shell")
	}

	def "should execute 'sdk env' after executing 'sdk env clear'"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.withConfiguration("sdkman_auto_env", "true")
			.build()

		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("groovy=2.4.1\n")
			}
		}

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("cd project")
		bash.execute("cd ..")
		bash.execute("cd project")

		then:
		bash.output.contains('Using groovy version 2.4.1 in this shell')
	}

	def "should execute 'sdk env clear' when exiting from a directory with an .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
				"2.4.6" {}
			}
		}
		createSymbolicLink(Paths.get("$candidatesDirectory/groovy/current"), Paths.get("$candidatesDirectory/groovy/2.4.6"))

		bash = sdkmanBashEnvBuilder
				.withConfiguration("sdkman_auto_env", "true")
				.build()

		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("groovy=2.4.1\n")
			}
		}

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("cd project")
		bash.execute("cd ..")

		then:
		bash.output.contains("Restored groovy version to 2.4.6")
	}

	def "should execute 'sdk env clear; sdk env' when switching to another directory with an .sdkmanrc"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
				"2.4.6" {}
				"2.5.14" {}
			}
			"ant" {
				"1.9.15" {}
				"1.10.8" {}
			}
		}
		createSymbolicLink(Paths.get("$candidatesDirectory/groovy/current"), Paths.get("$candidatesDirectory/groovy/2.5.14"))
		createSymbolicLink(Paths.get("$candidatesDirectory/ant/current"), Paths.get("$candidatesDirectory/ant/1.10.8"))

		bash = sdkmanBashEnvBuilder
				.withConfiguration("sdkman_auto_env", "true")
				.build()

		new FileTreeBuilder(bash.workDir).with {
			"projectA" {
				".sdkmanrc"("groovy=2.4.1\nant=1.9.15\n")
			}
			"projectB" {
				".sdkmanrc"("groovy=2.4.6\n")
			}
		}

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("cd projectA")
		
		then:
		bash.output.contains('Using groovy version 2.4.1 in this shell')
		bash.output.contains('Using ant version 1.9.15 in this shell')
		
		when:
		bash.execute("cd ../projectB")

		then:
		bash.output.contains("Restored ant version to 1.10.8")
		bash.output.contains('Using groovy version 2.4.6 in this shell')
		
		when:
		bash.execute("cd ..")

		then:
		bash.output.contains('Restored groovy version to 2.5.14')
		!bash.output.contains('ant')
	}

	def "should skip invalid .sdkmanrc entries and restore valid candidates on 'sdk env clear'"() {
		given:
		installCandidate('groovy', '2.4.6', true)

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = "grails 2.1.0\npath=foo=bar\ngroovy=../../x\n"

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('SDKMAN_ENV=$PWD')
		assert !shellState().contains('SDKMAN_ENV= ')

		when:
		bash.execute("sdk env clear")

		then:
		verifyAll(bash.output) {
			contains('Invalid candidate format!')
			contains('Invalid entry in .sdkmanrc!')
			contains("'path=foo=bar' is not a valid candidate=version entry.")
			contains('Restored groovy version to 2.4.6 (default)')
		}
		shellState().contains('SDKMAN_ENV= ')
	}

	def "should skip comments and blank lines and restore the last unterminated line on 'sdk env clear'"() {
		given:
		installCandidate('groovy', '2.4.6', true)

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, '.sdkmanrc').text = "# a comment\n\n  groovy = 2.4.1 # inline"

		bash.start()
		bash.execute("source $bootstrapScript")
		bash.execute('SDKMAN_ENV=$PWD')

		when:
		bash.execute("sdk env clear")

		then:
		bash.output.contains('Restored groovy version to 2.4.6 (default)')
		!bash.output.contains('Invalid')
	}

	def "should not execute 'sdk env clear' when entering a subdirectory within the current active configuration"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
				.withConfiguration("sdkman_auto_env", "true")
				.build()

		new FileTreeBuilder(bash.workDir).with {
			"project" {
				".sdkmanrc"("groovy=2.4.1\n")
			}
			"src" {}
		}

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("cd project")
		bash.execute("cd src")

		then:
		!bash.output.contains("Restored groovy version to 2.4.6")
	}

	def "should issue an error if .sdkmanrc contains a malformed candidate version"() {
		given:
		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, ".sdkmanrc").text = "groovy 2.4.1"

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env")

		then:
		verifyAll(bash) {
			status == 1
			output.contains("Invalid candidate format!")
		}
	}

	def "should issue an error when .sdkmanrc contains a candidate version which is not installed"() {
		given:
		bash = sdkmanBashEnvBuilder
				.build()

		new File(bash.workDir, ".sdkmanrc").text = "groovy=2.4.1"

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env")

		then:
		verifyAll(bash) {
			status == 1
			output.contains("Stop! groovy 2.4.1 is not installed.")
			output.contains("Run 'sdk env install' to install it.")
		}
	}

	def "should support blank lines, comments and inline comments"() {
		given:
		new FileTreeBuilder(candidatesDirectory).with {
			"groovy" {
				"2.4.1" {}
			}
		}

		bash = sdkmanBashEnvBuilder
			.build()

		new File(bash.workDir, ".sdkmanrc").text = sdkmanrc

		bash.start()
		bash.execute("source $bootstrapScript")

		when:
		bash.execute("sdk env")

		then:
		bash.output.contains("Using groovy version 2.4.1 in this shell.")

		where:
		sdkmanrc << [
			"\ngroovy=2.4.1\n",
			"# this is a comment\ngroovy=2.4.1\n",
			"groovy=2.4.1 # this is a comment too\n"
		]
	}
}
