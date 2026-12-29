.PHONY: bloodlint bloodbuild bloodtest

bloodlint:
	@ci/blood-lint.sh

bloodbuild:
	mkdir -p target/blood-jolt
	cd blood-jolt && blood pkg fetch && blood build jolt.cli.main --opt 3 --lto thin -o ../target/blood-jolt/jolt

bloodtest:
	cd blood-jolt && blood pkg fetch && blood test --all-reaching --timeout 60
