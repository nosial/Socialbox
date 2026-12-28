MVN ?= mvn -B -ntp
IMAGE ?= socialbox
SERVERS = coffee teapot milk sugar

LIBRARY_JAR = socialbox-client/target/socialbox.jar
SERVER_JAR = socialbox-server/target/socialbox-server.jar
DOCS = target/socialbox-docs.zip
PROFILES = target/profiles
SCHEMAS = socialbox-common/src/main/capnp

MODULE ?=
TEST_MODULES = $(if $(MODULE),socialbox-$(MODULE),socialbox-common,socialbox-client,socialbox-server)
INTEGRATION_MODULES = $(if $(MODULE),socialbox-$(MODULE),socialbox-client,socialbox-server)

.DEFAULT_GOAL := all
.PHONY: all help schemas jars docker-jars docs test integration run-server image docker-up docker-down docker-logs docker-profiles clean

all: jars

help:
	@grep -hE '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F ':.*## ' '{ printf "%-16s %s\n", $$1, $$2 }'

schemas:
	@test -n "$$(find $(SCHEMAS) -name '*.capnp' -print -quit)" || \
		{ echo "$(SCHEMAS) is empty, run: git submodule update --init" >&2; exit 1; }

jars: schemas
	$(MVN) -DskipTests package
	@ls -lh $(LIBRARY_JAR) $(SERVER_JAR)

docker-jars: schemas
	docker build --target toolchain -t $(IMAGE)-toolchain .
	docker run --rm -u "$$(id -u):$$(id -g)" -e HOME=/tmp -e MAVEN_CONFIG=/tmp/.m2 -v "$(CURDIR):/build" -w /build $(IMAGE)-toolchain \
		mvn -B -ntp -Dmaven.repo.local=/build/target/m2 -DskipTests package
	@ls -lh $(LIBRARY_JAR) $(SERVER_JAR)

docs: schemas
	$(MVN) javadoc:aggregate
	jar --create --no-manifest --file $(DOCS) -C target/reports/apidocs .

test: schemas
	$(MVN) -pl $(TEST_MODULES) -am -DskipTests install
	$(MVN) -pl $(TEST_MODULES) test

integration: schemas
	$(MVN) -pl $(INTEGRATION_MODULES) -am -DskipTests install
	$(MVN) -P integration -pl $(INTEGRATION_MODULES) test

run-server: jars
	java -jar $(SERVER_JAR) serve

image: schemas
	docker build -t $(IMAGE) .

docker-up: schemas
	docker compose up -d --build --wait --force-recreate

docker-down:
	docker compose down -v

docker-logs:
	docker compose logs -f

docker-profiles:
	docker compose stop $(SERVERS:%=%-socialbox)
	mkdir -p $(PROFILES)
	for server in $(SERVERS); do docker compose cp $$server-socialbox:/tmp/socialbox.jfr $(PROFILES)/$$server.jfr || exit 1; done

clean:
	$(MVN) clean
