.PHONY: test cover lint fmt build run clean

# Pin the build to JDK 21: google-java-format (Spotless) cannot parse with newer
# JDK compiler internals. On macOS this resolves Temurin/any JDK 21; elsewhere it
# falls back to the inherited JAVA_HOME.
JAVA_HOME := $(shell /usr/libexec/java_home -v 21 2>/dev/null || echo $$JAVA_HOME)
export JAVA_HOME

# Run all tests
test:
	mvn -q test

# Tests + JaCoCo coverage report -> target/site/jacoco/index.html
cover:
	mvn -q test
	@echo "Coverage: target/site/jacoco/index.html"

# Verify formatting (fails if not formatted)
lint:
	mvn -q spotless:check

# Auto-format
fmt:
	mvn -q spotless:apply

build:
	mvn -q package

# Run the throughput benchmark (16-thread mixed workload)
run:
	mvn -q compile exec:java

clean:
	mvn -q clean
